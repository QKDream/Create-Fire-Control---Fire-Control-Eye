package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.compat.cbcmodernwarfare.CannonMissileGuidance;
import com.vestalihy.item.PhotoreceiverItem;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 9M119（Vestalihy {@code InvarMProjectile}）的制导改走火控计算机的瞄准线。
 *
 * <p>当 {@code scopePos} 指向一台火控计算机（由 {@link PhotoreceiverBindMixin} 写进光电接收器）
 * 时，不再用 Vestalihy 自己的光电瞄准线，而是用
 * {@link CannonMissileGuidance#guidedVelocity} 按计算机的 {@code getMeasuredAimOrigin/Direction}
 * 给出的瞄准束飞行；子层里的弹先经 {@code SubLevelPositions} 投影到世界再算。</p>
 */
@Mixin(targets = {"com.vestalihy.entity.InvarMProjectile",
        "com.vestalihy.entity.InvarMMediumProjectile"})
public abstract class InvarMComputerGuidanceMixin {

    private static long firecontrolcompat$lastLog;
    private static final java.util.Map<Integer, Long> PROBE_AT =
            new java.util.concurrent.ConcurrentHashMap<>();

    @Inject(method = "applyGuidance()V", at = @At("HEAD"), cancellable = true)
    private void firecontrolcompat$steerOnBeam(CallbackInfo ci) {
        try {
            Entity self = (Entity) (Object) this;
            Level level = self.level();
            if (level == null || level.isClientSide) {
                return;
            }
            BlockPos scope = firecontrolcompat$scopePos(self);
            // 无条件探针（每实体每 2 秒一行）：证明 mixin 真的跑到、实际是哪个类、scopePos 读到了什么。
            try {
                Long probeAt = PROBE_AT.get(self.getId());
                long nowProbe = System.currentTimeMillis();
                if (probeAt == null || nowProbe - probeAt >= 2000L) {
                    PROBE_AT.put(self.getId(), nowProbe);
                    boolean controller = scope != null
                            && level.getBlockEntity(scope) instanceof StabilizerControllerBlockEntity;
                    FireControlCompat.LOGGER.info(
                            "firecontrol-bound: guide-probe shell={} cls={} scopePos={} controller={}",
                            self.getId(), self.getClass().getSimpleName(),
                            scope == null ? "none" : scope.toShortString(), controller);
                }
            } catch (Throwable ignored) {
                // 探针失败不影响制导
            }
            if (scope == null) {
                return;
            }
            if (!(level.getBlockEntity(scope) instanceof StabilizerControllerBlockEntity controller)) {
                return;
            }
            if (!(self instanceof rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile shell)) {
                return;
            }
            Vec3 world = CannonMissileGuidance.worldPosition(level, self.position());
            Vec3 guided = CannonMissileGuidance.guidedVelocity(shell, controller, self.tickCount, world);
            if (guided == null) {
                return;
            }
            self.setDeltaMovement(guided);
            self.hasImpulse = true;
            long now = System.currentTimeMillis();
            if (now - firecontrolcompat$lastLog >= 500L) {
                firecontrolcompat$lastLog = now;
                FireControlCompat.LOGGER.info(
                        "firecontrol-bound: guide controller={} receiver={} shell={} speed={}",
                        controller.getBlockPos().toShortString(), scope.toShortString(),
                        self.getId(), String.format(java.util.Locale.ROOT, "%.2f", guided.length()));
            }
            ci.cancel();
        } catch (Throwable ignored) {
            // 失败就交回 Vestalihy 自己的制导
        }
    }

    /** 反射读 scopePos；为空时从光电接收器引信 NBT 读（与 Vestalihy 自己一致）。 */
    private static BlockPos firecontrolcompat$scopePos(Entity self) {
        try {
            java.lang.reflect.Field field = self.getClass().getDeclaredField("scopePos");
            field.setAccessible(true);
            Object value = field.get(self);
            if (value instanceof BlockPos pos) {
                return pos;
            }
            java.lang.reflect.Method fuze = self.getClass().getDeclaredMethod("getFuzeStack");
            fuze.setAccessible(true);
            Object stack = fuze.invoke(self);
            if (stack instanceof net.minecraft.world.item.ItemStack item
                    && item.getItem() instanceof PhotoreceiverItem) {
                return PhotoreceiverItem.getScopePos(item);
            }
        } catch (Throwable ignored) {
            // 读不到就跳过
        }
        return null;
    }
}

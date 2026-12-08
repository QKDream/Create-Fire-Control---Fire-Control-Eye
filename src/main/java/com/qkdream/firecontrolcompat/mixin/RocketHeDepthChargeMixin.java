package com.qkdream.firecontrolcompat.mixin;

import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.RocketDepthChargeFire;
import com.qkdream.firecontrolcompat.SubLevelPositions;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 火箭助推深水炸弹：<b>复用面包学的 HE 火箭弹实体</b>，只叠加"入水行为 + 7 格起爆"。
 *
 * <h2>为什么要复用而不是自己做一个实体</h2>
 *
 * <p>用户明确要求<b>飞行/爆炸特效继承面包学火箭弹</b>，不要自己 spawn 粒子。所以开火改成 spawn
 * {@code mianbaos_modernwarfare:rocket_he_tanshe}（正是
 * {@code MediumrocketpodgoProcedure} 在偏移 691 处 {@code new} 的那一型），并由
 * {@link RocketDepthChargeFire} 打上 {@link RocketDepthChargeFire#DEPTH_CHARGE_TAG}。
 * 于是尾焰、尾烟、命中爆炸、音效、弹道全部是面包学原生的，一发都不用我们画。</p>
 *
 * <h2>这个 mixin 只做两件事</h2>
 *
 * <ol>
 *   <li><b>入水</b>：水平速度 ×0.75/tick，竖直速度钳在 −0.08（缓沉）；</li>
 *   <li><b>起爆</b>：入水后每 4 tick 查一次 7 格内有没有 Sable 结构，命中就
 *       {@code level.explode(power=8.0)} 并移除自己。</li>
 * </ol>
 *
 * <p>没有 {@code fccDepthCharge} 这个 tag 的火箭弹<b>第一条就返回</b> —— 面包学自己的火箭弹
 * 一个字段、一条分支都不受影响。注入点在 {@code tick()} 的 RETURN，所以我们的
 * {@code setDeltaMovement} 在原生 procedure 之后生效。</p>
 */
@Mixin(targets = "net.mcreator.myfirstmod.entity.RocketHETansheEntity")
public abstract class RocketHeDepthChargeMixin {

    /** 起爆半径，格。 */
    private static final double DETONATE_RADIUS = 7.0D;

    /** 起爆威力（方块破坏口径）：与 CBC HE 弹的 {@code block_damaging_explosive_power = 8} 同口径。 */
    private static final float POWER = 8.0F;

    /** 入水后竖直速度上限（负值 = 下沉）。 */
    private static final double SINK_SPEED = -0.08D;

    /** 入水后水平速度每 tick 保留比例。 */
    private static final double HORIZONTAL_KEEP = 0.75D;

    /** 已经打过"入水"日志的实体，一台一次。 */
    private static long firecontrolcompat$lastEnterLog;

    @Inject(method = "tick", at = @At("RETURN"), require = 0)
    private void firecontrolcompat$depthChargeTick(CallbackInfo ci) {
        try {
            Entity self = (Entity) (Object) this;
            CompoundTag data = self.getPersistentData();
            if (!data.getBoolean(RocketDepthChargeFire.DEPTH_CHARGE_TAG)) {
                // 不是深弹：面包学的火箭弹原样跑，一个字段都不碰
                return;
            }
            if (self.level().isClientSide()) {
                return;
            }
            if (!(self.level() instanceof ServerLevel server)) {
                return;
            }
            boolean wet = self.isInWater() || self.isInWaterOrBubble();
            if (!wet) {
                // 空中段完全交给面包学：不写速度、不放粒子
                return;
            }
            if (self.tickCount - firecontrolcompat$lastEnterLog > 40) {
                firecontrolcompat$lastEnterLog = self.tickCount;
                FireControlCompat.LOGGER.info(
                        "depth-charge: entering water at {} tick={} inherited=rocket_he_tanshe",
                        self.position(), self.tickCount);
            }
            // 水平急减速 + 缓沉
            Vec3 velocity = self.getDeltaMovement();
            self.setDeltaMovement(new Vec3(velocity.x * HORIZONTAL_KEEP,
                    Math.max(velocity.y, SINK_SPEED), velocity.z * HORIZONTAL_KEEP));
            // 每 4 tick 查一次 7 格内的 Sable 结构
            if (self.tickCount % 4 == 0 && firecontrolcompat$structureWithin(server, self.position())) {
                firecontrolcompat$detonate(server, self);
            }
        } catch (Throwable ignored) {
            // 任何异常都不能让这一发消失
        }
    }

    /** 半径内有没有 Sable 结构（世界包围盒优先，读不到退回 plot 中心投影）。 */
    private static boolean firecontrolcompat$structureWithin(ServerLevel server, Vec3 eye) {
        try {
            SubLevelContainer container = SubLevelContainer.getContainer((Level) server);
            if (container == null) {
                return false;
            }
            double limit = DETONATE_RADIUS * DETONATE_RADIUS;
            for (SubLevel sub : container.getAllSubLevels()) {
                if (sub == null || sub.isRemoved()) {
                    continue;
                }
                try {
                    net.minecraft.world.phys.AABB box = sub.boundingBox() == null
                            ? null : sub.boundingBox().toMojang();
                    if (box != null) {
                        double nx = Math.max(box.minX, Math.min(box.maxX, eye.x));
                        double ny = Math.max(box.minY, Math.min(box.maxY, eye.y));
                        double nz = Math.max(box.minZ, Math.min(box.maxZ, eye.z));
                        if (eye.distanceToSqr(nx, ny, nz) <= limit) {
                            return true;
                        }
                        continue;
                    }
                } catch (Throwable ignored) {
                    // 包围盒读不到就走下面的退路
                }
                BlockPos centre = sub.getPlot().getCenterBlock();
                Vec3 world = SubLevelPositions.worldCenter(server, centre);
                if (world != null && world.distanceToSqr(eye) <= limit) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
            return false;
        }
        return false;
    }

    /** 起爆：原版 explosion 入口（与 TNT 同一条路径），威力取 CBC HE 的方块口径 8.0。 */
    private static void firecontrolcompat$detonate(ServerLevel server, Entity self) {
        try {
            server.explode(self, self.getX(), self.getY(), self.getZ(), POWER,
                    Level.ExplosionInteraction.TNT);
        } catch (Throwable ignored) {
            // 爆炸失败也要把自己移除
        }
        try {
            FireControlCompat.LOGGER.info(
                    "depth-charge detonate: power={} at={} tick={} inherited-fx=true",
                    String.format(java.util.Locale.ROOT, "%.1f", POWER),
                    self.position(), self.tickCount);
        } catch (Throwable ignored) {
            // 诊断行不值得一次崩溃
        }
        self.discard();
    }
}

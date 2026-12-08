package com.qkdream.firecontrolcompat.mixin;

import com.qkdream.firecontrolcompat.BeamMissileCompat;
import net.mcreator.myfirstmod.procedures.AntitankmissilelauncherloadProcedure;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Loads this mod's infrared anti-tank round into 面包学's anti-tank launchers.
 *
 * <h2>The only load entry point all four launchers share</h2>
 *
 * <p>{@code AntiairmissilelauncherblockBlock#useWithoutItem}, the H2 variant, the two {@code erxing}
 * halves, {@code sanxing} and {@code sixing} all call <b>this</b> procedure - the per-rig
 * {@code ...reloadProcedure} classes have no caller at all - so one hook here covers the whole
 * family.</p>
 *
 * <h2>Why the descriptor is spelled out (2.7.0 regression)</h2>
 *
 * <p>Up to 2.6.9 this class had exactly one method named {@code execute}, so
 * {@code @Inject(method = "execute")} was unambiguous. 2.7.0 keeps that method but turns it into a
 * five-line stub that forwards to {@code LegacyPre20261101AntitankmissilelauncherloadProcedure}, and
 * adds a <b>second</b> overload
 * {@code execute(LevelAccessor, double, double, double, BlockState, Entity)} that carries the real
 * logic. A name-only selector now matches both, and Mixin drops the candidate whose descriptor does
 * not fit <em>silently</em> when a selector produced more than one target
 * ({@code CallbackInjector}: {@code if (this.info.getTargetCount() > 1) return;}) - which is exactly
 * how the load entry went quiet after the 2.7.0 update. Both overloads are therefore pinned by
 * their full descriptor below, one handler each, so the handler can only ever be attached to the
 * method it was written for.</p>
 *
 * <p>Our round goes into the launcher's own slot zero (see {@link BeamMissileCompat#tryLoadAtgm}),
 * and only the item test is ours to answer - which is what that method does before this hook
 * cancels the pack's procedure. Nothing is invented beside the pack's storage, so the launcher
 * shows a loaded round through the pack's own "已装填/LOAD :N发" line, the fire control counts it,
 * and a spent round leaves the slot the way a native one does.</p>
 */
@Mixin(AntitankmissilelauncherloadProcedure.class)
public abstract class AtgmLauncherLoadMixin {

    /** 2.6.9 及以前唯一的执行入口；2.7.0 起它只是转发到 {@code LegacyPre20261101...}。 */
    @Inject(
            method = "execute(Lnet/minecraft/world/level/LevelAccessor;DDDLnet/minecraft/world/entity/Entity;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private static void firecontrolcompat$loadBeamMissile(
            LevelAccessor world, double x, double y, double z, Entity entity, CallbackInfo ci) {
        firecontrolcompat$load(world, x, y, z, entity, ci);
    }

    /** 2.7.0 新增的重载：带方块状态的那个 {@code execute}，同样挂上，谁被调用都能接住。 */
    @Inject(
            method = "execute(Lnet/minecraft/world/level/LevelAccessor;DDDLnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/Entity;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private static void firecontrolcompat$loadBeamMissileWithState(
            LevelAccessor world, double x, double y, double z, BlockState state, Entity entity, CallbackInfo ci) {
        firecontrolcompat$load(world, x, y, z, entity, ci);
    }

    /** 两个重载共用的装填体（探针只在这里一份，日志里不会出现两倍）。 */
    private static void firecontrolcompat$load(
            LevelAccessor world, double x, double y, double z, Entity entity, CallbackInfo ci) {
        // 无条件入口探针：把"这一次装填到底进了哪条路"变成事实。
        try {
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "atgm-load: enter world={} pos={} entity={}",
                    world.getClass().getSimpleName(),
                    net.minecraft.core.BlockPos.containing(x, y, z),
                    entity == null ? "null" : entity.getClass().getSimpleName());
        } catch (Throwable ignored) {
            // 探针失败不影响装填
        }
        if (BeamMissileCompat.tryLoadAtgm(world, x, y, z, entity, 4.0, 4.0)) {
            ci.cancel();
        }
    }
}

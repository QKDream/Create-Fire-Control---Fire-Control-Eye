package com.qkdream.firecontrolcompat.mixin;

import com.qkdream.firecontrolcompat.BeamMissileCompat;
import net.mcreator.myfirstmod.procedures.AntiairmissilelauncherreloadProcedure;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Loads this mod's rounds into the air-defense launcher family (capacity 4).
 *
 * <p>2.7.0 turned {@code execute} into an overloaded method - the old
 * {@code execute(LevelAccessor, double, double, double, Entity)} now only forwards to
 * {@code LegacyPre20261101AntiairmissilelauncherreloadProcedure}, and the real logic sits in
 * {@code execute(LevelAccessor, double, double, double, BlockState, Entity)}. A name-only
 * {@code @Inject(method = "execute")} matches both, and Mixin silently drops the candidate whose
 * descriptor does not fit once a selector has produced more than one target, so the hook stopped
 * reaching the method the launcher blocks actually call. Both overloads are pinned below; the real
 * entry is the block's {@code useWithoutItem} via
 * {@link com.qkdream.firecontrolcompat.BeamMissileCompat#tryLoadOnLauncherUse}.</p>
 */
@Mixin(AntiairmissilelauncherreloadProcedure.class)
public abstract class AaLauncherLoadMixin {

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

    /** 2.7.0 新增的重载：带方块状态的那个 {@code execute}，同样挂上。 */
    @Inject(
            method = "execute(Lnet/minecraft/world/level/LevelAccessor;DDDLnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/Entity;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private static void firecontrolcompat$loadBeamMissileWithState(
            LevelAccessor world, double x, double y, double z, BlockState state, Entity entity, CallbackInfo ci) {
        firecontrolcompat$load(world, x, y, z, entity, ci);
    }

    private static void firecontrolcompat$load(
            LevelAccessor world, double x, double y, double z, Entity entity, CallbackInfo ci) {
        if (BeamMissileCompat.tryLoadAntiAir(world, x, y, z, entity, 4.0)) {
            ci.cancel();
        }
    }
}

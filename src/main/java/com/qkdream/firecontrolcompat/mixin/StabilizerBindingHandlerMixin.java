package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.BindingSlot;
import com.hooya.stabilizedturret.content.controller.StabilizerBindingHandler;
import com.qkdream.firecontrolcompat.BombRackCompat;
import com.qkdream.firecontrolcompat.HeavyAirDefenseCompat;
import com.qkdream.firecontrolcompat.NevaLaunchCompat;
import com.qkdream.firecontrolcompat.SubLevelPositions;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Binds the vertical silo and the bomb racks to fire control computers.
 *
 * <p>The silo answers as an air-defense missile launcher, so the computer can
 * lock and fire the heavy missile through its normal AA pipeline. The bomb racks
 * answer as aircraft missile racks, which is the slot the computer's air-to-
 * ground branch holds: bound there, they are selected with the air-to-ground
 * line, counted with it and released with the fire key.</p>
 */
@Mixin(StabilizerBindingHandler.class)
public abstract class StabilizerBindingHandlerMixin {

    @Inject(method = "detectBindingSlot", at = @At("RETURN"), cancellable = true)
    private static void firecontrolcompat$siloAsAaLauncher(Level level, BlockPos pos, CallbackInfoReturnable<BindingSlot> cir) {
        if (cir.getReturnValue() == null
                && HeavyAirDefenseCompat.isSiloHead(SubLevelPositions.blockState(level, pos))) {
            cir.setReturnValue(BindingSlot.AA_MISSILE_LAUNCHER);
        }
        if (cir.getReturnValue() == null
                && NevaLaunchCompat.isNevaLauncher(SubLevelPositions.blockState(level, pos))) {
            cir.setReturnValue(BindingSlot.AA_MISSILE_LAUNCHER);
        }
        if (cir.getReturnValue() == null
                && BombRackCompat.isBombRack(SubLevelPositions.blockState(level, pos))) {
            cir.setReturnValue(BindingSlot.AIRCRAFT_MISSILE_RACK);
        }
        // 远火头 → CANNON_MOUNT 已改到 {@link #firecontrolcompat$rocketAsCannonMount}（HEAD 版），
        // 这里不再重复判定：RETURN 版会被上游自己的返回值挡住，HEAD 版才是稳的。
    }

    private static boolean firecontrolcompat$rocketMountLogged;

    /**
     * 远程火箭炮（远火）当火炮底座：**HEAD + 无条件**。
     *
     * <p>上一版写在 {@code @At("RETURN")} 上、且要求 {@code cir.getReturnValue() == null}。
     * 只要上游在 RETURN 之前已经给了任何非 null 的槽（或这版上游提前返回），那条分支就永远
     * 不成立 —— 日志里 {@code rocket mount:} 一条都没有就是这个原因。HEAD 版不依赖上游后面
     * 怎么判：认出是远火头就直接给答案，并取消原方法。</p>
     *
     * <p>只认"头"（{@code farrocketslauncherhead}），尾部 {@code farrocketslaunchertail} 不认，
     * 其它方块一律原样交给上游（本分支只对远火头生效，不抢别人）。</p>
     */
    @Inject(method = "detectBindingSlot", at = @At("HEAD"), cancellable = true, require = 0)
    private static void firecontrolcompat$rocketAsCannonMount(
            Level level, BlockPos pos, CallbackInfoReturnable<BindingSlot> cir) {
        // 总开关关着 ⇒ 直接放行，让上游按它自己的判定走（火箭炮不会被认成火炮底座）
        if (!com.qkdream.firecontrolcompat.RocketMounts.enabled()) {
            return;
        }
        String norm = firecontrolcompat$normalizedStateId(level, pos);
        if (!firecontrolcompat$isRocketLauncherHead(norm)) {
            return;
        }
        cir.setReturnValue(BindingSlot.CANNON_MOUNT);
        if (!firecontrolcompat$rocketMountLogged) {
            firecontrolcompat$rocketMountLogged = true;
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "rocket mount: bound as CANNON_MOUNT block={} normalized={} spec={} pos={} via=head",
                    firecontrolcompat$stateId(level, pos), norm,
                    com.qkdream.firecontrolcompat.RocketArtilleryTable
                            .forBlockId(norm) == null ? "none" : "far-rockets",
                    pos);
        }
    }

    /**
     * 火箭炮底座的族判定（归一化 id）。
     *
     * <p>2.7.0 里真实的注册名（lang key 扫出来的，不是猜的）只有两组：</p>
     * <ul>
     *   <li>远火：{@code farrocketslauncherhead} / {@code farrocketslaunchertail}</li>
     *   <li>中型：{@code mediumrocketslauncher} / {@code mediumrocketslaunchertail}</li>
     * </ul>
     * <p>只认"头"（发射器本体），尾部底座不参与绑定，否则同一台炮会有两个绑定入口。
     * 上游没有 {@code medium_rocket_pod_type_*} / {@code medium_rockets_launcher_*} 这类名字。</p>
     */
    private static boolean firecontrolcompat$isRocketLauncherHead(String normalizedId) {
        if (normalizedId == null || normalizedId.isEmpty() || normalizedId.endsWith("tail")) {
            return false;
        }
        return normalizedId.startsWith("farrocketslauncher")
                || normalizedId.startsWith("mediumrockets");
    }

    private static String firecontrolcompat$stateId(Level level, BlockPos pos) {
        try {
            return String.valueOf(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(
                    SubLevelPositions.blockState(level, pos).getBlock()));
        } catch (Throwable ignored) {
            return "-";
        }
    }

    private static String firecontrolcompat$normalizedStateId(Level level, BlockPos pos) {
        try {
            return com.qkdream.firecontrolcompat.BeamMissileCompat.normalizeId(
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(
                            SubLevelPositions.blockState(level, pos).getBlock()).getPath());
        } catch (Throwable ignored) {
            return "";
        }
    }
}

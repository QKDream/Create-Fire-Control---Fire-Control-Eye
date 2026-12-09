package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.BindingRef;
import com.hooya.stabilizedturret.content.controller.GroundRadarEmitters;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.RadarPower;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 关掉的雷达不再是一个"正在照射的雷达"。
 *
 * <p>{@code GroundRadarEmitters} 是火控学枚举发射源的那一处，反辐射导弹（ARM）挑目标和
 * 电子对抗（ECM）挑对象都从这里出发：</p>
 *
 * <ul>
 *   <li>{@code active(Level)} 给出这个维度里所有正在照射的绑定，ARM 的
 *       {@code AntiRadiationTargeting.acquire} 就是照它挑目标的 —— 本 mod 关掉的雷达在这里
 *       被剔掉，所以 <b>ARM 不会把它当目标</b>（天上已经在飞的 ARM 只是丢掉这一个目标，
 *       其余的照旧）。</li>
 *   <li>{@code isEmitting(Level, BindingRef)} 是对单个绑定的同一个回答，直接问它的调用方
 *       （RWR 的雷达威胁、ECM 的响应判断）也一并被挡住。</li>
 * </ul>
 *
 * <p>只挡<b>关掉的</b>：{@link RadarPower#suppressed} 只认自己名下那两条绑定（地面雷达轴承
 * 与机载雷达），开着的雷达一个字节都不受影响，别的模组/玩家的雷达也碰不到。</p>
 */
@Mixin(GroundRadarEmitters.class)
public abstract class RadarPowerEmitterMixin {

    @Inject(method = "isEmitting", at = @At("HEAD"), cancellable = true, require = 0)
    private static void firecontrolcompat$powerOffIsNotEmitting(
            Level level, BindingRef ref, CallbackInfoReturnable<Boolean> cir) {
        try {
            if (RadarPower.suppressed(level, ref)) {
                cir.setReturnValue(false);
            }
        } catch (Throwable ignored) {
            // 答案保持原样（照旧算在照射）：一次异常不该让一部开着的雷达从威胁表里消失。
        }
    }

    @Inject(method = "active", at = @At("RETURN"), cancellable = true, require = 0)
    private static void firecontrolcompat$dropPoweredOffEmitters(
            Level level, CallbackInfoReturnable<List<BindingRef>> cir) {
        try {
            List<BindingRef> active = cir.getReturnValue();
            if (active == null || active.isEmpty()) {
                return;
            }
            List<BindingRef> kept = new ArrayList<>(active.size());
            for (BindingRef ref : active) {
                if (!RadarPower.suppressed(level, ref)) {
                    kept.add(ref);
                } else {
                    // 判据：这台辐射源因为"我们关掉了它的雷达"被剔出 ARM 的目标表。
                    reportAntiRad(level, ref, active.size(), kept.size() + 1);
                }
            }
            // ARM 优先：被 ESM 压制锁定的那台雷达排到列表最前，反辐射弹照着列表挑，于是
            // "压制谁就先打谁"。列表顺序就是优先级（GroundRadarEmitters.active 的语义）。
            try {
                for (int index = 1; index < kept.size(); index++) {
                    BindingRef ref = kept.get(index);
                    BlockPos pos = ref == null ? null : ref.pos();
                    if (pos != null && com.qkdream.firecontrolcompat.esm.EsmJamming
                            .isSuppressed(level, pos)) {
                        java.util.Collections.swap(kept, 0, index);
                        reportArmPriority(level, pos, kept.size());
                        break;
                    }
                }
            } catch (Throwable failure) {
                FireControlCompat.LOGGER.info("esm: arm-priority failed: {}", failure.toString());
            }
            if (kept.size() != active.size() || !kept.equals(active)) {
                cir.setReturnValue(List.copyOf(kept));
            }
        } catch (Throwable ignored) {
            // 同上：列表原样交回去，不因为一次筛除失败改变威胁表。
        }
    }

    /** {@code anti-rad: emitter=<pos> gated=true reason=radar-off scanned=<n> kept=<n>}，200 tick 限频。 */
    private static void reportAntiRad(Level level, BindingRef ref, int scanned, int kept) {
        try {
            BlockPos pos = ref == null ? null : ref.pos();
            long now = level == null ? 0L : level.getGameTime();
            if (lastAntiRadLog >= 0L && now - lastAntiRadLog < 200L) {
                return;
            }
            lastAntiRadLog = now;
            FireControlCompat.LOGGER.info(
                    "anti-rad: emitter={} gated=true reason=radar-off scanned={} kept={}",
                    pos == null ? "-" : pos.toShortString(), scanned, kept);
        } catch (Throwable ignored) {
            // 一行证据不值得打断挑选
        }
    }

    private static long lastAntiRadLog = -1L;

    /** {@code esm: arm-priority radar=<pos> index=0 of=<n>}，20 tick 限频。 */
    private static void reportArmPriority(Level level, BlockPos radar, int total) {
        try {
            long now = level == null ? 0L : level.getGameTime();
            if (lastArmPriorityLog >= 0L && now - lastArmPriorityLog < 20L) {
                return;
            }
            lastArmPriorityLog = now;
            FireControlCompat.LOGGER.info("esm: arm-priority radar={} index=0 of={}",
                    radar.toShortString(), total);
        } catch (Throwable ignored) {
            // 一行证据不值得打断挑选
        }
    }

    private static long lastArmPriorityLog = -1L;
}

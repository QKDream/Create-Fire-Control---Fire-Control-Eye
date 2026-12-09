package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.RadarPower;
import com.qkdream.firecontrolcompat.RadarPowerTrigger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 关掉的<b>地面</b>雷达，对火控学自己来说就是"雷达没开"。
 *
 * <p>{@code isRadarActive()} 是整条雷达链的总闸。把本模组的开关接在同一个回答上，下游一处都
 * 不用改：{@code updateRadarScan} 清接触表、RWR 没有威胁、ARM 挑不到它。</p>
 *
 * <p><b>机载雷达不在这里管</b>：{@link RadarPower#isOff} 对机载雷达恒为假（机载的开关是火控学
 * 本体的功能，本模组接管过一次的后果就是"我们的开关变成了开关 RWR"）。所以本注入只对地面
 * 计算机生效，机载那边一个字节都不受影响。</p>
 *
 * <p>只在服务器侧生效（{@link RadarPower#isOff} 在客户端恒为假）：客户端方块实体副本上没有
 * {@code persistentData}，那里的"读不到"必须是"照旧工作"。</p>
 */
@Mixin(StabilizerControllerBlockEntity.class)
public abstract class RadarPowerControllerMixin {

    @Inject(method = "isRadarActive", at = @At("HEAD"), cancellable = true, require = 0)
    private void firecontrolcompat$powerOffIsNotActive(CallbackInfoReturnable<Boolean> cir) {
        try {
            StabilizerControllerBlockEntity controller = (StabilizerControllerBlockEntity) (Object) this;
            // 判据（限频 20 tick）：这个调用点每 tick 会被扫描/RWR/ARM 问很多次，所以 observe 自己
            // 就带限频表；它顺带把"这个键几台共用"（shared-key）算出来，shared-key>1 时由
            // RadarPowerInputs 走精确单播，只拨真正被操作的那一台。
            RadarPowerTrigger.observe(controller);
            if (!RadarPower.isOff(controller)) {
                return;
            }
            // isOff 对机载雷达恒为假，能走到这里的一定是地面计算机。
            cir.setReturnValue(false);
        } catch (Throwable ignored) {
            // 一次读数失败就当雷达开着：宁可多一部雷达在发射，也不要开着的雷达自己瞎掉。
        }
    }
}

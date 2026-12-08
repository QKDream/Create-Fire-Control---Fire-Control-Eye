package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.RadarPower;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 关掉的雷达，对火控学自己来说就是"雷达没开" —— <b>但只对地面计算机</b>。
 *
 * <p>{@code isRadarActive()} 是整条雷达链的总闸。把本 mod 的开关接在同一个回答上，下游一处都
 * 不用改；但 1.80 的实测说明"一整条都关掉"对机载雷达是<b>错的</b>：它同时把
 * {@code RadarSessionPayload.inactive()} 发出去，客户端于是连 HUD 框架（RWR 圆盘、武器选择列表、
 * 速度/高度读数）一起收起，而玩家要的只是"失去雷达功能"。</p>
 *
 * <p>所以这里分成两条：</p>
 *
 * <ul>
 *   <li><b>地面计算机</b>（{@code isAircraftRadarMode()} 为假）：照旧答假 —— 整屏消失，行为与
 *       1.80 之前完全一致。</li>
 *   <li><b>机载雷达</b>（为真）：<b>照旧答真</b>，让会话包继续送、HUD 框架继续画；"雷达关了"由
 *       {@code ControllerRadarScanMixin} 把<b>接触表清空</b>来表达（没有目标、不能锁定），
 *       屏幕上那一行 {@code RADAR OFF} 由 {@code RadarPowerClient} 用本 mod 自己的状态位写。
 *       武器选择、RWR 都不经过这道闸，所以它们不受影响。</li>
 * </ul>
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
            com.qkdream.firecontrolcompat.RadarPowerTrigger.observe(controller);
            if (!RadarPower.isOff(controller)) {
                return;
            }
            if (controller.isAircraftRadarMode()) {
                // 机载雷达：HUD 留着（接触由扫描钩子清空），只是"看不见目标"。
                return;
            }
            cir.setReturnValue(false);
        } catch (Throwable ignored) {
            // 一次读数失败就当雷达开着：宁可多一部雷达在发射，也不要开着的雷达自己瞎掉。
        }
    }
}

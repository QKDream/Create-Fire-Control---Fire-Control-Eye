package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.BindingRef;
import com.hooya.stabilizedturret.content.controller.MianbaoRocketPodCompat;
import com.qkdream.firecontrolcompat.RocketDepthChargeFire;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 火控学<b>火箭巢开火</b>入口上的深弹分支。
 *
 * <h2>上游这条路怎么走（字节码定位）</h2>
 *
 * <p>{@code MianbaoRocketPodCompat#fireOne(Level, BindingRef)}：</p>
 * <ol>
 *   <li>{@code resolve(level, ref)} 得到 {@code PodContext}，为空就 {@code return false}；</li>
 *   <li>{@code ammoCount(level, ref)} ≤ 0 就 {@code return false}；</li>
 *   <li>按 {@code PodFamily.fireProcedure} 取反射 {@code Method}（{@code MEDIUM} 与
 *       {@code TYPE_1/2/3} 都是 {@code MediumrocketpodgoProcedure}），{@code Optional} 为空就
 *       {@code return false}；</li>
 *   <li>用 {@code (Level, x, y, z, state)} 五个参数反射调用那个 procedure。</li>
 * </ol>
 *
 * <p>也就是说火控并不自己 spawn，而是绕回面包学的 procedure —— 在那里我们已经有深弹分支
 * （{@code MediumRocketDepthChargeFireMixin}）。这条注入是<b>第二条保险</b>：万一某版
 * {@code fireProcedure} 换成了别的 procedure，这里仍然能把深弹放出去，而且和那条分支共用同一个
 * 扣弹函数，所以不会重复扣（冷却闸 + 槽 0 数量都盯着）。</p>
 */
@Mixin(MianbaoRocketPodCompat.class)
public abstract class RocketPodFireDepthChargeMixin {

    @Inject(
            method = "fireOne(Lnet/minecraft/world/level/Level;Lcom/hooya/stabilizedturret/content/controller/BindingRef;)Z",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private static void firecontrolcompat$podFireDepthCharge(
            Level level, BindingRef ref, CallbackInfoReturnable<Boolean> cir) {
        try {
            if (RocketDepthChargeFire.tryFire(level, ref, "firecontrol-pod")) {
                // 已经出膛并扣弹：告诉火控"这一发打出去了"
                cir.setReturnValue(Boolean.TRUE);
            }
        } catch (Throwable ignored) {
            // 打不出去就走上游
        }
    }
}

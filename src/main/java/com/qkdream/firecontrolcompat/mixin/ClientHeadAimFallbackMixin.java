package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.client.ClientAimState;
import com.hooya.stabilizedturret.network.AimSessionPayload;
import com.qkdream.firecontrolcompat.client.HeadAimClientState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 头瞄的<b>客户端自算</b>：不向 payload 要开关，自己判断"玩家坐在座椅上 + 炮位是火箭炮"。
 *
 * <h2>六条注入，各堵一个失败点</h2>
 *
 * <ol>
 *   <li>{@code accept} HEAD —— 记下 payload 里那几个字段（只记录，不拿来做判定）；</li>
 *   <li>{@code accept} RETURN —— 条件成立时<b>反射把私有静态 {@code headAim} 置 true</b>。
 *       javap 数过这个字段在整类里有 <b>13 处</b> {@code getstatic} 直接读，相机链路
 *       {@code shouldUseHeadAimThirdPersonFollow()} 就在其中；只改方法返回值管不到它。</li>
 *   <li>{@code isHeadAimEnabled} RETURN —— 窄分支，上游 false 且我们 ready 时返回 true；</li>
 *   <li>{@code hasCannonAimPoint} RETURN —— 上游说没有瞄准点时自己给一个；</li>
 *   <li>{@code getHeadAimTargetDirection} RETURN —— 上游给不出方向时用玩家视线；</li>
 *   <li>{@code getCannonAimPoint} RETURN —— 上游没有瞄准点时用炮位世界中心。</li>
 * </ol>
 *
 * <p>每一条都只在"我们的条件成立"时动手；真炮塔、遥控武器站、飞机拿到的永远是上游答案。</p>
 */
@Mixin(ClientAimState.class)
public abstract class ClientHeadAimFallbackMixin {

    /** 记下 payload（只记录）。 */
    @Inject(method = "accept", at = @At("HEAD"), require = 0)
    private static void firecontrolcompat$observePayload(AimSessionPayload payload, CallbackInfo ci) {
        try {
            if (payload == null) {
                return;
            }
            HeadAimClientState.observe(payload.active(), payload.headAim(),
                    payload.cannonAimAvailable(), payload.cannonMountPos(),
                    payload.seatedAtBoundController());
        } catch (Throwable ignored) {
            // 记账失败不影响客户端
        }
    }

    /**
     * 上游把 {@code headAim} 写成 false 之后，我们按自己的判断把它翻回 true。
     *
     * <p>为什么在 RETURN 而不是 HEAD：{@code accept} 就是"把 payload 写进静态字段"的地方，
     * 必须让它先写完再覆盖。{@code active=false} 的包会在 {@code accept} 里提前 {@code return}，
     * 那时我们的条件也不成立（{@code ready()} 要求 active）。</p>
     */
    @Inject(method = "accept", at = @At("RETURN"), require = 0)
    private static void firecontrolcompat$forceHeadAimField(AimSessionPayload payload, CallbackInfo ci) {
        try {
            if (payload == null || !HeadAimClientState.ready()) {
                return;
            }
            HeadAimClientState.forceField();
            HeadAimClientState.logClient();
        } catch (Throwable ignored) {
            // 补不上就保持上游状态
        }
    }

    /** 窄分支：上游 false 且我们 ready ⇒ true。 */
    @Inject(method = "isHeadAimEnabled", at = @At("RETURN"), cancellable = true, require = 0)
    private static void firecontrolcompat$forceHeadAim(CallbackInfoReturnable<Boolean> cir) {
        try {
            if (Boolean.TRUE.equals(cir.getReturnValue())) {
                return;
            }
            if (HeadAimClientState.forceHeadAim()) {
                cir.setReturnValue(Boolean.TRUE);
                HeadAimClientState.logClient();
            }
        } catch (Throwable ignored) {
            // 补不上就保持上游答案
        }
    }

    /** 上游说"没有炮口瞄准点"时，我们自己给一个（炮位世界中心）。 */
    @Inject(method = "hasCannonAimPoint", at = @At("RETURN"), cancellable = true, require = 0)
    private static void firecontrolcompat$forceAimPoint(CallbackInfoReturnable<Boolean> cir) {
        try {
            if (Boolean.TRUE.equals(cir.getReturnValue())) {
                return;
            }
            if (HeadAimClientState.ready() && HeadAimClientState.mountOrigin() != null) {
                cir.setReturnValue(Boolean.TRUE);
            }
        } catch (Throwable ignored) {
            // 同上
        }
    }

    /** 上游量不出方向时，用玩家视线。 */
    @Inject(method = "getHeadAimTargetDirection", at = @At("RETURN"), cancellable = true, require = 0)
    private static void firecontrolcompat$forceAimDirection(CallbackInfoReturnable<Vec3> cir) {
        try {
            Vec3 upstream = cir.getReturnValue();
            if (upstream != null && upstream.lengthSqr() > 1.0E-8D) {
                return;
            }
            if (!HeadAimClientState.ready()) {
                return;
            }
            Vec3 view = HeadAimClientState.viewDirection();
            if (view != null) {
                cir.setReturnValue(view);
            }
        } catch (Throwable ignored) {
            // 同上
        }
    }

    /** 上游没有瞄准点时，用炮位世界中心。 */
    @Inject(method = "getCannonAimPoint", at = @At("RETURN"), cancellable = true, require = 0)
    private static void firecontrolcompat$forceAimOrigin(float partialTick,
            CallbackInfoReturnable<Vec3> cir) {
        try {
            Vec3 upstream = cir.getReturnValue();
            if (upstream != null) {
                return;
            }
            if (!HeadAimClientState.ready()) {
                return;
            }
            Vec3 origin = HeadAimClientState.mountOrigin();
            if (origin != null) {
                cir.setReturnValue(origin);
            }
        } catch (Throwable ignored) {
            // 同上
        }
    }
}

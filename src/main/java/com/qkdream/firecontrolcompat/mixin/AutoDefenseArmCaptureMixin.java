package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.BindingRef;
import com.hooya.stabilizedturret.content.display.AutoDefenseMissileGuidance;
import com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity;
import com.qkdream.firecontrolcompat.missile.DisplayAaHandoff;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 记下显示器"这一次要打谁"，供重弹出弹时刷新接管窗口。
 *
 * <p>只读不写：不取消、不改参数、不改返回值，面包学的行为一个字都不变；
 * 记录与刷新都在 {@link DisplayAaHandoff} 里。</p>
 */
@Mixin(AutoDefenseMissileGuidance.class)
public abstract class AutoDefenseArmCaptureMixin {

    @Inject(method = "armNext", at = @At("HEAD"), require = 0)
    private static void firecontrolcompat$captureArm(ConnectedDisplayBlockEntity display,
            BindingRef launcher, ConnectedDisplayBlockEntity.Contact contact, CallbackInfo ci) {
        DisplayAaHandoff.armed(display, launcher, contact);
    }

    @Inject(method = "cancelNext", at = @At("HEAD"), require = 0)
    private static void firecontrolcompat$captureCancel(ConnectedDisplayBlockEntity display,
            CallbackInfo ci) {
        DisplayAaHandoff.cancelled(display);
    }
}

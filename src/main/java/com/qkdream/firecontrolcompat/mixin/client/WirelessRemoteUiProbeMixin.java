package com.qkdream.firecontrolcompat.mixin.client;

import com.qkdream.firecontrolcompat.FireControlCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 上游"全键盘遥控器"界面的只读探针（不改变上游布局与行为）。
 *
 * <p>目标类：{@code com.hooya.stabilizedturret.client.remote.WirelessControllerScreen}
 * （{@code extends ControllerPanelScreen}），包内字段已用 javap 确认：
 * {@code editing / originalEditing / enabled / recording / confirmClear}。</p>
 *
 * <p>两条判据：</p>
 * <ul>
 *   <li>{@code esm: remote-ui consume key=<n> consumed=<bool> where=upstream-screen}</li>
 *   <li>{@code esm: remote-ui key=<name> recording=<bool> occupied=<action|none>}</li>
 * </ul>
 */
@Mixin(targets = "com.hooya.stabilizedturret.client.remote.WirelessControllerScreen")
public abstract class WirelessRemoteUiProbeMixin {

    private static long firecontrolcompat$lastProbe;

    /**
     * 按键进入上游界面：<b>真正消费</b>。
     *
     * <p>条件：处于抓键状态（{@code recording}）、或该键已被我们的某个动作占用。
     * 两者都不满足时原样放行，避免破坏上游其它按键交互。</p>
     */
    @Inject(method = "keyPressed(III)Z", at = @At("HEAD"), require = 0, cancellable = true)
    private void firecontrolcompat$blockKey(int keyCode, int scanCode, int modifiers,
            CallbackInfoReturnable<Boolean> info) {
        try {
            boolean recording = this.firecontrolcompat$recording();
            String name = null;
            try {
                name = com.hooya.stabilizedturret.client.ControllerKeyMappingCompat
                        .signalForKeyboardKey(
                                com.hooya.stabilizedturret.content.controller
                                        .RemoteControllerCompat.Type.WIRELESS,
                                keyCode, scanCode);
            } catch (Throwable ignored) {
                name = null;
            }
            String occupied = firecontrolcompat$occupied(name);
            boolean block = recording || !"none".equals(occupied);
            FireControlCompat.LOGGER.info(
                    "esm: remote-ui consume key={} consumed={} blocked={} occupied={}",
                    keyCode, block, block, occupied);
            if (block) {
                info.setReturnValue(true);
            }
        } catch (Throwable ignored) {
            // 拦截失败就放行
        }
    }

    /** 上游是否处在抓键状态（字段 recording，javap 确认存在；反射读，不 @Shadow 第三方字段）。 */
    private boolean firecontrolcompat$recording() {
        try {
            Object self = (Object) this;
            java.lang.reflect.Field field = self.getClass().getDeclaredField("recording");
            field.setAccessible(true);
            return field.getBoolean(self);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 上游收下一个键之后：记录它当时是否被"占用"（我们这边的绑定表里是否已有同键）。 */
    @Inject(method = "finishRecord(Ljava/lang/String;)V", at = @At("HEAD"), require = 0)
    private void firecontrolcompat$probeRecord(String name, CallbackInfo ci) {
        try {
            long now = System.currentTimeMillis();
            if (now - firecontrolcompat$lastProbe < 500L) {
                return;
            }
            firecontrolcompat$lastProbe = now;
            String occupied = firecontrolcompat$occupied(name);
            FireControlCompat.LOGGER.info(
                    "esm: remote-ui key={} recording=true occupied={} shown={}",
                    name, occupied, !"none".equals(occupied));
        } catch (Throwable ignored) {
            // 探针失败不影响界面
        }
    }

    private static long firecontrolcompat$lastRequest;

    /** 打开上游遥控器界面时请求一次绑定回显（否则客户端镜像永远是空的）。 */
    @Inject(method = "init()V", at = @At("RETURN"), require = 0)
    private void firecontrolcompat$requestBindings(CallbackInfo ci) {
        try {
            long now = System.currentTimeMillis();
            if (now - firecontrolcompat$lastRequest < 500L) {
                return;
            }
            firecontrolcompat$lastRequest = now;
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                    new com.qkdream.firecontrolcompat.network.EsmBindRefreshPayload());
        } catch (Throwable ignored) {
            // 请求失败只影响占用显示
        }
    }

    /** 上游那行说明文字里追加"已被占用"——沿用上游自己的文字列表，不新增控件。 */
    @Inject(method = "inputDetails(Ljava/lang/String;)Ljava/util/List;", at = @At("RETURN"),
            require = 0)
    private void firecontrolcompat$appendOccupied(String name,
            CallbackInfoReturnable<java.util.List<net.minecraft.network.chat.Component>> info) {
        try {
            String occupied = firecontrolcompat$occupied(name);
            if ("none".equals(occupied)) {
                return;
            }
            java.util.List<net.minecraft.network.chat.Component> list = info.getReturnValue();
            if (list == null || list.size() > 12) {
                return;
            }
            list.add(net.minecraft.network.chat.Component.literal(
                    "§e[火控之眼] 该键已被占用: " + occupied));
        } catch (Throwable ignored) {
            // 显示失败不影响上游界面
        }
    }

    /** 这个键在 ESM 动作绑定镜像里被谁占了（none = 未占用）。 */
    private static String firecontrolcompat$occupied(String name) {
        try {
            if (name == null || name.isBlank()) {
                return "none";
            }
            for (com.qkdream.firecontrolcompat.esm.BindAction action
                    : com.qkdream.firecontrolcompat.esm.BindAction.values()) {
                String key = com.qkdream.firecontrolcompat.client.EsmBindState.of(action).keyboard();
                if (name.equals(key)) {
                    return action.id() + ":keyboard";
                }
            }
        } catch (Throwable ignored) {
            // 读不到镜像就当未占用
        }
        return "none";
    }
}

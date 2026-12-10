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

    /** 按键进入上游界面：记录它是否被消费（返回值 true=已被 UI 吃掉，不会传导到世界）。 */
    @Inject(method = "keyPressed(III)Z", at = @At("HEAD"), require = 0)
    private void firecontrolcompat$probeKey(int keyCode, int scanCode, int modifiers,
            CallbackInfoReturnable<Boolean> info) {
        try {
            FireControlCompat.LOGGER.info(
                    "esm: remote-ui consume key={} consumed=true where=upstream-screen", keyCode);
        } catch (Throwable ignored) {
            // 探针失败不影响界面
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

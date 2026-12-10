package com.qkdream.firecontrolcompat.client;

import com.qkdream.firecontrolcompat.FireControlCompat;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

/**
 * 键位占用 = 原版不再响应（世界里的全局拦截）。
 *
 * <p>只处理"已被我们某个动作绑定的键"：这些键在<b>世界里</b>按下时会被取消，原版
 * {@code KeyMapping}（潜行/跳跃/移动）拿不到；解绑后下一次刷新就自动恢复。</p>
 *
 * <p>只在无界面时拦截（界面里的按键由各自界面处理）。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID, value = Dist.CLIENT)
public final class ReservedKeyGuard {

    private static long lastReservedLog;
    private static String lastSignature = "";
    private static long lastCancelLog;

    private ReservedKeyGuard() {
    }

    /** 登录时拉一次全量绑定（客户端镜像才有值）。 */
    @SubscribeEvent
    public static void onLogin(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingIn event) {
        try {
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                    new com.qkdream.firecontrolcompat.network.EsmBindRefreshPayload());
        } catch (Throwable ignored) {
            // 请求失败只影响占用显示
        }
    }

    /** 世界里的按键：被占用的键直接取消，并清掉原版 KeyMapping 状态。 */
    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || minecraft.player == null) {
                return;
            }
            Screen screen = minecraft.screen;
            if (screen != null) {
                // 界面里的按键交给界面处理（我们的面板 / 上游遥控器各自消费）。
                return;
            }
            int keyCode = event.getKey();
            if (keyCode == -1 || keyCode == 0) {
                return;
            }
            String reserved = firecontrolcompat$reservedFor(keyCode, event.getScanCode());
            if (reserved == null) {
                return;
            }
            HELD_CODES.add(keyCode);
            // 本版 NeoForge 的 InputEvent.Key 不可取消 ⇒ 直接清原版 KeyMapping 状态，
            // 并在 ClientTickEvent.Post 里持续压住（见 onClientTick）。
            firecontrolcompat$releaseVanilla(keyCode, event.getScanCode());
            long now = System.currentTimeMillis();
            if (now - lastCancelLog >= 500L) {
                lastCancelLog = now;
                FireControlCompat.LOGGER.info(
                        "keymap: reserved key={} canceled=true reason={}", keyCode, reserved);
            }
        } catch (Throwable ignored) {
            // 拦截失败就放行
        }
    }

    /** 被占用的物理键码（世界 tick 里持续压住，防止原版 KeyMapping 再次置位）。 */
    private static final Set<Integer> HELD_CODES = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** 每 tick 压住被占用键的原版状态（等效于"原版不再响应"）。 */
    @SubscribeEvent
    public static void onClientTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || minecraft.player == null || minecraft.screen != null) {
                return;
            }
            for (int code : HELD_CODES) {
                com.mojang.blaze3d.platform.InputConstants.Key key =
                        com.mojang.blaze3d.platform.InputConstants.getKey(code, 0);
                for (KeyMapping mapping : minecraft.options.keyMappings) {
                    if (mapping.matches(code, 0)) {
                        mapping.setDown(false);
                        KeyMapping.set(key, false);
                    }
                }
            }
            HELD_CODES.removeIf(code -> !com.mojang.blaze3d.platform.InputConstants
                    .isKeyDown(minecraft.getWindow().getWindow(), code));
        } catch (Throwable ignored) {
            // 压不住就放行
        }
    }

    /** 这个键是否是某个动作的全键盘槽（返回动作 id）。 */
    private static String firecontrolcompat$reservedFor(int keyCode, int scanCode) {
        try {
            String wireless = com.hooya.stabilizedturret.client.ControllerKeyMappingCompat
                    .signalForKeyboardKey(com.hooya.stabilizedturret.content.controller
                            .RemoteControllerCompat.Type.WIRELESS, keyCode, scanCode);
            if (wireless == null || wireless.isBlank()) {
                return null;
            }
            for (com.qkdream.firecontrolcompat.esm.BindAction action
                    : com.qkdream.firecontrolcompat.esm.BindAction.values()) {
                String key = EsmBindState.of(action).keyboard();
                if (wireless.equals(key)) {
                    firecontrolcompat$logReserved();
                    return action.id();
                }
            }
        } catch (Throwable ignored) {
            return null;
        }
        return null;
    }

    /** 占用清单（变化时一行）：{@code keymap: reserved keys=[…] count=<n>}。 */
    private static void firecontrolcompat$logReserved() {
        try {
            Set<String> keys = new LinkedHashSet<>();
            for (com.qkdream.firecontrolcompat.esm.BindAction action
                    : com.qkdream.firecontrolcompat.esm.BindAction.values()) {
                String key = EsmBindState.of(action).keyboard();
                if (key != null && !key.isBlank()) {
                    keys.add(key);
                }
            }
            String signature = keys.toString();
            long now = System.currentTimeMillis();
            if (signature.equals(lastSignature) && now - lastReservedLog < 60000L) {
                return;
            }
            lastSignature = signature;
            lastReservedLog = now;
            FireControlCompat.LOGGER.info("keymap: reserved keys={} count={}", keys, keys.size());
        } catch (Throwable ignored) {
            // 判据失败不影响拦截
        }
    }

    /** 把原版 KeyMapping 的状态也清掉（否则松开时还会残留按下态）。 */
    private static void firecontrolcompat$releaseVanilla(int keyCode, int scanCode) {
        try {
            com.mojang.blaze3d.platform.InputConstants.Key key =
                    com.mojang.blaze3d.platform.InputConstants.getKey(keyCode, scanCode);
            for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
                if (mapping.matches(keyCode, scanCode)) {
                    KeyMapping.set(key, false);
                }
            }
        } catch (Throwable ignored) {
            // 清不掉不影响取消
        }
    }
}

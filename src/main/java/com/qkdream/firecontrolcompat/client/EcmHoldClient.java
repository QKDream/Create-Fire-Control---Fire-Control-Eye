package com.qkdream.firecontrolcompat.client;

import com.hooya.stabilizedturret.client.ControllerKeyMappingCompat;
import com.hooya.stabilizedturret.content.controller.RemoteControllerCompat;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.network.EcmHoldPayload;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 每 tick 把"我按着哪些键"报给服务端，<b>分两套名字</b>。
 *
 * <p>1.0.5.1 里 {@code ControllerKeyMappingCompat} 有两条互不相通的名字体系：</p>
 * <ul>
 *   <li>{@code pressedSignals(NORMAL/ADVANCED)} ⇒ {@code keyUp}/{@code buttonA} 这种上游键位名；</li>
 *   <li>{@code signalForKeyboardKey(WIRELESS, keyCode, scanCode)} ⇒ {@code ControllerInput.channel(…)}
 *       ⇒ {@code key_82} 这种<b>原始键码</b>名 —— 设置页的「全键盘」槽存的就是它。</li>
 * </ul>
 *
 * <p>所以这里同时算两套并分别上报：{@code pressed}（上游键位 + 键盘扫描出的普通键名）与
 * {@code raw}（原始键码名，只可能来自第二个函数）。服务端按槽类型取用，两套名字不会再"永不相等"。</p>
 *
 * <p>只在集合变化时发；按住不放时每 {@link #KEEPALIVE_TICKS} tick 补发一次（服务端按墙钟判过期）。
 * 有界面打开时一律报空集。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID, value = Dist.CLIENT)
public final class EcmHoldClient {

    /** 按住不放时补发间隔（tick）。 */
    private static final int KEEPALIVE_TICKS = 10;

    /**
     * 什么都没按时的空集心跳（tick）。
     *
     * <p>没有这一条，服务端在 8 秒后会因为"没收到新包"把记录整个过期掉，判据就变成
     * {@code found=0}，分不清"没人按"和"包没到"。10 秒一次空集，两条就分得开了。</p>
     */
    private static final int EMPTY_HEARTBEAT_TICKS = 200;

    /** 扫描的键码范围（GLFW 可见键 32..348）。 */
    private static final int KEY_FROM = 32;
    private static final int KEY_TO = 348;

    /** 两套名字。 */
    private record Sets(Set<String> pressed, Set<String> raw, java.util.List<Integer> codes) {
        static final Sets EMPTY = new Sets(Set.of(), Set.of(), java.util.List.of());
    }

    private static Sets last = Sets.EMPTY;
    private static long lastSentTick = -1L;
    private static boolean lastScreenOpen;

    private EcmHoldClient() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || minecraft.level == null || minecraft.player == null) {
                if (!last.pressed().isEmpty() || !last.raw().isEmpty()) {
                    last = Sets.EMPTY;
                    send(Sets.EMPTY);
                }
                return;
            }
            boolean screenOpen = minecraft.screen != null;
            Sets sets = screenOpen ? Sets.EMPTY : collect(minecraft);
            long now = minecraft.level.getGameTime();
            boolean changed = !sets.equals(last) || screenOpen != lastScreenOpen;
        if (changed && (!sets.raw().isEmpty() || !sets.codes().isEmpty())) {
            try {
                com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                        "ecm: hold raw={} codes={} count={}", sets.raw(), sets.codes(),
                        sets.codes().size());
            } catch (Throwable ignored) {
                // 判据失败不影响上报
            }
        }
            boolean empty = sets.pressed().isEmpty() && sets.raw().isEmpty();
            boolean keepAlive = !empty
                    && (lastSentTick < 0L || now - lastSentTick >= KEEPALIVE_TICKS);
            boolean emptyHeartbeat = empty
                    && (lastSentTick < 0L || now - lastSentTick >= EMPTY_HEARTBEAT_TICKS);
            if (!changed && !keepAlive && !emptyHeartbeat) {
                return;
            }
            lastScreenOpen = screenOpen;
            last = sets;
            lastSentTick = now;
            send(sets);
        } catch (Throwable ignored) {
            // 一次上报失败不影响客户端
        }
    }

    /** 两套名字各算一次：上游键位名进 {@code pressed}，原始键码名进 {@code raw}。 */
    private static Sets collect(Minecraft minecraft) {
        Set<String> pressed = new LinkedHashSet<>();
        Set<String> raw = new LinkedHashSet<>();
        java.util.List<Integer> codes = new java.util.ArrayList<>();
        for (RemoteControllerCompat.Type type : new RemoteControllerCompat.Type[] {
                RemoteControllerCompat.Type.NORMAL,
                RemoteControllerCompat.Type.ADVANCED,
                RemoteControllerCompat.Type.WIRELESS}) {
            try {
                Set<String> one = ControllerKeyMappingCompat.pressedSignals(type);
                if (one != null && !one.isEmpty()) {
                    pressed.addAll(one);
                }
            } catch (Throwable ignored) {
                // 某一类读不出来就跳过它
            }
        }
        long window;
        try {
            window = minecraft.getWindow().getWindow();
        } catch (Throwable ignored) {
            return new Sets(pressed, raw, java.util.List.of());
        }
        for (int code = KEY_FROM; code <= KEY_TO; code++) {
            boolean down;
            try {
                down = com.mojang.blaze3d.platform.InputConstants.isKeyDown(window, code);
            } catch (Throwable ignored) {
                continue;
            }
            if (!down) {
                continue;
            }
            codes.add(code);
            // 普通键名（keyUp 这种）算 "signal" 一路；原始键码名（key_82 这种）算 "raw" 一路。
            try {
                String normal = ControllerKeyMappingCompat.signalForKeyboardKey(
                        RemoteControllerCompat.Type.NORMAL, code, 0);
                if (normal != null && !normal.isBlank()) {
                    pressed.add(normal);
                }
            } catch (Throwable ignored) {
                // 这个键码没有普通键名
            }
            try {
                String channel = ControllerKeyMappingCompat.signalForKeyboardKey(
                        RemoteControllerCompat.Type.WIRELESS, code, 0);
                if (channel != null && !channel.isBlank()) {
                    raw.add(channel);
                }
            } catch (Throwable ignored) {
                // 这个键码没有原始键名
            }
        }
        // 原始键码名不该同时算进 "signal"：否则 via 会报错。
        pressed.removeAll(raw);
        return new Sets(pressed, raw, codes);
    }

    private static void send(Sets sets) {
        try {
            PacketDistributor.sendToServer(new EcmHoldPayload(sets.pressed(), sets.raw()));
        } catch (Throwable ignored) {
            // 发不出去就是这一 tick 没按
        }
    }
}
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
 * 每 tick 把"我按着哪些信号键"报给服务端。
 *
 * <p>键名用两套并集，保证与设置页<b>存进去的那个名字逐字一致</b>：</p>
 *
 * <ol>
 *   <li>{@link ControllerKeyMappingCompat#pressedSignals}：W/A/S/D/空格/Shift 这类上游自己的
 *       键位（返回 {@code keyUp} 这种名字）；</li>
 *   <li><b>原始键盘扫描</b>：对 GLFW 的键码逐个问 {@code isKeyDown}，再用
 *       {@link ControllerKeyMappingCompat#signalForKeyboardKey} 翻成信号 —— 得到
 *       {@code key_82} 这种名字。设置页抓高级/全键盘那一槽时存的就是这种名字，只查第 1 套
 *       永远对不上（现场"槽里有键、eval 全 off"就是这一条）。</li>
 * </ol>
 *
 * <p>只在集合变化时发；<b>按住不放时每 {@link #KEEPALIVE_TICKS} tick 补发一次</b>，服务端才不会
 * 因为"没有新包"把按键当成松手（"开了不持续"）。有界面打开时一律报空集。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID, value = Dist.CLIENT)
public final class EcmHoldClient {

    /** 按住不放时补发间隔（tick）。服务端 EXPIRY 是 200，这里远小于它。 */
    private static final int KEEPALIVE_TICKS = 10;

    /** 扫描的键码范围（GLFW 可见键 32..348，含 F1..F25、方向键、小键盘）。 */
    private static final int KEY_FROM = 32;
    private static final int KEY_TO = 348;

    /** 上一次报上去的集合。 */
    private static Set<String> last = Set.of();

    /** 上一次发送的 tick（客户端 gameTime）。 */
    private static long lastSentTick = -1L;

    /** 上一次的界面状态（开/关变化时强制重发一次）。 */
    private static boolean lastScreenOpen;

    private EcmHoldClient() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || minecraft.level == null || minecraft.player == null) {
                if (!last.isEmpty()) {
                    last = Set.of();
                    send(Set.of());
                }
                return;
            }
            boolean screenOpen = minecraft.screen != null;
            Set<String> pressed = screenOpen ? Set.of() : pressed(minecraft);
            long now = minecraft.level.getGameTime();
            boolean changed = !pressed.equals(last) || screenOpen != lastScreenOpen;
            boolean keepAlive = !pressed.isEmpty()
                    && (lastSentTick < 0L || now - lastSentTick >= KEEPALIVE_TICKS);
            if (!changed && !keepAlive) {
                return;
            }
            lastScreenOpen = screenOpen;
            last = pressed;
            lastSentTick = now;
            send(pressed);
        } catch (Throwable ignored) {
            // 一次上报失败不影响客户端
        }
    }

    /**
     * 三类通道的 {@code pressedSignals} + 原始键盘扫描，全部并进一个集合。
     *
     * <p>原始扫描是必须的：设置页把"高级/全键盘"那一槽存成 {@code key_<code>}，而
     * {@code pressedSignals} 只覆盖上游自己那几张表，两者名字对不上。</p>
     */
    private static Set<String> pressed(Minecraft minecraft) {
        Set<String> out = new LinkedHashSet<>();
        RemoteControllerCompat.Type[] types = {RemoteControllerCompat.Type.NORMAL,
                RemoteControllerCompat.Type.ADVANCED, RemoteControllerCompat.Type.WIRELESS};
        for (RemoteControllerCompat.Type type : types) {
            try {
                Set<String> one = ControllerKeyMappingCompat.pressedSignals(type);
                if (one != null && !one.isEmpty()) {
                    out.addAll(one);
                }
            } catch (Throwable ignored) {
                // 某一类读不出来就跳过它
            }
        }
        // 原始键盘：逐个键码问 isKeyDown，再按两种映射各翻一次（同一个物理键可能同时对应
        // "keyUp" 与 "key_87"，把两个名字都报上去，槽里存的是哪个都能对上）。
        long window;
        try {
            window = minecraft.getWindow().getWindow();
        } catch (Throwable ignored) {
            return out;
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
            for (RemoteControllerCompat.Type type : new RemoteControllerCompat.Type[] {
                    RemoteControllerCompat.Type.NORMAL,
                    RemoteControllerCompat.Type.WIRELESS}) {
                try {
                    String signal = ControllerKeyMappingCompat.signalForKeyboardKey(type, code, 0);
                    if (signal != null && !signal.isBlank()) {
                        out.add(signal);
                    }
                } catch (Throwable ignored) {
                    // 这个键码在这张表上没有对应信号
                }
            }
        }
        return out;
    }

    private static void send(Set<String> pressed) {
        try {
            PacketDistributor.sendToServer(new EcmHoldPayload(pressed));
        } catch (Throwable ignored) {
            // 发不出去就是这一 tick 没按
        }
    }
}

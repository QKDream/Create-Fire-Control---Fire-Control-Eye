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
 * 每 tick 把"我按着哪些信号键"报给服务端（只在集合变化时发一次）。
 *
 * <p>键名直接用火控学自己那张表：{@link ControllerKeyMappingCompat#pressedSignals} 按
 * {@code NORMAL / ADVANCED / WIRELESS} 三类各给一份，取并集就是玩家此刻按着的全部信号。
 * 服务端拿它给"坐着操作计算机的人"补一条按下路径（{@code EsmHoldState}）—— 上游的
 * {@code RemoteInputTracker} 只认遥控会话，坐着按键根本进不去。</p>
 *
 * <p>有界面打开时按的是界面，不是键位，所以那一刻一律报空集：不然在设置页里敲一个键，会被
 * 当成"正在按住"。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID, value = Dist.CLIENT)
public final class EcmHoldClient {

    /** 上一次报上去的集合；只有变化才发。 */
    private static Set<String> last = Set.of();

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
            if (pressed.equals(last) && screenOpen == lastScreenOpen) {
                return;
            }
            lastScreenOpen = screenOpen;
            last = pressed;
            send(pressed);
        } catch (Throwable ignored) {
            // 一次上报失败不影响客户端
        }
    }

    /** 三类通道各取一份，并集就是这个玩家按着的全部信号键。 */
    private static Set<String> pressed(Minecraft minecraft) {
        Set<String> out = new LinkedHashSet<>();
        for (RemoteControllerCompat.Type type : new RemoteControllerCompat.Type[] {
                RemoteControllerCompat.Type.NORMAL,
                RemoteControllerCompat.Type.ADVANCED,
                RemoteControllerCompat.Type.WIRELESS}) {
            try {
                Set<String> one = ControllerKeyMappingCompat.pressedSignals(type);
                if (one != null && !one.isEmpty()) {
                    out.addAll(one);
                }
            } catch (Throwable ignored) {
                // 某一类读不出来就跳过它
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

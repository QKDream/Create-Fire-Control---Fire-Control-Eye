package com.qkdream.firecontrolcompat;

import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 服务器侧的 perf 窗口推进：每 tick 一次，只做几十次 long 比较。
 *
 * <p>客户端那一半在 {@code EcmWorldFrame} 的 client tick 里推（它本来就每 tick 跑一次）。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID)
public final class PerfTicker {

    private PerfTicker() {
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        try {
            MinecraftServer server = event.getServer();
            if (server != null) {
                PerfProbe.tickServer(server.getTickCount());
            }
        } catch (Throwable ignored) {
            // 记账失败不是功能失败。
        }
    }
}

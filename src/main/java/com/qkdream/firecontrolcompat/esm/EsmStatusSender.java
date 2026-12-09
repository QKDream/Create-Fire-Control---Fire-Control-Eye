package com.qkdream.firecontrolcompat.esm;

import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.client.ClientEsmState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 把 ESM 状态推到客户端（HUD 那一行），值变才发。
 *
 * <p>与 {@code DatalinkNetwork.onServerTick} 同形状：每 5 tick 看一次，签名（模式 + 剩余 + 冷却 +
 * 目标）变了才发 {@code EsmStatusPayload}，同时打一行 {@code esm: hud mode=… remain=… cooldown=…
 * target=…}，便于对照 HUD 是否跟得上。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID)
public final class EsmStatusSender {

    private static final int PERIOD = 5;

    private static String sentSignature = "";
    private static long lastLogTick = -1L;

    private EsmStatusSender() {
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        try {
            MinecraftServer server = event.getServer();
            if (server == null || server.getPlayerList() == null || server.getTickCount() % PERIOD != 0) {
                return;
            }
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (player == null || player.isRemoved()) {
                    continue;
                }
                // 硬件门控优先：没有绑定面包学的电子干扰吊舱时，HUD 只显示 NO JAMMER。
                com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity operator =
                        com.qkdream.firecontrolcompat.datalink.DatalinkNetwork.operatorController(player);
                boolean hasJammer = operator != null && EsmJammer.bound(operator);
                String mode = !hasJammer
                        ? "nojammer"
                        : (com.qkdream.firecontrolcompat.esm.EsmBarrage.active()
                                ? "barrage" : EsmJamming.mode(player.level()));
                int remain = EsmJamming.remainingTicks(player.level());
                int cooldown = EsmJamming.cooldownSeconds(player.level()) * 20;
                BlockPos target = EsmJamming.suppressTarget(player.level());
                String signature = mode + ":" + remain + ":" + cooldown + ":"
                        + (target == null ? "-" : target.toShortString());
                if (signature.equals(sentSignature)) {
                    continue;
                }
                sentSignature = signature;
                long now = player.level().getGameTime();
                if (lastLogTick < 0L || now - lastLogTick >= 20L) {
                    lastLogTick = now;
                    FireControlCompat.LOGGER.info(
                            "esm: hud mode={} controller={} state={} remain={} cooldown={} target={}",
                            mode,
                            operator == null ? "-" : operator.getBlockPos().toShortString(),
                            "barrage".equals(mode) || "deceive".equals(mode) ? "on" : "off",
                            Math.round(remain / 20.0D), Math.round(cooldown / 20.0D),
                            target == null ? "-" : target.toShortString());
                }
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                        new com.qkdream.firecontrolcompat.network.EsmStatusPayload(mode, remain,
                                cooldown, target == null ? BlockPos.ZERO : target));
            }
        } catch (Throwable ignored) {
            // 一次同步失败不能把服务端 tick 带下去
        }
    }

    /** 客户端退服时清缓存（由 {@code ClientEsmState.forget} 调用点保证）。 */
    public static void forgetClient() {
        try {
            ClientEsmState.forget();
        } catch (Throwable ignored) {
            // 服务端没有这个类，忽略
        }
    }
}

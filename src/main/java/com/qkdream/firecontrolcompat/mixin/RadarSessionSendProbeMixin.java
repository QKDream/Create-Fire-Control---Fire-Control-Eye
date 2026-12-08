package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.hooya.stabilizedturret.network.ServerAimSessionHandler;
import com.qkdream.firecontrolcompat.FireControlCompat;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 只读探针：雷达会话包的<b>发送端</b>。
 *
 * <p>上游唯一的发送点是 {@code ServerAimSessionHandler.onPlayerTick(PlayerTickEvent$Post)} 里
 * {@code RadarSessionPayload.from(controller)} 那一处（javap 已确认：{@code onPlayerTick} 内
 * {@code invokestatic RadarSessionPayload.from}）。所以这里在它的 HEAD 打一行，回答"这一 tick
 * 会不会给这个玩家发会话、为什么不会"。</p>
 *
 * <p>{@code reason=} 的判定：找不到操作手控制器 ⇒ {@code no-controller}；雷达被关 ⇒
 * {@code radar-off}；其余 ⇒ {@code ok}（真正发不发由上游自己决定）。</p>
 */
@Mixin(ServerAimSessionHandler.class)
public abstract class RadarSessionSendProbeMixin {

    private static long firecontrolcompat$lastSendLog = Long.MIN_VALUE;

    @Inject(method = "onPlayerTick", at = @At("HEAD"), require = 0)
    private static void firecontrolcompat$probeSend(PlayerTickEvent.Post event, CallbackInfo ci) {
        try {
            if (!(event.getEntity() instanceof ServerPlayer player)) {
                return;
            }
            long now = System.currentTimeMillis();
            if (firecontrolcompat$lastSendLog != Long.MIN_VALUE
                    && now - firecontrolcompat$lastSendLog < 1000L) {
                return;
            }
            firecontrolcompat$lastSendLog = now;
            StabilizerControllerBlockEntity controller =
                    com.qkdream.firecontrolcompat.datalink.DatalinkNetwork.operatorController(player);
            String reason;
            if (controller == null) {
                reason = "no-controller";
            } else if (com.qkdream.firecontrolcompat.RadarPower.isOff(controller)) {
                reason = "radar-off";
            } else {
                reason = "ok";
            }
            FireControlCompat.LOGGER.info(
                    "session-send player={} controller={} active={} reason={} contacts={}",
                    player.getUUID(),
                    controller == null ? "none" : controller.getBlockPos().toShortString(),
                    controller != null && !com.qkdream.firecontrolcompat.RadarPower.isOff(controller),
                    reason,
                    controller == null || controller.getRadarContacts() == null ? 0
                            : controller.getRadarContacts().size());
            /*
             * 头瞄链路探针：客户端头瞄吃的是服务端下发的 AimSessionPayload，而服务端会话的入口在
             * ServerAimSessionHandler.onPlayerTick（它只对"坐在绑定了控制器的载具/座椅上"的玩家发会话，
             * 并用 CannonMountCompat.getMountedCannonEntityId/Uuid/SubLevelId 找"已组装的炮"）。
             * 这三行就是判断"火箭炮到底缺哪一环"的证据：
             *   seat   —— 玩家此刻是否坐在某台控制器上（没坐就根本没有会话）
             *   mounts —— 这台计算机绑了几个炮位
             *   cannon —— 这些炮位里有多少个能回答 mounted-cannon（火箭炮没有组装炮，预期 0）
             */
            firecontrolcompat$probeAimSession(player, controller, reason);
        } catch (Throwable ignored) {
            // 一行探针不影响会话
        }
    }

    /**
     * 头瞄链路：{@code aim-session: enter controller=… mounts=<n> active=<bool> reason=…}
     *
     * <p>限频 1 秒；{@code cannon=} 是"这些炮位里有多少个能回答 mounted-cannon"，
     * 火箭炮预期是 0 —— 这一列就是判断缺口的证据。</p>
     */
    private static void firecontrolcompat$probeAimSession(
            net.minecraft.server.level.ServerPlayer player,
            com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity controller,
            String reason) {
        try {
            long now = System.currentTimeMillis();
            if (firecontrolcompat$lastAimLog != Long.MIN_VALUE && now - firecontrolcompat$lastAimLog < 1000L) {
                return;
            }
            firecontrolcompat$lastAimLog = now;
            boolean seated = false;
            try {
                seated = player.getVehicle() != null;
            } catch (Throwable ignored) {
                // 拿不到就当没坐
            }
            int mounts = 0;
            int cannon = 0;
            int rockets = 0;
            if (controller != null) {
                try {
                    java.util.List<com.hooya.stabilizedturret.content.controller.BindingRef> launchers =
                            new java.util.ArrayList<>();
                    launchers.addAll(controller.getAaMissileLaunchers());
                    launchers.addAll(controller.getMissileLaunchers());
                    mounts = launchers.size();
                    for (com.hooya.stabilizedturret.content.controller.BindingRef ref : launchers) {
                        try {
                            if (com.hooya.stabilizedturret.content.controller.CannonMountCompat
                                    .hasAssembledCannon(player.serverLevel(), ref)) {
                                cannon++;
                            }
                        } catch (Throwable ignored) {
                            // 单个炮位读不到不影响统计
                        }
                        // 单独数"我们认的火箭炮底座"：用 plot-aware 的方块状态，
                        // 否则 Sable 子层里 getBlockState 读不到（上一版 cannon=0 就是这种假阴性）。
                        try {
                            net.minecraft.world.level.block.state.BlockState state =
                                    com.qkdream.firecontrolcompat.SubLevelPositions
                                            .blockState(player.serverLevel(), ref.pos());
                            if (state != null
                                    && com.qkdream.firecontrolcompat.RocketArtilleryTable
                                            .forBlockId(String.valueOf(
                                                    net.minecraft.core.registries.BuiltInRegistries.BLOCK
                                                            .getKey(state.getBlock()))) != null) {
                                rockets++;
                            }
                        } catch (Throwable ignored) {
                            // 同上
                        }
                    }
                } catch (Throwable ignored) {
                    // 拿不到炮位就按 0 报
                }
            }
            FireControlCompat.LOGGER.info(
                    "aim-session: enter controller={} mounts={} seat={} cannon={} rockets={} active={} reason={}",
                    controller == null ? "none" : controller.getBlockPos().toShortString(),
                    mounts, seated, cannon, rockets,
                    controller != null && !com.qkdream.firecontrolcompat.RadarPower.isOff(controller),
                    reason);
        } catch (Throwable ignored) {
            // 探针失败不影响会话
        }
    }

    private static long firecontrolcompat$lastAimLog = Long.MIN_VALUE;
}

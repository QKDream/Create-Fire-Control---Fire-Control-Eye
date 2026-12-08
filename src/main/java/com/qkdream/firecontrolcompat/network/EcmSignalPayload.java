package com.qkdream.firecontrolcompat.network;

import com.hooya.stabilizedturret.content.controller.RemoteControlTracker;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.client.EcmState;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 服务端 → 客户端：<b>一台</b>计算机的 ECM 触发源现在给出的是开还是关。
 *
 * <p>三个字段就是判据 {@code ecm: trigger source=… key=… state=… target=…} 要的三样：
 * 哪个键（{@code key}）、拨到了哪一台（{@code target}）、开还是关（{@code on}）；第四个
 * {@code source} 是那条槽名（{@code wireless|r1|r2|r3}），因为<b>同一个键可以绑在不同槽上</b>，
 * 光有键名倒推不出来源 —— 客户端那行判据要的就是它，所以随包一起走。</p>
 *
 * <p>只发给"正在用这台计算机的人"（{@link RemoteControlTracker#findActivePlayers}），不是全服
 * 广播：A 座的遥控器按下去不该让 B 座的 HUD 跟着亮。</p>
 */
public record EcmSignalPayload(boolean on, String key, BlockPos target, String source)
        implements CustomPacketPayload {

    public static final Type<EcmSignalPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "ecm_signal")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, EcmSignalPayload> STREAM_CODEC =
            StreamCodec.of(EcmSignalPayload::write, EcmSignalPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, EcmSignalPayload payload) {
        buffer.writeBoolean(payload.on);
        buffer.writeUtf(payload.key == null ? "" : payload.key, 64);
        buffer.writeBlockPos(payload.target == null ? BlockPos.ZERO : payload.target);
        buffer.writeUtf(payload.source == null ? "" : payload.source, 16);
    }

    private static EcmSignalPayload read(RegistryFriendlyByteBuf buffer) {
        return new EcmSignalPayload(buffer.readBoolean(), buffer.readUtf(64), buffer.readBlockPos(),
                buffer.readUtf(16));
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(TYPE, STREAM_CODEC, EcmSignalPayload::handleClient);
    }

    public static void handleClient(EcmSignalPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> EcmState.setFromSignal(payload.on(), payload.source(),
                payload.key(), payload.target()));
    }

    /** 发给这台计算机的操作者（没人坐着就不发）。 */
    public static void sendTo(StabilizerControllerBlockEntity controller, boolean on, String source,
            String key, BlockPos target) {
        if (controller == null || controller.getLevel() == null) {
            return;
        }
        try {
            List<ServerPlayer> players = RemoteControlTracker.findActivePlayers(controller);
            if (players == null || players.isEmpty()) {
                // 没人在遥控会话里：退到"就站在这台跟前的人"（32 格）。仍然只对<b>这一台</b>发，
                // 不是全服广播 —— 只是让"坐在操作席上直接看 HUD"的验法也能收到。
                players = near(controller);
            }
            if (players == null || players.isEmpty()) {
                return;
            }
            EcmSignalPayload payload = new EcmSignalPayload(on, key, target, source);
            for (ServerPlayer player : players) {
                if (player != null) {
                    PacketDistributor.sendToPlayer(player, payload);
                }
            }
        } catch (Throwable ignored) {
            // 发不出去只影响 HUD 那一行，不影响服务端已经算出来的状态
        }
    }

    /** 这台计算机跟前（32 格内）的玩家，按子层世界中心算距离。 */
    private static List<ServerPlayer> near(StabilizerControllerBlockEntity controller) {
        List<ServerPlayer> out = new java.util.ArrayList<>();
        try {
            net.minecraft.world.level.Level level = controller.getLevel();
            if (level == null) {
                return out;
            }
            net.minecraft.world.phys.Vec3 at = com.qkdream.firecontrolcompat.SubLevelPositions
                    .worldCenter(level, controller.getBlockPos());
            for (net.minecraft.world.entity.player.Player player : level.players()) {
                if (player instanceof ServerPlayer serverPlayer
                        && player.distanceToSqr(at) <= 1024.0D) {
                    out.add(serverPlayer);
                }
            }
        } catch (Throwable ignored) {
            // 投影失败就当没人在跟前
        }
        return out;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

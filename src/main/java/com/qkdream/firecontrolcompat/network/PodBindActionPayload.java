package com.qkdream.firecontrolcompat.network;

import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.esm.PodSlot;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** 客户端 → 服务端：吊舱清单里点了一行（绑定 / 解绑）。 */
public record PodBindActionPayload(BlockPos controllerPos, UUID controllerSubLevel, BlockPos pod,
        boolean bind) implements CustomPacketPayload {

    public static final Type<PodBindActionPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "pod_bind_action")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, PodBindActionPayload> STREAM_CODEC =
            StreamCodec.of(PodBindActionPayload::write, PodBindActionPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, PodBindActionPayload payload) {
        buffer.writeBlockPos(payload.controllerPos == null ? BlockPos.ZERO : payload.controllerPos);
        buffer.writeBoolean(payload.controllerSubLevel != null);
        if (payload.controllerSubLevel != null) {
            buffer.writeUUID(payload.controllerSubLevel);
        }
        buffer.writeBlockPos(payload.pod == null ? BlockPos.ZERO : payload.pod);
        buffer.writeBoolean(payload.bind);
    }

    private static PodBindActionPayload read(RegistryFriendlyByteBuf buffer) {
        BlockPos controller = buffer.readBlockPos();
        UUID sub = buffer.readBoolean() ? buffer.readUUID() : null;
        return new PodBindActionPayload(controller, sub, buffer.readBlockPos(), buffer.readBoolean());
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(TYPE, STREAM_CODEC, PodBindActionPayload::handleServer);
    }

    public static void handleServer(PodBindActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            try {
                if (!(context.player() instanceof ServerPlayer player)
                        || payload.controllerPos == null) {
                    return;
                }
                StabilizerControllerBlockEntity controller =
                        com.hooya.stabilizedturret.content.controller.ControllerTracker
                                .findLoadedForSettings(player, payload.controllerPos,
                                        payload.controllerSubLevel);
                if (controller == null) {
                    return;
                }
                boolean ok;
                if (payload.bind && payload.pod != null
                        && !payload.pod.equals(BlockPos.ZERO)) {
                    ok = PodSlot.set(player.level(), controller, payload.pod);
                } else {
                    ok = PodSlot.set(player.level(), controller, null);
                }
                FireControlCompat.LOGGER.info("pod-bind: set controller={} pod={} ok={}",
                        controller.getBlockPos().toShortString(),
                        payload.bind ? String.valueOf(payload.pod) : "none", ok);
            } catch (Throwable failure) {
                FireControlCompat.LOGGER.info("pod-bind: set failed: {}", failure.toString());
            }
        });
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
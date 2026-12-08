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
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 客户端 → 服务端：电子干扰吊舱那一行的一次操作（循环 / 清空 / 只回显）。
 *
 * <p>单独一个 type，而不是让 {@link PodSlotPayload} 同时收发：NeoForge 的
 * {@code PayloadRegistrar} 按 <b>type id</b> 全局登记，同一个 TYPE 走 {@code playToServer}
 * 再走 {@code playToClient} 会抛 {@code Cannot register payload … as it is already registered}
 * —— 那就是 1.80 一进游戏就崩的那条。</p>
 */
public record PodSlotRequestPayload(BlockPos controllerPos, UUID controllerSubLevel, int mode)
        implements CustomPacketPayload {

    public static final int MODE_CYCLE = 0;
    public static final int MODE_CLEAR = 1;
    public static final int MODE_REFRESH = 2;

    public static final Type<PodSlotRequestPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "pod_slot_request")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, PodSlotRequestPayload> STREAM_CODEC =
            StreamCodec.of(PodSlotRequestPayload::write, PodSlotRequestPayload::read);

    public static PodSlotRequestPayload refresh(BlockPos pos, UUID subLevel) {
        return new PodSlotRequestPayload(pos, subLevel, MODE_REFRESH);
    }

    private static void write(RegistryFriendlyByteBuf buffer, PodSlotRequestPayload payload) {
        buffer.writeBlockPos(payload.controllerPos == null ? BlockPos.ZERO : payload.controllerPos);
        buffer.writeBoolean(payload.controllerSubLevel != null);
        if (payload.controllerSubLevel != null) {
            buffer.writeUUID(payload.controllerSubLevel);
        }
        buffer.writeVarInt(payload.mode);
    }

    private static PodSlotRequestPayload read(RegistryFriendlyByteBuf buffer) {
        BlockPos pos = buffer.readBlockPos();
        UUID sub = buffer.readBoolean() ? buffer.readUUID() : null;
        return new PodSlotRequestPayload(pos, sub, buffer.readVarInt());
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(TYPE, STREAM_CODEC, PodSlotRequestPayload::handleServer);
    }

    public static void handleServer(PodSlotRequestPayload payload, IPayloadContext context) {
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
                if (payload.mode == MODE_CYCLE) {
                    PodSlot.cycle(player.level(), controller);
                } else if (payload.mode == MODE_CLEAR) {
                    PodSlot.set(player.level(), controller, null);
                }
                BlockPos pod = PodSlot.of(player.level(), controller);
                FireControlCompat.LOGGER.info("bind: pod={} controller={} via=settings-row",
                        pod == null ? "none" : pod.toShortString(),
                        controller.getBlockPos().toShortString());
                PacketDistributor.sendToPlayer(player, new PodSlotPayload(payload.controllerPos,
                        payload.controllerSubLevel,
                        PodSlot.describe(player.level(), controller.getBlockPos(), pod)));
            } catch (Throwable failure) {
                FireControlCompat.LOGGER.info("bind: pod row failed: {}", failure.toString());
            }
        });
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
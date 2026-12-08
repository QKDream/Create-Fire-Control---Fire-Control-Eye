package com.qkdream.firecontrolcompat.network;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 服务端 → 客户端：电子干扰吊舱那一行现在绑的是谁（{@code 无} 或 {@code 名字 @ 距离m}）。
 *
 * <p><b>只做 S2C</b>：NeoForge 按 type id 全局登记，一个 TYPE 只能挂一个方向；客户端的上行操作
 * 走 {@link PodSlotRequestPayload}（另一个 type）。这条就是 1.80 首启崩溃
 * {@code Cannot register payload firecontrolcompat:pod_slot as it is already registered} 的修法。</p>
 */
public record PodSlotPayload(BlockPos controllerPos, UUID controllerSubLevel, String label)
        implements CustomPacketPayload {

    public static final Type<PodSlotPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "pod_slot")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, PodSlotPayload> STREAM_CODEC =
            StreamCodec.of(PodSlotPayload::write, PodSlotPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, PodSlotPayload payload) {
        buffer.writeBlockPos(payload.controllerPos == null ? BlockPos.ZERO : payload.controllerPos);
        buffer.writeBoolean(payload.controllerSubLevel != null);
        if (payload.controllerSubLevel != null) {
            buffer.writeUUID(payload.controllerSubLevel);
        }
        buffer.writeUtf(payload.label == null ? "" : payload.label, 128);
    }

    private static PodSlotPayload read(RegistryFriendlyByteBuf buffer) {
        BlockPos pos = buffer.readBlockPos();
        UUID sub = buffer.readBoolean() ? buffer.readUUID() : null;
        return new PodSlotPayload(pos, sub, buffer.readUtf(128));
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(TYPE, STREAM_CODEC, PodSlotPayload::handleClient);
        // 两段式绑定的选中状态（只用于客户端画框）
        PodSelectionPayload.register(event);
        RocketMountCountPayload.register(event);
        PodBindC2SPayload.register(event);
    }

    public static void handleClient(PodSlotPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.qkdream.firecontrolcompat.client.ClientPodSlot.accept(
                payload.label));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

}
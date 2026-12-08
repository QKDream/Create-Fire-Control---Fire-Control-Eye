package com.qkdream.firecontrolcompat.network;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** 服务端 → 客户端：某台计算机 32 格内的吊舱清单（扳手右键计算机后弹出）。 */
public record PodBindListPayload(BlockPos controllerPos, UUID controllerSubLevel, List<Entry> entries)
        implements CustomPacketPayload {

    public record Entry(BlockPos pos, String id, String name, int distance, boolean bound) {
    }

    public static final int MAX = 12;

    public static final Type<PodBindListPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "pod_bind_list")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, PodBindListPayload> STREAM_CODEC =
            StreamCodec.of(PodBindListPayload::write, PodBindListPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, PodBindListPayload payload) {
        buffer.writeBlockPos(payload.controllerPos == null ? BlockPos.ZERO : payload.controllerPos);
        buffer.writeBoolean(payload.controllerSubLevel != null);
        if (payload.controllerSubLevel != null) {
            buffer.writeUUID(payload.controllerSubLevel);
        }
        List<Entry> entries = payload.entries == null ? List.of() : payload.entries;
        int count = Math.min(entries.size(), MAX);
        buffer.writeVarInt(count);
        for (int index = 0; index < count; index++) {
            Entry entry = entries.get(index);
            buffer.writeBlockPos(entry.pos());
            buffer.writeUtf(entry.id() == null ? "" : entry.id(), 96);
            buffer.writeUtf(entry.name() == null ? "" : entry.name(), 96);
            buffer.writeVarInt(entry.distance());
            buffer.writeBoolean(entry.bound());
        }
    }

    private static PodBindListPayload read(RegistryFriendlyByteBuf buffer) {
        BlockPos pos = buffer.readBlockPos();
        UUID sub = buffer.readBoolean() ? buffer.readUUID() : null;
        int count = Math.min(buffer.readVarInt(), MAX);
        List<Entry> entries = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            entries.add(new Entry(buffer.readBlockPos(), buffer.readUtf(96), buffer.readUtf(96),
                    buffer.readVarInt(), buffer.readBoolean()));
        }
        return new PodBindListPayload(pos, sub, entries);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(TYPE, STREAM_CODEC, PodBindListPayload::handleClient);
    }

    public static void handleClient(PodBindListPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.qkdream.firecontrolcompat.client.PodBindClient.accept(payload));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
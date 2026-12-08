package com.qkdream.firecontrolcompat.network;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 服务端 → 客户端：这台计算机的数据链状态 + 本轮由数据链共享来的接触。
 *
 * <p>一个包同时带三样东西，而不是三个包（我做的取舍）：</p>
 *
 * <ul>
 *   <li>{@code state}：{@code off|freq|jammed} —— HUD 上那行的三种写法；</li>
 *   <li>{@code freq}：频段（0 表示没绑），HUD 写 {@code DATALINK: FREQ <n>}；</li>
 *   <li>{@code shared}：共享接触的 UUID（≤64），客户端据此把那些接触画成<b>虚线框</b>。</li>
 * </ul>
 *
 * <p>发送频率：服务端每 5 tick 看一次"坐在绑定计算机操作席上"的玩家，<b>签名变了才发</b>
 * （签名 = 状态 + 频段 + 共享数量）。共享集合本身由 {@code RadarScan} 那一轮算出来（每 2 tick
 * 一次扫描），所以客户端看到的总是最近一轮的真实结果。</p>
 */
public record DatalinkSyncPayload(String state, int frequency, List<UUID> shared)
        implements CustomPacketPayload {

    /** 单包最多带多少 UUID（与服务端 {@code MAX_SHARED} 对齐）。 */
    public static final int MAX_SHARED = 64;

    public static final Type<DatalinkSyncPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "datalink_sync")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, DatalinkSyncPayload> STREAM_CODEC =
            StreamCodec.of(DatalinkSyncPayload::write, DatalinkSyncPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, DatalinkSyncPayload payload) {
        buffer.writeUtf(payload.state == null ? "off" : payload.state, 16);
        buffer.writeVarInt(payload.frequency);
        List<UUID> shared = payload.shared == null ? List.of() : payload.shared;
        int count = Math.min(shared.size(), MAX_SHARED);
        buffer.writeVarInt(count);
        for (int index = 0; index < count; index++) {
            buffer.writeUUID(shared.get(index));
        }
    }

    private static DatalinkSyncPayload read(RegistryFriendlyByteBuf buffer) {
        String state = buffer.readUtf(16);
        int frequency = buffer.readVarInt();
        int count = Math.min(buffer.readVarInt(), MAX_SHARED);
        List<UUID> shared = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            shared.add(buffer.readUUID());
        }
        return new DatalinkSyncPayload(state, frequency, shared);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(TYPE, STREAM_CODEC, DatalinkSyncPayload::handleClient);
    }

    public static void handleClient(DatalinkSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.qkdream.firecontrolcompat.client.ClientDatalinkState.accept(
                payload.state, payload.frequency, payload.shared));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

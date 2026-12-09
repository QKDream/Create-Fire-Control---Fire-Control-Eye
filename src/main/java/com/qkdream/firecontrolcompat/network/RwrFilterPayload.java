package com.qkdream.firecontrolcompat.network;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 服务端 → 客户端：<b>哪些辐射源已经被关掉了</b>（世界坐标），给客户端的 RWR 表做最后一道过滤。
 *
 * <p>服务端已经在 {@code RwrThreatCollector.collect} 里按来源丢掉了关掉的雷达
 * （{@code rwr: drop emitter=…}），但客户端可能还留着一份旧表 / 旧缓存，HUD 与告警音仍然看得见。
 * 这条包只送"已关辐射源的世界坐标"，客户端在读取威胁表的地方按坐标剔除 —— 不依赖上游内部字段，
 * 也不改它的渲染。</p>
 *
 * <p>只在集合变化时发，另加 100 tick 心跳兜底。</p>
 */
public record RwrFilterPayload(List<Vec3> offCenters) implements CustomPacketPayload {

    /** 一条包最多带多少个辐射源。 */
    public static final int MAX_CENTERS = 64;

    public static final Type<RwrFilterPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "rwr_filter")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, RwrFilterPayload> STREAM_CODEC =
            StreamCodec.of(RwrFilterPayload::write, RwrFilterPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, RwrFilterPayload payload) {
        List<Vec3> centers = payload.offCenters == null ? List.of() : payload.offCenters;
        int count = Math.min(centers.size(), MAX_CENTERS);
        buffer.writeVarInt(count);
        for (int index = 0; index < count; index++) {
            Vec3 center = centers.get(index);
            buffer.writeDouble(center == null ? 0.0D : center.x);
            buffer.writeDouble(center == null ? 0.0D : center.y);
            buffer.writeDouble(center == null ? 0.0D : center.z);
        }
    }

    private static RwrFilterPayload read(RegistryFriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        List<Vec3> centers = new ArrayList<>(Math.max(0, Math.min(count, MAX_CENTERS)));
        for (int index = 0; index < count && index < MAX_CENTERS; index++) {
            centers.add(new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()));
        }
        return new RwrFilterPayload(centers);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(TYPE, STREAM_CODEC, RwrFilterPayload::handleClient);
    }

    public static void handleClient(RwrFilterPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.qkdream.firecontrolcompat.client.RwrClientFilter
                .accept(payload.offCenters()));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

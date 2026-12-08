package com.qkdream.firecontrolcompat.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 服务端 → 客户端：某个动作当前绑着的五样东西（设置页「电子战」区就是照这个画的）。
 *
 * <p>与 {@code RadarPowerBindSyncPayload} 同形状，只多一个 {@code actionId}：那条老包写死给雷达开关，
 * 这条按 {@code BindAction.id()} 带回任意一条动作的值。页面收到就更新
 * {@code client/EsmBindState}，所以"点完按钮行上立刻出现键名"不是本地猜的，而是服务端说的。</p>
 */
public record EsmBindSyncPayload(String actionId, String normal, String advanced, String keyboard,
        String freqA, String freqB) implements CustomPacketPayload {

    public static final Type<EsmBindSyncPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "esm_bind_sync")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, EsmBindSyncPayload> STREAM_CODEC =
            StreamCodec.of(EsmBindSyncPayload::write, EsmBindSyncPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, EsmBindSyncPayload payload) {
        buffer.writeUtf(payload.actionId == null ? "" : payload.actionId, 32);
        buffer.writeUtf(payload.normal == null ? "" : payload.normal, 64);
        buffer.writeUtf(payload.advanced == null ? "" : payload.advanced, 64);
        buffer.writeUtf(payload.keyboard == null ? "" : payload.keyboard, 64);
        buffer.writeUtf(payload.freqA == null ? "" : payload.freqA, 128);
        buffer.writeUtf(payload.freqB == null ? "" : payload.freqB, 128);
    }

    private static EsmBindSyncPayload read(RegistryFriendlyByteBuf buffer) {
        return new EsmBindSyncPayload(buffer.readUtf(32), buffer.readUtf(64), buffer.readUtf(64),
                buffer.readUtf(64), buffer.readUtf(128), buffer.readUtf(128));
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(TYPE, STREAM_CODEC, EsmBindSyncPayload::handleClient);
    }

    public static void handleClient(EsmBindSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.qkdream.firecontrolcompat.client.EsmBindState.accept(payload));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package com.qkdream.firecontrolcompat.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 服务端 → 客户端：ESM 当前状态（HUD 那一行）。
 *
 * <p>照 {@code DatalinkSyncPayload} 的形状：一个包把"HUD 需要的全部数字"一次带过去，值变才发。</p>
 *
 * @param mode          {@code idle|deceive|suppress|barrage}
 * @param remainTicks   当前模式剩余 tick（idle 为 0）
 * @param cooldownTicks 冷却剩余 tick（无冷却为 0）
 * @param target        压制模式下被锁定的雷达位置，没有就是 {@link BlockPos#ZERO}
 */
public record EsmStatusPayload(String mode, int remainTicks, int cooldownTicks, BlockPos target)
        implements CustomPacketPayload {

    public static final Type<EsmStatusPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "esm_status")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, EsmStatusPayload> STREAM_CODEC =
            StreamCodec.of(EsmStatusPayload::write, EsmStatusPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, EsmStatusPayload payload) {
        buffer.writeUtf(payload.mode == null ? "idle" : payload.mode, 16);
        buffer.writeVarInt(payload.remainTicks);
        buffer.writeVarInt(payload.cooldownTicks);
        buffer.writeBlockPos(payload.target == null ? BlockPos.ZERO : payload.target);
    }

    private static EsmStatusPayload read(RegistryFriendlyByteBuf buffer) {
        return new EsmStatusPayload(buffer.readUtf(16), buffer.readVarInt(), buffer.readVarInt(),
                buffer.readBlockPos());
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(TYPE, STREAM_CODEC, EsmStatusPayload::handleClient);
    }

    public static void handleClient(EsmStatusPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.qkdream.firecontrolcompat.client.ClientEsmState.accept(
                payload.mode, payload.remainTicks, payload.cooldownTicks, payload.target));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

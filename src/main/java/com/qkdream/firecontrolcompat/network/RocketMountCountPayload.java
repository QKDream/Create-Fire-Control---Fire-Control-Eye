package com.qkdream.firecontrolcompat.network;

import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.client.ClientRocketMounts;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 服务端 → 客户端：已绑定的远火底座数量。 */
public record RocketMountCountPayload(int count) implements CustomPacketPayload {

    public static final Type<RocketMountCountPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(FireControlCompat.MOD_ID, "rocket_mount_count"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RocketMountCountPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, RocketMountCountPayload::count,
                    RocketMountCountPayload::new);

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(FireControlCompat.MOD_ID).playToClient(TYPE, STREAM_CODEC,
                RocketMountCountPayload::handleClient);
    }

    private static void handleClient(RocketMountCountPayload payload, IPayloadContext context) {
        ClientRocketMounts.count = payload.count();
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

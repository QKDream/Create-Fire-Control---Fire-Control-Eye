package com.qkdream.firecontrolcompat.network;

import com.qkdream.firecontrolcompat.FireControlCompat;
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
 * S2C：吊舱绑定的"已选中计算机"状态（只有位置 + 过期 tick，客户端用来画青色框）。
 *
 * <p>{@code expiresTick == 0} 表示"清除选中"。</p>
 */
public record PodSelectionPayload(BlockPos pos, UUID sub, long expiresTick)
        implements CustomPacketPayload {

    public static final ResourceLocation ID =
            ResourceLocation.fromNamespaceAndPath(FireControlCompat.MOD_ID, "pod_selection");

    public static final Type<PodSelectionPayload> TYPE = new Type<>(ID);

    public static final StreamCodec<RegistryFriendlyByteBuf, PodSelectionPayload> CODEC =
            new StreamCodec<>() {
                @Override
                public PodSelectionPayload decode(RegistryFriendlyByteBuf buffer) {
                    BlockPos pos = buffer.readBlockPos();
                    UUID sub = buffer.readBoolean() ? buffer.readUUID() : null;
                    long expires = buffer.readVarLong();
                    return new PodSelectionPayload(pos, sub, expires);
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buffer, PodSelectionPayload payload) {
                    buffer.writeBlockPos(payload.pos());
                    buffer.writeBoolean(payload.sub() != null);
                    if (payload.sub() != null) {
                        buffer.writeUUID(payload.sub());
                    }
                    buffer.writeVarLong(payload.expiresTick());
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** 客户端：交给缓存，不在这里画。 */
    public static void handle(PodSelectionPayload payload, IPayloadContext context) {
        try {
            context.enqueueWork(() -> com.qkdream.firecontrolcompat.client.ClientPodSelection
                    .accept(payload.pos(), payload.expiresTick()));
        } catch (Throwable ignored) {
            // 客户端缓存失败不影响游戏
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(TYPE, CODEC, PodSelectionPayload::handle);
    }
}

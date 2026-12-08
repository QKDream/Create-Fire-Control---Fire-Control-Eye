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
 * 服务端 → 客户端：打开数据链频段界面。
 *
 * <p>为什么不用 {@code player.openMenu(...)} + {@code MenuType}：那要求一个
 * {@code AbstractContainerScreen}（还要一张容器贴图），而这里只需要 8 个按钮；一条"请打开界面"
 * 的小包 + 一个普通 {@code Screen} 更轻，也不会把"容器/槽位"这些并不存在的东西硬塞给玩家。
 * 界面里选完再走 {@link DatalinkFreqPayload}（C2S）写方块实体。</p>
 */
public record DatalinkOpenPayload(BlockPos pos, int frequency) implements CustomPacketPayload {

    public static final Type<DatalinkOpenPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "datalink_open")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, DatalinkOpenPayload> STREAM_CODEC =
            StreamCodec.of(DatalinkOpenPayload::write, DatalinkOpenPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, DatalinkOpenPayload payload) {
        buffer.writeBlockPos(payload.pos == null ? BlockPos.ZERO : payload.pos);
        buffer.writeVarInt(payload.frequency);
    }

    private static DatalinkOpenPayload read(RegistryFriendlyByteBuf buffer) {
        return new DatalinkOpenPayload(buffer.readBlockPos(), buffer.readVarInt());
    }

    /** 只有客户端会注册这个处理器；独立服务端注册时也不会被调用。 */
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(TYPE, STREAM_CODEC, DatalinkOpenPayload::handleClient);
    }

    public static void handleClient(DatalinkOpenPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.qkdream.firecontrolcompat.client.DatalinkClient
                .open(payload.pos, payload.frequency));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

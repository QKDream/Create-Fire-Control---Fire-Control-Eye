package com.qkdream.firecontrolcompat.network;

import com.qkdream.firecontrolcompat.datalink.DatalinkBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 客户端 → 服务端：数据链频段设置界面里按下 1..8 的那一下。
 *
 * <p>照声呐那套（{@code SonarSettingsPayload}）的形状：界面不解码任何东西，只把
 * "哪个方块、选的几号"递上来，服务端读自己的方块实体、写 {@code saveAdditional} 的那两个键、
 * {@code setChanged} + {@code sendBlockUpdated}，于是 HUD 与聚合下一 tick 就用新频段。</p>
 */
public record DatalinkFreqPayload(BlockPos pos, int frequency) implements CustomPacketPayload {

    public static final Type<DatalinkFreqPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "datalink_freq")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, DatalinkFreqPayload> STREAM_CODEC =
            StreamCodec.of(DatalinkFreqPayload::write, DatalinkFreqPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, DatalinkFreqPayload payload) {
        buffer.writeBlockPos(payload.pos == null ? BlockPos.ZERO : payload.pos);
        buffer.writeVarInt(payload.frequency);
    }

    private static DatalinkFreqPayload read(RegistryFriendlyByteBuf buffer) {
        return new DatalinkFreqPayload(buffer.readBlockPos(), buffer.readVarInt());
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(TYPE, STREAM_CODEC, DatalinkFreqPayload::handleServer);
    }

    public static void handleServer(DatalinkFreqPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player) || payload.pos == null) {
                return;
            }
            try {
                // 只认玩家伸手能碰到的那个方块：界面是方块打开的，距离自然很近。
                if (player.distanceToSqr(payload.pos.getX() + 0.5D, payload.pos.getY() + 0.5D,
                        payload.pos.getZ() + 0.5D) > 64.0D) {
                    return;
                }
                BlockEntity be = player.level().getBlockEntity(payload.pos);
                if (be instanceof DatalinkBlockEntity node) {
                    node.setFrequency(payload.frequency, player.getName().getString(), "gui");
                }
            } catch (Throwable ignored) {
                // 一次写入失败不该把玩家踢下界面
            }
        });
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package com.qkdream.firecontrolcompat.network;

import com.qkdream.firecontrolcompat.RadarPowerState;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 服务器 -> 客户端：我这台计算机的雷达现在是开还是关。
 *
 * <p>雷达画面本身由火控学自己的会话包决定（关掉的雷达发的是 {@code inactive}，画面直接
 * 不画），这个包只补一件事：让屏幕上能写一行"雷达关闭"，而不是让操作手对着一块空白的
 * 雷达屏猜自己是不是雷达坏了。</p>
 *
 * <p>注册由 {@code FireControlCompat} 的构造函数挂在 mod 事件总线上（和本 mod 其余三十来个
 * 载荷同一条路）：同一个 TYPE 注册两次会在启动时直接抛"payload already registered"。</p>
 */
public record RadarPowerSyncPayload(boolean on) implements CustomPacketPayload {

    public static final Type<RadarPowerSyncPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "radar_power_sync")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, RadarPowerSyncPayload> STREAM_CODEC =
            StreamCodec.of(RadarPowerSyncPayload::write, RadarPowerSyncPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, RadarPowerSyncPayload payload) {
        buffer.writeBoolean(payload.on);
    }

    private static RadarPowerSyncPayload read(RegistryFriendlyByteBuf buffer) {
        return new RadarPowerSyncPayload(buffer.readBoolean());
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(TYPE, STREAM_CODEC, RadarPowerSyncPayload::handleClient);
    }

    public static void handleClient(RadarPowerSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            RadarPowerState.accept(payload.on);
            // 1.80：ECM 跟随同一套绑定（无线红石信号 / 两种遥控器）。雷达电源信号一变，
            // ECM 同步开/关，日志里写明 source=signal。
            com.qkdream.firecontrolcompat.client.EcmState.setFromSignal(payload.on);
        });
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

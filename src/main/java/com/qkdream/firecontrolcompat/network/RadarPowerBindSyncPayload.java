package com.qkdream.firecontrolcompat.network;

import com.hooya.stabilizedturret.content.controller.ControllerTracker;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.RadarPowerBind;
import com.qkdream.firecontrolcompat.client.RadarPowerSelectState;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Server -> client: what the computer on screen answers to for its radar switch.
 *
 * <p>The settings page only ever draws what it was told, so a binding the server turned down never
 * shows up on it. The five names are exactly the five the page has to draw: the two frequency items
 * and the three remote keys.</p>
 */
public record RadarPowerBindSyncPayload(
        String first,
        String second,
        String normalKey,
        String advancedKey,
        String wirelessKey) implements CustomPacketPayload {

    public static final Type<RadarPowerBindSyncPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "radar_power_bind_sync")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, RadarPowerBindSyncPayload> STREAM_CODEC =
            StreamCodec.of(RadarPowerBindSyncPayload::write, RadarPowerBindSyncPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, RadarPowerBindSyncPayload payload) {
        buffer.writeUtf(payload.first == null ? "" : payload.first, 64);
        buffer.writeUtf(payload.second == null ? "" : payload.second, 64);
        buffer.writeUtf(payload.normalKey == null ? "" : payload.normalKey, 64);
        buffer.writeUtf(payload.advancedKey == null ? "" : payload.advancedKey, 64);
        buffer.writeUtf(payload.wirelessKey == null ? "" : payload.wirelessKey, 64);
    }

    private static RadarPowerBindSyncPayload read(RegistryFriendlyByteBuf buffer) {
        return new RadarPowerBindSyncPayload(
                buffer.readUtf(64), buffer.readUtf(64), buffer.readUtf(64), buffer.readUtf(64),
                buffer.readUtf(64));
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(TYPE, STREAM_CODEC, RadarPowerBindSyncPayload::handleClient);
    }

    /** Reads the bindings of that computer off the server and answers this player with them. */
    public static void send(ServerPlayer player, BlockPos controllerPos, UUID controllerSubLevel) {
        if (player == null || controllerPos == null) {
            return;
        }
        try {
            StabilizerControllerBlockEntity controller =
                    ControllerTracker.findLoadedForSettings(player, controllerPos, controllerSubLevel);
            RadarPowerBind.Input input = controller == null
                    ? RadarPowerBind.plain()
                    : RadarPowerBind.of(player.level(), controller);
            PacketDistributor.sendToPlayer(player, new RadarPowerBindSyncPayload(
                    RadarPowerBind.describe(input.first()),
                    RadarPowerBind.describe(input.second()),
                    input.normalKey(),
                    input.advancedKey(),
                    input.wirelessKey()));
        } catch (Throwable ignored) {
            // 读不出来就不回话，页面保持上一次的样子。
        }
    }

    public static void handleClient(RadarPowerBindSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> RadarPowerSelectState.accept(
                payload.first, payload.second, payload.normalKey, payload.advancedKey,
                payload.wirelessKey));
        try {
            // 把绑定的无线键交给 ECM，仅用于 "ecm: trigger … freq=<n>" 判据。
            com.qkdream.firecontrolcompat.client.EcmState.setSignalKey(payload.wirelessKey());
        } catch (Throwable ignored) {
            // 仅日志用途
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package com.qkdream.firecontrolcompat.network;

import com.hooya.stabilizedturret.content.controller.RemoteControllerCompat;
import com.qkdream.firecontrolcompat.RadarPowerBind;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Client -> server: the settings page binds one of the four inputs the radar switch answers to on
 * the computer the page was opened from.
 *
 * <p>This is {@code SonarSelectBindPayload} with the action changed: the four slots are the same
 * four, a wireless half is filed from the item in the player's main hand (an empty hand clears that
 * half), and a remote key is filed from the signal the page captured. The answer is sent straight
 * back by {@link RadarPowerBindSyncPayload}, which is where the page reads the filed bindings.</p>
 */
public record RadarPowerBindPayload(
        BlockPos controllerPos,
        UUID controllerSubLevel,
        int slot,
        String key) implements CustomPacketPayload {

    /** The first half of the wireless redstone pair. */
    public static final int SLOT_WIRELESS_FIRST = 0;
    /** The second half of the pair. */
    public static final int SLOT_WIRELESS_SECOND = 1;
    /** The key the ordinary drive-by-wire controller answers to. */
    public static final int SLOT_WIRELINE_NORMAL = 2;
    /** The key the advanced drive-by-wire controller answers to. */
    public static final int SLOT_WIRELINE_ADVANCED = 3;
    /** The key 火控学's full-keyboard wireless controller answers to. */
    public static final int SLOT_FULL_KEYBOARD = 4;
    /** Asks for the filed bindings and changes nothing, so a page can draw them. */
    public static final int SLOT_REFRESH = 5;

    public static final Type<RadarPowerBindPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "radar_power_bind")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, RadarPowerBindPayload> STREAM_CODEC =
            StreamCodec.of(RadarPowerBindPayload::write, RadarPowerBindPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, RadarPowerBindPayload payload) {
        buffer.writeBlockPos(payload.controllerPos);
        buffer.writeBoolean(payload.controllerSubLevel != null);
        if (payload.controllerSubLevel != null) {
            buffer.writeUUID(payload.controllerSubLevel);
        }
        buffer.writeVarInt(payload.slot);
        buffer.writeUtf(payload.key == null ? "" : payload.key, 64);
    }

    private static RadarPowerBindPayload read(RegistryFriendlyByteBuf buffer) {
        BlockPos controllerPos = buffer.readBlockPos();
        UUID controllerSubLevel = buffer.readBoolean() ? buffer.readUUID() : null;
        return new RadarPowerBindPayload(
                controllerPos, controllerSubLevel, buffer.readVarInt(), buffer.readUtf(64));
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(TYPE, STREAM_CODEC, RadarPowerBindPayload::handleServer);
    }

    public static void handleServer(RadarPowerBindPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            switch (payload.slot) {
                case SLOT_WIRELESS_FIRST -> RadarPowerBind.setWireless(
                        player, payload.controllerPos, payload.controllerSubLevel, true,
                        player.getMainHandItem());
                case SLOT_WIRELESS_SECOND -> RadarPowerBind.setWireless(
                        player, payload.controllerPos, payload.controllerSubLevel, false,
                        player.getMainHandItem());
                case SLOT_WIRELINE_NORMAL -> RadarPowerBind.setRemoteKey(
                        player, payload.controllerPos, payload.controllerSubLevel,
                        RemoteControllerCompat.Type.NORMAL, payload.key);
                case SLOT_WIRELINE_ADVANCED -> RadarPowerBind.setRemoteKey(
                        player, payload.controllerPos, payload.controllerSubLevel,
                        RemoteControllerCompat.Type.ADVANCED, payload.key);
                case SLOT_FULL_KEYBOARD -> RadarPowerBind.setRemoteKey(
                        player, payload.controllerPos, payload.controllerSubLevel,
                        RemoteControllerCompat.Type.WIRELESS, payload.key);
                default -> {
                }
            }
            RadarPowerBindSyncPayload.send(player, payload.controllerPos, payload.controllerSubLevel);
        });
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

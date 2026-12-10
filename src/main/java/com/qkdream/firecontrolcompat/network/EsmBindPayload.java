package com.qkdream.firecontrolcompat.network;

import com.hooya.stabilizedturret.content.controller.RemoteControllerCompat;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.RadarPowerBind;
import com.qkdream.firecontrolcompat.esm.BindAction;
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
 * 客户端 → 服务端：设置页把<b>某个动作</b>的某条输入通道写进那台计算机。
 *
 * <p>与 {@link RadarPowerBindPayload} 是同一条链路，只是多带一个"动作"：后者写死给雷达开关，
 * 这里按 {@link BindAction#of(String)} 解析（空串 ⇒ {@code RADAR_POWER}，所以老页面不改也能用）。
 * 槽位含义与它完全一致（0/1 无线红石两半、2 线控普通、3 线控高级、4 全键盘、5 刷新）。</p>
 */
public record EsmBindPayload(BlockPos controllerPos, UUID controllerSubLevel, String actionId,
        int slot, String key) implements CustomPacketPayload {

    public static final int SLOT_WIRELESS_FIRST = 0;
    public static final int SLOT_WIRELESS_SECOND = 1;
    public static final int SLOT_WIRELINE_NORMAL = 2;
    public static final int SLOT_WIRELINE_ADVANCED = 3;
    public static final int SLOT_FULL_KEYBOARD = 4;
    public static final int SLOT_REFRESH = 5;

    public static final Type<EsmBindPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "esm_bind")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, EsmBindPayload> STREAM_CODEC =
            StreamCodec.of(EsmBindPayload::write, EsmBindPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, EsmBindPayload payload) {
        buffer.writeBlockPos(payload.controllerPos);
        buffer.writeBoolean(payload.controllerSubLevel != null);
        if (payload.controllerSubLevel != null) {
            buffer.writeUUID(payload.controllerSubLevel);
        }
        buffer.writeUtf(payload.actionId == null ? "" : payload.actionId, 32);
        buffer.writeVarInt(payload.slot);
        buffer.writeUtf(payload.key == null ? "" : payload.key, 64);
    }

    private static EsmBindPayload read(RegistryFriendlyByteBuf buffer) {
        BlockPos pos = buffer.readBlockPos();
        UUID sub = buffer.readBoolean() ? buffer.readUUID() : null;
        return new EsmBindPayload(pos, sub, buffer.readUtf(32), buffer.readVarInt(),
                buffer.readUtf(64));
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(TYPE, STREAM_CODEC, EsmBindPayload::handleServer);
    }

    /** 这个键是否已经绑在别的动作上；返回 {@code <action>:<slot>} 或 null。 */
    private static String firecontrolcompat$conflict(ServerPlayer player, EsmBindPayload payload,
            BindAction action) {
        try {
            if (payload.controllerPos == null || payload.key == null || payload.key.isBlank()) {
                return null;
            }
            net.minecraft.world.level.block.entity.BlockEntity be =
                    player.serverLevel().getBlockEntity(payload.controllerPos);
            if (!(be instanceof com.hooya.stabilizedturret.content.controller
                    .StabilizerControllerBlockEntity controller)) {
                return null;
            }
            for (BindAction other : BindAction.values()) {
                if (other == action) {
                    continue;
                }
                RadarPowerBind.Input input = RadarPowerBind.mirrored(controller, other);
                if (input == null) {
                    continue;
                }
                if (payload.key.equals(input.normalKey())) {
                    return other.id() + ":normal";
                }
                if (payload.key.equals(input.advancedKey())) {
                    return other.id() + ":advanced";
                }
                if (payload.key.equals(input.wirelessKey())) {
                    return other.id() + ":wireless";
                }
            }
        } catch (Throwable ignored) {
            // 查不到就当没冲突
        }
        return null;
    }

    public static void handleServer(EsmBindPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            BindAction action = BindAction.of(payload.actionId);
            if (action == null) {
                action = BindAction.RADAR_POWER;
            }
            // 键位占用检查：同一个键不允许同时挂到两个动作（无线红石槽是物品绑定，不参与）。
            if (payload.slot == SLOT_WIRELINE_NORMAL || payload.slot == SLOT_WIRELINE_ADVANCED
                    || payload.slot == SLOT_FULL_KEYBOARD) {
                String conflict = firecontrolcompat$conflict(player, payload, action);
                if (conflict != null) {
                    FireControlCompat.LOGGER.info(
                            "esm: capture conflict key={} action={} other={} rejected=true",
                            payload.key, action.id(), conflict);
                    FireControlCompat.LOGGER.info(
                            "esm: bind-write action={} slot={} value={} controller={} ok=false",
                            action.id(), payload.slot,
                            payload.key == null || payload.key.isBlank() ? "-" : payload.key,
                            payload.controllerPos == null ? "-"
                                    : payload.controllerPos.toShortString());
                    return;
                }
            }
            boolean ok = false;
            try {
                switch (payload.slot) {
                    case SLOT_WIRELESS_FIRST -> ok = RadarPowerBind.setWireless(player,
                            payload.controllerPos, payload.controllerSubLevel, action, true,
                            player.getMainHandItem());
                    case SLOT_WIRELESS_SECOND -> ok = RadarPowerBind.setWireless(player,
                            payload.controllerPos, payload.controllerSubLevel, action, false,
                            player.getMainHandItem());
                    case SLOT_WIRELINE_NORMAL -> ok = RadarPowerBind.setRemoteKey(player,
                            payload.controllerPos, payload.controllerSubLevel, action,
                            RemoteControllerCompat.Type.NORMAL, payload.key);
                    case SLOT_WIRELINE_ADVANCED -> ok = RadarPowerBind.setRemoteKey(player,
                            payload.controllerPos, payload.controllerSubLevel, action,
                            RemoteControllerCompat.Type.ADVANCED, payload.key);
                    case SLOT_FULL_KEYBOARD -> ok = RadarPowerBind.setRemoteKey(player,
                            payload.controllerPos, payload.controllerSubLevel, action,
                            RemoteControllerCompat.Type.WIRELESS, payload.key);
                    default -> {
                        // SLOT_REFRESH：只回显，不写
                        ok = true;
                    }
                }
            } catch (Throwable failure) {
                ok = false;
            }
            FireControlCompat.LOGGER.info("bind-debug: action={} slot={} value={} ok={}",
                    action.id(), payload.slot, payload.key == null ? "-" : payload.key, ok);
            if (payload.slot == SLOT_REFRESH) {
                // slot 5 是"打开/回显"，不是写入 —— 之前把它记成 bind-write 会误导。
                FireControlCompat.LOGGER.info("esm: bind-refresh action={} controller={}",
                        action.id(),
                        payload.controllerPos == null ? "-" : payload.controllerPos.toShortString());
            } else {
                // 写侧 action id 对照：与读侧的 `esm: act read … action=` 必须逐字相同。
                FireControlCompat.LOGGER.info(
                        "esm: bind-write action={} slot={} value={} controller={} ok={}",
                        action.id(), payload.slot,
                        payload.key == null || payload.key.isBlank() ? "-" : payload.key,
                        payload.controllerPos == null ? "-" : payload.controllerPos.toShortString(),
                        ok);
            }
            // 回显：把这个动作现在的五样值发回去，页面照它画（而不是本地猜）。
            sendSync(player, payload.controllerPos, payload.controllerSubLevel, action);
            RadarPowerBindSyncPayload.send(player, payload.controllerPos, payload.controllerSubLevel);
        });
    }

    /** 把某个动作现在的绑定发给这个玩家。 */
    public static void sendSync(ServerPlayer player, BlockPos pos, UUID subLevel, BindAction action) {
        try {
            if (player == null || pos == null || action == null) {
                return;
            }
            com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity controller =
                    com.hooya.stabilizedturret.content.controller.ControllerTracker
                            .findLoadedForSettings(player, pos, subLevel);
            if (controller == null) {
                return;
            }
            RadarPowerBind.Input input = RadarPowerBind.of(player.serverLevel(), controller, action);
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                    new EsmBindSyncPayload(action.id(),
                            input.normalKey() == null ? "" : input.normalKey(),
                            input.advancedKey() == null ? "" : input.advancedKey(),
                            input.wirelessKey() == null ? "" : input.wirelessKey(),
                            RadarPowerBind.describe(input.first()),
                            RadarPowerBind.describe(input.second())));
        } catch (Throwable ignored) {
            // 回显失败只影响界面显示
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

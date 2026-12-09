package com.qkdream.firecontrolcompat.network;

import com.hooya.stabilizedturret.content.controller.BindingRef;
import com.hooya.stabilizedturret.content.controller.ControllerTracker;
import com.hooya.stabilizedturret.content.controller.DriveByWireCompat;
import com.hooya.stabilizedturret.content.controller.RemoteControllerCompat;
import com.hooya.stabilizedturret.content.controller.RemoteTerminalDetector;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.esm.EcmBind;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 服务端 → 客户端：这台计算机的 ECM 五槽现值 + <b>可以绑的候选键</b>。
 *
 * <p>与 {@link RadarPowerBindSyncPayload} 同一套语汇（只画服务端说过的话），但 ECM 的槽
 * <b>不是</b>雷达开关那几样：它存在自己的账本 {@link EcmBind} 里，槽名就是
 * {@code wirelessA / wirelessB / remote1 / remote2 / remote3}。所以这里回的也是那五个字符串，
 * 外加一张候选表。</p>
 *
 * <h2>候选表从哪来</h2>
 *
 * <p>不另造一套键名：{@link DriveByWireCompat#keys} 与 {@code names} 就是火控学自己线控遥控器
 * 的键表（普通 6 条、高级 25 条），无线红石两槽用的是终端信号表里此刻真的在跳的键
 * （{@link DriveByWireCompat#signals}），读不到就退回同一张键表。每一行都带着它<b>属于哪个槽</b>，
 * 于是页面只要按当前槽筛一遍就能画，不需要第二次往返。</p>
 */
public record EcmBindSyncPayload(BlockPos controllerPos, UUID controllerSubLevel, String wirelessA,
        String wirelessB, String remote1, String remote2, String remote3,
        List<Candidate> candidates) implements CustomPacketPayload {

    /** 一条候选：绑给哪个槽、绑的值、以及给人看的名字。 */
    public record Candidate(String slot, String key, String label) {
    }

    /** 一台控制器最多几条候选。 */
    private static final int MAX_CANDIDATES = 96;

    public static final Type<EcmBindSyncPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "ecm_bind_sync")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, EcmBindSyncPayload> STREAM_CODEC =
            StreamCodec.of(EcmBindSyncPayload::write, EcmBindSyncPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, EcmBindSyncPayload payload) {
        buffer.writeBlockPos(payload.controllerPos == null ? BlockPos.ZERO : payload.controllerPos);
        buffer.writeBoolean(payload.controllerSubLevel != null);
        if (payload.controllerSubLevel != null) {
            buffer.writeUUID(payload.controllerSubLevel);
        }
        buffer.writeUtf(payload.wirelessA == null ? "" : payload.wirelessA, 64);
        buffer.writeUtf(payload.wirelessB == null ? "" : payload.wirelessB, 64);
        buffer.writeUtf(payload.remote1 == null ? "" : payload.remote1, 64);
        buffer.writeUtf(payload.remote2 == null ? "" : payload.remote2, 64);
        buffer.writeUtf(payload.remote3 == null ? "" : payload.remote3, 64);
        List<Candidate> candidates = payload.candidates == null ? List.of() : payload.candidates;
        int count = Math.min(candidates.size(), MAX_CANDIDATES);
        buffer.writeVarInt(count);
        for (int index = 0; index < count; index++) {
            Candidate candidate = candidates.get(index);
            buffer.writeUtf(candidate.slot() == null ? "" : candidate.slot(), 16);
            buffer.writeUtf(candidate.key() == null ? "" : candidate.key(), 64);
            buffer.writeUtf(candidate.label() == null ? "" : candidate.label(), 64);
        }
    }

    private static EcmBindSyncPayload read(RegistryFriendlyByteBuf buffer) {
        BlockPos pos = buffer.readBlockPos();
        UUID sub = buffer.readBoolean() ? buffer.readUUID() : null;
        String wirelessA = buffer.readUtf(64);
        String wirelessB = buffer.readUtf(64);
        String remote1 = buffer.readUtf(64);
        String remote2 = buffer.readUtf(64);
        String remote3 = buffer.readUtf(64);
        int count = buffer.readVarInt();
        List<Candidate> candidates = new ArrayList<>(Math.max(0, Math.min(count, MAX_CANDIDATES)));
        for (int index = 0; index < count && index < MAX_CANDIDATES; index++) {
            candidates.add(new Candidate(buffer.readUtf(16), buffer.readUtf(64), buffer.readUtf(64)));
        }
        return new EcmBindSyncPayload(pos, sub, wirelessA, wirelessB, remote1, remote2, remote3,
                candidates);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(TYPE, STREAM_CODEC, EcmBindSyncPayload::handleClient);
    }

    public static void handleClient(EcmBindSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.qkdream.firecontrolcompat.client.EcmBindSelectState
                .accept(payload));
    }

    /** 把某台计算机的五槽 + 候选表发给这个玩家；发不出去就不发，页面保持上一次的样子。 */
    public static void send(ServerPlayer player, BlockPos controllerPos, UUID controllerSubLevel) {
        if (player == null || controllerPos == null) {
            return;
        }
        try {
            StabilizerControllerBlockEntity controller =
                    ControllerTracker.findLoadedForSettings(player, controllerPos, controllerSubLevel);
            if (controller == null) {
                return;
            }
            EcmBind.EcmInput input = EcmBind.of(player.level(), controller);
            PacketDistributor.sendToPlayer(player, new EcmBindSyncPayload(
                    controllerPos, controllerSubLevel,
                    input.wirelessA(), input.wirelessB(), input.remote1(), input.remote2(),
                    input.remote3(), candidates(player.level(), controller)));
        } catch (Throwable ignored) {
            // 读不出来就不回话：页面照旧显示服务端上一次说的值。
        }
    }

    /**
     * 这台计算机现在能绑的那些键。
     *
     * <p>三个遥控槽各用火控学自己的键表；无线红石两槽优先用它的终端此刻真的在发的信号
     * （{@link DriveByWireCompat#signals}），读不到再退回同一张表。</p>
     */
    public static List<Candidate> candidates(Level level,
            StabilizerControllerBlockEntity controller) {
        List<Candidate> result = new ArrayList<>();
        if (level == null || controller == null) {
            return result;
        }
        try {
            addKeys(result, EcmBind.SLOT_REMOTE1, RemoteControllerCompat.Type.NORMAL);
            addKeys(result, EcmBind.SLOT_REMOTE2, RemoteControllerCompat.Type.ADVANCED);
            addKeys(result, EcmBind.SLOT_REMOTE3, RemoteControllerCompat.Type.WIRELESS);
            Set<String> live = liveSignals(level, controller);
            if (live.isEmpty()) {
                addKeys(result, EcmBind.SLOT_WIRELESS_A, RemoteControllerCompat.Type.WIRELESS);
                addKeys(result, EcmBind.SLOT_WIRELESS_B, RemoteControllerCompat.Type.WIRELESS);
            } else {
                for (String key : live) {
                    result.add(new Candidate(EcmBind.SLOT_WIRELESS_A, key, key));
                    result.add(new Candidate(EcmBind.SLOT_WIRELESS_B, key, key));
                }
            }
        } catch (Throwable ignored) {
            // 候选表建不出来就只回五槽的值：页面仍然能显示"现在绑的是什么"。
        }
        return result;
    }

    /** 一类遥控器的键表，一行一个候选。 */
    private static void addKeys(List<Candidate> out, String slot,
            RemoteControllerCompat.Type type) {
        String[] keys;
        String[] names;
        try {
            keys = DriveByWireCompat.keys(type);
            names = DriveByWireCompat.names(type);
        } catch (Throwable ignored) {
            return;
        }
        if (keys == null) {
            return;
        }
        for (int index = 0; index < keys.length; index++) {
            String key = keys[index];
            if (key == null || key.isBlank()) {
                continue;
            }
            String label = names != null && index < names.length && names[index] != null
                    ? names[index] : key;
            out.add(new Candidate(slot, key, label));
        }
    }

    /** 无线红石槽此刻在终端上真的在跳的键（读不到就是空表）。 */
    private static Set<String> liveSignals(Level level,
            StabilizerControllerBlockEntity controller) {
        Set<String> out = new LinkedHashSet<>();
        try {
            if (!DriveByWireCompat.isAvailable()) {
                return out;
            }
            BindingRef hub = controller.getBinding(RemoteTerminalDetector
                    .slotFor(RemoteControllerCompat.Type.WIRELESS));
            if (hub == null) {
                return out;
            }
            for (Object key : DriveByWireCompat.signals(level, hub.pos()).keySet()) {
                if (key != null) {
                    String text = String.valueOf(key);
                    if (!text.isBlank()) {
                        out.add(text);
                    }
                }
            }
        } catch (Throwable ignored) {
            // 没有终端 / 没有 drivebywire：空表，调用方会退回键表。
        }
        return out;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

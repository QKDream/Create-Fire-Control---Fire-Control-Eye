package com.qkdream.firecontrolcompat;

import com.hooya.stabilizedturret.content.controller.BindingRef;
import com.hooya.stabilizedturret.content.controller.BindingSlot;
import com.hooya.stabilizedturret.content.controller.ControllerTracker;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.network.RwrFilterPayload;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * RWR 的"关掉的雷达不再照射"判据与计数。
 *
 * <h2>为什么是<b>来源</b>侧</h2>
 *
 * <p>RWR 是<b>被动</b>接收机：坐在 A 机上的人，收到的威胁可能来自 B 部地面雷达。上一版把
 * gating 做在"接收者自己的雷达关没关"上 —— 那是错的：我把 A 机的雷达关了，A 机的 RWR 当然还会
 * 因为 B 雷达照样照射而响；反过来我把 <b>B 雷达</b>关了，才不该再有人因它而响。</p>
 *
 * <p>所以真正的过滤点是：{@code RwrThreatCollector} 收集完威胁后，按<b>每条威胁的来源控制器</b>
 * 判 {@link RadarPower#isOff}，命中就丢掉；同时把"丢掉了几条"记在这里，由
 * {@link #report} 每 20 tick 对<b>每一台被关的雷达</b>无条件打一行判据 ——
 * 包括 {@code threats=0} 的那种，免得"没有威胁"和"过滤没生效"看起来一样。</p>
 */
public final class RwrGate {

    /** 上一次给某台雷达打判据的 tick。 */
    private static final Map<StabilizerControllerBlockEntity, Long> LAST_REPORT =
            new IdentityHashMap<>();

    /** 这台雷达上一次判据之后被丢掉了多少条威胁。 */
    private static final Map<BlockPos, Integer> DROPPED = new java.util.concurrent.ConcurrentHashMap<>();

    /** 判据间隔（tick）：内容不变时 200 tick 一行；丢了新威胁才提前打。 */
    private static final int PERIOD = 200;

    private RwrGate() {
    }

    /** 过滤点调用：这条威胁来自一台关掉的雷达，记一笔（用于判据里的 {@code threats=<n>}）。 */
    public static void recordDrop(StabilizerControllerBlockEntity emitter) {
        try {
            if (emitter == null) {
                return;
            }
            DROPPED.merge(emitter.getBlockPos().immutable(), 1, Integer::sum);
        } catch (Throwable ignored) {
            // 计数丢了只是判据里的数字不准
        }
    }

    /**
     * 无条件判据（每台被关的雷达每 20 tick 一行）：
     * {@code rwr: gated radar=<pos> off=<bool> threats=<n> scope=global}。
     *
     * <p>{@code scope=global}：过滤按来源做，与谁在接收无关，所以全世界所有 RWR 都一致。</p>
     */
    public static void report() {
        try {
            for (StabilizerControllerBlockEntity controller : ControllerTracker.loadedControllers()) {
                if (controller == null || controller.isRemoved()) {
                    continue;
                }
                Level level = controller.getLevel();
                if (level == null || level.isClientSide) {
                    continue;
                }
                if (!RadarPower.isOff(controller)) {
                    continue;
                }
                long now = level.getGameTime();
                Long last = LAST_REPORT.get(controller);
                Integer pendingDrops = DROPPED.get(controller.getBlockPos().immutable());
                boolean droppedSomething = pendingDrops != null && pendingDrops > 0;
                if (!droppedSomething && last != null && now - last < PERIOD) {
                    continue;
                }
                LAST_REPORT.put(controller, now);
                Integer droppedCount = DROPPED.remove(controller.getBlockPos().immutable());
                int dropped = droppedCount == null ? 0 : droppedCount;
                FireControlCompat.LOGGER.info(
                        "rwr: gated radar={} off=true threats={} scope=global",
                        controller.getBlockPos().toShortString(), dropped);
            }
        } catch (Throwable ignored) {
            // 一行判据不值得打断 tick
        }
    }

    /**
     * 把"哪些辐射源已经关掉"同步给所有客户端（客户端 {@code ClientRadarState} 那份旧表要按它过滤）。
     *
     * <p>每 20 tick 看一次：集合变了立刻发，没变则每 100 tick 补一次心跳（客户端重连/丢包都能自愈）。</p>
     */
    public static void broadcast(MinecraftServer server) {
        try {
            if (server == null || server.getPlayerList() == null) {
                return;
            }
            long now = server.overworld() == null ? 0L : server.overworld().getGameTime();
            if (LAST_BROADCAST >= 0L && now - LAST_BROADCAST < 20L) {
                return;
            }
            List<Vec3> centers = new java.util.ArrayList<>();
            for (StabilizerControllerBlockEntity controller : ControllerTracker.loadedControllers()) {
                if (controller == null || controller.isRemoved()) {
                    continue;
                }
                Level level = controller.getLevel();
                if (level == null || level.isClientSide || !RadarPower.isOff(controller)) {
                    continue;
                }
                try {
                    BindingRef ref = controller.getBinding(BindingSlot.RADAR_BEARING);
                    Vec3 center = ref == null ? null : ref.worldCenter(level);
                    if (center != null) {
                        centers.add(center);
                    }
                } catch (Throwable ignored) {
                    // 这一台投影不出来就跳过它
                }
            }
            boolean changed = !centers.equals(LAST_CENTERS);
            if (!changed && LAST_BROADCAST >= 0L && now - LAST_BROADCAST < 100L) {
                return;
            }
            LAST_CENTERS = List.copyOf(centers);
            LAST_BROADCAST = now;
            RwrFilterPayload payload = new RwrFilterPayload(centers);
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (player != null) {
                    net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, payload);
                }
            }
        } catch (Throwable ignored) {
            // 同步失败只影响客户端过滤，不影响服务端已经算出来的结果
        }
    }

    /** 上一次广播的辐射源坐标与时刻。 */
    private static List<Vec3> LAST_CENTERS = List.of();
    private static long LAST_BROADCAST = -1L;

    /** 服务器停掉时清表。 */
    public static void clear() {
        LAST_REPORT.clear();
        DROPPED.clear();
        LAST_CENTERS = List.of();
        LAST_BROADCAST = -1L;
    }
}

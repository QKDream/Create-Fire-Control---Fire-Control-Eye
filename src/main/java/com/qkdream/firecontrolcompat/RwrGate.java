package com.qkdream.firecontrolcompat;

import com.hooya.stabilizedturret.content.controller.ControllerTracker;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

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

    /** 判据间隔（tick）。 */
    private static final int PERIOD = 20;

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
                if (last != null && now - last < PERIOD) {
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

    /** 服务器停掉时清表。 */
    public static void clear() {
        LAST_REPORT.clear();
        DROPPED.clear();
    }
}

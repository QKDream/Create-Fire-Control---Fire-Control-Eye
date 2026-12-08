package com.qkdream.firecontrolcompat.esm;

import com.qkdream.firecontrolcompat.FireControlCompat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * 全屏带阻塞干扰（3.4）—— <b>只做"干扰锁定"</b>，不再注入任何假目标。
 *
 * <p>开启后，处于 {@link #RADIUS} 内的雷达计算机锁不上目标：
 * {@code ControllerRadarScanMixin} 每次扫描清空上游三个锁定字段，
 * {@code ControllerFireAaMixin.adoptNearestContact} 在本状态下直接跳过。</p>
 *
 * <p>信号<b>保持</b>：按住即开、松手即关；{@link #toggle} 供翻转式输入使用。</p>
 */
public final class EsmBarrage {

    /** 干扰覆盖半径，格。 */
    public static final double RADIUS = 2000.0D;

    /** 谁在按着（玩家 UUID → 来源通道）。 */
    private static final Map<UUID, String> HOLDERS = new ConcurrentHashMap<>();

    /** 活动的干扰源（玩家 UUID → 按下时的位置）。 */
    private static final Map<UUID, BlockPos> SOURCES = new ConcurrentHashMap<>();

    /** 当前生效的通道名（多个源时取第一个，日志用）。 */
    public static String signal() {
        try {
            for (String value : HOLDERS.values()) {
                if (value != null) {
                    return value;
                }
            }
        } catch (Throwable ignored) {
            // 读不到就当没有
        }
        return "-";
    }

    /** 上一次松手后剩下的源数量（日志用）。 */
    private static int cleaned;

    private EsmBarrage() {
    }

    /** 是否有人在阻塞。 */
    public static boolean active() {
        return !HOLDERS.isEmpty();
    }

    /** 活动干扰源数量（日志用）。 */
    public static int radarCount(Level level) {
        return SOURCES.size();
    }

    /** 兼容旧调用点：现在没有假目标可收，保留空实现。 */
    public static void sweep(Level level) {
        // 无假目标可收；保留方法避免外部调用点编译失败。
    }

    /** 上一次松手后剩下的源数量（日志用）。 */
    public static int cleaned() {
        return cleaned;
    }

    /** 按住：把这个玩家记为一个干扰源。 */
    public static boolean hold(ServerPlayer player, String signal) {
        try {
            if (player == null) {
                return false;
            }
            String source = signal == null || signal.isBlank() ? "unknown" : signal;
            String previous = HOLDERS.put(player.getUUID(), source);
            try {
                SOURCES.put(player.getUUID(), player.blockPosition().immutable());
            } catch (Throwable ignored) {
                // 记不住位置只是让抑制范围退化
            }
            if (previous == null) {
                FireControlCompat.LOGGER.info("esm: barrage state=on via={} sources={}",
                        source, SOURCES.size());
                return true;
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 松手：移除这个源。 */
    public static void release(ServerPlayer player) {
        try {
            if (player == null) {
                return;
            }
            SOURCES.remove(player.getUUID());
            if (HOLDERS.remove(player.getUUID()) == null) {
                return;
            }
            cleaned = SOURCES.size();
            FireControlCompat.LOGGER.info("esm: barrage state=off remaining={} cleaned={}",
                    HOLDERS.size(), cleaned);
        } catch (Throwable ignored) {
            // 松手失败不影响其它逻辑
        }
    }

    /** 翻转：一次开、再一次关。 */
    public static boolean toggle(ServerPlayer player, String signal) {
        try {
            if (player == null) {
                return false;
            }
            if (HOLDERS.containsKey(player.getUUID())) {
                release(player);
                FireControlCompat.LOGGER.info("esm: barrage toggle state=off via={}",
                        signal == null || signal.isBlank() ? "none" : signal);
                return false;
            }
            boolean started = hold(player, signal);
            FireControlCompat.LOGGER.info("esm: barrage toggle state={} via={} started={}",
                    started ? "on" : "off",
                    signal == null || signal.isBlank() ? "none" : signal, started);
            return started;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 这台控制器是否正被阻塞压着（活动 且 到任一源 ≤ RADIUS）。 */
    public static boolean isSuppressing(Level level, BlockPos controllerPos) {
        try {
            if (!active() || controllerPos == null) {
                return false;
            }
            double limit = RADIUS * RADIUS;
            for (BlockPos source : SOURCES.values()) {
                if (source != null && source.distSqr(controllerPos) <= limit) {
                    return true;
                }
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }
}

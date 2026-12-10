package com.qkdream.firecontrolcompat.esm;

import com.qkdream.firecontrolcompat.FireControlCompat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 全屏带阻塞干扰：<b>切换式</b> —— 按一下开、再按一下关，<b>没有时限、没有冷却</b>。
 *
 * <p>状态跟<b>控制器</b>绑（按控制器坐标记，不按玩家）：离开座位/换机不会把它清掉，
 * 与 ECM 的 latch 语义一致（按下沿翻转，松手不变）。</p>
 *
 * <h2>效果（三层）</h2>
 * <ol>
 *   <li><b>屏蔽接触</b>：{@link #isSuppressing} 为真时，{@code ControllerRadarScanMixin} 在写回前
 *       直接交空表 —— 2000 格内<b>所有</b>雷达（含友军与自己的）都不产生接触；</li>
 *   <li>清上游三个锁定字段（扫描 HEAD）；</li>
 *   <li>{@code ControllerFireAaMixin} 在阻塞期间禁止 AA 采纳目标。</li>
 * </ol>
 *
 * <p>距离用 {@code SubLevelPositions.worldCenter} 投影后的世界坐标比较。</p>
 */
public final class EsmBarrage {

    /** 干扰覆盖半径，格。 */
    public static final double RADIUS = 2000.0D;

    /** 一个阻塞源（按控制器坐标索引）。 */
    private record State(BlockPos at, Vec3 centre, boolean on, String via) {
    }

    /** 控制器坐标（优先）或玩家 UUID 字符串 → 状态。 */
    private static final Map<String, State> STATES = new ConcurrentHashMap<>();

    private static int cleaned;

    private EsmBarrage() {
    }

    private static String keyOf(BlockPos at, ServerPlayer player) {
        if (at != null) {
            return "c:" + at.asLong();
        }
        return player == null ? "unknown" : "p:" + player.getUUID();
    }

    /** 当前生效的通道名（多个源时取第一个，日志用）。 */
    public static String signal() {
        for (State state : STATES.values()) {
            if (state != null && state.on()) {
                return state.via();
            }
        }
        return "-";
    }

    /** 是否有任何阻塞在生效。 */
    public static boolean active() {
        for (State state : STATES.values()) {
            if (state != null && state.on()) {
                return true;
            }
        }
        return false;
    }

    public static int activeCount() {
        int count = 0;
        for (State state : STATES.values()) {
            if (state != null && state.on()) {
                count++;
            }
        }
        return count;
    }

    /** 兼容旧 API。 */
    public static int radarCount(Level level) {
        return activeCount();
    }

    /** 兼容旧 API。 */
    public static int cleaned() {
        return cleaned;
    }

    /** 兼容旧 API。 */
    public static void sweep(Level level) {
        // latch 模式没有假目标要收
    }

    /**
     * 翻转一次阻塞：没开就开、开着就关。
     *
     * @param at 触发它的控制器坐标（状态就记在这台上；可空）
     */
    public static boolean toggle(ServerPlayer player, String via, BlockPos at) {
        if (player == null || player.level() == null) {
            return false;
        }
        String key = keyOf(at, player);
        State current = STATES.get(key);
        boolean turnOn = current == null || !current.on();
        Vec3 centre;
        try {
            centre = at == null ? player.position()
                    : com.qkdream.firecontrolcompat.SubLevelPositions
                            .worldCenter(player.level(), at);
        } catch (Throwable ignored) {
            centre = player.position();
        }
        if (centre == null) {
            centre = player.position();
        }
        String channel = via == null || via.isBlank() ? "unknown" : via;
        if (turnOn) {
            STATES.put(key, new State(at, centre, true, channel));
        } else if (at != null || current == null) {
            STATES.put(key, new State(at, centre, false, channel));
        }
        cleaned = activeCount();
        FireControlCompat.LOGGER.info("全屏阻塞：{}（半径 {}）", turnOn ? "已开启" : "已关闭",
                (int) RADIUS);
        FireControlCompat.LOGGER.info("esm: barrage latch controller={} state={} via={}",
                at == null ? "-" : at.toShortString(), turnOn ? "on" : "off", channel);
        return turnOn;
    }

    /** 兼容旧签名。 */
    public static boolean toggle(ServerPlayer player, String via) {
        return toggle(player, via, null);
    }

    /** 兼容旧 API：按住即"开"。 */
    public static boolean hold(ServerPlayer player, String via) {
        if (player == null) {
            return false;
        }
        String key = keyOf(null, player);
        State current = STATES.get(key);
        if (current != null && current.on()) {
            return false;
        }
        STATES.put(key, new State(null, player.position(), true,
                via == null || via.isBlank() ? "unknown" : via));
        cleaned = activeCount();
        FireControlCompat.LOGGER.info("esm: barrage latch controller={} state=on via={}",
                "-", via == null || via.isBlank() ? "unknown" : via);
        return true;
    }

    /** 兼容旧 API：关掉这个玩家的阻塞。 */
    public static void release(ServerPlayer player) {
        if (player == null) {
            return;
        }
        String key = keyOf(null, player);
        State current = STATES.get(key);
        if (current == null || !current.on()) {
            return;
        }
        STATES.put(key, new State(null, current.centre(), false, "released"));
        cleaned = activeCount();
        FireControlCompat.LOGGER.info("esm: barrage latch controller={} state=off via=released",
                "-");
    }

    /** 兼容旧 API：latch 模式没有自动到期。 */
    public static void tick(Level level) {
        // 无到期、无冷却
    }

    /**
     * 这台雷达现在是否被阻塞压制（2000 格内、世界坐标投影后比较）。
     */
    public static boolean isSuppressing(Level level, BlockPos controllerPos) {
        try {
            if (level == null || controllerPos == null) {
                return false;
            }
            Vec3 at = com.qkdream.firecontrolcompat.SubLevelPositions
                    .worldCenter(level, controllerPos);
            if (at == null) {
                return false;
            }
            double limit = RADIUS * RADIUS;
            for (State state : STATES.values()) {
                if (state == null || !state.on() || state.centre() == null) {
                    continue;
                }
                if (state.centre().distanceToSqr(at) <= limit) {
                    return true;
                }
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 服务器停止时清空。 */
    public static void clear() {
        STATES.clear();
        cleaned = 0;
    }
}
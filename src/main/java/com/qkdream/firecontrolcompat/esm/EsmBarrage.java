package com.qkdream.firecontrolcompat.esm;

import com.qkdream.firecontrolcompat.FireControlCompat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 全屏带阻塞干扰：<b>触发一次进入持续状态</b>（不再"按住即持续"）。
 *
 * <h2>效果（三层，缺一不可）</h2>
 * <ol>
 *   <li><b>屏蔽接触</b>：{@link #isSuppressing} 为真时，{@code ControllerRadarScanMixin} 在写回前把
 *       接触表整个清空 —— 2000 格内<b>所有</b>雷达（含友军、含自己）都不产生接触；</li>
 *   <li><b>清锁定字段</b>：同一 mixin 在扫描 HEAD 清空上游三个锁定字段；</li>
 *   <li><b>禁止 AA 采纳</b>：{@code ControllerFireAaMixin} 在阻塞期间让 {@code adoptNearestContact}
 *       返回 null。</li>
 * </ol>
 *
 * <h2>时长与冷却</h2>
 *
 * <p>持续 {@link #ACTIVE_TICKS}（200 tick = 10 s），冷却 {@link #COOLDOWN_TICKS}（600 tick = 30 s），
 * 按玩家计。距离用 {@code SubLevelPositions.worldCenter} 投影后的<b>世界坐标</b>比较，子层不会算错。</p>
 */
public final class EsmBarrage {

    /** 干扰覆盖半径，格。 */
    public static final double RADIUS = 2000.0D;

    /** 一次阻塞持续多少 tick（10 秒）。 */
    public static final int ACTIVE_TICKS = 200;

    /** 一次阻塞之后冷却多少 tick（30 秒）。 */
    public static final int COOLDOWN_TICKS = 600;

    /** 一个正在生效的阻塞源。 */
    private record State(UUID owner, Vec3 centre, BlockPos at, long until, long cooldownUntil,
            long untilMillis, String via) {
    }

    /** 到期判据只打一次。 */
    private static final java.util.Set<UUID> EXPIRY_LOGGED =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** 按玩家 UUID 索引（同一玩家重复触发只会刷新）。 */
    private static final Map<UUID, State> STATES = new ConcurrentHashMap<>();

    /** 上一次松手后剩下的源数量（旧 API，保留）。 */
    private static int cleaned;

    private EsmBarrage() {
    }

    /** 当前生效的通道名（多个源时取第一个，日志用）。 */
    public static String signal() {
        long now = System.currentTimeMillis();
        for (State state : STATES.values()) {
            if (state != null) {
                return state.via();
            }
        }
        return "-";
    }

    /** 是否有人在阻塞。 */
    public static boolean active() {
        long now = System.currentTimeMillis();
        for (State state : STATES.values()) {
            if (state != null && state.untilMillis() > now) {
                return true;
            }
        }
        return false;
    }

    /** 活动干扰源数量（日志用）。 */
    public static int radarCount(Level level) {
        return activeCount();
    }

    /** 上一次松手后剩下的源数量（日志用）。 */
    public static int cleaned() {
        return cleaned;
    }

    /** 兼容旧调用点：现在没有假目标可收，保留空实现。 */
    public static void sweep(Level level) {
        // 无假目标可收
    }

    /** 当前活动源数量。 */
    public static int activeCount() {
        long now = System.currentTimeMillis();
        int count = 0;
        for (State state : STATES.values()) {
            if (state != null && state.untilMillis() > now) {
                count++;
            }
        }
        return count;
    }

    /**
     * 触发/放下一次阻塞（翻转语义：没在阻塞就开、正在阻塞就关）。
     *
     * @param at 触发它的控制器坐标（判据用，可空）
     */
    public static boolean toggle(ServerPlayer player, String signal, BlockPos at) {
        if (player == null || player.level() == null) {
            return false;
        }
        long now = player.level().getGameTime();
        State current = STATES.get(player.getUUID());
        if (current != null && current.until() > now) {
            release(player, "released");
            return false;
        }
        return activate(player, signal, at);
    }

    /** 兼容旧签名。 */
    public static boolean toggle(ServerPlayer player, String signal) {
        return toggle(player, signal, null);
    }

    /**
     * 开一次阻塞：写入持续窗口与冷却，并留判据。
     *
     * @return {@code true} 表示真的开了
     */
    public static boolean activate(ServerPlayer player, String signal, BlockPos at) {
        try {
            if (player == null || player.level() == null) {
                return false;
            }
            Level level = player.level();
            long now = level.getGameTime();
            State current = STATES.get(player.getUUID());
            if (current != null && current.cooldownUntil() > now && current.until() <= now) {
                FireControlCompat.LOGGER.info(
                        "esm: barrage block reason=cooldown left={}t controller={}",
                        current.cooldownUntil() - now, posOf(at));
                return false;
            }
            Vec3 centre = com.qkdream.firecontrolcompat.SubLevelPositions
                    .worldCenter(level, player.blockPosition());
            if (centre == null) {
                centre = player.position();
            }
            State state = new State(player.getUUID(), centre, at, now + ACTIVE_TICKS,
                    now + ACTIVE_TICKS + COOLDOWN_TICKS,
                    System.currentTimeMillis() + ACTIVE_TICKS * 50L,
                    signal == null || signal.isBlank() ? "unknown" : signal);
            STATES.put(player.getUUID(), state);
            FireControlCompat.LOGGER.info(
                    "esm: barrage on controller={} radius={} masked={} radars ticks={}",
                    posOf(at), (int) RADIUS, maskedRadars(level, centre), ACTIVE_TICKS);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 兼容旧 API：按住即"开一次"（现在只负责开）。 */
    public static boolean hold(ServerPlayer player, String signal) {
        if (player == null) {
            return false;
        }
        long now = player.level() == null ? 0L : player.level().getGameTime();
        State current = STATES.get(player.getUUID());
        if (current != null && current.until() > now) {
            return false;
        }
        return activate(player, signal, current == null ? null : current.at());
    }

    /** 解除（判据里 reason=released）。 */
    public static void release(ServerPlayer player) {
        release(player, "released");
    }

    private static void release(ServerPlayer player, String reason) {
        try {
            if (player == null) {
                return;
            }
            State removed = STATES.remove(player.getUUID());
            if (removed == null) {
                return;
            }
            cleaned = STATES.size();
            FireControlCompat.LOGGER.info("esm: barrage off controller={} reason={}",
                    posOf(removed.at()), reason);
        } catch (Throwable ignored) {
            // 松手失败不影响其它逻辑
        }
    }

    /** 每 tick 调一次：到期就把状态撤掉并留 `reason=expired`。 */
    public static void tick(Level level) {
        try {
            if (level == null || level.isClientSide) {
                return;
            }
            long now = level.getGameTime();
            for (Map.Entry<UUID, State> entry : STATES.entrySet()) {
                State state = entry.getValue();
                if (state == null || state.until() > now) {
                    continue;
                }
                // 到期的源保留到冷却结束（冷却信息在 state 里），"到期"判据只打一次。
                if (EXPIRY_LOGGED.add(entry.getKey())) {
                    FireControlCompat.LOGGER.info("esm: barrage off controller={} reason=expired",
                            posOf(state.at()));
                }
                if (state.cooldownUntil() <= now) {
                    STATES.remove(entry.getKey());
                    EXPIRY_LOGGED.remove(entry.getKey());
                }
            }
        } catch (Throwable ignored) {
            // 到期清理失败不影响判定
        }
    }

    /**
     * 这台雷达现在是否被阻塞压制。
     *
     * <p>距离按<b>世界坐标</b>：{@code SubLevelPositions.worldCenter} 投影之后再比 2000 格。</p>
     */
    public static boolean isSuppressing(Level level, BlockPos controllerPos) {
        try {
            if (level == null || controllerPos == null) {
                return false;
            }
            long now = level.getGameTime();
            Vec3 at = com.qkdream.firecontrolcompat.SubLevelPositions
                    .worldCenter(level, controllerPos);
            if (at == null) {
                return false;
            }
            double limit = RADIUS * RADIUS;
            for (State state : STATES.values()) {
                if (state == null || state.until() <= now || state.centre() == null) {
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

    /** 半径内有几台已加载雷达（判据用）。 */
    private static int maskedRadars(Level level, Vec3 centre) {
        int count = 0;
        try {
            double limit = RADIUS * RADIUS;
            for (var controller : com.hooya.stabilizedturret.content.controller.ControllerTracker
                    .loadedControllers()) {
                if (controller == null || controller.isRemoved() || controller.getLevel() == null) {
                    continue;
                }
                Vec3 at = com.qkdream.firecontrolcompat.SubLevelPositions
                        .worldCenter(controller.getLevel(), controller.getBlockPos());
                if (at != null && at.distanceToSqr(centre) <= limit) {
                    count++;
                }
            }
        } catch (Throwable ignored) {
            return count;
        }
        return count;
    }

    /** 服务器停止时清空。 */
    public static void clear() {
        STATES.clear();
        EXPIRY_LOGGED.clear();
        cleaned = 0;
    }

    private static String posOf(BlockPos pos) {
        return pos == null ? "-" : pos.toShortString();
    }

}
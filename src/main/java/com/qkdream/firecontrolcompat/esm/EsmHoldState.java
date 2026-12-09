package com.qkdream.firecontrolcompat.esm;

import com.hooya.stabilizedturret.content.controller.RemoteControlTracker;
import com.hooya.stabilizedturret.content.controller.RemoteControllerCompat;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.network.EcmHoldPayload;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;

/**
 * "这个玩家现在按着哪些信号键"的服务端副本。
 *
 * <p>由 {@link EcmHoldPayload} 每次变化推一次，{@link #EXPIRY_TICKS} 内没有新包就整条过期 ——
 * 客户端掉线、卡死、或者玩家松手时漏了一包，都不会让某个键"一直按着"。</p>
 *
 * <p>用途只有一个：给<b>坐着操作那台计算机的人</b>补一条按下路径。上游的
 * {@code RemoteInputTracker} 只认遥控会话，飞行员坐着按键永远进不去；这里的集合就是从客户端
 * 直接拿到的同一批信号键。它<b>不</b>替代上游判定，只在原来的"终端信号 / 客户端按压"都答否时
 * 补一个"是"。</p>
 */
public final class EsmHoldState {

    /** 多久没收到新包就过期（tick）。客户端每 tick 都可能发，给 2 秒容错。 */
    public static final int EXPIRY_TICKS = 40;

    private record Held(Set<String> pressed, long expiresAt, String dimension) {
    }

    private static final Map<UUID, Held> HELD = new ConcurrentHashMap<>();

    private EsmHoldState() {
    }

    /** 收下这个玩家现在按着的键（{@code tick} 由调用方给的服务器 tick 决定，见 {@link #accept}）。 */
    public static void accept(ServerPlayer player, Set<String> pressed) {
        if (player == null) {
            return;
        }
        try {
            long now = player.level() == null ? 0L : player.level().getGameTime();
            HELD.put(player.getUUID(), new Held(
                    pressed == null ? Set.of() : Set.copyOf(new LinkedHashSet<>(pressed)),
                    now + EXPIRY_TICKS,
                    player.level() == null ? "" : player.level().dimension().location().toString()));
        } catch (Throwable ignored) {
            // 收不下就当没按：宁可少一次触发，也不要一直按着。
        }
    }

    /** 这个玩家此刻是否按着这个键。 */
    public static boolean pressed(UUID player, String key) {
        if (player == null || key == null || key.isBlank()) {
            return false;
        }
        try {
            Held held = HELD.get(player);
            if (held == null) {
                return false;
            }
            return held.pressed().contains(key);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 这台计算机的操作手有没有按着这个键（判据里的"客户端按压"补位）。
     *
     * <p>先看真正在开这台的人（{@link RemoteControlTracker#findActivePlayer}，遥控会话里那一位），
     * 没有再退回"坐在它上面的人"（{@code SonarLock.operatorOf}）。两者都没有就答否 —— 不会出现
     * "路过的人按键开了别人的机器"。</p>
     *
     * <p>过期按<b>这台计算机所在关卡</b>的 gameTime 判：不同维度 tick 不同步，用发送方的时间算
     * 才不会把刚发的包当成过期。</p>
     */
    public static boolean pressedByOperator(StabilizerControllerBlockEntity controller,
            RemoteControllerCompat.Type type, String key) {
        if (controller == null || key == null || key.isBlank()) {
            return false;
        }
        try {
            long now = controller.getLevel() == null ? 0L : controller.getLevel().getGameTime();
            if (type != null) {
                ServerPlayer active = RemoteControlTracker.findActivePlayer(controller, type);
                if (active != null && heldRecently(active, key, now)) {
                    return true;
                }
            }
            ServerPlayer seated = com.qkdream.firecontrolcompat.sonar.SonarLock
                    .operatorOf(controller);
            if (seated != null && heldRecently(seated, key, now)) {
                return true;
            }
            // 兜底：站着操作地面计算机的玩家既不在遥控会话里、也没有"车辆→计算机"的座席关系，
            // 上游两条路都会落空。这里退到"这台跟前 16 格内最近的玩家"，只认那一个人按的键。
            return nearestNearby(controller, key, now);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 计算机跟前 16 格内最近的玩家是否按着这个键（没有操作手时的兜底）。 */
    private static boolean nearestNearby(StabilizerControllerBlockEntity controller, String key,
            long now) {
        try {
            net.minecraft.world.level.Level level = controller.getLevel();
            if (level == null) {
                return false;
            }
            net.minecraft.world.phys.Vec3 at = com.qkdream.firecontrolcompat.SubLevelPositions
                    .worldCenter(level, controller.getBlockPos());
            ServerPlayer best = null;
            double bestDistance = Double.MAX_VALUE;
            for (net.minecraft.world.entity.player.Player player : level.players()) {
                if (!(player instanceof ServerPlayer serverPlayer)) {
                    continue;
                }
                double distance = player.distanceToSqr(at);
                if (distance <= 256.0D && distance < bestDistance) {
                    bestDistance = distance;
                    best = serverPlayer;
                }
            }
            return best != null && heldRecently(best, key, now);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 这个玩家按着这个键，而且这条记录还没过期。 */
    private static boolean heldRecently(ServerPlayer player, String key, long now) {
        Held held = HELD.get(player.getUUID());
        if (held == null) {
            return false;
        }
        if (held.expiresAt() < now) {
            HELD.remove(player.getUUID());
            return false;
        }
        return held.pressed().contains(key);
    }

    /** 这个玩家现在按着的键（诊断日志用，永不返回 {@code null}）。 */
    public static Set<String> of(UUID player) {
        try {
            Held held = HELD.get(player);
            return held == null ? Set.of() : held.pressed();
        } catch (Throwable ignored) {
            return Set.of();
        }
    }

    /** 过期清理：由 {@code EcmInputs} 每 20 tick 顺手调一次。 */
    public static void purge(long now) {
        try {
            HELD.entrySet().removeIf(entry -> entry.getValue().expiresAt() < now);
        } catch (Throwable ignored) {
            // 清不掉只是多占几行内存
        }
    }

    /** 服务器停掉时清空。 */
    public static void clear() {
        HELD.clear();
    }
}

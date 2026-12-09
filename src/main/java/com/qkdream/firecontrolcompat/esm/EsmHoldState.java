package com.qkdream.firecontrolcompat.esm;

import com.hooya.stabilizedturret.content.controller.RemoteControlTracker;
import com.hooya.stabilizedturret.content.controller.RemoteControllerCompat;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.FireControlCompat;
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
 * <p>由 {@link EcmHoldPayload} 每次变化推一次，并且<b>按住时客户端每 10 tick 补发一次</b>；
 * 这里 {@link #EXPIRY_TICKS} tick 没收到新包才整条过期。客户端掉线/卡死不会让某个键"一直按着"，
 * 而"一直按住"本身也不会被误判成松手（上一版 40 tick 过期 + 只在变化时发送，就是玩家说的
 * "ECM 开了不持续"）。</p>
 *
 * <p>用途只有一个：给<b>坐着/站着操作那台计算机的人</b>补一条按下路径。上游的
 * {@code RemoteInputTracker} 只认遥控会话，飞行/站着按键永远进不去。</p>
 */
public final class EsmHoldState {

    /** 多久没收到新包就过期（tick）。客户端每 10 tick 补发一次，给足 10 秒容错。 */
    public static final int EXPIRY_TICKS = 200;

    /** 判据限频（每处 200 tick 一行，或内容一变立刻一行）。 */
    private static final int LOG_TICKS = 200;

    /** 判据上一次的内容签名：变了才立刻打，不变就等 {@link #LOG_TICKS}。 */
    private static final Map<Object, String> LOG_SIG = new ConcurrentHashMap<>();

    private record Held(Set<String> pressed, long acceptedAt, long expiresAt, String dimension) {
    }

    private static final Map<UUID, Held> HELD = new ConcurrentHashMap<>();

    /** 判据限频：owner 与 keep 各一张。 */
    private static final Map<Object, Long> LOGGED_AT = new ConcurrentHashMap<>();

    private EsmHoldState() {
    }

    /** 收下这个玩家现在按着的键。 */
    public static void accept(ServerPlayer player, Set<String> pressed) {
        if (player == null) {
            return;
        }
        try {
            long now = player.level() == null ? 0L : player.level().getGameTime();
            Set<String> copy = pressed == null ? Set.of() : Set.copyOf(new LinkedHashSet<>(pressed));
            Held previous = HELD.get(player.getUUID());
            HELD.put(player.getUUID(), new Held(copy, now, now + EXPIRY_TICKS,
                    player.level() == null ? "" : player.level().dimension().location().toString()));
            // 判据：只在集合真的变了时打（客户端 10 tick 补发的是同一份集合，不能每次都写一行）。
            if (previous != null && previous.pressed().equals(copy)) {
                return;
            }
            FireControlCompat.LOGGER.info("ecm: hold recv player={} pressed={} count={}",
                    shortId(player.getUUID()), copy, copy.size());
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
            return held != null && held.pressed().contains(key);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 命中的操作手。 */
    public record Owner(ServerPlayer player, String via) {
    }

    /**
     * 这台计算机的操作手是谁，走哪一级认出来的。
     *
     * <p>三级：遥控会话（{@code session}）→ 座席（{@code seat}）→ 跟前 16 格内最近玩家
     * （{@code near}）。三级都没有就是 {@code none}。</p>
     */
    public static Owner owner(StabilizerControllerBlockEntity controller,
            RemoteControllerCompat.Type type) {
        if (controller == null) {
            return new Owner(null, "none");
        }
        try {
            if (type != null) {
                ServerPlayer active = RemoteControlTracker.findActivePlayer(controller, type);
                if (active != null) {
                    return new Owner(active, "session");
                }
            }
            ServerPlayer seated = com.qkdream.firecontrolcompat.sonar.SonarLock
                    .operatorOf(controller);
            if (seated != null) {
                return new Owner(seated, "seat");
            }
            return new Owner(nearestNearby(controller), "near");
        } catch (Throwable ignored) {
            return new Owner(null, "none");
        }
    }

    /**
     * 判据（每台 20 tick 一行）：这台计算机现在被谁操作、走哪一级认出来的、他按着什么。
     *
     * <p>会话那一级把三类遥控器都试一遍，所以这条日志能直接回答"为什么没认到人"。</p>
     */
    public static void logOwner(StabilizerControllerBlockEntity controller) {
        try {
            if (controller == null) {
                return;
            }
            long now = controller.getLevel() == null ? 0L
                    : controller.getLevel().getGameTime();
            Object key = controller;
            Owner owner = null;
            for (RemoteControllerCompat.Type type : new RemoteControllerCompat.Type[] {
                    RemoteControllerCompat.Type.NORMAL, RemoteControllerCompat.Type.ADVANCED,
                    RemoteControllerCompat.Type.WIRELESS}) {
                owner = owner(controller, type);
                if (owner.player() != null) {
                    break;
                }
            }
            Set<String> pressed = owner != null && owner.player() != null
                    ? of(owner.player().getUUID()) : Set.of();
            String via = owner == null ? "none" : owner.via();
            String player = owner == null || owner.player() == null ? "-"
                    : shortId(owner.player().getUUID());
            String signature = via + "|" + player + "|" + pressed;
            Long last = LOGGED_AT.get(key);
            boolean same = signature.equals(LOG_SIG.get(key));
            if (same && last != null && now - last < LOG_TICKS) {
                return;
            }
            LOGGED_AT.put(key, now);
            LOG_SIG.put(key, signature);
            FireControlCompat.LOGGER.info(
                    "ecm: hold owner controller={} via={} player={} pressed={}",
                    controller.getBlockPos().toShortString(), via, player, pressed);
        } catch (Throwable ignored) {
            // 一行判据不值得打断求值
        }
    }

    /**
     * 这台计算机的操作手有没有按着这个键（判据里的"客户端按压"补位）。
     *
     * <p>过期按<b>这台计算机所在关卡</b>的 gameTime 判：不同维度 tick 不同步。</p>
     */
    public static boolean pressedByOperator(StabilizerControllerBlockEntity controller,
            RemoteControllerCompat.Type type, String key) {
        if (controller == null || key == null || key.isBlank()) {
            return false;
        }
        long started = com.qkdream.firecontrolcompat.PerfProbe.ESM_HOLD.begin();
        try {
            Owner owner = owner(controller, type);
            if (owner.player() == null) {
                return false;
            }
            long now = controller.getLevel() == null ? 0L : controller.getLevel().getGameTime();
            if (!heldRecently(owner.player(), key, now)) {
                return false;
            }
            logKeep(controller, owner, now);
            return true;
        } catch (Throwable ignored) {
            return false;
        } finally {
            com.qkdream.firecontrolcompat.PerfProbe.ESM_HOLD.record(started);
        }
    }

    /** 判据：按住被认下来了，并且记录还很新（200 tick 一行，或 via 变了立刻一行）。 */
    private static void logKeep(StabilizerControllerBlockEntity controller, Owner owner, long now) {
        try {
            Object key = "keep:" + controller.getBlockPos().asLong();
            String signature = owner.via() + "|" + shortId(owner.player().getUUID());
            Long last = LOGGED_AT.get(key);
            boolean same = signature.equals(LOG_SIG.get(key));
            if (same && last != null && now - last < LOG_TICKS) {
                return;
            }
            LOGGED_AT.put(key, now);
            LOG_SIG.put(key, signature);
            UUID id = owner.player().getUUID();
            Held held = HELD.get(id);
            long age = held == null ? -1L : Math.max(0L, now - held.acceptedAt());
            FireControlCompat.LOGGER.info("ecm: hold keep controller={} via={} age={} ticks",
                    controller.getBlockPos().toShortString(), owner.via(), age);
        } catch (Throwable ignored) {
            // 一行判据不影响触发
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

    /** 计算机跟前 16 格内最近的玩家（站着操作地面计算机的兜底）。 */
    private static ServerPlayer nearestNearby(StabilizerControllerBlockEntity controller) {
        try {
            net.minecraft.world.level.Level level = controller.getLevel();
            if (level == null) {
                return null;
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
            return best;
        } catch (Throwable ignored) {
            return null;
        }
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

    /** 过期清理。 */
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
        LOGGED_AT.clear();
        LOG_SIG.clear();
    }

    private static String shortId(UUID id) {
        return id == null ? "-" : id.toString().substring(0, 8);
    }
}

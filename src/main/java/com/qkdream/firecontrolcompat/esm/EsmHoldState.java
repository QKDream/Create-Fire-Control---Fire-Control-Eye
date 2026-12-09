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
 * "这个玩家现在按着哪些键"的服务端副本，<b>两套名字分开存</b>。
 *
 * <p>客户端每 10 tick 补发一次（{@link EcmHoldPayload}），所以这里用<b>墙钟毫秒</b>判过期 ——
 * 上一版用"关卡 gameTime"，玩家与控制器不在同一个 level（子层/跨维度）时会立刻判过期，
 * 表现就是"绑了键、按下去没反应"。</p>
 *
 * <p>两套名字：</p>
 * <ul>
 *   <li>{@code pressed} —— 上游键位表（{@code keyUp}/{@code buttonA}），线控普通/高级用；</li>
 *   <li>{@code raw} —— 原始键盘扫描（{@code key_82}），全键盘槽用（设置页存的就是这个名字）。</li>
 * </ul>
 */
public final class EsmHoldState {

    /** 多久没收到新包就过期（毫秒）。客户端每 10 tick（约 0.5 s）补发一次。 */
    public static final long EXPIRY_MS = 8000L;

    /** 判据限频（毫秒）。 */
    private static final long LOG_MS = 10_000L;

    private record Held(Set<String> pressed, Set<String> raw, long acceptedAtMillis,
            String dimension) {
    }

    private static final Map<UUID, Held> HELD = new ConcurrentHashMap<>();

    /** 判据限频与签名（owner / keep 各一份）。 */
    private static final Map<Object, Long> LOGGED_AT = new ConcurrentHashMap<>();
    private static final Map<Object, String> LOG_SIG = new ConcurrentHashMap<>();

    private EsmHoldState() {
    }

    /** 收下这个玩家现在按着的两套键。 */
    public static void accept(ServerPlayer player, Set<String> pressed, Set<String> raw) {
        if (player == null) {
            return;
        }
        try {
            Set<String> a = pressed == null ? Set.of() : Set.copyOf(new LinkedHashSet<>(pressed));
            Set<String> b = raw == null ? Set.of() : Set.copyOf(new LinkedHashSet<>(raw));
            Held previous = HELD.get(player.getUUID());
            HELD.put(player.getUUID(), new Held(a, b, System.currentTimeMillis(),
                    player.level() == null ? "" : player.level().dimension().location().toString()));
            // 判据：只在两套集合真的变了时打（10 tick 补发的是同一份，不该每次都写一行）。
            if (previous != null && previous.pressed().equals(a) && previous.raw().equals(b)) {
                return;
            }
            FireControlCompat.LOGGER.info(
                    "ecm: hold recv player={} pressed={} raw={} count={}",
                    shortId(player.getUUID()), a, b, a.size() + b.size());
        } catch (Throwable ignored) {
            // 收不下就当没按：宁可少一次触发，也不要一直按着。
        }
    }

    /** 这个玩家此刻是否按着这个键（两套名字都算）。 */
    public static boolean pressed(UUID player, String key) {
        return pressedVia(player, key) != null;
    }

    /** 命中来源：{@code raw} / {@code signal}，没按着就是 {@code null}。 */
    private static String pressedVia(UUID player, String key) {
        if (player == null || key == null || key.isBlank()) {
            return null;
        }
        try {
            Held held = HELD.get(player);
            if (held == null || System.currentTimeMillis() - held.acceptedAtMillis() > EXPIRY_MS) {
                if (held != null) {
                    HELD.remove(player);
                }
                return null;
            }
            if (held.raw().contains(key)) {
                return "raw";
            }
            return held.pressed().contains(key) ? "signal" : null;
        } catch (Throwable ignored) {
            return null;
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

    /** 判据（每台 10 秒一行，或内容变化立刻一行）：谁在操作、按着什么。 */
    public static void logOwner(StabilizerControllerBlockEntity controller) {
        try {
            if (controller == null) {
                return;
            }
            long now = System.currentTimeMillis();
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
            long age = owner != null && owner.player() != null
                    ? snapshot(owner.player().getUUID()).ageMs() : -1L;
            String via = owner == null ? "none" : owner.via();
            String player = owner == null || owner.player() == null ? "-"
                    : shortId(owner.player().getUUID());
            String signature = via + "|" + player + "|" + pressed;
            Long last = LOGGED_AT.get(key);
            boolean same = signature.equals(LOG_SIG.get(key));
            if (same && last != null && now - last < LOG_MS) {
                return;
            }
            LOGGED_AT.put(key, now);
            LOG_SIG.put(key, signature);
            FireControlCompat.LOGGER.info(
                    "ecm: hold owner controller={} via={} player={} age={}ms pressed={}",
                    controller.getBlockPos().toShortString(), via, player, age, pressed);
        } catch (Throwable ignored) {
            // 一行判据不值得打断求值
        }
    }

    /**
     * 这台计算机的操作手有没有按着这个键。
     *
     * @return {@code true} 表示按着（来源见 {@link #pressedVia}）
     */
    public static boolean pressedByOperator(StabilizerControllerBlockEntity controller,
            RemoteControllerCompat.Type type, String key) {
        return pressedViaOperator(controller, type, key) != null;
    }

    /**
     * 同 {@link #pressedByOperator}，但返回命中来源：{@code raw} / {@code signal} / {@code null}。
     *
     * <p><b>逐级试到"真的按着"为止</b>：遥控会话（先本类型、再另外两类）→ 座席 → 跟前 16 格。
     * 之前是"先找到人、再问有没有按"，于是一个**存在但不按键**的会话玩家会把真正按键的那位挡住，
     * 表现就是"hold 有数据、动作用不到"。</p>
     */
    public static String pressedViaOperator(StabilizerControllerBlockEntity controller,
            RemoteControllerCompat.Type type, String key) {
        if (controller == null || key == null || key.isBlank()) {
            return null;
        }
        long started = com.qkdream.firecontrolcompat.PerfProbe.ESM_HOLD.begin();
        try {
            Owner owner = ownerHolding(controller, type, key);
            if (owner.player() == null) {
                return null;
            }
            String via = pressedVia(owner.player().getUUID(), key);
            if (via != null) {
                logKeep(controller, owner, type);
            }
            return via;
        } catch (Throwable ignored) {
            return null;
        } finally {
            com.qkdream.firecontrolcompat.PerfProbe.ESM_HOLD.record(started);
        }
    }

    /**
     * 依次问四级操作手，返回<b>第一个真的按着这个键</b>的那一位（都不按就是 {@code none}）。
     *
     * <p>顺序：本类型遥控会话 → 其余两类会话（玩家可能用另一种控制器在操作）→ 座席 → 跟前 16 格。</p>
     */
    public static Owner ownerHolding(StabilizerControllerBlockEntity controller,
            RemoteControllerCompat.Type type, String key) {
        if (controller == null) {
            return new Owner(null, "none");
        }
        for (RemoteControllerCompat.Type candidate : new RemoteControllerCompat.Type[] {
                type, RemoteControllerCompat.Type.NORMAL, RemoteControllerCompat.Type.ADVANCED,
                RemoteControllerCompat.Type.WIRELESS}) {
            if (candidate == null) {
                continue;
            }
            try {
                ServerPlayer active = RemoteControlTracker.findActivePlayer(controller, candidate);
                if (active != null && pressedVia(active.getUUID(), key) != null) {
                    return new Owner(active, "session");
                }
            } catch (Throwable ignored) {
                // 这一类会话读不到就试下一级
            }
        }
        try {
            ServerPlayer seated = com.qkdream.firecontrolcompat.sonar.SonarLock
                    .operatorOf(controller);
            if (seated != null && pressedVia(seated.getUUID(), key) != null) {
                return new Owner(seated, "seat");
            }
        } catch (Throwable ignored) {
            // 座席读不到就试最近的人
        }
        try {
            for (ServerPlayer nearby : nearbyPlayers(controller)) {
                if (pressedVia(nearby.getUUID(), key) != null) {
                    return new Owner(nearby, "near");
                }
            }
        } catch (Throwable ignored) {
            // 一个都读不到
        }
        return new Owner(null, "none");
    }

    /**
     * 一份"这个玩家现在按着什么"的快照（诊断用）。
     *
     * @param present  有没有这条记录
     * @param ageMs    距离上一次收到包多久（毫秒；{@code -1} 表示没有记录）
     */
    public record Snapshot(boolean present, Set<String> pressed, Set<String> raw, long ageMs) {
        public static final Snapshot EMPTY = new Snapshot(false, Set.of(), Set.of(), -1L);
    }

    /** 取快照（含 age），给探针判据用：一眼分清"没收到"还是"早过期了"。 */
    public static Snapshot snapshot(UUID player) {
        try {
            Held held = player == null ? null : HELD.get(player);
            if (held == null) {
                return Snapshot.EMPTY;
            }
            return new Snapshot(true, held.pressed(), held.raw(),
                    System.currentTimeMillis() - held.acceptedAtMillis());
        } catch (Throwable ignored) {
            return Snapshot.EMPTY;
        }
    }

    /** 判据：按住被认下来了（10 秒一行，或 via/type 变了立刻一行）。 */
    private static void logKeep(StabilizerControllerBlockEntity controller, Owner owner,
            RemoteControllerCompat.Type type) {
        try {
            long now = System.currentTimeMillis();
            Object key = "keep:" + controller.getBlockPos().asLong();
            String signature = owner.via() + "|" + type + "|" + shortId(owner.player().getUUID());
            Long last = LOGGED_AT.get(key);
            boolean same = signature.equals(LOG_SIG.get(key));
            if (same && last != null && now - last < LOG_MS) {
                return;
            }
            LOGGED_AT.put(key, now);
            LOG_SIG.put(key, signature);
            FireControlCompat.LOGGER.info("ecm: hold keep controller={} via={} type={}",
                    controller.getBlockPos().toShortString(), owner.via(), type);
        } catch (Throwable ignored) {
            // 一行判据不影响触发
        }
    }

    /** 计算机跟前 16 格内的玩家，按距离由近到远。 */
    private static java.util.List<ServerPlayer> nearbyPlayers(
            StabilizerControllerBlockEntity controller) {
        java.util.List<ServerPlayer> out = new java.util.ArrayList<>();
        try {
            net.minecraft.world.level.Level level = controller.getLevel();
            if (level == null) {
                return out;
            }
            net.minecraft.world.phys.Vec3 at = com.qkdream.firecontrolcompat.SubLevelPositions
                    .worldCenter(level, controller.getBlockPos());
            for (net.minecraft.world.entity.player.Player player : level.players()) {
                if (player instanceof ServerPlayer serverPlayer
                        && player.distanceToSqr(at) <= 256.0D) {
                    out.add(serverPlayer);
                }
            }
            out.sort(java.util.Comparator.comparingDouble(
                    player -> player.distanceToSqr(at)));
        } catch (Throwable ignored) {
            // 读不到就当跟前没人
        }
        return out;
    }

    /** 计算机跟前 16 格内最近的玩家（站着操作地面计算机的兜底）。 */
    private static ServerPlayer nearestNearby(StabilizerControllerBlockEntity controller) {
        java.util.List<ServerPlayer> nearby = nearbyPlayers(controller);
        return nearby.isEmpty() ? null : nearby.get(0);
    }

    /** 这个玩家现在按着的键（两套并集，诊断日志用）。 */
    public static Set<String> of(UUID player) {
        try {
            Held held = HELD.get(player);
            if (held == null) {
                return Set.of();
            }
            Set<String> all = new LinkedHashSet<>(held.pressed());
            all.addAll(held.raw());
            return all;
        } catch (Throwable ignored) {
            return Set.of();
        }
    }

    /** 过期清理（毫秒口径）。 */
    public static void purge(long nowMillis) {
        try {
            HELD.entrySet().removeIf(entry ->
                    nowMillis - entry.getValue().acceptedAtMillis() > EXPIRY_MS);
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
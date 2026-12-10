package com.qkdream.firecontrolcompat.esm;

import com.hooya.stabilizedturret.content.controller.RemoteControlTracker;
import com.hooya.stabilizedturret.content.controller.RemoteControllerCompat;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.network.EcmHoldPayload;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;

/**
 * "这个玩家现在按着哪些键"的服务端副本（两套名字分开存）。
 *
 * <h2>为什么自建</h2>
 *
 * <p>上游 {@code RemoteInputTracker} 只有 {@code update(player, …)}（写）与
 * {@code isPressed(controller, type, key)}（按控制器读）——<b>没有</b>"给定玩家返回按键集合"的公开
 * 方法（1.0.5.1 javap 确认）。所以这份按玩家的存储只能由本模组维护。</p>
 *
 * <h2>key 一律是玩家 UUID</h2>
 *
 * <p>写入与查询都用 {@code player.getUUID()}；另有一张<b>按名字</b>的副表，仅用于把
 * "写入方看到一个 UUID、查询方看到另一个"这种症状救回来（两侧名字一定一致）。写入后与每次查询
 * 各留一行证据（{@code ecm: hold store …} / {@code ecm: hold lookup …}），key 对不上时一眼可见。</p>
 *
 * <p>过期用<b>墙钟毫秒</b>：上一版用"关卡 gameTime"，玩家与控制器不在同一 level 时会立刻判过期。</p>
 */
public final class EsmHoldState {

    /** 多久没收到新包就过期（毫秒）。客户端每 10 tick（约 0.5 s）补发一次。 */
    public static final long EXPIRY_MS = 8000L;

    /** 判据限频（毫秒）。 */
    private static final long LOG_MS = 10_000L;

    private record Held(Set<String> pressed, Set<String> raw, long acceptedAtMillis,
            String dimension, String name) {
    }

    /** 主键：玩家 UUID。 */
    private static final Map<UUID, Held> HELD = new ConcurrentHashMap<>();

    /** 副键：玩家名（小写）。只在 UUID 查不到时兜底。 */
    private static final Map<String, Held> HELD_BY_NAME = new ConcurrentHashMap<>();

    /** 判据限频与签名（owner / keep 各一份）。 */
    private static final Map<Object, Long> LOGGED_AT = new ConcurrentHashMap<>();
    private static final Map<Object, String> LOG_SIG = new ConcurrentHashMap<>();

    private EsmHoldState() {
    }

    // ------------------------------------------------------------------ 写

    /** 收下这个玩家现在按着的两套键。 */
    public static void accept(ServerPlayer player, Set<String> pressed, Set<String> raw) {
        if (player == null) {
            return;
        }
        try {
            Set<String> a = pressed == null ? Set.of() : Set.copyOf(new LinkedHashSet<>(pressed));
            Set<String> b = raw == null ? Set.of() : Set.copyOf(new LinkedHashSet<>(raw));
            String name = nameOf(player);
            Held held = new Held(a, b, System.currentTimeMillis(),
                    player.level() == null ? "" : player.level().dimension().location().toString(),
                    name);
            Held previous = HELD.get(player.getUUID());
            HELD.put(player.getUUID(), held);
            if (!name.isBlank()) {
                HELD_BY_NAME.put(name.toLowerCase(Locale.ROOT), held);
            }
            if (previous != null && previous.pressed().equals(a) && previous.raw().equals(b)) {
                return;
            }
            FireControlCompat.LOGGER.info("ecm: hold recv player={} pressed={} raw={} count={}",
                    shortId(player.getUUID()), a, b, a.size() + b.size());
            // 写入后立即自证：这一行与 lookup 行的 key 必须一致。
            FireControlCompat.LOGGER.info("ecm: hold store key={} name={} size={}",
                    shortId(player.getUUID()), name.isBlank() ? "-" : name, HELD.size());
        } catch (Throwable ignored) {
            // 收不下就当没按
        }
    }

    // ------------------------------------------------------------------ 读

    /** 查找：先 UUID，再名字兜底；命中/未命中都留一行证据。 */
    private static Held entry(ServerPlayer player) {
        if (player == null) {
            return null;
        }
        long now = System.currentTimeMillis();
        Held byId = HELD.get(player.getUUID());
        String name = nameOf(player);
        Held byName = name.isBlank() ? null : HELD_BY_NAME.get(name.toLowerCase(Locale.ROOT));
        Held pick = byId != null ? byId : byName;
        boolean fresh = pick != null && now - pick.acceptedAtMillis() <= EXPIRY_MS;
        if (pick != null && !fresh) {
            HELD.remove(player.getUUID(), pick);
            if (!name.isBlank()) {
                HELD_BY_NAME.remove(name.toLowerCase(Locale.ROOT), pick);
            }
        }
        // 这条判据会被"每个动作 × 每条通道 × 每 tick"问到，必须限频：内容变了或 5 秒一次。
        try {
            Object logKey = "lookup:" + player.getUUID();
            String signature = fresh + "|" + (byId != null ? "uuid" : (byName != null ? "name" : "none"));
            Long last = LOGGED_AT.get(logKey);
            boolean same = signature.equals(LOG_SIG.get(logKey));
            if (!same || last == null || now - last >= 5000L) {
                LOGGED_AT.put(logKey, now);
                LOG_SIG.put(logKey, signature);
                FireControlCompat.LOGGER.info(
                        "ecm: hold lookup key={} name={} found={} by={} age={}ms",
                        shortId(player.getUUID()), name.isBlank() ? "-" : name, fresh ? 1 : 0,
                        byId != null ? "uuid" : (byName != null ? "name" : "none"),
                        pick == null ? -1L : now - pick.acceptedAtMillis());
            }
        } catch (Throwable ignored) {
            // 判据失败不影响查找
        }
        return fresh ? pick : null;    }

    /** 命中来源：{@code raw} / {@code signal}，没按着就是 {@code null}。 */
    private static String pressedVia(ServerPlayer player, String key) {
        if (player == null || key == null || key.isBlank()) {
            return null;
        }
        Held held = entry(player);
        if (held == null) {
            return null;
        }
        if (held.raw().contains(key)) {
            return "raw";
        }
        return held.pressed().contains(key) ? "signal" : null;
    }

    /** 这个玩家此刻是否按着这个键（两套名字都算）。 */
    public static boolean pressed(UUID player, String key) {
        if (player == null || key == null || key.isBlank()) {
            return false;
        }
        long now = System.currentTimeMillis();
        Held held = HELD.get(player);
        if (held == null || now - held.acceptedAtMillis() > EXPIRY_MS) {
            return false;
        }
        return held.raw().contains(key) || held.pressed().contains(key);
    }

    /** 一份"这个玩家现在按着什么"的快照（诊断用）。 */
    public record Snapshot(boolean present, Set<String> pressed, Set<String> raw, long ageMs) {
        public static final Snapshot EMPTY = new Snapshot(false, Set.of(), Set.of(), -1L);
    }

    /** 取快照（含 age），给探针判据用。 */
    public static Snapshot snapshot(ServerPlayer player) {
        if (player == null) {
            return Snapshot.EMPTY;
        }
        Held held = HELD.get(player.getUUID());
        if (held == null) {
            String name = nameOf(player);
            held = name.isBlank() ? null : HELD_BY_NAME.get(name.toLowerCase(Locale.ROOT));
        }
        if (held == null) {
            return Snapshot.EMPTY;
        }
        return new Snapshot(true, held.pressed(), held.raw(),
                System.currentTimeMillis() - held.acceptedAtMillis());
    }

    /** 这个玩家现在按着的键（两套并集，诊断日志用）。 */
    public static Set<String> of(UUID player) {
        if (player == null) {
            return Set.of();
        }
        Held held = HELD.get(player);
        if (held == null) {
            return Set.of();
        }
        Set<String> all = new LinkedHashSet<>(held.pressed());
        all.addAll(held.raw());
        return all;
    }

    /**
     * <b>反方向</b>：谁按着这个键（不必在控制器跟前）。
     *
     * <p>这正是"先认人、再定控制器"需要的那一步：客户端把玩家 UUID 报上来了，服务端不需要靠
     * 距离去猜。返回的是在线玩家对象（已过期记录不算）。</p>
     */
    public static java.util.List<ServerPlayer> pressersOf(StabilizerControllerBlockEntity controller,
            String key) {
        java.util.List<ServerPlayer> out = new java.util.ArrayList<>();
        if (controller == null || key == null || key.isBlank()) {
            return out;
        }
        try {
            net.minecraft.server.MinecraftServer server = controller.getLevel() == null ? null
                    : controller.getLevel().getServer();
            if (server == null || server.getPlayerList() == null) {
                return out;
            }
            long now = System.currentTimeMillis();
            for (Map.Entry<UUID, Held> entry : HELD.entrySet()) {
                Held held = entry.getValue();
                if (held == null || now - held.acceptedAtMillis() > EXPIRY_MS) {
                    continue;
                }
                if (!held.raw().contains(key) && !held.pressed().contains(key)) {
                    continue;
                }
                ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
                if (player != null) {
                    out.add(player);
                }
            }
        } catch (Throwable ignored) {
            // 一个都找不到就返回空表
        }
        return out;
    }

    // ------------------------------------------------------------------ 操作手

    /** 命中的操作手。 */
    public record Owner(ServerPlayer player, String via) {
    }

    /**
     * 三级候选的一次快照（诊断用，<b>不需要按键</b>）：会话是谁、座席是谁、跟前几个人、最后选了谁。
     *
     * <p>问题现场那两行"lookup found=1 / probe holdPlayer=-"就是缺这一行：查询按 UUID 找的是
     * <b>玩家</b>，而探针当时走的是"按控制器找操作手"，三级全落空就只能显示 {@code -}。</p>
     */
    public record OwnerTrace(String session, String seat, int near, String chosen) {
    }

    /** 三级候选各自返回什么（不要求按键），给 {@code esm: owner …} 判据用。 */
    public static OwnerTrace traceOwner(StabilizerControllerBlockEntity controller,
            RemoteControllerCompat.Type type) {
        String sessionId = "-";
        String seatId = "-";
        int near = 0;
        try {
            if (type != null) {
                ServerPlayer active = RemoteControlTracker.findActivePlayer(controller, type);
                if (active != null) {
                    sessionId = shortId(active.getUUID());
                }
            }
            ServerPlayer seated = com.qkdream.firecontrolcompat.sonar.SonarLock
                    .operatorOf(controller);
            if (seated != null) {
                seatId = shortId(seated.getUUID());
            }
            near = nearbyPlayers(controller).size();
        } catch (Throwable ignored) {
            // 读不到就是全空
        }
        Owner owner = owner(controller, type);
        return new OwnerTrace(sessionId, seatId, near,
                owner.player() == null ? "-" : shortId(owner.player().getUUID()));
    }

    /**
     * 这台计算机的操作手是谁，走哪一级认出来的。
     *
     * <p>照上游同样的顺序：遥控会话（{@link RemoteControlTracker#findActivePlayer}）→ 座席
     * （{@code SonarLock.operatorOf}，与上游"谁在开这台"同一判据）→ 跟前 16 格。</p>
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
     * 逐级试到"真的按着这个键"为止：本类型会话 → 其余三类会话 → 座席 → 跟前 16 格。
     *
     * <p>之前是"先找人、再问有没有按"，一个存在但不按键的会话玩家会把真正按键的人挡住。</p>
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
                if (active != null && pressedVia(active, key) != null) {
                    return new Owner(active, "session");
                }
            } catch (Throwable ignored) {
                // 试下一类
            }
        }
        try {
            ServerPlayer seated = com.qkdream.firecontrolcompat.sonar.SonarLock
                    .operatorOf(controller);
            if (seated != null && pressedVia(seated, key) != null) {
                return new Owner(seated, "seat");
            }
        } catch (Throwable ignored) {
            // 试最近的人
        }
        try {
            for (ServerPlayer nearby : nearbyPlayers(controller)) {
                if (pressedVia(nearby, key) != null) {
                    return new Owner(nearby, "near");
                }
            }
        } catch (Throwable ignored) {
            // 一个都没有
        }
        return new Owner(null, "none");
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
            Snapshot snapshot = owner == null || owner.player() == null
                    ? Snapshot.EMPTY : snapshot(owner.player());
            Set<String> pressed = new LinkedHashSet<>(snapshot.pressed());
            pressed.addAll(snapshot.raw());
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
                    controller.getBlockPos().toShortString(), via, player, snapshot.ageMs(), pressed);
        } catch (Throwable ignored) {
            // 一行判据不值得打断求值
        }
    }

    /**
     * 这台计算机的操作手有没有按着这个键。
     */
    public static boolean pressedByOperator(StabilizerControllerBlockEntity controller,
            RemoteControllerCompat.Type type, String key) {
        return pressedViaOperator(controller, type, key) != null;
    }

    /** 同 {@link #pressedByOperator}，但返回命中来源：{@code raw} / {@code signal} / {@code null}。 */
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
            String via = pressedVia(owner.player(), key);
            // 槽类型与名字体系严格对应：WIRELESS 只认 raw（key_XX），线控两类只认 pressed（keyUp）。
            if (via != null) {
                boolean wirelessSlot = type == RemoteControllerCompat.Type.WIRELESS;
                if (wirelessSlot != "raw".equals(via)) {
                    via = null;
                }
            }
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

    /** 判据：按住被认下来了（10 秒一行，或签名变化立刻一行）。 */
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

    // ------------------------------------------------------------------ 工具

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
            out.sort(java.util.Comparator.comparingDouble(player -> player.distanceToSqr(at)));
        } catch (Throwable ignored) {
            // 读不到就当跟前没人
        }
        return out;
    }

    private static ServerPlayer nearestNearby(StabilizerControllerBlockEntity controller) {
        java.util.List<ServerPlayer> nearby = nearbyPlayers(controller);
        return nearby.isEmpty() ? null : nearby.get(0);
    }

    /** 过期清理（毫秒口径）。 */
    public static void purge(long nowMillis) {
        try {
            HELD.entrySet().removeIf(entry ->
                    nowMillis - entry.getValue().acceptedAtMillis() > EXPIRY_MS);
            HELD_BY_NAME.entrySet().removeIf(entry ->
                    nowMillis - entry.getValue().acceptedAtMillis() > EXPIRY_MS);
        } catch (Throwable ignored) {
            // 清不掉只是多占几行内存
        }
    }

    /** 服务器停掉时清空。 */
    public static void clear() {
        HELD.clear();
        HELD_BY_NAME.clear();
        LOGGED_AT.clear();
        LOG_SIG.clear();
    }

    private static String nameOf(ServerPlayer player) {
        try {
            // 刻意不用 GameProfile：authlib 不在编译期类路径上（与 RadarPower.nameOf 同一处理）。
            return player == null ? "" : player.getName().getString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String shortId(UUID id) {
        return id == null ? "-" : id.toString().substring(0, 8);
    }
}
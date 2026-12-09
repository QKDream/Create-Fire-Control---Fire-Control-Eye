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
                    "ecm: hold owner controller={} via={} player={} pressed={}",
                    controller.getBlockPos().toShortString(), via, player, pressed);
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
     * <p>全键盘槽存的是 {@code key_82} 这种原始键码，只在上游键位表里找不到 —— 只有 {@code raw}
     * 那一路能命中；线控普通/高级则走 {@code signal} 那一路。</p>
     */
    public static String pressedViaOperator(StabilizerControllerBlockEntity controller,
            RemoteControllerCompat.Type type, String key) {
        if (controller == null || key == null || key.isBlank()) {
            return null;
        }
        long started = com.qkdream.firecontrolcompat.PerfProbe.ESM_HOLD.begin();
        try {
            Owner owner = owner(controller, type);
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
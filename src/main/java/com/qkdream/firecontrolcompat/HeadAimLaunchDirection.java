package com.qkdream.firecontrolcompat;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 火箭炮"头瞄"的<b>服务端落地</b>：把出膛方向换成射手视线。
 *
 * <h2>为什么头瞄必须落在"发射方向"上</h2>
 *
 * <p>火箭炮是一个方块，<b>没有任何可旋转的轴承</b>（这也是上游 {@code isHeadAimReady()} 在它身上
 * 恒不成立的根本原因：{@code turretGroups()} 从 {@code pitchBearings} 派生，永远是空）。
 * 所以"头瞄"对一个火箭炮唯一有意义的含义是：<b>弹沿射手视线出去</b>，而不是沿方块
 * {@code facing} 出去。挡板（facing）是装炮时定的，玩家不可能为了打个侧面去重新摆方块。</p>
 *
 * <h2>这条路径不依赖任何上游开关</h2>
 *
 * <p>不读 {@code isHeadAimReady}、不读 {@code payload.headAim}、不读 {@code cannonAimAvailable}，
 * 只做一件事：找到"这门炮的射手"，拿他的 {@code getViewVector(1.0F)}。
 * 射手判定按优先级：</p>
 *
 * <ol>
 *   <li>炮位 8 格内<b>正坐着</b>的玩家（座椅/载具里的那个）；</li>
 *   <li>炮位 8 格内最近的玩家；</li>
 *   <li>都没有 ⇒ 返回 {@code null}，调用方退回方块 facing（原行为）。</li>
 * </ol>
 *
 * <p>每一次判定打一行 {@code headaim: applied=launch-direction ok=<bool> …}，
 * 与客户端那条 {@code headaim: client …} 配对即可判断到底哪条路在起作用。</p>
 */
public final class HeadAimLaunchDirection {

    /** 找射手的半径，格。 */
    private static final double SEARCH_RADIUS = 8.0D;

    /** 已经打过日志的炮位。 */
    private static final java.util.Set<Long> LOGGED =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    private HeadAimLaunchDirection() {
    }

    /**
     * 这个炮位的出膛方向：射手视线，找不到射手返回 {@code null}。
     */
    public static Vec3 directionFor(Level level, BlockPos pos) {
        if (level == null || pos == null) {
            return null;
        }
        ServerPlayer shooter = shooter(level, pos);
        if (shooter == null) {
            log(pos, false, "no-shooter", null);
            return null;
        }
        try {
            Vec3 view = shooter.getViewVector(1.0F);
            if (view == null || view.lengthSqr() < 1.0E-8D) {
                log(pos, false, "zero-view", shooter);
                return null;
            }
            Vec3 direction = view.normalize();
            log(pos, true, "shooter-view", shooter);
            return direction;
        } catch (Throwable ignored) {
            log(pos, false, "threw", shooter);
            return null;
        }
    }

    /** 射手：优先"正坐着"的那个，其次最近的。 */
    private static ServerPlayer shooter(Level level, BlockPos pos) {
        Vec3 centre = new Vec3(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
        ServerPlayer nearest = null;
        double nearestDistance = SEARCH_RADIUS * SEARCH_RADIUS;
        ServerPlayer seated = null;
        double seatedDistance = SEARCH_RADIUS * SEARCH_RADIUS;
        try {
            for (net.minecraft.world.entity.player.Player candidate : level.players()) {
                if (!(candidate instanceof ServerPlayer player) || player == null
                        || player.isSpectator()) {
                    continue;
                }
                Vec3 at = player.isPassenger() && player.getVehicle() != null
                        ? player.getVehicle().position() : player.position();
                double distance = at.distanceToSqr(centre);
                if (distance > SEARCH_RADIUS * SEARCH_RADIUS) {
                    continue;
                }
                if (player.isPassenger() && distance < seatedDistance) {
                    seatedDistance = distance;
                    seated = player;
                }
                if (distance < nearestDistance) {
                    nearestDistance = distance;
                    nearest = player;
                }
            }
        } catch (Throwable ignored) {
            return null;
        }
        return seated != null ? seated : nearest;
    }

    private static void log(BlockPos pos, boolean ok, String reason, ServerPlayer shooter) {
        if (LOGGED.size() >= 32 || !LOGGED.add(pos.asLong())) {
            return;
        }
        try {
            FireControlCompat.LOGGER.info(
                    "headaim: applied=launch-direction ok={} reason={} mount={} shooter={}"
                            + " mode={}",
                    ok, reason, pos,
                    shooter == null ? "none" : shooter.getName().getString(),
                    shooter == null ? "none" : (shooter.isPassenger() ? "seated" : "nearby"));
        } catch (Throwable ignored) {
            // 诊断行不值得一次崩溃
        }
    }

    /** 一句话说明这条路的可用性（启动时不打，只在有炮位时打）。 */
    public static void logApplied(BlockPos pos, boolean ok, String method) {
        try {
            FireControlCompat.LOGGER.info(
                    "headaim: applied={} ok={} mount={}",
                    method, ok, pos == null ? "none" : String.format(Locale.ROOT, "%s", pos));
        } catch (Throwable ignored) {
            // 同上
        }
    }
}

package com.qkdream.firecontrolcompat.client;

import com.hooya.stabilizedturret.client.ClientRadarState;
import com.qkdream.firecontrolcompat.FireControlCompat;
import java.util.List;
import java.util.Locale;
import net.minecraft.world.phys.Vec3;

/**
 * 远火的提前量显示：复用火炮那套件（{@link GunLeadBallistics#aimPoint(Vec3, Vec3, Vec3)}）
 * + 上游的 {@link ClientRadarState} 接触。
 *
 * <p>发射点用雷达原点（= 控制器原点），比玩家眼睛更贴近底座；目标速度靠反射取
 * {@code Contact#velocity()}，取不到就按静止处理并让日志标 {@code vel=none}。</p>
 *
 * <p>结果级日志（1 秒限频）：{@code rocket-lead: target=<uuid|none> dist=<d> lead=<deg> vel=<vec|none>}</p>
 */
public final class RocketLead {

    private static long lastLogMs;
    private static String lastVelTag = "none";

    private RocketLead() {
    }

    /** 目标速度（反射 {@code velocity()}；没有就 0 并标记 vel=none）。 */
    private static Vec3 velocityOf(ClientRadarState.Contact contact) {
        try {
            Object value = contact.getClass().getMethod("velocity").invoke(contact);
            if (value instanceof Vec3 vec) {
                lastVelTag = "vec";
                return vec;
            }
        } catch (Throwable ignored) {
            // 没有 velocity() ⇒ 按静止
        }
        lastVelTag = "none";
        return Vec3.ZERO;
    }

    private static ClientRadarState.Contact nearest() {
        try {
            List<ClientRadarState.Contact> contacts = ClientRadarState.getContacts();
            if (contacts == null || contacts.isEmpty()) {
                return null;
            }
            Vec3 origin = ClientRadarState.getOrigin();
            ClientRadarState.Contact best = null;
            double bestDist = Double.MAX_VALUE;
            for (ClientRadarState.Contact contact : contacts) {
                if (contact == null || contact.center() == null) {
                    continue;
                }
                double dist = origin == null ? 0.0D : origin.distanceToSqr(contact.center());
                if (dist < bestDist) {
                    bestDist = dist;
                    best = contact;
                }
            }
            return best;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 一行文本：{@code 远火提前量：<deg>° / <dist> 格}，或 {@code 远火提前量：无目标}。 */
    public static String line() {
        try {
            ClientRadarState.Contact target = nearest();
            Vec3 origin = ClientRadarState.getOrigin();
            if (target == null || origin == null) {
                firecontrolcompat$log("-", 0.0D, 0.0D);
                return "远火提前量：无目标";
            }
            Vec3 targetPos = target.center();
            Vec3 velocity = velocityOf(target);
            double dist = origin.distanceTo(targetPos);
            Vec3 aim = GunLeadBallistics.aimPoint(origin, targetPos, velocity);
            double leadDeg = 0.0D;
            if (aim != null) {
                Vec3 toTarget = targetPos.subtract(origin);
                Vec3 toAim = aim.subtract(origin);
                if (toTarget.lengthSqr() > 1.0E-6D && toAim.lengthSqr() > 1.0E-6D) {
                    double cos = toTarget.normalize().dot(toAim.normalize());
                    leadDeg = Math.toDegrees(Math.acos(Math.max(-1.0D, Math.min(1.0D, cos))));
                }
            }
            firecontrolcompat$log(String.valueOf(target.id()), dist, leadDeg);
            return String.format(Locale.ROOT, "远火提前量：%s\u00b0 / %s 格",
                    String.format(Locale.ROOT, "%.1f", leadDeg),
                    String.format(Locale.ROOT, "%.0f", dist));
        } catch (Throwable ignored) {
            return "远火提前量：无目标";
        }
    }

    private static void firecontrolcompat$log(String target, double dist, double lead) {
        try {
            long now = System.currentTimeMillis();
            if (now - lastLogMs < 1000L) {
                return;
            }
            lastLogMs = now;
            FireControlCompat.LOGGER.info("rocket-lead: target={} dist={} lead={} vel={}", target,
                    String.format(Locale.ROOT, "%.0f", dist),
                    String.format(Locale.ROOT, "%.1f", lead), lastVelTag);
        } catch (Throwable ignored) {
            // 日志失败不影响显示
        }
    }
}

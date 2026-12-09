package com.qkdream.firecontrolcompat.client;

import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * 客户端那份"已关辐射源"清单：RWR 表在读取时按它剔除。
 *
 * <p>服务端在 {@code RwrThreatCollector.collect} 里已经丢过一次了，但客户端手里可能还留着旧表 /
 * 旧缓存（HUD 与告警音都读同一个 {@code ClientRadarState.getThreats()}）。这里再按<b>来源坐标</b>
 * 过滤一次，服务端把已关辐射源的世界坐标随 {@code RwrFilterPayload} 送过来。</p>
 *
 * <p>比较用 3 格容差：威胁位置是辐射源的世界中心，绑定 ref 的 {@code worldCenter} 与它同源，
 * 正常情况完全相等，留一点余量给子层投影的浮点误差。</p>
 */
public final class RwrClientFilter {

    /** 位置匹配容差（格）。 */
    private static final double MATCH_RADIUS_SQR = 3.0D * 3.0D;

    /** 已关辐射源的世界坐标；空表示"当前没有需要过滤的"。 */
    private static volatile List<Vec3> offCenters = List.of();

    /** 清单每变一次 +1：调用方用它判断缓存要不要重算。 */
    private static volatile long version;

    private RwrClientFilter() {
    }

    /** 收下服务端报的已关辐射源坐标。 */
    public static void accept(List<Vec3> centers) {
        try {
            offCenters = centers == null ? List.of() : List.copyOf(centers);
            version++;
        } catch (Throwable ignored) {
            // 收不下就保持上一份
        }
    }

    /** 现在有没有需要过滤的。 */
    public static boolean active() {
        return !offCenters.isEmpty();
    }

    public static int size() {
        return offCenters.size();
    }

    public static long version() {
        return version;
    }

    /** 这个位置（威胁的坐标）是不是来自一台已经关掉的雷达。 */
    public static boolean isSuppressed(Vec3 position) {
        if (position == null || offCenters.isEmpty()) {
            return false;
        }
        for (Vec3 center : offCenters) {
            if (center != null && center.distanceToSqr(position) <= MATCH_RADIUS_SQR) {
                return true;
            }
        }
        return false;
    }
}

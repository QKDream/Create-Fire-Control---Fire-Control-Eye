package com.qkdream.firecontrolcompat.client;

import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * 世界坐标 → 屏幕像素，用火控学自己的投影（{@code RadarHudRenderer.project}）。
 *
 * <p>本模组的 {@code LockFrameHud} 与 {@code EcmWorldFrame} 各自反射了同一个私有方法；
 * 数据链的虚线框需要第三次，所以把它收在这里，三处共用一套。</p>
 */
public final class ScreenProjector {

    private static Method projectMethod;
    private static Method pointX;
    private static Method pointY;
    private static boolean looked;

    private ScreenProjector() {
    }

    /**
     * @return {@code {x, y}}（GUI 像素），相机背后或近于近平面时 {@code null}
     */
    public static int[] project(Minecraft minecraft, Vec3 world, int guiWidth, int guiHeight) {
        if (minecraft == null || world == null) {
            return null;
        }
        init();
        if (projectMethod == null || pointX == null || pointY == null) {
            return null;
        }
        try {
            Object point = projectMethod.invoke(null, minecraft, world, guiWidth, guiHeight, 1.0F);
            if (point == null) {
                return null;
            }
            return new int[] {(int) pointX.invoke(point), (int) pointY.invoke(point)};
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void init() {
        if (looked) {
            return;
        }
        looked = true;
        try {
            projectMethod = Class.forName("com.hooya.stabilizedturret.client.RadarHudRenderer")
                    .getDeclaredMethod("project", Minecraft.class, Vec3.class,
                            int.class, int.class, float.class);
            projectMethod.setAccessible(true);
            Class<?> pointType = projectMethod.getReturnType();
            pointX = pointType.getDeclaredMethod("x");
            pointX.setAccessible(true);
            pointY = pointType.getDeclaredMethod("y");
            pointY.setAccessible(true);
        } catch (Throwable ignored) {
            projectMethod = null;
        }
    }
}

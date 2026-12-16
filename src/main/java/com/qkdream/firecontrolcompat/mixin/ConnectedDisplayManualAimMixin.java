package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity;
import com.qkdream.firecontrolcompat.FireControlCompat;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Lets a manually indicated point on the connected display drive the bound
 * turret groups (cannon mounts, AA launchers, laser designators) even when
 * the selected weapon is not CANNON. Vanilla only walks the manual aim path
 * for the CANNON weapon category; for AIR_DEFENSE it falls through to
 * {@code returnBearingsToNeutral} and the turrets ignore the manual point.
 *
 * <p>1.0.5.1：{@code aimTurretGroups(Vec3)}；1.0.6 改成
 * {@code aimTurretGroups(Contact, Vec3, boolean, boolean, boolean)}（旧签名被删，@Invoker 会抛
 * InvalidAccessorException）。所以这里不再用 @Invoker/@Shadow，全部走反射：
 * 先试旧签名、再试新签名，两者都没有就只回中位、并打一行
 * {@code compat: upstream-missing api=aimTurretGroups version=<…> disabled=display-manual-aim}。</p>
 */
@Mixin(ConnectedDisplayBlockEntity.class)
public abstract class ConnectedDisplayManualAimMixin {

    private static long firecontrolcompat$lastWarn;

    @Redirect(
            method = "serverTick",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/hooya/stabilizedturret/content/display/ConnectedDisplayBlockEntity;returnBearingsToNeutral()V",
                    ordinal = 2
            ),
            require = 0
    )
    private void firecontrolcompat$manualAimDrivesTurretGroups(ConnectedDisplayBlockEntity instance) {
        Vec3 point = firecontrolcompat$manualAimPoint(instance);
        if (point != null && firecontrolcompat$aimTurretGroups(instance, point)) {
            return;
        }
        firecontrolcompat$returnBearingsToNeutral(instance);
    }

    private static Vec3 firecontrolcompat$manualAimPoint(ConnectedDisplayBlockEntity instance) {
        try {
            java.lang.reflect.Field field = ConnectedDisplayBlockEntity.class
                    .getDeclaredField("manualAimPoint");
            field.setAccessible(true);
            Object value = field.get(instance);
            return value instanceof Vec3 vec ? vec : null;
        } catch (Throwable ignored) {
            firecontrolcompat$warn("manualAimPoint");
            return null;
        }
    }

    /** 1.0.5.1 的 aimTurretGroups(Vec3) 或 1.0.6 的 aimTurretGroups(Contact, Vec3, boolean, boolean, boolean)。 */
    private static boolean firecontrolcompat$aimTurretGroups(ConnectedDisplayBlockEntity instance,
            Vec3 point) {
        try {
            java.lang.reflect.Method legacy;
            try {
                legacy = ConnectedDisplayBlockEntity.class.getDeclaredMethod("aimTurretGroups",
                        Vec3.class);
            } catch (NoSuchMethodException missing) {
                legacy = null;
            }
            if (legacy != null) {
                legacy.setAccessible(true);
                legacy.invoke(instance, point);
                return true;
            }
            Class<?> contactClass = Class.forName(
                    "com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity$Contact");
            java.lang.reflect.Method modern = ConnectedDisplayBlockEntity.class.getDeclaredMethod(
                    "aimTurretGroups", contactClass, Vec3.class, boolean.class, boolean.class,
                    boolean.class);
            modern.setAccessible(true);
            modern.invoke(instance, null, point, true, false, false);
            return true;
        } catch (Throwable ignored) {
            firecontrolcompat$warn("aimTurretGroups");
            return false;
        }
    }

    private static void firecontrolcompat$returnBearingsToNeutral(
            ConnectedDisplayBlockEntity instance) {
        try {
            java.lang.reflect.Method method = ConnectedDisplayBlockEntity.class
                    .getDeclaredMethod("returnBearingsToNeutral");
            method.setAccessible(true);
            method.invoke(instance);
        } catch (Throwable ignored) {
            firecontrolcompat$warn("returnBearingsToNeutral");
        }
    }

    private static void firecontrolcompat$warn(String api) {
        try {
            long now = System.currentTimeMillis();
            if (now - firecontrolcompat$lastWarn < 60000L) {
                return;
            }
            firecontrolcompat$lastWarn = now;
            FireControlCompat.LOGGER.warn(
                    "compat: upstream-missing api={} version={} disabled=display-manual-aim",
                    api, firecontrolcompat$version());
        } catch (Throwable ignored) {
            // 判据失败不影响
        }
    }

    private static String firecontrolcompat$version() {
        try {
            net.neoforged.fml.loading.LoadingModList loading =
                    net.neoforged.fml.loading.FMLLoader.getLoadingModList();
            if (loading != null) {
                net.neoforged.neoforgespi.language.IModFileInfo info =
                        loading.getModFileById("create_fire_control");
                if (info != null) {
                    return info.versionString();
                }
            }
        } catch (Throwable ignored) {
        }
        return "unknown";
    }
}

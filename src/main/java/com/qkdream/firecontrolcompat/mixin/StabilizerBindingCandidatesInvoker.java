package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.network.BindingSessionPayload;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * 访问火控学"通用候选收集器"的窄口子（反射自适应，不再用 {@code @Invoker}）。
 *
 * <p>1.0.5.1：{@code findBindingCandidates(Level, BlockPos, Set, boolean)}；
 * 1.0.6：该方法被改成 {@code (Level, BlockPos, Set, boolean loader, boolean mz)}（多一个 {@code mz} 参数，
 * 另有 1 参重载）。因为 {@code @Invoker} 写死描述符，1.0.6 上会抛 {@code InvalidAccessorException}，
 * 所以这里按名字枚举同名方法，优先 4 参旧签名、其次 5 参新签名；都不可用就返回空列表并打一行 warn。</p>
 *
 * <p>用途：玩家扳手右键连接显示器时，用同一份候选列表 + 同一个 {@code BindingSessionPayload} 下发。</p>
 */
public final class StabilizerBindingCandidatesInvoker {

    private static final String FEATURE = "binding-candidates";
    private static long lastWarn;

    private StabilizerBindingCandidatesInvoker() {
    }

    /** 调火控学的私有 findBindingCandidates；自适应 1.0.5.1 / 1.0.6。 */
    public static List<BindingSessionPayload.Candidate> firecontrolcompat$findCandidates(
            Level level, BlockPos pos, Set<?> bound, boolean flag) {
        try {
            Class<?> handler = Class.forName(
                    "com.hooya.stabilizedturret.content.controller.StabilizerBindingHandler");
            Method legacy = null;
            Method modern = null;
            for (Method method : handler.getDeclaredMethods()) {
                if (!method.getName().equals("findBindingCandidates")) {
                    continue;
                }
                Class<?>[] params = method.getParameterTypes();
                if (params.length == 4 && params[0] == Level.class && params[1] == BlockPos.class
                        && Set.class.isAssignableFrom(params[2])
                        && (params[3] == boolean.class || params[3] == Boolean.class)) {
                    legacy = method;
                } else if (params.length == 5 && params[0] == Level.class
                        && params[1] == BlockPos.class
                        && Set.class.isAssignableFrom(params[2])
                        && params[3] == boolean.class && params[4] == boolean.class) {
                    modern = method;
                }
            }
            Object result = null;
            if (legacy != null) {
                legacy.setAccessible(true);
                result = legacy.invoke(null, level, pos, bound, flag);
            } else if (modern != null) {
                modern.setAccessible(true);
                result = modern.invoke(null, level, pos, bound, flag, false);
            }
            if (result instanceof List<?> list) {
                @SuppressWarnings("unchecked")
                List<BindingSessionPayload.Candidate> typed =
                        (List<BindingSessionPayload.Candidate>) list;
                return typed;
            }
            firecontrolcompat$warn("findBindingCandidates");
        } catch (Throwable ignored) {
            firecontrolcompat$warn("findBindingCandidates");
        }
        return List.of();
    }

    private static void firecontrolcompat$warn(String api) {
        long now = System.currentTimeMillis();
        if (now - lastWarn < 60000L) {
            return;
        }
        lastWarn = now;
        com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.warn(
                "compat: upstream-missing api={} version={} disabled={}",
                api, firecontrolcompat$version(), FEATURE);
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

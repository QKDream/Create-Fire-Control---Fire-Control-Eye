package com.qkdream.firecontrolcompat.esm;

import com.qkdream.firecontrolcompat.FireControlCompat;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * 电子战可配置项（纯文本 {@code config/firecontrolcompat-esm.txt}，{@code key=value}）。
 *
 * <p>默认值即常量；文件缺失或值非法时回落默认并打一行 warn。改完文件后重启或执行
 * {@code /reload} 类的配置重载时生效（本模组在服务器启动时读一次）。</p>
 */
public final class EsmConfig {

    public static final int DEFAULT_COOLDOWN_TICKS = 1200;
    public static final int DEFAULT_DURATION_TICKS = 800;
    public static final int DEFAULT_FAKE_COUNT = 6;
    public static final double DEFAULT_SPREAD = 40.0D;

    private static final Map<String, String> VALUES = new HashMap<>();
    private static boolean loaded;

    private static int cooldownTicks = DEFAULT_COOLDOWN_TICKS;
    private static int durationTicks = DEFAULT_DURATION_TICKS;
    private static int fakeCount = DEFAULT_FAKE_COUNT;
    private static double spread = DEFAULT_SPREAD;

    private EsmConfig() {
    }

    public static int cooldownTicks() {
        firecontrolcompat$load();
        return cooldownTicks;
    }

    public static int durationTicks() {
        firecontrolcompat$load();
        return durationTicks;
    }

    public static int fakeCount() {
        firecontrolcompat$load();
        return fakeCount;
    }

    public static double spread() {
        firecontrolcompat$load();
        return spread;
    }

    private static synchronized void firecontrolcompat$load() {
        if (loaded) {
            return;
        }
        loaded = true;
        Path path = Path.of("config", "firecontrolcompat-esm.txt");
        try {
            if (!Files.exists(path)) {
                firecontrolcompat$writeDefault(path);
                return;
            }
            for (String line : Files.readAllLines(path)) {
                String text = line.trim();
                if (text.isEmpty() || text.startsWith("#")) {
                    continue;
                }
                int split = text.indexOf('=');
                if (split <= 0) {
                    continue;
                }
                VALUES.put(text.substring(0, split).trim().toLowerCase(java.util.Locale.ROOT),
                        text.substring(split + 1).trim());
            }
            cooldownTicks = firecontrolcompat$int("deceivecooldownticks", DEFAULT_COOLDOWN_TICKS, 0);
            durationTicks = firecontrolcompat$int("deceivedurationticks", DEFAULT_DURATION_TICKS, 1);
            fakeCount = firecontrolcompat$int("deceivefakecount", DEFAULT_FAKE_COUNT, 0);
            spread = firecontrolcompat$double("deceivespread", DEFAULT_SPREAD, 1.0D);
            FireControlCompat.LOGGER.info(
                    "esm: deceive config cooldown={}t duration={}t fakes={} spread={}",
                    cooldownTicks, durationTicks, fakeCount, (int) spread);
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.warn("esm: deceive config read failed, using defaults: {}",
                    failure.toString());
        }
    }

    private static int firecontrolcompat$int(String key, int fallback, int min) {
        String raw = VALUES.get(key);
        if (raw == null) {
            return fallback;
        }
        try {
            int value = Integer.parseInt(raw);
            if (value < min) {
                throw new NumberFormatException("below min");
            }
            return value;
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.warn("esm: deceive config invalid {}={} (use {})", key, raw,
                    fallback);
            return fallback;
        }
    }

    private static double firecontrolcompat$double(String key, double fallback, double min) {
        String raw = VALUES.get(key);
        if (raw == null) {
            return fallback;
        }
        try {
            double value = Double.parseDouble(raw);
            if (value < min) {
                throw new NumberFormatException("below min");
            }
            return value;
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.warn("esm: deceive config invalid {}={} (use {})", key, raw,
                    fallback);
            return fallback;
        }
    }

    private static void firecontrolcompat$writeDefault(Path path) {
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, String.join("\n",
                    "# 火控之眼 · 电子战配置（改完重启生效；非法值回落默认）",
                    "deceiveCooldownTicks=" + DEFAULT_COOLDOWN_TICKS + "   # 欺骗冷却，0=关闭",
                    "deceiveDurationTicks=" + DEFAULT_DURATION_TICKS + "  # 欺骗持续",
                    "deceiveFakeCount=" + DEFAULT_FAKE_COUNT + "      # 假目标数量",
                    "deceiveSpread=" + (int) DEFAULT_SPREAD + "        # 假目标散布半径（实际 45%~100%）",
                    ""));
            FireControlCompat.LOGGER.info("esm: deceive config created {}", path);
        } catch (Throwable ignored) {
            // 写不出来就用默认
        }
    }
}

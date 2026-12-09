package com.qkdream.firecontrolcompat;

/**
 * 明细日志总开关（默认关）。
 *
 * <p>1.80 的现场日志是 24.5 MB / 一场，其中绝大多数是"已经验收通过"的功能在每 tick / 每次扫描
 * 打明细行（{@code datalink:} 一项就 17k 行）。这些行留着的唯一用途是排查回归，所以统一挪到
 * 这个开关后面：<b>默认 false</b>，需要时用系统属性
 * {@code -Dfirecontrolcompat.verbose=true}，或 {@code config/firecontrolcompat-debug.txt} 里
 * 写一行 {@code verbose=true} 打开。</p>
 *
 * <p>约定：</p>
 * <ul>
 *   <li><b>明细/成功</b>类日志 ⇒ {@code if (FireControlCompatDebug.verbose()) LOGGER.info(...)}；</li>
 *   <li><b>失败/异常/状态翻转</b>类日志 ⇒ 保留 INFO，但必须限频（≤ 200 tick 一行）；</li>
 *   <li>目标：稳定状态下本模组 ≤ 2 行/秒。</li>
 * </ul>
 */
public final class FireControlCompatDebug {

    /** 系统属性名。 */
    public static final String PROPERTY = "firecontrolcompat.verbose";

    /** 配置文件里的键名与文件（与 ECM 的配置同一套读法）。 */
    private static final String FILE_NAME = "firecontrolcompat-debug.txt";
    private static final String KEY = "verbose";

    /** 只读一次。 */
    private static volatile Boolean cached;

    private FireControlCompatDebug() {
    }

    /** 明细日志开没开（默认关）。 */
    public static boolean verbose() {
        Boolean value = cached;
        if (value != null) {
            return value;
        }
        synchronized (FireControlCompatDebug.class) {
            if (cached == null) {
                cached = read();
            }
            return cached;
        }
    }

    private static boolean read() {
        try {
            String property = System.getProperty(PROPERTY);
            if (property != null && !property.isBlank()) {
                return "true".equalsIgnoreCase(property) || "1".equals(property);
            }
        } catch (Throwable ignored) {
            // 系统属性读不到就看配置文件
        }
        try {
            java.nio.file.Path path = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get()
                    .resolve(FILE_NAME);
            if (!java.nio.file.Files.isRegularFile(path)) {
                return false;
            }
            for (String line : java.nio.file.Files.readAllLines(path,
                    java.nio.charset.StandardCharsets.UTF_8)) {
                String text = line.trim();
                if (text.isEmpty() || text.startsWith("#") || !text.contains("=")) {
                    continue;
                }
                int equals = text.indexOf('=');
                if (KEY.equalsIgnoreCase(text.substring(0, equals).trim())) {
                    String value = text.substring(equals + 1).trim();
                    return "true".equalsIgnoreCase(value) || "1".equals(value);
                }
            }
        } catch (Throwable ignored) {
            // 读不到就是关：默认安静。
        }
        return false;
    }

    /** 测试/调试用：忘掉缓存，下次重新读。 */
    public static void reset() {
        cached = null;
    }
}

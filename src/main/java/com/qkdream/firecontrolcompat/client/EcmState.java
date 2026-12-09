package com.qkdream.firecontrolcompat.client;

import com.hooya.stabilizedturret.client.ClientRadarState;
import com.hooya.stabilizedturret.network.RadarSessionPayload;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 机载雷达的 ECM 模式：被雷达照射之后，反过来把「谁在照我、在我哪个方位」记下来，
 * 交给雷达 HUD 把那个源套成绿框。
 *
 * <p>「谁在照我」不另造一套：直接读 fire control 自己喂给 RWR 的那张表
 * {@link ClientRadarState#getThreats()}。表里每条威胁都带着发射机的世界坐标
 * （{@code RwrThreatCollector} 把 {@code getRadarOrigin()} 传下来），类型 AAA 是地面
 * 火控雷达或控制台、RFL 是对方机载雷达、MSL 是来袭弹。所以本类只把「不是导弹」的那些
 * 抄进自己的短表：不改 RWR 的语义，不加新的网络包，也不碰服务端。</p>
 *
 * <p>照射是会断的（雷达转头、目标丢失、火控关机），而框闪一下就没比不画更糟，因此每条源
 * 都记着「最后一次被照到」的 tick，{@link #ECM_HOLD_TICKS} 之内继续画：前
 * {@link #ECM_FRESH_TICKS} tick 满亮，之后线性淡出，到 40 tick 一律清掉。</p>
 *
 * <p>开关默认开：这个模式只加一层 HUD 提示，不改任何弹道、锁定或 RWR 判定，开着最符合
 * 「雷达一直在替我盯着谁在照我」的用途；不想看的人按一次键或改一行配置就关掉，状态会写回
 * {@code config/firecontrolcompat-ecm.txt}，下次启动照旧。</p>
 */
public final class EcmState {

    /**
     * 日志用模组自己的名字，前缀因此和 {@code FireControlCompat.LOGGER} 完全一样。
     *
     * <p>刻意不直接引用那个常量：ECM 只是一条 HUD 提示，不该因为公共入口类被别的改动改坏
     * 而编译不过，也不该把整个模组的注册表拖进这条链路。</p>
     */
    private static final Logger LOGGER = LoggerFactory.getLogger("firecontrolcompat");

    /** 最后一次被照到之后，绿框还能活多久（tick）。 */
    public static final int ECM_HOLD_TICKS = 40;

    /** 这个窗口内当作「正在被照」，绿框满亮；超过它才开始淡出。 */
    public static final int ECM_FRESH_TICKS = 10;

    /** 日志限频：两行之间至少隔这么多 tick（1 秒），一行最多。 */
    private static final int LOG_INTERVAL_TICKS = 100;

    /** ECM 开关的落盘文件，放在 config 下，跟着客户端走。 */
    private static final String FILE_NAME = "firecontrolcompat-ecm.txt";

    /** 正在照我的源，按第一次被照到的先后排，写日志和画框都按这个顺序走。 */
    private static final Map<UUID, Track> TRACKS = new LinkedHashMap<>();

    private static boolean ecmEnabled = true;

    /**
     * 调试开关：{@code esmDebugFrame=true} 时在同一个屏幕上并排画"火控学自己画的接触/锁定框"
     * 与我们的 ESM 绿框，并每 20 tick 打一行 {@code esm-debug: lock=… esm=…}。
     *
     * <p>存在的理由：玩家两次说"框还是有问题"但说不出是大小还是位置。算出来的尺寸再怎么推都只是
     * 推断；让<b>包体自己的绘制代码</b>和我们的框在同一帧、同一个中心上并排出现，尺寸差与中心差
     * 就是屏幕上的两个像素数字。</p>
     */
    private static boolean esmDebugFrame;

    /** 配置文件只读一次；{@code true} 表示已经读过（无论文件在不在）。 */
    private static boolean configRead;

    /** 上一次写 ecm 日志的 tick；{@code -1} 表示还没写过。 */
    private static long lastLogTick = -1L;

    private EcmState() {
    }

    /** 一条正在照我的雷达源，给 HUD 用：世界坐标 + 距今多少 tick。 */
    public record Source(UUID id, Vec3 position, int ageTicks) {
    }

    /** 一条源的内部记录；{@code lastSeen} 是服务端最后一次把这条威胁送给客户端的 tick。 */
    private static final class Track {
        private Vec3 position = Vec3.ZERO;
        private long lastSeen;
    }

    /** ECM 开着没有：HUD 只在开着的时候画绿框。 */
    public static boolean enabled() {
        readConfigOnce();
        return ecmEnabled;
    }

    /** 切换 ECM 并立刻落盘；关掉的这一下由 {@link #tick()} 清表并补一行 {@code state=off}。 */
    /** 最近一次收到的无线红石/遥控器信号键（只用于日志）。 */
    private static String signalKey = "?";

    /** 由雷达开关同款绑定（无线红石信号 / 两种遥控器）同步过来的频率键。 */
    public static void setSignalKey(String key) {
        if (key != null && !key.isBlank()) {
            signalKey = key;
        }
    }

    /**
     * 由服务器同步的信号状态驱动 ECM（与雷达开关使用同一套绑定：无线红石信号或两种遥控器）。
     *
     * <p>这是 1.80 的主触发路径；J 键只作为"没绑定任何触发源时的手动兜底"保留。</p>
     *
     * <p>1.80 ECM 独立绑定起，这一行带上<b>来源槽、键、目标计算机</b>：判据要能分清"是
     * wireless 那一槽的某个键"还是"3 号遥控器的某个键"，以及是哪一台给出的。</p>
     */
    public static void setFromSignal(boolean on, String source, String key,
            net.minecraft.core.BlockPos target) {
        readConfigOnce();
        String origin = source == null || source.isBlank() ? "signal" : source;
        String which = key == null || key.isBlank() ? signalKey : key;
        String where = target == null ? "-" : target.toShortString();
        if (ecmEnabled == on) {
            LOGGER.info("ecm: trigger source={} key={} state={} target={} changed=false",
                    origin, which, on ? "on" : "off", where);
            return;
        }
        ecmEnabled = on;
        saveConfig();
        LOGGER.info("ecm: trigger source={} key={} state={} target={} changed=true",
                origin, which, on ? "on" : "off", where);
    }

    /** 老签名（只有开/关）：来源写作 {@code signal}，其余照旧。 */
    public static void setFromSignal(boolean on) {
        setFromSignal(on, "signal", signalKey, null);
    }

    public static void toggle() {
        toggle("command");
    }

    /** 带来源的切换：{@code key|raw|command|test}，日志里一眼看出是哪条路触发的。 */
    public static void toggle(String source) {
        readConfigOnce();
        ecmEnabled = !ecmEnabled;
        saveConfig();
        LOGGER.info("ecm: toggle state={} source={}", ecmEnabled ? "on" : "off",
                source == null ? "command" : source);
        LOGGER.info("ecm: mode={}", ecmEnabled ? "on" : "off");
    }

    /**
     * 客户端每 tick 调一次。
     *
     * <p>fire control 的会话包是每 tick 一份的（{@code ServerAimSessionHandler} 在玩家 tick 里
     * 发 {@code RadarSessionPayload}），所以「这一 tick 表里还有它」就等于「这一 tick 还在照我」；
     * 表里没有了就不再刷新 {@code lastSeen}，由 {@link #prune(long)} 按 {@link #ECM_HOLD_TICKS}
     * 把方框收掉。</p>
     */
    public static void tick() {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level == null) {
                synchronized (TRACKS) {
                    TRACKS.clear();
                }
                lastLogTick = -1L;
                return;
            }
            long now = minecraft.level.getGameTime();
            if (!enabled()) {
                // 关掉 ECM 的这一刻起不能再有框：连同最后一条源一起清掉，日志里留一行 state=off。
                Source last = null;
                synchronized (TRACKS) {
                    if (!TRACKS.isEmpty()) {
                        Map.Entry<UUID, Track> first = TRACKS.entrySet().iterator().next();
                        last = new Source(first.getKey(), first.getValue().position, 0);
                        TRACKS.clear();
                    }
                }
                if (last != null) {
                    logSource(last, "off", now);
                }
                return;
            }
            if (ClientRadarState.isActive() && ClientRadarState.isAircraftMode()) {
                for (ClientRadarState.Threat threat : ClientRadarState.getThreats()) {
                    // 导弹不是雷达源：ECM 反的是照我的雷达，不是已经飞过来的弹。
                    if (threat.type() == RadarSessionPayload.ThreatType.MSL) {
                        continue;
                    }
                    synchronized (TRACKS) {
                        Track track = TRACKS.get(threat.id());
                        if (track == null) {
                            track = new Track();
                            TRACKS.put(threat.id(), track);
                        }
                        track.position = threat.position();
                        track.lastSeen = now;
                    }
                }
            }
            prune(now);
            logThrottled(now);
        } catch (Throwable ignored) {
            // HUD 的状态不许把一个 tick 拖下去。
        }
    }

    /** 当前要画的源（含淡出中的），{@code ageTicks} 由最后一次被照到算出来。 */
    public static List<Source> sources() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return List.of();
        }
        long now = minecraft.level.getGameTime();
        List<Source> result = new ArrayList<>();
        synchronized (TRACKS) {
            for (Map.Entry<UUID, Track> entry : TRACKS.entrySet()) {
                int age = ageOf(entry.getValue(), now);
                if (age > ECM_HOLD_TICKS) {
                    continue;
                }
                result.add(new Source(entry.getKey(), entry.getValue().position, age));
            }
        }
        return result;
    }

    /** 这条源还算不算「正在被照」。 */
    public static boolean fresh(int ageTicks) {
        return ageTicks <= ECM_FRESH_TICKS;
    }

    private static int ageOf(Track track, long now) {
        long age = now - track.lastSeen;
        if (age < 0L) {
            // 换维度或时间回退时别把它算成「很久以前」。
            return 0;
        }
        return (int) Math.min(age, (long) Integer.MAX_VALUE);
    }

    private static void prune(long now) {
        synchronized (TRACKS) {
            TRACKS.entrySet().removeIf(entry -> ageOf(entry.getValue(), now) > ECM_HOLD_TICKS);
        }
    }

    /**
     * 按 1 秒一行的节奏写一条 {@code ecm: source=... bearing=... dist=... state=...}。
     *
     * <p>优先报还在被照的（{@code on}），没有就报最近的那条淡出中的（{@code fading}），
     * 于是日志里既能看见「现在被谁照着」，也能看见「刚脱离谁」。</p>
     */
    private static void logThrottled(long now) {
        if (lastLogTick >= 0L && now - lastLogTick < LOG_INTERVAL_TICKS) {
            return;
        }
        Vec3 origin = ClientRadarState.getOrigin();
        Source fresh = null;
        Source nearestFading = null;
        double nearestDistance = Double.MAX_VALUE;
        synchronized (TRACKS) {
            for (Map.Entry<UUID, Track> entry : TRACKS.entrySet()) {
                int age = ageOf(entry.getValue(), now);
                if (age > ECM_HOLD_TICKS) {
                    continue;
                }
                Source source = new Source(entry.getKey(), entry.getValue().position, age);
                if (fresh == null && fresh(age)) {
                    fresh = source;
                    break;
                }
                double distance = entry.getValue().position.distanceToSqr(origin);
                if (distance < nearestDistance) {
                    nearestDistance = distance;
                    nearestFading = source;
                }
            }
        }
        Source pick = fresh != null ? fresh : nearestFading;
        if (pick == null) {
            return;
        }
        logSource(pick, fresh(pick.ageTicks()) ? "on" : "fading", now);
    }

    private static void logSource(Source source, String state, long now) {
        if (lastLogTick >= 0L && now - lastLogTick < LOG_INTERVAL_TICKS) {
            return;
        }
        lastLogTick = now;
        try {
            Vec3 delta = source.position().subtract(ClientRadarState.getOrigin());
            LOGGER.info(
                    "ecm: source={} bearing={} dist={} state={}",
                    source.id(),
                    String.format(Locale.ROOT, "%.1f", bearingDegrees(delta)),
                    String.format(Locale.ROOT, "%.0f", delta.length()),
                    state);
        } catch (Throwable ignored) {
            // 日志写不出来不是功能失效。
        }
    }

    /** 目标相对机头的方位角，正是雷达 HUD 上接触点的横轴。 */
    private static double bearingDegrees(Vec3 delta) {
        Vec3 forward = ClientRadarState.getForward();
        Vec3 up = ClientRadarState.getUp();
        if (forward.lengthSqr() < 1.0E-8) {
            return 0.0;
        }
        forward = forward.normalize();
        up = up.lengthSqr() < 1.0E-8 ? new Vec3(0.0, 1.0, 0.0) : up.normalize();
        Vec3 right = forward.cross(up);
        if (right.lengthSqr() < 1.0E-8) {
            return 0.0;
        }
        right = right.normalize();
        return Math.toDegrees(Math.atan2(delta.dot(right), delta.dot(forward)));
    }

    private static void readConfigOnce() {
        if (configRead) {
            return;
        }
        configRead = true;
        try {
            Path path = configPath();
            if (path == null || !Files.isRegularFile(path)) {
                return;
            }
            for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                String text = line.trim();
                if (text.isEmpty() || text.startsWith("#") || !text.contains("=")) {
                    continue;
                }
                int equals = text.indexOf('=');
                String key = text.substring(0, equals).trim();
                String value = text.substring(equals + 1).trim();
                if ("ecmEnabled".equalsIgnoreCase(key)) {
                    ecmEnabled = !"false".equalsIgnoreCase(value) && !"0".equals(value);
                } else if ("esmDebugFrame".equalsIgnoreCase(key)) {
                    esmDebugFrame = "true".equalsIgnoreCase(value) || "1".equals(value);
                }
            }
        } catch (Throwable ignored) {
            // 配置读不出来就用默认值（开）。
        }
    }

    /** 调试开关：并排画包体的接触框 + 我们的 ESM 框，并打尺寸/中心对。 */
    public static boolean debugFrame() {
        readConfigOnce();
        return esmDebugFrame;
    }

    private static void saveConfig() {
        try {
            Path path = configPath();
            if (path == null) {
                return;
            }
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(
                    path,
                    "# 火控之眼 1.80 机载雷达 ESM 模式（电子支援措施）\n"
                            + "# ecmEnabled=true：被雷达照射时，在雷达 HUD 上把照射源套成绿框；\n"
                            + "# 关掉之后已记下的源立刻清掉，HUD 状态行显示 ESM: OFF。\n"
                            + "# esmDebugFrame=true：并排画火控学自己的接触框与 ESM 绿框，"
                            + "并每 20 tick 打一行 esm-debug:（对尺寸/对中心用）。\n"
                            + "ecmEnabled=" + (ecmEnabled ? "true" : "false") + "\n"
                            + "esmDebugFrame=" + (esmDebugFrame ? "true" : "false") + "\n",
                    StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
            // 存不进去（只读目录）也不该影响这一次游戏。
        }
    }

    private static Path configPath() {
        try {
            return FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
        } catch (Throwable ignored) {
            return null;
        }
    }
}

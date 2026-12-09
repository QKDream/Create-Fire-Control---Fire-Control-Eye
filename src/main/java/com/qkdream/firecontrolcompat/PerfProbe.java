package com.qkdream.firecontrolcompat;

import java.util.Locale;

/**
 * 一个很小的分段计时器集合：每处一行 {@code perf: <name> calls=… avg-us=… max-us=… ticks=…}，
 * 每 100 tick 汇总一次，且**只在窗口内有调用时**才打。
 *
 * <h2>为什么要有它</h2>
 *
 * <p>1.80 之后"TPS 下降"这个报告，能被怀疑的地方有六处（盲区的地面查询、雷达开关的三通道读取、
 * APS 的每方块扫描、数学弹扫掠、ECM 框的结构盒解析、启动自检），它们各自都可能是几百微秒一次、
 * 也可能各自都只有零点几微秒。没有数字就只能靠猜，而猜错方向会把好好的代码改坏。所以先把每一处
 * 包成 {@code begin()/record()}，让现场日志自己说话。</p>
 *
 * <h2>用法</h2>
 *
 * <pre>
 *   long at = PerfProbe.APS_HOOK.begin();
 *   try { ... } finally { PerfProbe.APS_HOOK.record(at); }
 * </pre>
 *
 * <p>{@link #tickServer(long)} / {@link #tickClient(long)} 由每 tick 的钩子调用；服务器与客户端
 * 各有一份窗口，互不干扰（集成服务器两边都在跑，共用一个窗口会变成 50 tick）。</p>
 *
 * <p>本类刻意<b>不引用任何 Minecraft 类型</b>：它只是记账，出问题时可以用普通 javac 单独跑。</p>
 */
public final class PerfProbe {

    /** 一个报告窗口的长度，tick。 */
    public static final int WINDOW_TICKS = 100;

    /** 计时器属于哪一边；两边的窗口独立推进。 */
    public enum Side {
        SERVER,
        CLIENT
    }

    /** 一个被计时的位置。字段都是普通的 long，一次记录只是几次加法。 */
    public static final class Meter {

        private final String name;
        private final Side side;
        private long windowStart;
        private long calls;
        private long nanos;
        private long maxNanos;

        private Meter(String name, Side side) {
            this.name = name;
            this.side = side;
        }

        /** 取一个起点；配合 {@link #record(long)} 使用。 */
        public long begin() {
            return System.nanoTime();
        }

        /** 记一次调用。{@code startNanos} 是 {@link #begin()} 的返回值。 */
        public void record(long startNanos) {
            long span = System.nanoTime() - startNanos;
            if (span < 0L) {
                span = 0L;
            }
            this.calls++;
            this.nanos += span;
            if (span > this.maxNanos) {
                this.maxNanos = span;
            }
        }

        public String name() {
            return this.name;
        }

        private boolean due(long now) {
            if (this.windowStart == 0L) {
                this.windowStart = now;
                return false;
            }
            return now - this.windowStart >= WINDOW_TICKS;
        }

        private String report(long now) {
            long ticks = Math.max(1L, now - this.windowStart);
            long callsThisWindow = this.calls;
            double avgMicros = callsThisWindow == 0L
                    ? 0.0D : (double) this.nanos / 1000.0D / (double) callsThisWindow;
            long maxMicros = this.maxNanos / 1000L;
            this.windowStart = now;
            this.calls = 0L;
            this.nanos = 0L;
            this.maxNanos = 0L;
            if (callsThisWindow == 0L) {
                return null;
            }
            return String.format(Locale.ROOT,
                    "perf: %s calls=%d avg-us=%.1f max-us=%d ticks=%d side=%s",
                    this.name, callsThisWindow, avgMicros, maxMicros, ticks,
                    this.side.name().toLowerCase(Locale.ROOT));
        }
    }

    // ---- 服务器侧 -------------------------------------------------------------------------

    /** 低空盲区整道筛选（计算机雷达）。 */
    public static final Meter RADAR_BLIND = new Meter("radar-blind", Side.SERVER);

    /** 盲区里的地面查询（命中缓存时也在计时，所以缓存变快会直接反映在 avg-us 上）。 */
    public static final Meter RADAR_BLIND_GROUND = new Meter("radar-blind-ground", Side.SERVER);

    /** 雷达开关的四路输入读取。 */
    public static final Meter RADAR_POWER_INPUTS = new Meter("radar-power-inputs", Side.SERVER);

    /** ECM 五槽求值（每 {@code EcmInputs.PERIOD} tick 一次，含按键/终端读取）。 */
    public static final Meter ECM_EVAL = new Meter("ecm-eval", Side.SERVER);

    /** 已关辐射源坐标的组包与广播（含逐台投影）。 */
    public static final Meter RWR_BROADCAST = new Meter("rwr-broadcast", Side.SERVER);

    /** 一次"操作手按键"判定（三级兜底）。 */
    public static final Meter ESM_HOLD = new Meter("esm-hold", Side.SERVER);

    /** 雷达开关判据采样（{@code isRadarActive} 里被调用很多次，自带 20 tick 限频）。 */
    public static final Meter RADAR_TRIGGER = new Meter("radar-trigger", Side.SERVER);

    /** APS 的 {@code getEntitiesOfClass} 钩子（本模组加的那一段）。 */
    public static final Meter APS_HOOK = new Meter("aps-hook", Side.SERVER);

    /** 数学弹镜像取一次当前 tick 的弹表（有快照时很快）。 */
    public static final Meter MATH_MIRROR = new Meter("math-mirror", Side.SERVER);

    /**
     * 一次地形遮挡的 {@code level.clip}（{@link #OCCLUSION_CLIP} 只包这一句）。
     *
     * <p>1.80 的现场数字是"一条 3200 格的射线 0.5 秒"，而整条渲染链上唯一可能是这个量级的就是
     * 这一句：它要么在 Sable 的每次取样里查一次子关卡容器，要么在同步地加载区块。分开计时之后
     * 下一次开服就能分清，不必猜。</p>
     */
    public static final Meter OCCLUSION_CLIP = new Meter("occlusion-clip", Side.SERVER);

    /**
     * 一条长射线的降采样走位（粗查 + 命中段精查 + 目标端精查）。
     *
     * <p>它和 {@link #OCCLUSION_CLIP} 是同一件事的两种算法：短射线走 clip，长射线走这一条。两条
     * 行的 {@code avg-us} 直接可比，降采样的收益就是"clip 那一行的调用数掉下去、这一行的
     * avg-us 保持在毫秒级"。</p>
     */
    public static final Meter OCCLUSION_SAMPLE = new Meter("occlusion-sample", Side.SERVER);

    // ---- 客户端侧 -------------------------------------------------------------------------

    /** ECM 框的结构包围盒解析（每 20 tick 一次/源）。 */
    public static final Meter ECM_FRAME_RESOLVE = new Meter("ecm-frame-resolve", Side.CLIENT);

    private static final Meter[] ALL = {
            RADAR_BLIND,
            RADAR_BLIND_GROUND,
            RADAR_POWER_INPUTS,
            ECM_EVAL,
            RWR_BROADCAST,
            ESM_HOLD,
            RADAR_TRIGGER,
            APS_HOOK,
            MATH_MIRROR,
            OCCLUSION_CLIP,
            OCCLUSION_SAMPLE,
            ECM_FRAME_RESOLVE
    };

    private PerfProbe() {
    }

    /** 服务器每个 tick 调一次。 */
    public static void tickServer(long gameTick) {
        flush(Side.SERVER, gameTick);
    }

    /** 客户端每个 tick 调一次。 */
    public static void tickClient(long gameTick) {
        flush(Side.CLIENT, gameTick);
    }

    private static void flush(Side side, long now) {
        for (Meter meter : ALL) {
            if (meter.side != side || !meter.due(now)) {
                continue;
            }
            try {
                String line = meter.report(now);
                if (line != null) {
                    FireControlCompat.LOGGER.info(line);
                }
            } catch (Throwable ignored) {
                // 记账不该把游戏带下去。
            }
        }
    }
}

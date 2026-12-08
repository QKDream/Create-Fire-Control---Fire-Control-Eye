package com.qkdream.firecontrolcompat;

import java.util.Locale;

/**
 * Timing and counters for the terrain radar screen.
 *
 * <p>The screen was reported as "the radar makes the game stutter" with nothing in the log to
 * argue with: the pack prints what a radar scan costs as a whole, but the screen is one part of
 * that scan and the only part this mod casts rays for. These counters make the part measurable -
 * how many rays a sweep really casts, how many of them came back blocked, what one ray costs, and
 * how many were answered without a ray at all.</p>
 *
 * <p>One line every {@link #WINDOW_TICKS} ticks (five seconds at twenty ticks a second), in this
 * shape:</p>
 *
 * <pre>occlusion perf: calls=412 hits=37 avg-us=8.4 max-us=310 skipped-cache=288 skipped-range=0</pre>
 *
 * <p>The first five fields are the ones a player greps for; the two at the end say which of the
 * two cheap paths did the skipping, so a cache that never hits and a range gate that swallows
 * everything cannot be mistaken for each other.</p>
 *
 * <p>This class deliberately names no Minecraft type: it is the pure bookkeeping half of the
 * screen, so the offline benchmark can drive it - and {@link OcclusionCache} - with plain javac
 * and no game on the classpath.</p>
 *
 * @deprecated 1.80: these counters time <b>our own</b> raycast, which now only runs as a fallback
 *             on a pack without create-fire-control. On a normal pack the terrain pass is the
 *             upstream engine and its numbers are in the {@code occlusion: engine=upstream ...
 *             judged= visible= pending= hidden=} line instead; {@code /firecontrol occlusion}
 *             says {@code engine=upstream} so the zeros are not mistaken for a broken screen.
 */
@Deprecated
public final class OcclusionPerf {

    /** Length of one report window, in ticks: five seconds at twenty ticks a second. */
    public static final int WINDOW_TICKS = 100;

    // ---- current window -------------------------------------------------------------------
    private static long windowStart;
    private static long windowCalls;
    private static long windowHits;
    private static long windowNanos;
    private static long windowMaxNanos;
    private static long windowSkippedCache;
    private static long windowSkippedRange;

    // ---- what the command and the next report read ------------------------------------------
    private static long totalCalls;
    private static long totalHits;
    private static long totalSkippedCache;
    private static long totalSkippedRange;
    private static long lifetimeNanos;
    private static double lastAvgMicros;
    private static long lastMaxMicros;
    private static long lastWindowCalls;
    private static long lastWindowHits;

    // ---- the sweep in progress, so the status line can quote one tick ------------------------
    private static long sweepNanos;
    private static long sweepCalls;
    private static long lastSweepNanos;
    private static long lastSweepCalls;

    private OcclusionPerf() {
    }

    /**
     * Records one line-of-sight evaluation: how long it took and what it answered.
     *
     * @param nanos duration of the ray, from {@link System#nanoTime()}
     * @param hit   whether the ray came back blocked
     */
    public static void record(long nanos, boolean hit) {
        long span = nanos < 0L ? 0L : nanos;
        windowCalls++;
        totalCalls++;
        windowNanos += span;
        lifetimeNanos += span;
        sweepNanos += span;
        sweepCalls++;
        if (span > windowMaxNanos) {
            windowMaxNanos = span;
        }
        if (hit) {
            windowHits++;
            totalHits++;
        }
    }

    /** One ray that was not cast because the same sight line was already known to be clear. */
    public static void skipCache() {
        windowSkippedCache++;
        totalSkippedCache++;
    }

    /** One ray that was not cast because the contact is too far away for the screen to judge. */
    public static void skipRange() {
        windowSkippedRange++;
        totalSkippedRange++;
    }

    // ---- 降采样 / 预算 ------------------------------------------------------------------------
    //
    // 1.80 的现场数字是"一条 3200 格的 clip 0.55 秒"。一条射线要问的方块数是固定的，能省的只有
    // "问多少个"：这一组计数器就是回答这个 —— 粗查走了多少步、在命中的那一段精查了多少步、有多少
    // 接触因为"高速目标"或"预算用完"直接判了可见。

    private static long windowCoarse;
    private static long windowRefined;
    private static long windowSkippedFast;
    private static long windowSkippedBudget;
    private static long downsampleAt;
    private static long totalSkippedFast;
    private static long totalSkippedBudget;

    /** One coarse step of a downsampled ray. */
    public static void coarseStep() {
        windowCoarse++;
    }

    /** One refinement step inside the segment where the coarse walk hit something. */
    public static void refinedStep() {
        windowRefined++;
    }

    /** One contact skipped because it moves too fast for a ray to mean anything. */
    public static void skipFast() {
        windowSkippedFast++;
        totalSkippedFast++;
    }

    /** One contact skipped because this sweep's ray budget was already spent. */
    public static void skipBudget() {
        windowSkippedBudget++;
        totalSkippedBudget++;
    }

    /** Contacts skipped for speed since the process started. */
    public static long totalSkippedFast() {
        return totalSkippedFast;
    }

    /** Contacts skipped because the sweep's budget ran out, since the process started. */
    public static long totalSkippedBudget() {
        return totalSkippedBudget;
    }

    /**
     * Marks the start of one sweep, closing the previous one.
     *
     * <p>The report line speaks in five-second windows, but the question a lagging player actually
     * asks is "what did the last tick cost me". Closing the previous sweep here keeps that number
     * available without a second timing pass: it is the sum of the rays one sweep cast, in
     * microseconds. A sweep that cast nothing leaves the previous number standing, so a radar that
     * went quiet does not erase the evidence of what it cost while it was busy.</p>
     */
    public static void beginSweep() {
        if (sweepCalls > 0L) {
            lastSweepNanos = sweepNanos;
            lastSweepCalls = sweepCalls;
        }
        sweepNanos = 0L;
        sweepCalls = 0L;
    }

    /** What the last completed sweep's rays cost together, in microseconds. */
    public static double lastSweepMicros() {
        return lastSweepNanos / 1000.0D;
    }

    /** How many rays the last completed sweep cast. */
    public static long lastSweepCalls() {
        return lastSweepCalls;
    }

    /**
     * Ends a window and answers its report line, or {@code null} while the window is still open.
     *
     * <p>A window in which nothing at all happened prints nothing and is simply rolled over: an
     * idle radar is the normal case, and a line of zeroes every five seconds for every computer in
     * the world would be the very log spam this screen's other lines were throttled for.</p>
     */
    public static String reportIfDue(long tick) {
        if (tick - windowStart < WINDOW_TICKS) {
            return null;
        }
        long ticks = tick - windowStart;
        windowStart = tick;
        if (windowCalls == 0L && windowSkippedCache == 0L && windowSkippedRange == 0L) {
            resetWindow();
            return null;
        }
        double avgMicros = windowCalls == 0L ? 0.0D : (double) windowNanos / 1000.0D / (double) windowCalls;
        long maxMicros = windowMaxNanos / 1000L;
        lastAvgMicros = avgMicros;
        lastMaxMicros = maxMicros;
        lastWindowCalls = windowCalls;
        lastWindowHits = windowHits;
        String line = String.format(Locale.ROOT,
                "occlusion perf: calls=%d hits=%d avg-us=%.1f max-us=%d skipped-cache=%d"
                        + " skipped-range=%d skipped-fast=%d skipped-budget=%d ticks=%d",
                windowCalls, windowHits, avgMicros, maxMicros, windowSkippedCache,
                windowSkippedRange, windowSkippedFast, windowSkippedBudget, ticks);
        resetWindow();
        return line;
    }

    /**
     * 降采样那条线，用自己的窗口（和 {@code occlusion perf:} 相差几 tick，无所谓）。
     *
     * <pre>occlusion downsample: coarse-steps=… refined-steps=… skipped-fast=n skipped-budget=n ticks=…</pre>
     *
     * <p>它回答的是"长射线现在怎么算的"：粗查多少步、命中段精查多少步、又有多少接触被速度或
     * 预算放过。{@code coarse-steps} 与 {@code refined-steps} 的比值就是降到 8 格采样之后实际
     * 问了多少个方块 —— 跟改前"每条 3200 格射线问 3200~6400 个方块"直接可比。</p>
     */
    public static String downsampleIfDue(long tick) {
        if (downsampleAt != 0L && tick - downsampleAt < WINDOW_TICKS) {
            return null;
        }
        long ticks = downsampleAt == 0L ? WINDOW_TICKS : tick - downsampleAt;
        downsampleAt = tick;
        long coarse = windowCoarse;
        long refined = windowRefined;
        long fast = windowSkippedFast;
        long budget = windowSkippedBudget;
        windowCoarse = 0L;
        windowRefined = 0L;
        if (coarse == 0L && refined == 0L && fast == 0L && budget == 0L) {
            return null;
        }
        return String.format(Locale.ROOT,
                "occlusion downsample: coarse-steps=%d refined-steps=%d skipped-fast=%d"
                        + " skipped-budget=%d ticks=%d",
                coarse, refined, fast, budget, ticks);
    }

    private static void resetWindow() {
        windowCalls = 0L;
        windowHits = 0L;
        windowNanos = 0L;
        windowMaxNanos = 0L;
        windowSkippedCache = 0L;
        windowSkippedRange = 0L;
        // skipped-fast / skipped-budget 不在这里清：它们是 {@link #downsampleIfDue} 的窗口，
        // 两个窗口的边界相差几 tick，先关哪个都不该把另一个的数字吃掉。
    }

    /** Rays cast since the process started. */
    public static long totalCalls() {
        return totalCalls;
    }

    /** Rays that came back blocked since the process started. */
    public static long totalHits() {
        return totalHits;
    }

    /** Rays answered from the cache instead of being cast. */
    public static long totalSkippedCache() {
        return totalSkippedCache;
    }

    /** Rays skipped because the contact was beyond the screen's range. */
    public static long totalSkippedRange() {
        return totalSkippedRange;
    }

    /** Average cost of one ray over the last closed window, in microseconds. */
    public static double lastAvgMicros() {
        return lastAvgMicros;
    }

    /** Worst single ray over the last closed window, in microseconds. */
    public static long lastMaxMicros() {
        return lastMaxMicros;
    }

    /** Rays cast in the last closed window. */
    public static long lastWindowCalls() {
        return lastWindowCalls;
    }

    /** Rays that came back blocked in the last closed window. */
    public static long lastWindowHits() {
        return lastWindowHits;
    }

    /** Average over the whole process, in microseconds; zero before the first ray. */
    public static double lifetimeAvgMicros() {
        return totalCalls == 0L ? 0.0D : (double) lifetimeNanos / 1000.0D / (double) totalCalls;
    }

    /** Clears every counter; used by the offline benchmark, never by the game. */
    public static void reset() {
        resetWindow();
        windowStart = 0L;
        totalCalls = 0L;
        totalHits = 0L;
        totalSkippedCache = 0L;
        totalSkippedRange = 0L;
        lifetimeNanos = 0L;
        lastAvgMicros = 0.0D;
        lastMaxMicros = 0L;
        lastWindowCalls = 0L;
        lastWindowHits = 0L;
        sweepNanos = 0L;
        sweepCalls = 0L;
        lastSweepNanos = 0L;
        lastSweepCalls = 0L;
    }
}

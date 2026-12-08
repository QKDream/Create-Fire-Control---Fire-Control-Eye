package com.qkdream.firecontrolcompat;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 雷达地形遮蔽的上游引擎：{@code com.hooya.stabilizedturret.content.controller.RadarVisibility}。
 *
 * <p>1.80 起地形遮蔽不再由本 mod 自己发射线。上游为雷达专门写了这一套（521 行，源码可读），
 * 它的契约比我们的射线强得多，也正是 1.80 TPS 报告里缺的那几样：</p>
 *
 * <ul>
 *   <li><b>无区块加载</b>：只在 {@code getChunkNow} 拿到的区块上读，缺的区块走
 *       {@code chunkMap.read(...)} 的异步快照 + 独立线程池 {@code "Radar terrain decoder"}
 *       （2 线程、低优先级），主线程一次都不等磁盘。</li>
 *   <li><b>PalettedContainer 直读</b>：按 16 格 section 做 DDA，先看调色板
 *       {@code maybeHas}、再看层掩码，空的天空/空的调色板是常数开销，不走
 *       {@code getBlockState}。</li>
 *   <li><b>有界</b>：一次扫描最多 {@code MAX_RAYS_PER_SCAN=64} 条射线，一 tick 全维度最多
 *       {@code MAX_WORLD_STEPS=16384} 步、{@code MAX_WORLD_READS=128} 次读取（在跟踪的目标另给
 *       {@code MAX_TRACK_READS=126}），待定最多 {@code MAX_PENDING_READS=128}；缓存上限
 *       {@code MAX_CACHE_TARGETS=4096}。</li>
 *   <li><b>异步结果不丢</b>：没读完的射线进 {@code PENDING}（本类沿用
 *       {@code PENDING_TRACK_TICKS=12} 的语义，用 {@code isPending} 问），下一 tick 接着走。</li>
 * </ul>
 *
 * <h2>为什么本类长得这么小心</h2>
 *
 * <p>上游是<strong>软依赖</strong>：整合包里没有 create-fire-control 时这个类照样要能加载、能
 * 跑。所以两个规矩：</p>
 *
 * <ol>
 *   <li>本类（外层）的字段、方法签名、常量里<b>一个上游类型都不出现</b>；上游类型只出现在
 *       {@link Engine} 这个嵌套类的字节码里。JVM 是惰性解析的，嵌套类只在第一次被调用时加载，
 *       于是上游缺失时抛出来的是一个 {@link NoClassDefFoundError}，被这一层的
 *       {@code catch (Throwable)} 收住，退回本 mod 自己的射线。</li>
 *   <li>能力探测只问一次（{@link #available()}），结果缓存；探测不到的日志只打一行，不刷屏。</li>
 * </ol>
 *
 * <h2>判据方向</h2>
 *
 * <p>上游的 {@code scan(...)} 返回的是「确认可见」的 id 集合，上游自己的用法是
 * {@code contacts.removeIf(!visible.contains(id))} —— 也就是<b>没有确认可见就先不画</b>。我们没有
 * 照抄这一条：先不画会让雷达在开启后的头几 tick 空一阵（射线还在 {@code PENDING}），而这条链路
 * 一贯的约定是「宁可多显示，不可误杀」。所以这里只在<b>上游明确判了挡</b>的时候才剔：
 * {@code !visible.contains(id) && !isPending(id)}。{@code PENDING} 的接触本 tick 保留，等下一 tick
 * 的确认。这条差别只朝"多显示"的方向偏，不会把看得见的目标藏起来。</p>
 */
public final class RadarTerrain {

    /**
     * 上游引擎的类名。写成字符串是故意的：编译期不需要它，运行期缺了也不会让本类加载失败。
     */
    public static final String ENGINE_CLASS =
            "com.hooya.stabilizedturret.content.controller.RadarVisibility";

    /** 探测结果：还没问过。 */
    private static final int UNKNOWN = 0;

    /** 探测结果：上游在。 */
    private static final int PRESENT = 1;

    /** 探测结果：上游不在，本 mod 自己的射线兜底。 */
    private static final int ABSENT = 2;

    /** {@link #ENGINE_CLASS} 在不在；见类注释。 */
    private static volatile int probe = UNKNOWN;

    /** 失败日志的限频：一条射线失败一百次也只写一行。 */
    private static long failureLogAt = Long.MIN_VALUE / 2L;

    /** 两条失败日志之间至少隔多少毫秒。 */
    private static final long FAILURE_LOG_MILLIS = 10_000L;

    private RadarTerrain() {
    }

    /**
     * 一个要被判定的接触，只带判定需要的东西。
     *
     * <p>两种接触表（火控计算机的 {@code RadarContact} 与显示器的 {@code Contact}）字段名不同，
     * 这里统一成 id / 中心 / 包围盒 / 成员，调用方各写一个两行的适配器。</p>
     *
     * @param id      目标 id（上游 {@code Target.id()}），也是结果集合的键
     * @param center  世界系中心
     * @param bounds  世界系包围盒，可为 {@code null}
     * @param members 同一台载具的成员 id，可为 {@code null}
     */
    public record Spot(UUID id, Vec3 center, AABB bounds, Set<UUID> members) {
    }

    /**
     * 一次判定的结果。
     *
     * @param hidden  要剔掉的 id（上游明确判了挡的）
     * @param total   参与判定的目标数
     * @param visible 上游确认可见的数量
     * @param pending 上游还没读完、本 tick 保留的数量
     * @param own     作为"自己"排除掉的结构数
     */
    public record Verdict(Set<UUID> hidden, int total, int visible, int pending, int own) {

        /** 一个什么都没有的结果。 */
        public static final Verdict EMPTY = new Verdict(Set.of(), 0, 0, 0, 0);
    }

    /**
     * 上游引擎在不在。只探测一次，之后读缓存。
     *
     * <p>探测用 {@code Class.forName(name, false, loader)}：{@code false} 表示只加载不初始化，
     * 所以这一步不会触发上游的静态初始化（它的两个静态表 + 线程池都是第一次真正射束时才付的钱）。</p>
     */
    public static boolean available() {
        int state = probe;
        if (state == UNKNOWN) {
            state = detect();
            probe = state;
        }
        return state == PRESENT;
    }

    private static int detect() {
        ClassLoader loader = RadarTerrain.class.getClassLoader();
        try {
            Class.forName(ENGINE_CLASS, false, loader);
        } catch (Throwable missing) {
            FireControlCompat.LOGGER.info(
                    "occlusion: engine=own-raycast reason=upstream-absent class={} ({})"
                            + " note=\"上游 RadarVisibility 不在，自己的射线兜底\"",
                    ENGINE_CLASS, missing.getClass().getSimpleName());
            return ABSENT;
        }
        FireControlCompat.LOGGER.info(
                "occlusion: engine=upstream class={} own-raycast=retired"
                        + " note=\"地形遮蔽已改走上游引擎，自己的射线已停用（只在缺上游时兜底）\"",
                ENGINE_CLASS);
        return PRESENT;
    }

    /** 一行说清"这次判定会走哪条链路"，给启动日志用。 */
    public static String engineName() {
        return available() ? "upstream" : "own-raycast";
    }

    /**
     * 走过上游一次扫描，问这批接触里哪些<b>确定</b>被地形挡住了。
     *
     * @param level    雷达所在的关卡（必须是服务端的；不是就返回 {@code null} 让调用方兜底）
     * @param origin   雷达天线位置，世界系
     * @param radarKey 这部雷达的身份（用方块实体对象本身最好；为 {@code null} 时按关卡共用一份）
     * @param own      这部雷达"自己"的结构 id（不参与遮挡，否则自己的船体会挡住自己的接触）
     * @param spots    要判定的接触
     * @return 判定结果；上游不在、调用失败、或者上下文不支持（客户端关卡）时返回 {@code null}
     */
    public static Verdict inspect(
            Level level,
            Vec3 origin,
            Object radarKey,
            Set<UUID> own,
            List<Spot> spots
    ) {
        if (level == null || origin == null || spots == null || spots.isEmpty()) {
            return Verdict.EMPTY;
        }
        if (!available()) {
            return null;
        }
        try {
            return Engine.inspect(level, origin, radarKey == null ? level : radarKey, own, spots);
        } catch (Throwable failure) {
            reportFailure(failure);
            return null;
        }
    }

    /**
     * 单个目标的即时判定，给"这条接触还该不该加进列表"那一类调用点用。
     *
     * @return {@link Boolean#TRUE} 看得见、{@link Boolean#FALSE} 挡住了、{@code null} 上游不可用
     */
    public static Boolean clearNow(
            Level level,
            Vec3 origin,
            Object radarKey,
            Set<UUID> own,
            Spot spot
    ) {
        if (level == null || origin == null || spot == null || spot.id() == null) {
            return Boolean.TRUE;
        }
        if (!available()) {
            return null;
        }
        try {
            return Engine.clearNow(level, origin, radarKey == null ? level : radarKey, own, spot);
        } catch (Throwable failure) {
            reportFailure(failure);
            return null;
        }
    }

    /**
     * 丢掉所有活着的上游扫描器。
     *
     * <p>开关一动就调：上游的 {@code samples} / {@code pending} 是按雷达累积的，换一种判定模式
     * 之后那些答案不再是同一个问题的答案，留着只会让第一次扫描给出上一轮几何的结论。</p>
     */
    public static void forget() {
        if (probe != PRESENT) {
            return;
        }
        try {
            Engine.forget();
        } catch (Throwable ignored) {
            // 清不掉就让它自然老化：上游自己的 ttl 最长 40 tick。
        }
    }

    /** 失败一行，限频；失败本身绝不影响雷达（调用方会退回自己的射线）。 */
    private static void reportFailure(Throwable failure) {
        try {
            long now = System.nanoTime() / 1_000_000L;
            if (now - failureLogAt < FAILURE_LOG_MILLIS) {
                return;
            }
            failureLogAt = now;
            FireControlCompat.LOGGER.info(
                    "occlusion: upstream failed, falling back to the own raycast: {}",
                    failure.toString());
        } catch (Throwable ignored) {
            // 日志失败不值得再抛一次
        }
    }

    /**
     * 真正碰上游类型的那一层。
     *
     * <p>上游缺失时这个类加载失败，抛到 {@link #inspect} / {@link #clearNow} 的
     * {@code catch (Throwable)} 里 —— 外层的字段和方法签名里没有任何上游类型，所以外层本身不会
     * 因为上游缺失而加载失败。</p>
     */
    private static final class Engine {

        /** 一部雷达一份扫描器：上游的 cursor / samples / pending 都是实例状态。 */
        private static final WeakHashMap<Object, Object> SCANNERS = new WeakHashMap<>();

        /** 扫描器表的上限；到顶就整张扔掉（重建的代价只是下一 tick 重新确认一次）。 */
        private static final int MAX_SCANNERS = 256;

        private Engine() {
        }

        private static Object scannerFor(Object key) {
            synchronized (SCANNERS) {
                Object existing = SCANNERS.get(key);
                if (existing != null) {
                    return existing;
                }
                if (SCANNERS.size() >= MAX_SCANNERS) {
                    SCANNERS.clear();
                }
                Object created = new com.hooya.stabilizedturret.content.controller.RadarVisibility();
                SCANNERS.put(key, created);
                return created;
            }
        }

        private static void forget() {
            synchronized (SCANNERS) {
                SCANNERS.clear();
            }
        }

        private static Verdict inspect(
                Level level,
                Vec3 origin,
                Object scannerKey,
                Set<UUID> own,
                List<Spot> spots
        ) {
            // 上游的 scan(...) 在容器根不是 ServerLevel 时返回空集合（"什么都看不见"）。照它用
            // 会把整张雷达图清空，所以那种上下文直接不走上游：调用方退回自己的射线。
            if (!(level instanceof net.minecraft.server.level.ServerLevel)) {
                return null;
            }
            List<com.hooya.stabilizedturret.content.controller.RadarVisibility.Target> targets =
                    new ArrayList<>(spots.size());
            for (Spot spot : spots) {
                if (spot == null || spot.id() == null || spot.center() == null) {
                    continue;
                }
                AABB bounds = spot.bounds() == null ? new AABB(spot.center(), spot.center()) : spot.bounds();
                Set<UUID> members = spot.members() == null ? Set.of() : spot.members();
                targets.add(new com.hooya.stabilizedturret.content.controller.RadarVisibility.Target(
                        spot.id(), spot.center(), bounds, members));
            }
            if (targets.isEmpty()) {
                return Verdict.EMPTY;
            }
            Object scanner = scannerFor(scannerKey);
            com.hooya.stabilizedturret.content.controller.RadarVisibility engine =
                    (com.hooya.stabilizedturret.content.controller.RadarVisibility) scanner;
            Set<UUID> teammates = own == null ? Set.of() : own;
            // 优先级集合留空：那是上游自己的"锁定目标先算"表，本 mod 不接管它的锁定记忆，而空集合
            // 只是让那个优先轮转不跑，后面的轮转照旧覆盖每一个目标 —— 不影响任何一条判定结论。
            Set<UUID> visible = engine.scan(level, origin, teammates, targets, Set.of());
            Set<UUID> hidden = new LinkedHashSet<>();
            int pending = 0;
            for (com.hooya.stabilizedturret.content.controller.RadarVisibility.Target target : targets) {
                if (visible.contains(target.id())) {
                    continue;
                }
                if (engine.isPending(target.id())) {
                    // 射线还没读完：没有证据说它被挡，本 tick 保留（见类注释的判据方向）。
                    pending++;
                    continue;
                }
                hidden.add(target.id());
            }
            return new Verdict(
                    Collections.unmodifiableSet(hidden), targets.size(), visible.size(), pending,
                    teammates.size());
        }

        private static Boolean clearNow(
                Level level,
                Vec3 origin,
                Object scannerKey,
                Set<UUID> own,
                Spot spot
        ) {
            if (!(level instanceof net.minecraft.server.level.ServerLevel)) {
                return null;
            }
            AABB bounds = spot.bounds() == null ? new AABB(spot.center(), spot.center()) : spot.bounds();
            Set<UUID> members = spot.members() == null ? Set.of() : spot.members();
            com.hooya.stabilizedturret.content.controller.RadarVisibility.Target target =
                    new com.hooya.stabilizedturret.content.controller.RadarVisibility.Target(
                            spot.id(), spot.center(), bounds, members);
            com.hooya.stabilizedturret.content.controller.RadarVisibility engine =
                    (com.hooya.stabilizedturret.content.controller.RadarVisibility) scannerFor(scannerKey);
            var result = engine.checkNow(level, origin, own == null ? Set.of() : own, target);
            return switch (result) {
                // PENDING 是"还没读完"，不是"挡住了"。
                case BLOCKED -> Boolean.FALSE;
                case CLEAR, PENDING -> Boolean.TRUE;
            };
        }
    }

    /**
     * 给没有 id 的调用点合成一个稳定 id（{@code overlooks} 那种"就一个坐标"的判定）。
     *
     * <p>按维度和取整坐标生成：同一个目标在同一格上永远是同一个 id，上游缓存的
     * {@code PENDING} 才能跨 tick 接上；目标挪了格就是新 id，等一次新的确认 —— 正是要的语义。</p>
     */
    public static UUID syntheticId(Level level, Vec3 at) {
        String dimension = "-";
        try {
            dimension = level == null ? "-" : level.dimension().location().toString();
        } catch (Throwable ignored) {
            // 读不到维度就用 '-'：只影响缓存命中，不影响判定。
        }
        String key = dimension + '@' + Math.floor(at.x) + ',' + Math.floor(at.y) + ',' + Math.floor(at.z);
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }
}

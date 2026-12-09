package com.qkdream.firecontrolcompat;

import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 雷达低空盲区：地球曲率挡住了贴地目标。
 *
 * <p>真实雷达看不见地平线以下的东西，而地平线的距离只取决于天线高度。这里用一个可调的
 * 近似模型复现同一件事：</p>
 *
 * <ul>
 *   <li><b>距离</b>：{@link #BLIND_START_DISTANCE} 格以内完全不受影响。这个距离以外，
 *       贴地目标必须高出它脚下的地面至少 {@code 20 * (d/2000)^2} 格才看得见
 *       （{@link #BLIND_HEIGHT_AT_2000} 与 {@link #BLIND_HEIGHT_GROWTH}）。</li>
 *   <li><b>架高</b>：雷达每高出脚下地面一格，就从上面那个要求高度里扣掉
 *       {@link #RADAR_HEIGHT_RELIEF} 格。扣到零以下就是没有盲区。贴地架的雷达（架高 0）
 *       在 3200 格处要 51.2 格高度。</li>
 * </ul>
 *
 * <h2>本轮（仍为 1.80）：先判"是不是空中目标"，再判门槛</h2>
 *
 * <p><b>0. 地面目标直接放行</b>（{@link #GROUND_HUGGING_HEIGHT}）：目标最低点高出<b>它自己
 * 脚下</b>的地面不到 {@code 4} 格 ⇒ 它站在地上（车、船、低空掠袭的弹），盲区不判它。这一条
 * 是本轮补的，也是报告 ④/⑥ 的根因：上一版把"贴地 ⇒ 看不见"当成判据二，于是在 3 km 外把一部
 * 地面雷达的<b>全部地面接触</b>判成盲区剔掉（现场日志
 * {@code alt=-47.9 range=2979.9 hidden=true}，地面 -48.0），地面 TWS 一个目标都不剩。盲区的
 * 本意是"空中目标被地平线挡住"，不是"地面雷达看不见地面"。</p>
 *
 * <p><b>1. 判据（只对空中目标）</b>是<b>绝对高度</b>：目标最低点必须高于
 * {@code 雷达脚下地面 + max(0, need - 架高 * relief)}。它管的是"目标比雷达脚下的地面还低"
 * 那半边 —— 山谷上空的目标、海面以下的潜望镜。</p>
 *
 * <p>1.80 还有一条"目标贴着它自己的地面就算看不见"（当时的判据二）：它正是上面第 0 条要
 * 取代的东西 —— 贴在<b>它自己</b>地面上的目标就是地面目标，按第 0 条放行。地形整体抬升
 * （山顶雷达看山顶目标）同样放行，因为那时目标的绝对高度通常已经在门槛以上。</p>
 *
 * <p>为什么判据一不拿雷达的绝对 Y 当架高：那样一部摆在 y=70 的普通岸基雷达会白拿
 * {@code 70 * relief} 的减免，2000 格处的门限当场消失。所以架高的参考面是<b>雷达脚下的
 * 地面</b>（{@link Heightmap.Types#WORLD_SURFACE}）：地形起伏不替雷达免掉盲区，塔架、桅杆、
 * 飞行中的平台会。</p>
 *
 * <p>{@link #RADAR_HEIGHT_RELIEF} 取 0.6 而不是 0.5：3200 格处的门槛是 51.2 格，架高 100 格
 * 要"抵得掉"它，每格至少得抵 0.512。取 0.6 之后"抬高 100 格 ⇒ 3200 格贴地目标重新可见"是
 * 成立的（0.5 时只剩 1.2 格门槛，判据反而还把目标挡在外面）。</p>
 *
 * <p>目标高度取包围盒的<b>最低点</b>：一件斜着扎下来的弹，或者一条正在爬升的船，只要它
 * 最低的那一格还在门槛以下就算看不见，这是保守的一侧。Sable 子关卡上的目标用的是世界系
 * 包围盒（接触表里给的本来就是世界系）。</p>
 *
 * <p><b>这一段和地形遮挡是两条链路，互不合并。</b>{@code OcclusionSwitch} 关掉的只是
 * {@code CompatScanner} 的地形遮蔽（1.80 起是上游 {@code RadarVisibility}，见
 * {@link RadarTerrain}）；盲区在接触生成之后、写进接触表之前另外跑一遍，命令关掉遮挡也不会把
 * 曲率一起关掉，反过来也一样。</p>
 *
 * <p>本类<b>不依赖那条链路</b>：它一次方块射线都不发，只读
 * {@link Heightmap.Types#WORLD_SURFACE} 的高度图（每个 (x,z) 20 tick 缓存一次），判据是纯几何的
 * —— 水平距离与高度差。所以地形那一侧换成上游引擎、或者整个停用，盲区照旧生效；反过来把盲区
 * 删掉也不会让地形遮蔽少一个字节。</p>
 *
 * <p>调用点有两处，都在"接触全部生成之后、写进接触表之前"：</p>
 * <ul>
 *   <li>{@link #apply} —— 火控计算机的雷达（{@code ControllerRadarScanMixin}），列表已经过
 *       本 mod 的两次 append（{@code appendRadarContacts} / {@code appendOverheadContacts}）。</li>
 *   <li>{@link #applyDisplay} —— 显示连接器的雷达（{@code ConnectedDisplayScanMixin}）。</li>
 * </ul>
 *
 * <h2>日志</h2>
 *
 * <p>进场那行是<b>无条件</b>的（每部雷达前 {@link #LOG_ENTRY_FREE_LINES} 次必打，之后每
 * {@link #LOG_INTERVAL_TICKS} tick 一行），不管有没有接触被剔掉。上一轮只有"剔掉了才打"的
 * 行，于是"钩子没跑"和"钩子跑了但一个都没剔"在日志里长得一模一样 —— 现场就是靠这一条
 * 分不出到底是哪一种。接触那行把 {@code target-y} 和判定结果 {@code visible=} 一起写出来，
 * 放行的接触也写（每批上限 {@link #LOG_LINES_PER_BATCH} 条接触，每条两行）。</p>
 */
public final class RadarBlindZone {

    /** 盲区从这个水平距离开始生效，格。以内完全按原来的判定走。 */
    public static final double BLIND_START_DISTANCE = 2000.0D;

    /** 正好在 {@link #BLIND_START_DISTANCE} 处需要的高度，格。 */
    /** 2000 格处的地平线遮挡高度（1.80 修正：20 → 80，3200 格⇒约 205 格）。 */
    public static final double BLIND_HEIGHT_AT_2000 = 80.0D;

    /**
     * 高度随距离的增长率：{@code need = 20 * (d/2000) ^ growth}。
     *
     * <p>2 的意思是按平方走 —— 与真实地球曲率的形状一致（{@code d^2 / 2R}），3000 格处是
     * 45 格，3200 格处是 51.2 格，4000 格处是 80 格。</p>
     */
    public static final double BLIND_HEIGHT_GROWTH = 2.0D;

    /**
     * 雷达每高出脚下地面一格，抵掉多少格要求高度。
     *
     * <p>0.6 = 架高 100 格抵掉 60 格，刚好越过 3200 格处的 51.2 格门槛（见类注释）。</p>
     */
    /** 雷达架高对盲区的抵消系数（1.80 修正：0.6 → 0.2，架高不再轻易抹掉盲区）。 */
    public static final double RADAR_HEIGHT_RELIEF = 0.2D;

    /** 高度比较的容差，避免"正好等于门槛"的目标因为浮点抖动被剔掉。 */
    private static final double ALTITUDE_EPSILON = 1.0E-6D;

    /**
     * 目标最低点高出<b>它自己脚下地面</b>多少格以内，算"地面目标"，盲区<b>不判</b>它。
     *
     * <h2>为什么盲区只管空中目标（本轮修正，用户实测 ④）</h2>
     *
     * <p>1.80 的判据二是"目标贴着它自己的地面 ⇒ 看不见"。它在物理上说得通（地平线以下），
     * 但把一部<b>地面</b>雷达的全部地面接触都判成了盲区：现场日志
     * {@code lowalt-blind: scope=controller alt=-47.9 range=2979.9 hidden=true}
     * —— 一辆停在 y=-47.9、地面 -48.0 的车，在 3 km 外被当作"被地平线挡住"剔掉了，
     * 于是地面 TWS 一个地面目标都留不下（报告 ④），巡航弹也拿不到地面锁定（⑥）。</p>
     *
     * <p>所以判据改成<b>单向</b>的：盲区只在"目标确实离地"时才生效。离地判据就是这一条 ——
     * 最低点高出脚下地面超过 {@code 4} 格。贴地的车、船、低空掠袭的弹（离地 ≤ 4 格）一律放行；
     * 真正的空中目标（飞机、爬升中的弹）照旧按曲率门限判。放行的那一侧有日志
     * {@code reason=ground-target}，所以"没剔"和"没跑"在日志里分得开。</p>
     */
    private static final double GROUND_HUGGING_HEIGHT = 4.0D;

    /**
     * 包围盒的中心离接触中心多远之内还算"同一个坐标系"，格。
     *
     * <p>一件被打中的弹、一条船，盒子和中心的偏差都在个位数；差值到几十格的，是坐标空间
     * 换了地方（Sable 结构上的实体），那种盒子不能拿来读高度。</p>
     */
    private static final double BOX_TRUST_RANGE = 64.0D;

    /**
     * 一批最多打印多少条接触判定。
     *
     * <p>1.80 起一条接触打两行（判据行 {@code lowalt-blind:} 与明细行 {@code radar blind:}），
     * 所以这个数从 19 降到 10 —— 一批的<b>总行数</b>因此和以前一样（约二十行 / 40 tick /
     * 每部雷达），加了一行判据而没有把日志本身变成卡顿源。</p>
     */
    private static final int LOG_LINES_PER_BATCH = 10;

    /** 同一部雷达两批 {@code radar blind:} 之间至少隔多少 tick。 */
    private static final int LOG_INTERVAL_TICKS = 40;

    /** 每部雷达进场那行无条件打印多少次；之后交给 {@link #LOG_INTERVAL_TICKS} 节流。 */
    private static final int LOG_ENTRY_FREE_LINES = 5;

    /**
     * 每部雷达上一次打印的 tick，键是它的水平位置。
     *
     * <p>按雷达分开记而不是用一个全局时间戳：一片空域里同时有几部雷达时，全局节流会让
     * 只有一部雷达的 {@code radar blind:} 行出现，另一部看起来像"根本没跑盲区判定"。
     * 表本身很小（上限 {@link #LOG_TRACKED_RADARS} 条），多了就整张清掉重来。</p>
     */
    private static final Map<String, Long> LOG_AT = new HashMap<>();

    /** 每部雷达已经无条件打过几行进场日志。 */
    private static final Map<String, Integer> LOG_ENTRIES = new HashMap<>();

    /** 这两张表最多记多少部雷达。 */
    private static final int LOG_TRACKED_RADARS = 64;

    /**
     * 地面高度缓存：{@code (x,z) → (tick, y)}，{@link #GROUND_CACHE_TICKS} tick 内复用。
     *
     * <p>为什么需要：一次雷达扫描里，架高要查一次"雷达脚下"，判据二<b>每个接触</b>还要再查一次
     * "目标脚下"。3200 格外的接触每 2 tick 就要重算一次，而地形在 20 tick 内基本不变。不缓存的话
     * 这一层就是"接触数 × 每 tick"，正是 1.80 TPS 报告里被点名的那条。</p>
     *
     * <p>表很小（上限 {@link #GROUND_CACHE_MAX}），换维度时整张清掉 —— 不同维度的 (x,z) 会撞键，
     * 而一个维度内同一列的地面只跟方块变化有关，20 tick 的滞后看不出来。</p>
     */
    private static final Map<Long, Ground> GROUND_CACHE = new HashMap<>();

    /** 地面高度缓存的有效期，tick。 */
    private static final int GROUND_CACHE_TICKS = 20;

    /** 地面高度缓存最多记多少列。 */
    private static final int GROUND_CACHE_MAX = 4096;

    /** 缓存属于哪个关卡，换了就整张清掉。 */
    private static Level groundCacheLevel;

    /**
     * {@code rootLevel} 的记忆化：Sable 的容器查询是一次关卡遍历，而一次扫描里每个接触都要问
     * 一次"这一层的主世界是哪一层"。同一个 level 对象的答案不会变，所以记一条就够。
     */
    private static Level rootMemoIn;
    private static Level rootMemoOut;

    /** 一列地面的读数。 */
    private record Ground(long at, double y) {
    }

    private RadarBlindZone() {
    }

    /** 一次盲区筛选的结果，供调用方打印或调试。 */
    public record Report(int total, int kept, int culled, double radarHeight, String reason) {

        public boolean culledAnything() {
            return this.culled > 0;
        }
    }

    /** 距离 {@code d} 处、架高为零的雷达需要多少格高度才能看见贴地目标。 */
    public static double requiredHeight(double distance) {
        if (!(distance > BLIND_START_DISTANCE)) {
            // 也顺带挡掉 NaN 和负数：2000 格以内（以及算不出距离的）不生效。
            return 0.0D;
        }
        double ratio = distance / BLIND_START_DISTANCE;
        return BLIND_HEIGHT_AT_2000 * Math.pow(ratio, BLIND_HEIGHT_GROWTH);
    }

    /**
     * 雷达"架高"：天线高出脚下地面多少格，至少 0。
     *
     * <p>地面取 {@link Heightmap.Types#WORLD_SURFACE}。读不到时按 0 格架高处理 —— 也就是退回
     * 最保守的读数（盲区最大），而不是让一次读失败把盲区整个关掉。</p>
     */
    public static double radarHeight(Level level, Vec3 origin) {
        double ground = groundY(level, origin);
        if (origin == null || !Double.isFinite(ground)) {
            return 0.0D;
        }
        return Math.max(0.0D, origin.y - ground);
    }

    /**
     * 某个水平位置脚下的地面（{@link Heightmap.Types#WORLD_SURFACE}）的世界 Y。
     *
     * <p>用 {@code WORLD_SURFACE} 而不是 {@code MOTION_BLOCKING}/{@code OCEAN_FLOOR}：
     * 前者是"最高的非空气方块"，海面上就是<b>水面</b>（船甲板踩的那一层），读
     * {@code OCEAN_FLOOR} 会拿到海底，一条船会白拿几十格架高、盲区当场消失；
     * 读 {@code MOTION_BLOCKING} 会漏掉水面。树林顶上多算的几格是保守方向。</p>
     *
     * @return 读不到（区块没加载、没有关卡）时返回 {@link Double#NaN}
     */
    public static double groundY(Level level, Vec3 origin) {
        if (level == null || origin == null) {
            return Double.NaN;
        }
        long started = PerfProbe.RADAR_BLIND_GROUND.begin();
        try {
            Level root = rootLevelCached(level);
            if (root == null) {
                return Double.NaN;
            }
            int x = Mth.floor(origin.x);
            int z = Mth.floor(origin.z);
            long now = tick(root);
            if (groundCacheLevel != root) {
                // 换维度：两个维度的 (x,z) 会撞同一个键，整张扔掉。
                GROUND_CACHE.clear();
                groundCacheLevel = root;
            }
            long key = ((long) (x & 0x3FFFFFF) << 26) | (z & 0x3FFFFFFL);
            Ground cached = GROUND_CACHE.get(key);
            if (cached != null && now >= cached.at() && now - cached.at() < GROUND_CACHE_TICKS) {
                return cached.y();
            }
            double y;
            if (!root.hasChunkAt(new BlockPos(x, 0, z))) {
                y = Double.NaN;
            } else {
                y = root.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            }
            if (GROUND_CACHE.size() > GROUND_CACHE_MAX) {
                GROUND_CACHE.clear();
            }
            GROUND_CACHE.put(key, new Ground(now, y));
            return y;
        } catch (Throwable ignored) {
            return Double.NaN;
        } finally {
            PerfProbe.RADAR_BLIND_GROUND.record(started);
        }
    }

    /** 水平（XZ）距离：曲率说的是地面距离，不是斜距。 */
    public static double horizontalDistance(Vec3 from, Vec3 to) {
        if (from == null || to == null) {
            return 0.0D;
        }
        double dx = to.x - from.x;
        double dz = to.z - from.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * 一条接触在判定里需要的三样东西：世界系中心点、（可能为空的）包围盒，以及它的 id。
     *
     * <p>两种接触表（火控计算机的 {@code RadarContact} 与显示器的 {@code Contact}）字段名
     * 不同，判定只认这三样，所以两条入口共用同一段代码。id 只用于日志（{@code lowalt-blind:
     * target=...}）：没有 id 的接触照样判定，只是那一行写 {@code target=-}。</p>
     */
    private record Sample(UUID id, Vec3 center, AABB bounds) {
    }

    /**
     * 一个雷达这一时刻的盲区参数：脚下的地面和架高。
     *
     * <p>一次筛选只算一次，不按接触各算一次 —— 高度图查询按扫描计费，不按接触计费。</p>
     */
    private record Context(double groundY, double radarHeight, boolean groundKnown) {
    }

    /**
     * 把盲区里的火控接触从<b>已经生成好的</b>列表里剔掉。
     *
     * <p>调用的位置本身就是判据："接触生成之后、写进接触表之前"。遮挡那条链路在这里之前
     * 已经跑完（{@code stripTerrainBlocked}），两条判定各管各的。</p>
     */
    public static Report apply(Level level, Vec3 origin, List<StabilizerControllerBlockEntity.RadarContact> contacts) {
        return screen(level, origin, contacts,
                contact -> contact == null ? null
                        : new Sample(contact.subLevelId(), contact.center(), contact.bounds()), "controller");
    }

    /** 显示连接器雷达的同一道筛选，接触类型是显示器自己的那种。 */
    public static Report applyDisplay(Level level, Vec3 origin, List<ConnectedDisplayBlockEntity.Contact> contacts) {
        return screen(level, origin, contacts,
                contact -> contact == null ? null
                        : new Sample(contact.key() == null ? null : contact.key().id(),
                                contact.center(), contact.bounds()), "display");
    }

    /**
     * 两种接触表共用的筛选本体。
     *
     * @param sample 把一条接触拆成 {@link Sample}；{@code null} 表示这条读不出来，原样保留
     */
    private static <T> Report screen(
            Level level, Vec3 origin, List<T> contacts, Function<T, Sample> sample, String kind) {
        long started = PerfProbe.RADAR_BLIND.begin();
        try {
            int total = contacts == null ? 0 : contacts.size();
            if (level == null || origin == null || contacts == null) {
                return new Report(total, total, 0, 0.0D, "disabled");
            }
            Context ctx = context(level, origin);
            Batch batch = new Batch(total, ctx, origin, level, kind);
            // 进场那行是无条件的：即使一个接触都没有、或者一个都没剔，也要留下"闸门跑过、雷达在哪、
            // 地面在哪"。零接触的那一次旧实现直接返回，于是"钩子没跑"和"跑了但没接触"还是分不开。
            batch.announce();
            if (contacts.isEmpty()) {
                return new Report(0, 0, 0, ctx.radarHeight, "active");
            }
            contacts.removeIf(contact -> {
                Sample one = sample.apply(contact);
                return one != null && batch.culls(one);
            });
            batch.flush();
            return new Report(total, total - batch.culled, batch.culled, ctx.radarHeight, "active");
        } finally {
            PerfProbe.RADAR_BLIND.record(started);
        }
    }

    private static Context context(Level level, Vec3 origin) {
        double ground = groundY(level, origin);
        if (!Double.isFinite(ground)) {
            // 读不到脚下地面（区块没加载、高度图报错）时不能把整道闸门关掉 —— 那正是"盲区
            // 不生效"最安静的一种表现。退化成"雷达就贴着自己的地面"（架高 0 = 盲区最大），
            // 门槛从雷达自己的 Y 往上量，判定照旧跑，日志里写明 ground=? 加 reason=no-ground。
            return new Context(origin.y, 0.0D, false);
        }
        return new Context(ground, Math.max(0.0D, origin.y - ground), true);
    }

    /**
     * 一次筛选的计数、限频和日志。
     *
     * <p>为什么不是"每剔一个就写一行"：雷达每 2 tick 扫一次，一片低空目标能让一条线变成
     * 每秒几百行，日志本身就变成卡顿源。所以一批最多 {@link #LOG_LINES_PER_BATCH} 行接触、
     * 外加进场一行、汇总一行，两批之间至少隔 {@link #LOG_INTERVAL_TICKS} tick —— 筛除本身
     * 照旧每次都做，被压掉的只是日志。</p>
     */
    private static final class Batch {

        private final int total;
        private final Context ctx;
        private final Vec3 origin;
        private final Level level;
        private final String kind;
        private final long now;
        private final boolean logDue;
        private final boolean entryDue;
        private int culled;
        private int logged;
        /** 因为"是地面目标"而放行的条数（本轮起盲区只管空中目标）。 */
        private int releasedGround;

        /** 分类分布（本轮取证）：{@code ground=} 之外还要 air/unknown 两个数。 */
        private int seenAir;

        private int seenUnknown;

        /** 上一次比较用到的"该距离下的可见高度门槛"（绝对 Y），只为了日志能核。 */
        private double lastFloor;
        /** 这一批已经记进节流表没有。**只在真的打出字的时候记**，见 {@link #stamp()}。 */
        private boolean stamped;

        private Batch(int total, Context ctx, Vec3 origin, Level level, String kind) {
            this.total = total;
            this.ctx = ctx;
            this.origin = origin;
            this.level = level;
            this.kind = kind;
            this.now = tick(level);
            this.logDue = dueLog(origin, this.now);
            this.entryDue = entryDue(origin, this.logDue);
        }

        /**
         * 进场一行：这条线证明钩子真的跑到了这里。
         *
         * <p>数字选得能让"钩子没跑"和"钩子跑了但没剔"一眼分开：
         * {@code contacts=} 是这一批有几百条接触，{@code need3200=} 是 3200 格处的门槛（固定
         * 51.2，除非有人在别处动了常数），{@code radar-y}/{@code ground} 是判据一的基准线。</p>
         */
        private void announce() {
            if (!this.entryDue) {
                return;
            }
            this.stamp();
            FireControlCompat.LOGGER.info(
                    "radar blind: enter contacts={} radar-y={} ground={} need3200={} radar-h={}"
                            + " kind={} level={} reason={}",
                    this.total, format(this.origin.y),
                    this.ctx.groundKnown() ? format(this.ctx.groundY) : "?",
                    format(requiredHeight(3200.0D)), format(this.ctx.radarHeight),
                    this.kind, dimension(this.level),
                    this.ctx.groundKnown() ? "active" : "no-ground");
        }

        /** @return true 表示这个接触落在盲区里，要从列表里剔掉 */
        private boolean culls(Sample sample) {
            Vec3 center = sample.center();
            if (center == null) {
                return false;
            }
            double distance = horizontalDistance(this.origin, center);
            double need = requiredHeight(distance);
            if (need <= 0.0D) {
                // 2000 格以内：不判，也不必占一行日志。
                return false;
            }
            double relief = this.ctx.radarHeight * RADAR_HEIGHT_RELIEF;
            double required = need - relief;
            if (required <= 0.0D) {
                // 架得够高：这一段距离上根本没有盲区。这也要留一行，否则"抬高之后还看不见"
                // 与"抬高之后看得见"在日志里分不出来。
                double lowest = lowestPoint(center, sample.bounds());
                this.verdict(sample.id(), distance, need, lowest,
                        Double.NaN, true, false, "radar-high", kindOf(lowest, Double.NaN));
                return false;
            }
            double floor = this.ctx.groundY + required;
            double lowest = lowestPoint(center, sample.bounds());
            double targetGround = groundY(this.level, center);
            String kind = kindOf(lowest, targetGround);
            if ("ground".equals(kind)) {
                // 地面目标**不再整体豁免**（本轮修正）：它只豁免"低空高度"这条附加判据，
                // 仍然要走下面的曲率/视距比较。现场：目标 y=-48、雷达 y=-46、距离 3184/3483，
                // floor≈6.3 ⇒ 目标低于门槛，应当 hidden=true；以前这里直接 return false 造成"永远可见"。
                this.releasedGround++;
            } else if ("air".equals(kind)) {
                this.seenAir++;
            } else {
                this.seenUnknown++;
            }
            // ① 地面目标一律放行（见 GROUND_HUGGING_HEIGHT 的类注释）：盲区只管空中目标。
            //    这一条是本轮的修正 —— 上一版的"贴地 ⇒ 看不见"把地面雷达的全部地面接触都剔掉了。
            // 地面与空中走同一条遮挡判定；差别只在 reason 的标签上（下面按 blind 决定）。
            // ② 空中目标（含"读不到脚下地面"的 unknown，一律按空中判 —— 保守的那一侧）：
            //    仍按曲率门限判（绝对高度低于门槛 ⇒ 被地平线挡住）。
            boolean blind = lowest < floor - ALTITUDE_EPSILON;
            this.lastFloor = floor;
            this.verdict(sample.id(), distance, need, lowest, targetGround, !blind, blind,
                    blind ? "below-horizon" : ("ground".equals(kind) ? "ground-target" : "airborne"),
                    kind);
            if (!blind) {
                return false;
            }
            this.culled++;
            return true;
        }

        /**
         * 一条接触的分类：{@code ground} / {@code air} / {@code unknown}。
         *
         * <pre>Δ = 目标最低点 − 目标自己脚下地面（WORLD_SURFACE）</pre>
         *
         * <ul>
         *   <li><b>Δ ≤ 4.0</b>（含负值：船体/履带压进地面）⇒ {@code ground}：地面目标，放行；</li>
         *   <li><b>Δ &gt; 4.0</b> ⇒ {@code air}：按曲率门限判；</li>
         *   <li><b>脚下地面读不到</b>（NaN）⇒ {@code unknown}，按空中处理（保守）。</li>
         * </ul>
         *
         * <p>关于"低空掠海的敌机（离地 2 格）会不会被当成地面目标放行"：<b>会</b>，这是有意
         * 的取舍。盲区的本意是"目标在地平线以下 ⇒ 看不见"，而地形回波带（离地 4 格内）本来就
         * 是雷达的地杂波区，真实雷达在这个高度分辨不出"贴地的车"和"贴地飞的弹"。上一版正是
         * 用这一条把地面雷达的全部地面接触判成盲区（现场 Δ ≈ 0.1 的车被剔）。所以界线画在
         * {@link #GROUND_HUGGING_HEIGHT}，并且<b>把分类打进日志</b>（{@code kind=}），
         * 想收紧只改这一个常数、不需要改判据形状。</p>
         */
        private static String kindOf(double lowest, double targetGround) {
            if (!Double.isFinite(targetGround) || !Double.isFinite(lowest)) {
                return "unknown";
            }
            return (lowest - targetGround) <= GROUND_HUGGING_HEIGHT + ALTITUDE_EPSILON
                    ? "ground" : "air";
        }

        /**
         * 一条接触判定两行：判据行 {@code lowalt-blind:} 与原有的明细行 {@code radar blind:}。
         *
         * <p>判据行是 1.80 加的、格式固定的一行，方便 grep：</p>
         *
         * <pre>lowalt-blind: scope=&lt;controller|display&gt; target=&lt;uuid&gt; alt=&lt;v&gt; range=&lt;v&gt; hidden=&lt;bool&gt; kind=&lt;air|ground|unknown&gt; reason=&lt;..&gt;</pre>
         *
         * <p>{@code scope} 说这是哪一种雷达的判定（火控计算机 {@code controller} 还是显示连接器
         * {@code display}）—— 两条入口共用同一段代码，没有这个字段就分不出"计算机侧盲区到底跑没跑"
         * （1.80 里它整段没有调用者，正是这条日志该照出来的事）。{@code alt} 是目标<b>最低点</b>的
         * 世界 Y（判据实际比较的那个数），{@code range} 是雷达对它的<b>水平</b>距离（曲率量的是地面
         * 距离），{@code hidden} 是结论本身，{@code kind} 是"空中还是地面"的分类（见
         * {@code kindOf}），{@code reason} 是这一条走的是哪一个分支。两行都受同一道节流：一批最多
         * {@link #LOG_LINES_PER_BATCH} 条接触。</p>
         */
        private void verdict(
                UUID id,
                double distance, double need, double lowest, double targetGround, boolean visible,
                boolean blind, String reason, String kind) {
            // 明细行默认不打（一场几千行）；计数照常走，每 10 秒汇总一行。
            count(blind);
            if (!com.qkdream.firecontrolcompat.FireControlCompatDebug.verbose()) {
                return;
            }
            if (!this.logDue || this.logged >= LOG_LINES_PER_BATCH) {
                return;
            }
            this.logged++;
            this.stamp();
            FireControlCompat.LOGGER.info(
                    "lowalt-blind: scope={} target={} alt={} range={} need={} radarY={} floor={} cmp={} reason={}",
                    this.kind,
                    id == null ? "-" : id.toString(),
                    Double.isFinite(lowest) ? format(lowest) : "-",
                    format(distance), format(need), format(this.origin.y), format(this.lastFloor),
                    blind, reason, kind);
            FireControlCompat.LOGGER.info(
                    "radar blind: dist={} need-h={} target-y={} target-ground={} floor={} radar-h={}"
                            + " visible={} cut={} class={} reason={} scope={}",
                    format(distance), format(need),
                    Double.isFinite(lowest) ? format(lowest) : "-",
                    Double.isFinite(targetGround) ? format(targetGround) : "?",
                    format(this.ctx.groundY + Math.max(0.0D, need - this.ctx.radarHeight * RADAR_HEIGHT_RELIEF)),
                    format(this.ctx.radarHeight), visible, blind, kind, reason, this.kind);
        }

        /** 盲区判定的累计量（每 10 秒汇总一行，替代逐目标明细）。 */
        private static final java.util.concurrent.atomic.AtomicLong BLIND_HIDDEN =
                new java.util.concurrent.atomic.AtomicLong();
        private static final java.util.concurrent.atomic.AtomicLong BLIND_TOTAL =
                new java.util.concurrent.atomic.AtomicLong();
        private static long blindSummaryAt;

        private static void count(boolean blind) {
            BLIND_TOTAL.incrementAndGet();
            if (blind) {
                BLIND_HIDDEN.incrementAndGet();
            }
            long now = System.currentTimeMillis();
            if (blindSummaryAt != 0L && now - blindSummaryAt < 10_000L) {
                return;
            }
            blindSummaryAt = now;
            long hidden = BLIND_HIDDEN.getAndSet(0L);
            long total = BLIND_TOTAL.getAndSet(0L);
            if (total == 0L) {
                return;
            }
            FireControlCompat.LOGGER.info("lowalt-blind: summary hidden={} total={} window=10s",
                    hidden, total);
        }

        /**
         * 目标的最低点。
         *
         * <p>正常情况下就是包围盒的 {@code minY}，这是保守的一侧：一件斜着扎下来的弹，只要
         * 最低的那一格还在门槛以下就算看不见。</p>
         *
         * <p>但包围盒<b>不一定和 {@code center} 在同一个坐标系里</b>：Sable 结构上的实体，
         * 中心是世界系（{@code MianbaoMissileCompat.getWorldPosition}），包围盒可能是它自己
         * 那个关卡里的读数。拿一个二十万格开外的盒子去和门槛比，会把一个明明飞得很高的接缝
         * 弹判成贴地。所以先问一句"这个盒子和中心是不是一伙的"：中心差出 64 格以上就退回
         * 用中心点的高度 —— 判据变粗，但不会因为坐标系换了个地方而误杀。</p>
         */
        private static double lowestPoint(Vec3 center, AABB bounds) {
            if (bounds == null) {
                return center.y;
            }
            double dx = (bounds.minX + bounds.maxX) * 0.5D - center.x;
            double dy = (bounds.minY + bounds.maxY) * 0.5D - center.y;
            double dz = (bounds.minZ + bounds.maxZ) * 0.5D - center.z;
            if (Math.abs(dx) > BOX_TRUST_RANGE || Math.abs(dy) > BOX_TRUST_RANGE
                    || Math.abs(dz) > BOX_TRUST_RANGE) {
                return center.y;
            }
            return bounds.minY;
        }

        /** 一批一行汇总，把"这行数字是哪部雷达、架多高、门槛落在哪个 Y"说全。 */
        private void flush() {
            if (!this.logDue) {
                return;
            }
            this.stamp();
            // 本轮起固定的一行，方便 grep：这道闸门的输入/输出/剔掉数与"地面目标放行"数。
            // blind: scope=<controller|display> in=<n> out=<n> hidden=<n> ground=<n> radar-h=<v> need3200=<v>
            FireControlCompat.LOGGER.info(
                    "blind: scope={} in={} out={} hidden={} ground={} air={} unknown={}"
                            + " radar-h={} need={}",
                    this.kind, this.total, this.total - this.culled, this.culled,
                    this.releasedGround, this.seenAir, this.seenUnknown,
                    format(this.ctx.radarHeight), format(requiredHeight(3200.0D)));
            FireControlCompat.LOGGER.info(
                    "radar blind: culled={} kept={} of={} radar-y={} radar-h={} ground={} lines={}"
                            + " kind={} level={}",
                    this.culled, this.total - this.culled, this.total, format(this.origin.y),
                    format(this.ctx.radarHeight),
                    this.ctx.groundKnown() ? format(this.ctx.groundY) : "?", this.logged,
                    this.kind, dimension(this.level));
        }

        /**
         * 记下"这部雷达刚打过一批"。
         *
         * <p>雷达每 2 tick 扫一次，一片空域里绝大多数批次一个接触都没剔 —— 那些批次不该把
         * 节流窗口一直续着，否则真有接触被剔的时候反而"还没到点"。</p>
         */
        private void stamp() {
            if (this.stamped) {
                return;
            }
            this.stamped = true;
            markLogged(this.origin, this.now);
        }

        private static String dimension(Level level) {
            try {
                return level == null ? "-" : level.dimension().location().toString();
            } catch (Throwable ignored) {
                return "-";
            }
        }
    }

    private static String format(double value) {
        if (!Double.isFinite(value)) {
            return "-";
        }
        return String.format(Locale.ROOT, "%.1f", value);
    }

    /**
     * 这部雷达现在允许打日志吗。
     *
     * <p>种子的写法是有讲究的：这里用"表里有没有这条记录"回答"以前打过没有"，而不是拿一个
     * {@code Long.MIN_VALUE} 去减 {@code gameTime} —— 后者会溢出成一个负数，比较永远为假，
     * 那一行就再也打不出来。</p>
     *
     * <p>这里<b>只读不写</b>；写由 {@link #markLogged} 在真的打出字之后做。</p>
     */
    private static boolean dueLog(Vec3 origin, long now) {
        if (origin == null) {
            return false;
        }
        Long last = LOG_AT.get(logKey(origin));
        return last == null || now - last >= LOG_INTERVAL_TICKS;
    }

    /**
     * 进场那行要不要打：每部雷达前 {@link #LOG_ENTRY_FREE_LINES} 次一定要打（哪怕同一 tick
     * 里扫了好几次），之后交给 {@link #dueLog} 的 40 tick 节流。
     */
    private static boolean entryDue(Vec3 origin, boolean logDue) {
        if (origin == null) {
            return false;
        }
        String key = logKey(origin);
        if (LOG_ENTRIES.size() > LOG_TRACKED_RADARS) {
            LOG_ENTRIES.clear();
        }
        int seen = LOG_ENTRIES.getOrDefault(key, 0);
        if (seen >= LOG_ENTRY_FREE_LINES) {
            return logDue;
        }
        LOG_ENTRIES.put(key, seen + 1);
        return true;
    }

    /** 记下这部雷达刚打过一批。 */
    private static void markLogged(Vec3 origin, long now) {
        if (origin == null) {
            return;
        }
        if (LOG_AT.size() > LOG_TRACKED_RADARS) {
            LOG_AT.clear();
        }
        LOG_AT.put(logKey(origin), now);
    }

    /** 节流表的键：雷达的水平位置，取整到格，免得浮点抖动把它拆成两条记录。 */
    private static String logKey(Vec3 origin) {
        return Mth.floor(origin.x) + "|" + Mth.floor(origin.z);
    }

    /** Tick of the level, or zero when it has no clock yet. */
    private static long tick(Level level) {
        try {
            return level == null ? 0L : level.getGameTime();
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    /** 主世界那一层：Sable 结构上的雷达，坐标是世界系，它脚下的地面也在主世界的区块里。 */
    private static Level rootLevel(Level level) {
        try {
            Level root = SubLevelContainer.getContainer(level).getLevel();
            return root == null ? level : root;
        } catch (Throwable ignored) {
            return level;
        }
    }

    /**
     * {@link #rootLevel} 的记忆化版本。
     *
     * <p>{@code SubLevelContainer.getContainer(level)} 是一次关卡容器遍历，而一次雷达扫描里每个
     * 接触都要问一次"这一层的主世界是哪一层"。同一个 {@code level} 对象的答案不会变，所以记一条。
     * 缓存只按对象身份比较，换维度/换世界会自然重算。</p>
     */
    private static Level rootLevelCached(Level level) {
        if (level == null) {
            return null;
        }
        if (level == rootMemoIn && rootMemoOut != null) {
            return rootMemoOut;
        }
        Level root = rootLevel(level);
        rootMemoIn = level;
        rootMemoOut = root;
        return root;
    }
}

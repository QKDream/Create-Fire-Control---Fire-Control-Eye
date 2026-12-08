package com.qkdream.firecontrolcompat;

import com.hooya.stabilizedturret.content.controller.BindingRef;
import com.hooya.stabilizedturret.content.controller.ControllerTracker;
import com.hooya.stabilizedturret.content.controller.MianbaoAircraftCompat;
import com.hooya.stabilizedturret.content.controller.MianbaoMissileCompat;
import com.hooya.stabilizedturret.content.controller.MianbaoMissileRemoteSync;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import java.util.concurrent.ConcurrentHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.mcreator.myfirstmod.procedures.CruisemissilegoProcedure;
import net.mcreator.myfirstmod.procedures.CruisemissilelowgoProcedure;
import com.qkdream.firecontrolcompat.SubLevelPositions;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.Sable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 闈㈠寘瀛?s cruise missiles on the aircraft weapon rack, the standard round and
 * the low-altitude one alike, flown by the fire control computer.
 *
 * <p>The fire control keeps aircraft weapons as one of its own types, and there
 * is no type of its own for a cruise missile carried on a rail - so the rail is
 * filed under the air-to-ground type, which is the one whose flight it wants
 * anyway: fired only with a ground target under the computer's cursor, steered
 * by the computer, and bursting with the computer's own heavier warhead. The
 * rail itself is untouched - their own launch procedure throws the round, so the
 * round, its motor, its trail and its sixty seconds of flight are all the mod's
 * own.</p>
 *
 * <p>The one thing fire control would change is the speed: an aircraft missile
 * is flown up to a fixed aircraft speed, and a cruise missile is not an aircraft
 * missile. Every round this mod has launched off a rail is remembered here and
 * held back to the speed its own flight procedure runs at, so what the computer
 * takes over is where the round goes and not how fast it gets there. A round that
 * has hit, been shot down or run out of fuel simply drops off the list.</p>
 */
public final class CruiseMissileRackCompat {

    /** The rail 闈㈠寘瀛?hangs its cruise missile on. */
    private static final ResourceLocation CRUISE_RACK =
            ResourceLocation.fromNamespaceAndPath("mianbaos_modernwarfare", "cruisemissilerack");
    /** The rail that throws the low-altitude round of the same family. */
    private static final ResourceLocation CRUISE_LOW_RACK =
            ResourceLocation.fromNamespaceAndPath("mianbaos_modernwarfare", "cruisemissilelowrack");
    /** The round that rail lets go. */
    private static final ResourceLocation CRUISE_MISSILE =
            ResourceLocation.fromNamespaceAndPath("mianbaos_modernwarfare", "cruisemissiletanshe");
    /** The round the low-altitude rail lets go. */
    private static final ResourceLocation CRUISE_LOW_MISSILE =
            ResourceLocation.fromNamespaceAndPath("mianbaos_modernwarfare", "cruisemissilelowtanshe");
    /** The aim point each round of ours is flying to, in world coordinates, by round id. */
    private static final Map<UUID, Vec3> AIM = new ConcurrentHashMap<>();

    /** How much of the way to the aim the velocity is turned each tick. */
    private static final double TURN = 0.08D;

    /** Whether the rail's aim is written before the launch (see the A/B note at the call). */
    private static final boolean WRITE_AIM = true;

    /** The speed the round's own flight holds, in blocks a tick. */
    private static final double CRUISE_SPEED = 5.0D;
    /** Where the rail's muzzle sits, used to pick out the round that just left. */
    private static final double MUZZLE_DROP = 2.0D;
    private static final double MUZZLE_SEARCH = 8.0D;
    /** The mark fire control leaves on a cruise missile it is flying. */
    private static final String CRUISE_GUIDED_KEY = "CreateFireControlCruiseGuided";
    /** Rounds of ours that are flying, so their speed can be held. */
    private static final Set<Entity> FLYING = Collections.newSetFromMap(new IdentityHashMap<>());

    /** Ticks a rail keeps her just-thrown round in mind, in case she is thrown a beat late. */
    private static final long PICKUP_TICKS = 40L;

    /** How close to a rail's muzzle a round has to come to be called hers. */
    private static final double CLAIM_SEARCH = 24.0D;

    /** How far ahead of a round the chunks under her are held ticking, in blocks. */
    private static final double TICKING_AHEAD = 24.0D;

    /** How far ahead of a round the chunks she flies over are held loaded, in blocks. */
    private static final double LOADED_AHEAD = 160.0D;

    /** How far apart the samples along a round's path are, in blocks. */
    private static final double PROBE_STEP = 8.0D;

    /** Ticket levels: the chunks under her tick, the ones in front only load. */
    private static final int TICKING_DISTANCE = 2;
    private static final int LOADED_DISTANCE = 0;

    // ------------------------------------------------------------------
    // 低空掠袭（terrain following）
    // ------------------------------------------------------------------

    /**
     * 掠袭高度：弹体中心保持在<b>离地 3 格</b>。
     *
     * <p>面包学的巡航弹自己的飞行是"爬到巡航高度再平飞"，落地前一直接近真空中的直线；
     * 这一项把它压到贴地 3 格，于是雷达地平线被地形挡住、近防炮的反应时间被压到最短 ——
     * 也就是"低空掠袭"这个战术本身。取值沿用用户给的 3 格，别随手调。</p>
     */
    public static final double SKIM_HEIGHT = 3.0D;

    /** 每 tick 最多下沉多少格：从高空下来是渐进俯冲，不是垂直插地。 */
    private static final double SKIM_SINK = 0.60D;

    /** 每 tick 最多抬升多少格：遇山脊/树冠要抬得起来（0.9 格/tick = 18 格/s）。 */
    private static final double SKIM_CLIMB = 0.90D;

    /** 前视采样距离（格）：前方地形更高时提前抬升，而不是撞上了才拉。 */
    private static final double SKIM_LOOKAHEAD = 6.0D;

    /** 高度误差 → 垂直速度的比例（1 格误差给 0.35 格/tick），再被上下限夹住。 */
    private static final double SKIM_GAIN = 0.35D;

    /** 掠袭高度日志的节流（毫秒）：每弹每秒最多一行。 */
    private static final long SKIM_LOG_MS = 1000L;

    /**
     * 命中战斗部速度：<b>0.8 马赫 = 13.6 格/tick</b>。
     *
     * <p>换算见 马赫换算常量
     * （1 马赫 = 340 m/s = 17 格/tick），所以 {@code 0.80 × 17.0 = 13.6}。
     * 巡航弹命中时把这份动能交给同一颗 SAP 半穿甲战斗部，而不是让面包学自己炸。</p>
     */
    private static final double IMPACT_MACH = 0.80D;

    /** 每个飞行中弹体的上一 tick 世界坐标，命中检测用（撞地那一下要落在两点之间）。 */
    private static final Map<UUID, Vec3> LAST_POS = new ConcurrentHashMap<>();

    /** 已经生成过战斗部的弹体，防止"自己撞地"和"被移除"两条路径各炸一次。 */
    private static final Set<UUID> BURST = ConcurrentHashMap.newKeySet();

    /** 掠袭日志的最后一次输出时间。 */
    private static volatile long lastSkimLog;

    /**
     * The ticket this mod holds on the chunks of a round's path. Held under the
     * round's own name, so two rounds crossing the same chunk do not lift each
     * other's chunk when one of them goes off.
     */
    private static final TicketType<UUID> TICKET =
            TicketType.create("firecontrolcompat_cruise_round", UUID::compareTo);

    /** Rails that have just fired and whose round has not been caught yet. */
    private static final List<Pending> PENDING = new ArrayList<>();

    /** The chunks each round in the air is holding. */
    private static final Map<UUID, Path> PATHS = new HashMap<>();

    /** When the last line about the rounds in the air was said. */
    private static long lastReport;

    /** A rail that has just fired, and the tick her round stops being waited for. */
    private static final class Pending {

        private final Level level;
        private final BlockPos pos;
        private final long until;
        private boolean claimed;

        private Pending(Level level, BlockPos pos, long until) {
            this.level = level;
            this.pos = pos;
            this.until = until;
        }
    }

    /** The chunks one round holds, and the level they belong to. */
    private static final class Path {

        private UUID owner;
        private ServerLevel level;
        private final Set<ChunkPos> ticking = new HashSet<>();
        private final Set<ChunkPos> loaded = new HashSet<>();
    }

    /**
     * Written once at class load, so a build can be told apart in the log.
     *
     * <p>This file was restored to the arrangement the cruise lock was first written in:
     * the rail's own launch, the computer's own ground target, the round kept alive. Nothing
     * of the later aiming experiments remains.</p>
     */
    static {
        FireControlCompat.LOGGER.info("[firecontrolcompat] cruise rail support: lock-only build");
    }

    private CruiseMissileRackCompat() {
    }

    /**
     * Lifts a round that came out of its rail already touching the ground.
     *
     * <p>闈㈠寘瀛?s cruise missile discards itself on the first tick its "stuck" flag is set, so
     * a round that leaves the rail inside the ground or the aircraft is gone before it is seen -
     * which is exactly "it vanishes the instant it leaves the rack". The flag is cleared and the
     * round lifted clear, so it gets the flight its rail meant it to have.</p>
     */
    private static void liftOutOfTheGround(Entity missile) {
        if (!(missile instanceof net.minecraft.world.entity.projectile.AbstractArrow arrow)) {
            return;
        }
        if (!((com.qkdream.firecontrolcompat.mixin.ArrowInGroundAccess) arrow)
                .firecontrolcompat$isInGround()) {
            return;
        }
        try {
            Vec3 at = arrow.position();
            arrow.setPos(at.x, at.y + 1.6D, at.z);
            Vec3 motion = arrow.getDeltaMovement();
            Vec3 forward = motion.lengthSqr() < 1.0E-4D ? Vec3.ZERO : motion.normalize();
            if (forward == Vec3.ZERO) {
                forward = new Vec3(arrow.getLookAngle().x, 0.0D, arrow.getLookAngle().z);
            }
            arrow.setDeltaMovement(forward.scale(CRUISE_SPEED));
            ((com.qkdream.firecontrolcompat.mixin.ArrowInGroundAccess) arrow)
                    .firecontrolcompat$setInGround(false);
            arrow.hurtMarked = true;
            FireControlCompat.LOGGER.info(
                    "[firecontrolcompat] cruise lifted out of the ground round={} from={}", arrow.getUUID(), at);
        } catch (RuntimeException | LinkageError failure) {
            FireControlCompat.LOGGER.info(
                    "[firecontrolcompat] cruise lift failed round={} error={}", arrow.getUUID(), failure.toString());
        }
    }

    /** Whether the block is one of 闈㈠寘瀛?s cruise missile rails. */
    public static boolean isCruiseRack(BlockState state) {
        if (state == null) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return CRUISE_RACK.equals(id) || CRUISE_LOW_RACK.equals(id);
    }

    /** Whether the block in that binding is a cruise missile rail. */
    public static boolean isCruiseRack(Level level, BindingRef ref) {
        return recogniseRack(level, ref, null) != null;
    }

    /**
     * 认出这个绑定指向的挂架：先 {@code resolve}，再退到"按坐标取方块状态"。
     *
     * <h2>为什么需要退路（本轮：巡航弹被吊舱拦住的根因）</h2>
     *
     * <p>现场 {@code bomb release idle racks=1 ids=cruisemissilerack>cruisemissilerack@20481034, 983, 20544520[-]}
     * —— 方括号里那个 {@code -} 是 {@code BindingRef#resolve(level)} 返回 {@code null}：挂架站在
     * Sable 子层上，绑定表里记的那一份在主世界这边解析不到。旧实现只认 {@code resolve} 的结果，
     * 于是 {@link #isCruiseRack(Level, BindingRef)} 答 {@code false}，
     * {@code BombRackCompat.canRelease} 里"巡航挂架直接放行"的短路<b>没命中</b>，掉进
     * {@code TERMINAL_OR_POD}（需要终端机或吊舱）—— 玩家看到的就是"必须先拿吊舱锁"。</p>
     *
     * <p>退路两条，都是只读：{@code ref.matches(level, pos)} 与直接读 {@code ref.pos()} 的方块状态。</p>
     *
     * @param tag 日志标记；{@code null} 时不打日志
     * @return 认出来的方块 id；认不出返回 {@code null}
     */
    public static ResourceLocation recogniseRack(Level level, BindingRef ref, String tag) {
        try {
            if (level == null || ref == null) {
                return null;
            }
            BlockPos pos = ref.pos();
            BlockEntity resolved = ref.resolve(level);
            ResourceLocation id = resolved == null ? null
                    : BuiltInRegistries.BLOCK.getKey(resolved.getBlockState().getBlock());
            boolean cruise = resolved != null && isCruiseRackRef(resolved.getBlockState());
            boolean matched = false;
            if (!cruise && pos != null) {
                try {
                    matched = ref.matches(level, pos);
                } catch (Throwable ignored) {
                    matched = false;
                }
                BlockState state = level.getBlockState(pos);
                ResourceLocation atPos = BuiltInRegistries.BLOCK.getKey(state.getBlock());
                cruise = isCruiseRackRef(state);
                if (id == null) {
                    id = atPos;
                }
            }
            if (tag != null) {
                FireControlCompat.LOGGER.info(
                        "cruise: rack-lookup {} rack={} block={} resolved={} matched={} cruise={}",
                        tag, pos, id, resolved != null, matched, cruise);
            }
            return cruise ? id : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 方块状态 → 是不是巡航挂架（不抛异常的那一版）。 */
    private static boolean isCruiseRackRef(BlockState state) {
        try {
            return isCruiseRack(state);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Whether a rail of any kind stands at that block id, ours included. */
    public static boolean isRackId(ResourceLocation id) {
        return id != null && MianbaoAircraftCompat.isRack(BuiltInRegistries.BLOCK.get(id).defaultBlockState());
    }

    /** Whether the entity is one of 闈㈠寘瀛?s cruise missiles. */
    public static boolean isCruiseMissile(Entity entity) {
        if (entity == null) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        return CRUISE_MISSILE.equals(id) || CRUISE_LOW_MISSILE.equals(id);
    }

    /** Whether the entity is the low-altitude round of the cruise family. */
    public static boolean isLowCruiseMissile(Entity entity) {
        return entity != null && CRUISE_LOW_MISSILE.equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
    }

    /**
     * Fires the rail the way the mod's own launch does, with the computer's
     * ground target written on it first, then remembers the round that came out
     * of it.
     *
     * <p>The rail's own launch copies the aim off the block it stood on, so the
     * round flies 闈㈠寘瀛?s own route - the boost, the climb onto its cruise
     * altitude and its own run-in - only at the target the computer picked, and
     * leaves the rail only when the block is told what that target is. A rail
     * whose computer holds no ground target is told so as well, and the round
     * then makes the plain run its mod gives it.</p>
     */
    public static boolean fire(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server) || pos == null) {
            return false;
        }
        BlockState state = server.getBlockState(pos);
        // 入口行（定位"哪一层拦住了巡航弹"的关键第二行）：
        //   cruise: fire-enter rack=<pos> block=<id>
        // 与上一层的 `canrelease:` 行对照：两行都在 ⇒ 拦截在 fire() 内部；
        // 只有 canrelease 行 ⇒ 拦截在 canRelease（isCruiseRack 认错方块）；
        // 两行都没有 ⇒ 扳机根本没走到挂架（控制器 dispatch 那一层）。
        FireControlCompat.LOGGER.info("cruise: fire-enter rack={} block={}",
                pos, BuiltInRegistries.BLOCK.getKey(state.getBlock()));
        // ------------------------------------------------------------------
        // 雷达锁定闸（唯一的一处）：**没有雷达锁定就不发射**。
        //
        // 上一版的闸接在 {@code BombRackCompat.groundPointOf} 上，而那个取值器是**光电吊舱 /
        // 瞄准镜**那条链（StrikePoints → getAirToGroundTargetSnapshot → findAirToGroundTargetInPodFrame），
        // 于是玩家必须先拿吊舱锁一次才能发射巡航弹 —— 与"雷达锁定后发射"不符（用户实测）。
        //
        // 现在闸只认火控计算机**自己的雷达锁定**：
        //   getRadarLockedSubLevelId()（实体/子关卡都记在这个 UUID 字段上）
        //   getRadarLockedSubLevel()（锁的是 Sable 子关卡时的那一份对象）
        // 落点取该锁定那一枚**雷达接触**的世界系中心（getRadarContact(id).center()），所以
        // 高空气球（实体接触）与地面载具（子关卡接触）走的是同一条路，不区分目标类型。
        //
        // 吊舱那条链降级为**补充来源**：只有"雷达锁定成立、但这一拍接触表里还没算出位置"时才
        // 拿它当落点（used=pod）。它**永远不会单独放行**一次发射 —— 没有雷达锁定时
        // reason=no-lock、返回 false，弹体不离架也不消耗（两个调用方
        // MianbaoCruiseRackAircraftCompatMixin#fireOne 与 BombRackCompat L443 都按 boolean 处理）。
        // 滑翔炸弹那条链（BombRackCompat.groundPointOf 的调用者）一个字都没动。
        // ------------------------------------------------------------------
        RadarLock radar = radarLock(server, pos);
        Vec3 podPoint = BombRackCompat.groundPointOf(server, pos);
        String podLock = podLockId(server, pos);
        Vec3 aim = null;
        String used = "none";
        if (radar != null) {
            String source = "contact".equals(radar.source()) ? "radar-contact" : "radar";
            if (radar.point() != null) {
                aim = radar.point();
                used = source;
            } else {
                // 锁定成立但接触表这一拍没有它（换靶/时序/被剔）：用锁定目标的**当前世界位置**
                // 兜底（实体直接读位置），而不是让 aim 变成 null 把发射静默吃掉。
                Vec3 fallback = entityPoint(server, radar.id());
                if (fallback != null) {
                    aim = fallback;
                    used = source + "-entity";
                } else if (podPoint != null) {
                    aim = podPoint;
                    used = "pod";
                } else {
                    used = source;
                }
            }
        }
        if (radar == null) {
            firecontrolcompat$logGate(radar, podLock, used, "no-lock", false, pos);
            tellNoLock(server, pos);
            return false;
        }
        // Aimed exactly the way a bomb rack is: the glide bombs receive their point through
        // that writer and lock correctly from it, so this rail uses it too.
        // A/B switch: with this off the rail is launched exactly as 闈㈠寘瀛?launches it, with no
        // aim written at all. If the round still vanishes the instant it leaves the rail, then
        // the aim was never the cause and the launch itself is; if it flies, the aim is what
        // turned it into the rail and destroyed it, and the aim will be written after the round
        // is clear of the aircraft instead.
        if (WRITE_AIM) {
            aimTheRail(server, pos, aim);
        }
        // The aim and the rail are filed <b>before</b> the round exists: the round is claimed on
        // entity join, so a file written afterwards is a file the round never saw.
        Vec3 filed = aim;
        if (filed != null) {
            LAST_AIM.put(pos.hashCode(), filed);
            FireControlCompat.LOGGER.info("[firecontrolcompat] cruise aim filed rail={} point={} used={}",
                    pos, filed, used);
        }
        LAST_RAIL = pos.immutable();
        LAST_RAIL_TICK = server.getGameTime();
        // ------------------------------------------------------------------
        // 本轮重构（方案 A）：<b>不再调用面包学的 CruisemissilegoProcedure</b>。
        //
        // 那条 procedure 的放行条件在 BombRackCompat.canRelease 里（TERMINAL_OR_POD ⇒ 必须
        // 终端机或吊舱），我们连着三轮在它上面加短路，仍然处处受制。现在直接 spawn 我们自己的
        // 弹体（火控学防空弹那一型 + MathematicalMissileManager 的数学飞行），制导由
        // 面包学原生巡航弹：我们不驱动它。
        // 面包学那条链仍然保留给"它自己发射的巡航弹"（flyRounds 只处理非 ours 的弹）。
        // ------------------------------------------------------------------
        synchronized (PENDING) {
            PENDING.add(new Pending(server, pos.immutable(), server.getGameTime() + PICKUP_TICKS));
        }
        boolean caught;
        if (isLowRack(state)) {
            CruisemissilelowgoProcedure.execute(server, pos.getX(), pos.getY(), pos.getZ());
        } else {
            CruisemissilegoProcedure.execute(server, pos.getX(), pos.getY(), pos.getZ());
        }
        caught = rememberLaunchedRound(server, pos);
        FireControlCompat.LOGGER.info("[firecontrolcompat] cruise rail fired rail={} round={}",
                pos, caught ? "caught" : "waiting");
        return true;
    }

    /**
     * 巡航弹的弹体来源。<b>本轮收敛为 {@code false}</b>：恢复面包学原生
     * {@code CruisemissilegoProcedure}（它自己的实体/模型/制导），我们一行都不碰。
     *
     * <p>设成 {@code true} 会回到"我们自己 spawn 弹体 + 自己驱动"的那条路 —— 那两版都在实测里
     * 失败过（不朝目标飞、半路自爆），留作调试对照用。</p>
     */

    /** 巡母弹出生点相对挂架中心的高度偏移（格）：从挂架外侧出去，别生在自己身上。 */
    private static final double MUZZLE_LIFT = 0.6D;

    /**
     * 火控计算机的**雷达锁定**：{@code id} 是锁到的那一枚接触的 UUID（实体与 Sable 子关卡都记在
     * 这个字段上），{@code point} 是它的世界系中心，读不到位置时为 {@code null}（锁定本身仍成立）。
     *
     * <p>{@code source} 说这个锁定是怎么来的：{@code lock} = 火控自己的锁定字段；
     * {@code contact} = 锁定字段是空的，退而用<b>雷达接触表里离准星最近的那一个</b>
     * （日志里 {@code used=radar-contact}）。</p>
     */
    private record RadarLock(java.util.UUID id, Vec3 point, String source) {
    }

    /** 兜底锁定允许的最大偏离准星角度（度）。 */
    private static final double DERIVED_CONE_DEGREES = 75.0D;

    /**
     * 一道闸的闭环日志（本轮）：{@code result=} 与 {@code spawn=} 让"打不出去"不再有静默分支。
     *
     * <pre>cruise: gate radar-lock=&lt;uuid|none&gt; pod-lock=&lt;uuid|none&gt; used=&lt;radar|radar-contact|radar-entity|pod|none&gt;
     *        reason=&lt;ok|no-lock&gt; result=&lt;spawned|no-aim|no-lock|no-round&gt; spawn=&lt;bool&gt; aim=&lt;world|fallback|none&gt; rail=&lt;pos&gt;</pre>
     */
    private static void firecontrolcompat$logGate(
            RadarLock radar, String podLock, String used, String result, boolean spawn, BlockPos pos) {
        FireControlCompat.LOGGER.info(
                "cruise: gate radar-lock={} pod-lock={} used={} reason={} result={} spawn={} rail={}",
                radar == null ? "none" : radar.id(), podLock, used,
                radar == null ? "no-lock" : "ok", result, spawn, pos);
    }

    /**
     * 锁定目标的<b>当前世界位置</b>兜底：雷达接触表这一拍没有它（换靶/时序）时用。
     *
     * <p>实体直接读 {@code entity.position()}；子关卡的真实位置读不到就返回 {@code null}（那时这
     * 一发就不发，日志写 {@code result=no-aim}，绝不朝默认方向乱打）。</p>
     */
    private static Vec3 entityPoint(Level level, java.util.UUID id) {
        try {
            if (level == null || id == null) {
                return null;
            }
            net.minecraft.server.level.ServerLevel server = IffRadar.serverLevelOf(level);
            if (server == null) {
                return null;
            }
            net.minecraft.world.entity.Entity entity = server.getEntity(id);
            return entity == null ? null : entity.position();
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 这台挂架所属计算机当前**雷达锁定**的对象；没有就是 {@code null}。
     *
     * <h2>为什么不是 getAirToGroundTargetSnapshot</h2>
     *
     * <p>那个快照是<b>光电吊舱 / 瞄准镜</b>那条链（{@code findAirToGroundTargetInPodFrame}）的产物，
     * 拿它当发射闸就等于"必须先用吊舱锁一次"。这里要的是雷达自己那一份：
     * {@code getRadarLockedSubLevelId()} / {@code getRadarLockedSubLevel()}。</p>
     *
     * <h2>兜底：锁定字段为空时用接触表</h2>
     *
     * <p>现场出现过 {@code cruise: gate radar-lock=none} 而屏幕上明明有接触的情形（锁定字段在
     * 换靶/扫描的某一拍为空）。为了"雷达上看得见的目标就能打"，锁定字段为空时退而取
     * <b>雷达接触表里离准星最近、且距离在雷达量程内的那一个</b>：准星优先用
     * {@code getAircraftRadarForward()}，读不到就用挂架方块朝向，再读不到就按"最近"取。
     * 这样出来的锁定在日志里标 {@code used=radar-contact}，与真锁定（{@code used=radar}）分得开。</p>
     */
    private static RadarLock radarLock(ServerLevel level, BlockPos pos) {
        try {
            StabilizerControllerBlockEntity controller = controllerForRail(level, pos);
            if (controller == null || controller.isRemoved()) {
                return null;
            }
            return radarLock(controller, level, pos);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 同一件事，但计算机已经拿在手上（飞行中每 tick 重读时用它，省一次控制器遍历）。 */
    private static RadarLock radarLock(StabilizerControllerBlockEntity controller) {
        return radarLock(controller, controller == null ? null : controller.getLevel(), null);
    }

    private static RadarLock radarLock(
            StabilizerControllerBlockEntity controller, Level level, BlockPos railPos) {
        try {
            if (controller == null || controller.isRemoved()) {
                return null;
            }
            java.util.UUID id = null;
            try {
                id = controller.getRadarLockedSubLevelId();
            } catch (Throwable ignored) {
                // 读不到就用对象那一份
            }
            if (id == null) {
                try {
                    dev.ryanhcode.sable.sublevel.SubLevel locked = controller.getRadarLockedSubLevel();
                    id = locked == null ? null : locked.getUniqueId();
                } catch (Throwable ignored) {
                    // 没有锁定
                }
            }
            if (id == null) {
                return firecontrolcompat$nearestContactLock(controller, level, railPos);
            }
            Vec3 point = null;
            try {
                StabilizerControllerBlockEntity.RadarContact contact = controller.getRadarContact(id);
                point = contact == null ? null : contact.center();
            } catch (Throwable ignored) {
                // 接触暂时算不出来：锁定仍然成立，落点交给 refreshLock 每 tick 重读
            }
            return new RadarLock(id, point, "lock");
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 兜底：接触表里离准星最近的那一个（见 {@link #radarLock} 的说明）。
     *
     * @return 没有接触、或者全都偏出准星锥时 {@code null}
     */
    private static RadarLock firecontrolcompat$nearestContactLock(
            StabilizerControllerBlockEntity controller, Level level, BlockPos railPos) {
        try {
            java.util.List<StabilizerControllerBlockEntity.RadarContact> contacts =
                    controller.getRadarContacts();
            if (contacts == null || contacts.isEmpty()) {
                return null;
            }
            Vec3 origin = controller.getRadarOrigin();
            if (origin == null) {
                return null;
            }
            double range = 10000.0D;
            try {
                double configured = controller.getRadarRange();
                if (configured > 0.0D) {
                    range = configured;
                }
            } catch (Throwable ignored) {
                // 用默认量程
            }
            Vec3 forward = boresight(controller, level, railPos);
            StabilizerControllerBlockEntity.RadarContact best = null;
            double bestAngle = DERIVED_CONE_DEGREES;
            double bestDistance = range;
            for (StabilizerControllerBlockEntity.RadarContact contact : contacts) {
                if (contact == null || contact.center() == null) {
                    continue;
                }
                Vec3 to = contact.center().subtract(origin);
                double distance = to.length();
                if (!(distance > 1.0E-3D) || distance > range) {
                    continue;
                }
                if (forward != null && forward.lengthSqr() > 1.0E-9D) {
                    double angle = firecontrolcompat$angleDegrees(forward, to);
                    if (angle > DERIVED_CONE_DEGREES) {
                        continue;
                    }
                    if (best == null || angle < bestAngle) {
                        best = contact;
                        bestAngle = angle;
                    }
                } else if (best == null || distance < bestDistance) {
                    best = contact;
                    bestDistance = distance;
                }
            }
            if (best == null) {
                return null;
            }
            return new RadarLock(best.subLevelId(), best.center(), "contact");
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 准星方向：飞机雷达前向 → 挂架方块朝向 → {@code null}（退化成"按最近取"）。 */
    private static Vec3 boresight(
            StabilizerControllerBlockEntity controller, Level level, BlockPos railPos) {
        try {
            Vec3 forward = controller.getAircraftRadarForward();
            if (forward != null && forward.lengthSqr() > 1.0E-9D) {
                return forward;
            }
        } catch (Throwable ignored) {
            // 没有飞机雷达前向
        }
        try {
            if (level != null && railPos != null) {
                net.minecraft.world.level.block.state.BlockState state = level.getBlockState(railPos);
                if (state != null && state.hasProperty(
                        net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)) {
                    net.minecraft.core.Direction facing = state.getValue(
                            net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING);
                    return new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ());
                }
            }
        } catch (Throwable ignored) {
            // 方块朝向读不到
        }
        return null;
    }

    /** 两个向量的夹角（度）。 */
    private static double firecontrolcompat$angleDegrees(Vec3 from, Vec3 to) {
        double a = from.length();
        double b = to.length();
        if (!(a > 1.0E-9D) || !(b > 1.0E-9D)) {
            return 0.0D;
        }
        double dot = from.dot(to) / (a * b);
        return Math.toDegrees(Math.acos(Math.max(-1.0D, Math.min(1.0D, dot))));
    }

    /**
     * 吊舱/瞄准镜那条链锁到的是谁（日志 {@code pod-lock=}）：火控那份地面目标快照的 uuid，
     * 读不到就是 {@code none}。
     *
     * <p><b>它不再是发射闸</b>（闸改成雷达锁定，见 {@link #radarLock}），只用于两件事：
     * 日志里区分"两种锁定各是什么"，以及雷达锁定成立但这一拍算不出位置时的补位落点。</p>
     */
    private static String podLockId(ServerLevel level, BlockPos pos) {
        try {
            StabilizerControllerBlockEntity controller = controllerForRail(level, pos);
            if (controller == null) {
                return "none";
            }
            StabilizerControllerBlockEntity.GroundTargetSnapshot snapshot =
                    controller.getAirToGroundTargetSnapshot();
            if (snapshot == null || snapshot.id() == null) {
                return "none";
            }
            return snapshot.id().toString();
        } catch (Throwable ignored) {
            return "none";
        }
    }

    /**
     * 拒绝发射时告诉人：照 {@code AtgmAirRack} 的写法，256 格内的玩家收到一条 actionbar。
     *
     * <p>只在服务端发、只发给附近的人 —— 一条被拒的扳机必须让人看见，否则玩家只会觉得"按钮没反应"。</p>
     */
    private static void tellNoLock(ServerLevel level, BlockPos pos) {
        try {
            for (net.minecraft.server.level.ServerPlayer player : level.players()) {
                if (player.distanceToSqr(Vec3.atCenterOf(pos)) <= 256.0D) {
                    player.displayClientMessage(
                            net.minecraft.network.chat.Component.literal("雷达未锁定目标，无法发射巡航导弹"), true);
                }
            }
        } catch (Throwable ignored) {
            // 一条提示不值得一次崩溃
        }
    }

    /** The rail that fired last, and when, for a round claimed a beat after its rail. */
    private static volatile BlockPos LAST_RAIL;

    private static volatile long LAST_RAIL_TICK;

    /** The rail a stray round came off, if a rail fired within the pickup window. */
    private static BlockPos recentRail(Level level) {
        BlockPos rail = LAST_RAIL;
        if (rail == null || level == null) {
            return null;
        }
        return level.getGameTime() - LAST_RAIL_TICK <= PICKUP_TICKS ? rail : null;
    }

    /**
     * Ran once a server tick: catches the rounds fresh rails have thrown, keeps
     * the ones in the air flying, holds the speed of the rounds in the air, and
     * says once a second what is flying.
     */
    public static void tick() {
        collectLaunchedRounds();
        flyRounds();
        reportFlight();
    }

    /** Looks again for the rounds of rails that have just fired. */
    private static void collectLaunchedRounds() {
        List<Pending> waiting;
        synchronized (PENDING) {
            if (PENDING.isEmpty()) {
                return;
            }
            waiting = List.copyOf(PENDING);
        }
        for (Pending pending : waiting) {
            Level level = pending.level;
            boolean spent = level == null;
            boolean caught = false;
            if (!spent) {
                caught = rememberLaunchedRound(level, pending.pos);
                spent = caught || level.getGameTime() > pending.until;
            }
            if (spent) {
                synchronized (PENDING) {
                    PENDING.remove(pending);
                }
            }
        }
    }

    /** Says once a second what this mod has flying off a cruise rail. */
    private static void reportFlight() {
        long now = System.currentTimeMillis();
        if (now - lastReport < 1000L) {
            return;
        }
        lastReport = now;
        int rounds = 0;
        StringBuilder line = new StringBuilder();
        synchronized (FLYING) {
            for (Entity missile : FLYING) {
                if (missile == null || missile.isRemoved()) {
                    continue;
                }
                rounds++;
                if (rounds > 3) {
                    continue;
                }
                Vec3 world = MianbaoMissileCompat.getWorldPosition(missile);
                Vec3 velocity = MianbaoMissileCompat.getWorldVelocity(missile);
                ServerLevel root = MianbaoMissileCompat.getRootServerLevel(missile);
                Vec3 at = world;
                BlockPos block = BlockPos.containing(world);
                long ticked = root == null ? -1L
                        : root.getGameTime() - missile.getPersistentData().getLong("CreateFireControlNativeTick");
                String chunk = root == null ? "no-level"
                        : !root.hasChunkAt(block) ? "unloaded"
                        : root.isPositionEntityTicking(block) ? "ticking"
                        : "loaded";
                if (rounds > 1) {
                    line.append(' ');
                }
                line.append('(').append((int) at.x).append(',').append((int) at.y).append(',').append((int) at.z)
                        .append(" world=").append((int) world.x).append(',').append((int) world.y)
                        .append(',').append((int) world.z)
                        .append(" age=").append(missile.tickCount)
                        .append(" speed=").append(Math.round(velocity.length() * 100.0D) / 100.0D)
                        .append(" ticked=").append(ticked)
                        .append(" chunk=").append(chunk)
                        .append(')');
            }
        }
        if (rounds > 0) {
            FireControlCompat.LOGGER.info("[firecontrolcompat] cruise flight rounds={} {}", rounds, line);
        }
    }

    /** Whether the block is the rail that throws the low altitude round. */
    private static boolean isLowRack(BlockState state) {
        return state != null && CRUISE_LOW_RACK.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }

    /** Writes the computer's ground target onto the rail before its own launch runs. */
    /**
     * Writes the point the round has to fly at onto the rail, which is where the rail's own launch
     * reads it. The point is the <b>radar lock's</b> contact centre (and only falls back to the pod
     * chain when the radar lock has no position yet — see {@code fire}), in world space, written
     * under the keys 闈㈠寘瀛?s launch reads.
     */
    private static void aimTheRail(ServerLevel level, BlockPos pos, Vec3 point) {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (blockEntity == null) {
            return;
        }
        Vec3 aim = point != null ? point : aimedTarget(level, pos);
        CompoundTag data = blockEntity.getPersistentData();
        data.putBoolean("鍧愭爣妯″紡", aim != null);
        if (aim != null) {
            data.putDouble("target_x", aim.x);
            data.putDouble("target_y", aim.y);
            data.putDouble("target_z", aim.z);
        }
        blockEntity.setChanged();
        FireControlCompat.LOGGER.info("[firecontrolcompat] cruise rail aimed rail={} point={}", pos, aim);
    }



    /** The computer of the last cruise launch, and when it happened. */
    private static final Map<Level, StabilizerControllerBlockEntity> LAST_LAUNCH = new ConcurrentHashMap<>();
    private static final Map<Level, Long> LAST_LAUNCH_TICK = new ConcurrentHashMap<>();

    /** How long a launch is remembered for a round that is picked up late. */
    private static final long LAUNCH_MEMORY_TICKS = 100L;











    /**
     * The ground target the computer holding this rail is locked on, in world
     * space, or null while it holds none.
     */
    private static Vec3 aimedTarget(ServerLevel level, BlockPos pos) {
        BlockEntity rail = level.getBlockEntity(pos);
        if (rail == null) {
            return null;
        }
        for (StabilizerControllerBlockEntity controller : ControllerTracker.loadedControllers()) {
            if (controller == null || controller.getLevel() == null) {
                continue;
            }
            StabilizerControllerBlockEntity.GroundTargetSnapshot snapshot =
                    controller.getAirToGroundTargetSnapshot();
            if (snapshot == null || snapshot.center() == null) {
                continue;
            }
            for (BindingRef rack : controller.getAircraftMissileRacks()) {
                // The rail is answered either by holding the same block entity or,
                // when the computer sits in another piece of the structure, by
                // pointing at the same block on the same body.
                if (rack.resolve(controller.getLevel()) == rail || rack.matches(level, pos)) {
                    return snapshot.center();
                }
            }
        }
        return null;
    }

    /**
     * Whether the air-to-ground slot of a computer is the cruise rail rather
     * than a plain air-to-ground one: the selection reads 宸¤埅瀵煎脊 then, and
     * the air-to-ground name while a normal rail is bound beside it.
     */
    public static boolean namesAirToGroundSlot(Level level, List<BindingRef> racks) {
        boolean cruise = false;
        for (BindingRef rack : racks) {
            if (isCruiseRack(level, rack)) {
                cruise = true;
            } else if (MianbaoAircraftCompat.weaponAt(level, rack)
                    == MianbaoAircraftCompat.WeaponType.AIR_TO_GROUND_DIRECT) {
                return false;
            }
        }
        return cruise;
    }

    private static boolean rememberLaunchedRound(Level level, BlockPos pos) {
        Vec3 muzzle = Vec3.atCenterOf(pos).add(0.0D, -MUZZLE_DROP, 0.0D);
        Entity nearest = null;
        double nearestDistance = MUZZLE_SEARCH * MUZZLE_SEARCH;
        for (Entity entity : level.getEntitiesOfClass(Entity.class, new AABB(muzzle, muzzle).inflate(MUZZLE_SEARCH))) {
            if (!isCruiseMissile(entity)) {
                continue;
            }
            double distance = entity.position().distanceToSqr(muzzle);
            if (distance <= nearestDistance) {
                nearestDistance = distance;
                nearest = entity;
            }
        }
        if (nearest == null) {
            return false;
        }
        boolean claimed = claim(nearest, "rail");
        if (claimed) {
            // Remembered so the lock can be re-read every tick while she flies (see refreshLock).
            RAIL.put(nearest.getUUID(), pos.immutable());
        }
        return claimed;
    }

    /**
     * Takes a round that has just come into the world as the one a rail threw.
     *
     * <p>A rail standing on a welded structure throws her round into the plot of
     * that structure rather than into the world the rail is in, and a rail whose
     * round is thrown a beat late throws it after the search around her muzzle
     * has already run - either way the rail's own look around the muzzle finds
     * nothing, and an unclaimed round is a round nothing keeps in the air. The
     * round is matched to the rail by the place she comes into the world at,
     * which is the muzzle, whichever level it turns out to be.</p>
     */
    public static void adopt(Entity entity) {
        if (entity == null || !isCruiseMissile(entity)) {
            return;
        }
        Vec3 at = entity.position();
        boolean matched = false;
        BlockPos fromRail = null;
        synchronized (PENDING) {
            for (Pending pending : PENDING) {
                if (pending.claimed) {
                    continue;
                }
                // Compared in <b>world</b> space: a rail on a structure stands at its plot's
                // coordinate (tens of millions of blocks away) while the round is thrown at the
                // place the structure is drawn, so a comparison of the two raw positions could
                // never match - which is why every launch used to be taken as a stray.
                Vec3 muzzle = SubLevelPositions
                        .worldPosition(pending.level, Vec3.atCenterOf(pending.pos))
                        .add(0.0D, -MUZZLE_DROP, 0.0D);
                if (at.distanceToSqr(muzzle) <= CLAIM_SEARCH * CLAIM_SEARCH) {
                    pending.claimed = true;
                    matched = true;
                    fromRail = pending.pos;
                    break;
                }
            }
        }
        if (matched) {
            claim(entity, "rail-spawn", newestAim());
            if (fromRail != null) {
                // The rail she came off, so her lock is re-read every tick she flies.
                RAIL.put(entity.getUUID(), fromRail);
            }
        } else if (!entity.getPersistentData().getBoolean(CRUISE_GUIDED_KEY)) {
            claim(entity, "stray", newestAim());
            // A rail that fired a moment ago is still the rail this round came off, even when the
            // spawn test could not match it. Binding her to it is what lets her lock be refreshed
            // for the rest of the flight.
            BlockPos rail = recentRail(entity.level());
            if (rail != null) {
                RAIL.put(entity.getUUID(), rail);
            }
        }
    }

    /** Flags the fire control sets on a round it guides itself. */
    private static final String GUIDED_TAG = "CreateFireControlGuided";
    private static final String CRUISE_GUIDED_TAG = "CreateFireControlCruiseGuided";
    private static final String CONTROLLER_TAG = "CreateFireControlGuidedController";
    private static final String SUBLEVEL_TAG = "CreateFireControlGuidedControllerSubLevel";
    private static final String SUBLEVEL_KNOWN_TAG = "CreateFireControlGuidedControllerSubLevelKnown";



    /** 每发弹被接管的那一 tick（{@code gameTime}），用来算离架保护期。 */
    private static final Map<UUID, Long> LAUNCH_AT = new ConcurrentHashMap<>();

    /**
     * 发射后多少 tick 内<b>不判命中</b>（"离架保护期"，本轮，报告 ③）。
     *
     * <h2>为什么要这一段</h2>
     *
     * <p>巡航弹是从挂架上出生的：出生点在<b>载具自己身上</b>（现场 {@code cruise round caught pos=
     * (-1271.59,52.78,-3220.11)} 与相机 {@code (-1272.47,52.76,-3219.58)} 相距一格）。{@code level.clip}
     * 对"起点就在实心方块里"的回答是<b>立刻命中</b>（返回出射面），于是上一版每一发都在挂架旁边炸：
     * 日志 {@code cruise: impact cause=terrain at=(-1271.53,52.78,-3220.03)}，从出生点只走了 0.1 格。</p>
     *
     * <p>10 tick = 0.5 s：巡航速度 13.6 格/tick，10 tick 已经离开载具 130 格以上，绝不可能还在
     * 自己身上；同时远小于到目标的飞行时间。</p>
     */
    public static final int LAUNCH_GRACE_TICKS = 10;

    /**
     * 离架清空半径（格）：弹体离出生点这么近之前，撞到的任何方块都当作<b>母载具/挂架自己</b>，
     * 不算命中（1.81，现场实测 ③ 的第二段）。
     *
     * <p>现场日志：{@code cruise: impact cause=terrain pos=(-1249.90,47.38,-3180.94) tick=10}
     * —— 正好在保护期结束的那一 tick 炸了，位置离出生点约 <b>22 格</b>、在飞机腹部的 y 高度上，
     * 也就是"刚出保护期就撞上了发射它的那架飞机"。保护期只是把这件事延后了 10 tick，
     * 因此再加一条几何判据：{@code 44} 格以内不判地形命中（0.8~0.9 s 的飞行距离）。</p>
     */
    private static final double LAUNCH_CLEAR_RADIUS = 44.0D;

    /** 每发弹的出生点（世界系），用来算"清空了没有"。 */
    private static final Map<UUID, Vec3> LAUNCH_POINT = new ConcurrentHashMap<>();

    /** 这一发已经打过"还贴着母载具、跳过命中"的日志，避免刷屏。 */
    private static final Set<UUID> CLEAR_SKIPPED = ConcurrentHashMap.newKeySet();

    /** 弹体是否已经离开母载具（离出生点超过 {@link #LAUNCH_CLEAR_RADIUS}）。未知一律当"已离开"。 */
    private static boolean clearOfLaunch(Entity missile, Vec3 point) {
        try {
            Vec3 launch = LAUNCH_POINT.get(missile.getUUID());
            if (launch == null || point == null) {
                return true;
            }
            return point.distanceToSqr(launch) > LAUNCH_CLEAR_RADIUS * LAUNCH_CLEAR_RADIUS;
        } catch (Throwable ignored) {
            return true;
        }
    }

    /** 第一次因为"还贴着母载具"跳过命中时留一行。 */
    private static void reportClearSkip(Entity missile, Vec3 point) {
        try {
            if (!CLEAR_SKIPPED.add(missile.getUUID())) {
                return;
            }
            Vec3 launch = LAUNCH_POINT.get(missile.getUUID());
            FireControlCompat.LOGGER.info(
                    "cruise: clear skip round={} pos={} launch={} radius={}",
                    missile.getUUID(), point, launch,
                    String.format(java.util.Locale.ROOT, "%.0f", LAUNCH_CLEAR_RADIUS));
        } catch (Throwable ignored) {
            // 一行日志不值得打断飞行
        }
    }

    /** 记下这一发的离架 tick 与出生点。 */
    private static void firecontrolcompat$stampLaunch(Entity missile) {
        try {
            LAUNCH_AT.put(missile.getUUID(), missile.level().getGameTime());
            Vec3 spawn = MianbaoMissileCompat.getWorldPosition(missile);
            if (spawn != null) {
                LAUNCH_POINT.put(missile.getUUID(), spawn);
            }
        } catch (Throwable ignored) {
            // 记不住就退化成"没有保护期/没有清空半径"，与上一版一致
        }
    }

    /** 这一发离架几 tick 了；不知道就是 {@link Integer#MAX_VALUE}（当作早就过了保护期）。 */
    private static int flightTicks(Entity missile) {
        try {
            Long at = LAUNCH_AT.get(missile.getUUID());
            if (at == null) {
                return Integer.MAX_VALUE;
            }
            long now = missile.level().getGameTime();
            long age = now - at;
            if (age < 0L) {
                return 0;
            }
            return age > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) age;
        } catch (Throwable ignored) {
            return Integer.MAX_VALUE;
        }
    }

    /** Takes a round as one of ours: marked, remembered, and kept in the air. */
    private static boolean claim(Entity missile, String how) {
        return claim(missile, how, null);
    }

    /** Remembers the aim a round was launched with, so its speed pass can steer to it. */
    private static final Map<Integer, Vec3> LAST_AIM = new ConcurrentHashMap<>();

    /** The aim of the most recent launch, for a round picked up a tick late. */
    private static Vec3 newestAim() {
        return LAST_AIM.isEmpty() ? null : LAST_AIM.values().iterator().next();
    }

    private static boolean claim(Entity missile, String how, Vec3 aim) {
        if (missile == null) {
            return false;
        }
        markTakenOver(missile);
        liftOutOfTheGround(missile);
        firecontrolcompat$stampLaunch(missile);
        Vec3 bound = aim != null ? aim : newestAim();
        if (bound != null) {
            AIM.put(missile.getUUID(), bound);
            FireControlCompat.LOGGER.info(
                    "[firecontrolcompat] cruise aim bound round={} aim={}", missile.getUUID(), bound);
        }
        // guidance left to the pack's own cruise flight
        boolean fresh;
        synchronized (FLYING) {
            fresh = FLYING.add(missile);
        }
        if (fresh) {
            FireControlCompat.LOGGER.info(
                    "[firecontrolcompat] cruise round caught via {} type={} pos={} guided={}",
                    how,
                    BuiltInRegistries.ENTITY_TYPE.getKey(missile.getType()),
                    missile.position(),
                    missile.getPersistentData().getBoolean(CRUISE_GUIDED_KEY));
        }
        return true;
    }

    /**
     * Marks the round as one the computer is flying, which is what keeps her in
     * sight for the whole of her path.
     *
     * <p>A round drops out of the frame a few dozen blocks out, once she is past
     * the range the game tracks an entity over, and is not heard from again
     * until she goes off. Fire control lifts that range for every round carrying
     * her own cruise mark, so the round, her motor and the trail behind her run
     * unbroken from the rail all the way to the target. It is the same mark fire
     * control puts on the cruise missiles it throws itself, so nothing else
     * about the round changes: she is still 闈㈠寘瀛?s own flight, at 闈㈠寘瀛?s own
     * speed.</p>
     */
    private static void markTakenOver(Entity missile) {
        try {
            missile.getPersistentData().putBoolean(CRUISE_GUIDED_KEY, true);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Keeps every round of ours flying.
     *
     * <p>A round is ticked by the game only while the chunk she stands in is
     * being ticked, which is true near a player and nowhere else: a few hundred
     * blocks out she stops moving altogether and hangs in the air until someone
     * walks over. Fire control flies its own cruise missiles by holding the
     * chunks of their path and carrying them forward by hand whenever their own
     * tick was skipped; this is the same two things for ours, with the chunks
     * under her held ticking so her own flight - the boost, the climb, the
     * steering, the trail - keeps running rather than being dragged along blind.</p>
     */
    private static void flyRounds() {
        synchronized (FLYING) {
            if (FLYING.isEmpty()) {
                return;
            }
            Iterator<Entity> iterator = FLYING.iterator();
            while (iterator.hasNext()) {
                Entity missile = iterator.next();
                if (missile == null) {
                    iterator.remove();
                    continue;
                }
                if (missile.isRemoved() || !missile.isAlive()) {
                    // 弹体已经不在了：面包学自己炸掉的就是这条路（撞地 / 撞到实体 / 到寿）。
                    // 本轮：离架保护期内不补战斗部 —— 那一下几乎肯定是"生在自己的载具/挂架里"，
                    // 补了就变成"在飞机上炸了"（报告 ③）。
                    int age = flightTicks(missile);
                    if (age < LAUNCH_GRACE_TICKS || !clearOfLaunch(missile, lastPosOf(missile))) {
                        // 离架保护期 / 还在母载具身上：弹被包体自己吃掉时<b>不补战斗部</b>，
                        // 否则就是"在飞机/挂架上炸了"（现场 ③ 的那两次）。
                        FireControlCompat.LOGGER.info(
                                "cruise: early loss tick={} grace={} pos={} round={} warhead=suppressed",
                                age, LAUNCH_GRACE_TICKS, lastPosOf(missile), missile.getUUID());
                    } else {
                        burst(missile, "entity", lastPosOf(missile), age);
                    }
                    forgetState(missile);
                    iterator.remove();
                    continue;
                }
                keepLoaded(missile);
                MianbaoMissileCompat.advanceIfNativeTickMissed(missile);
                if (isLowCruiseMissile(missile)) {
                    MianbaoMissileRemoteSync.broadcast(missile);
                }
                refreshLock(missile);
                holdSpeed(missile);
                // 低空掠袭：把速度的竖直分量改成"贴地 3 格"的跟踪项，水平方向与速度大小都不动。
                skim(missile);
                // 命中检测：上一 tick 的位置 → 这一 tick 的位置之间有没有实心方块。
                // 本轮：离架保护期内不扫（那一段的线段还在挂架/载具体内）。
                int age = flightTicks(missile);
                Vec3 hit = age >= LAUNCH_GRACE_TICKS ? hitBetween(missile) : null;
                if (hit != null && !clearOfLaunch(missile, hit)) {
                    // 还在母载具/挂架的 44 格内：那不可能是"地形命中"，跳过并留一行证据。
                    reportClearSkip(missile, hit);
                    hit = null;
                }
                if (hit != null) {
                    burst(missile, "terrain", hit, age);
                    // 战斗部已经接管这一下，弹体不必再自己炸一次。
                    try {
                        missile.discard();
                    } catch (Throwable ignored) {
                        // 丢掉失败也不影响战斗部
                    }
                    forgetState(missile);
                    iterator.remove();
                    continue;
                }
                rememberPosition(missile);
            }
        }
    }

    // ------------------------------------------------------------------
    // 低空掠袭 / 命中（flyRounds 的三个零件）
    // ------------------------------------------------------------------

    /**
     * 把这一 tick 的速度竖直分量改写成"对准 {@link #SKIM_HEIGHT} 的高度环"。
     *
     * <h2>为什么只改竖直分量</h2>
     *
     * <p>水平方向是 {@code holdSpeed} 的事（转向火控的锁定点），速度大小是面包学自己的巡航速度。
     * 这里只把竖直分量换成一个 P 控制器：误差 = 目标高度 − 当前高度，增益 {@link #SKIM_GAIN}，
     * 夹在 {@code [-SKIM_SINK, +SKIM_CLIMB]} 之间；水平分量按 {@code sqrt(v² - vy²)} 收缩，
     * 所以<b>总速度大小不变</b>，只是航线变成了贴地爬升/俯冲。</p>
     *
     * <h2>高度怎么采样</h2>
     *
     * <p>{@code Heightmap.MOTION_BLOCKING_NO_LEAVES}：树冠算地形、树叶不算（穿林不算撞地）。
     * 当前柱 + 前方 {@link #SKIM_LOOKAHEAD} 格柱取<b>较高</b>那个 ⇒ 遇山脊提前抬升。
     * 区块没加载就不动她（否则采样会把区块拉进来）。</p>
     */
    private static void skim(Entity missile) {
        try {
            ServerLevel root = MianbaoMissileCompat.getRootServerLevel(missile);
            if (root == null) {
                return;
            }
            Vec3 at = MianbaoMissileCompat.getWorldPosition(missile);
            Vec3 velocity = MianbaoMissileCompat.getWorldVelocity(missile);
            double speed = velocity.length();
            if (!(speed > 1.0E-4D) || !Double.isFinite(at.y)) {
                return;
            }
            int blockX = Mth.floor(at.x);
            int blockZ = Mth.floor(at.z);
            if (!root.hasChunkAt(new BlockPos(blockX, Mth.floor(at.y), blockZ))) {
                return;
            }
            int column = groundY(root, blockX, blockZ);
            Vec3 flat = new Vec3(velocity.x, 0.0D, velocity.z);
            if (flat.lengthSqr() > 1.0E-6D) {
                Vec3 ahead = at.add(flat.normalize().scale(SKIM_LOOKAHEAD));
                int aheadX = Mth.floor(ahead.x);
                int aheadZ = Mth.floor(ahead.z);
                if (root.hasChunkAt(new BlockPos(aheadX, column, aheadZ))) {
                    column = Math.max(column, groundY(root, aheadX, aheadZ));
                }
            }
            double wanted = column + SKIM_HEIGHT;
            double error = wanted - at.y;
            double climb = Mth.clamp(error * SKIM_GAIN, -SKIM_SINK, SKIM_CLIMB);
            Vec3 forward = flat.lengthSqr() > 1.0E-6D
                    ? flat.normalize()
                    : new Vec3(0.0D, 0.0D, 1.0D);
            double horizontal = Math.sqrt(Math.max(speed * speed - climb * climb, 0.0D));
            Vec3 next = forward.scale(horizontal).add(0.0D, climb, 0.0D);
            if (next.lengthSqr() > 1.0E-6D) {
                MianbaoMissileCompat.setWorldVelocity(missile, next.normalize().scale(speed));
            }
            logSkim(missile, at.y - column, root.getGameTime());
        } catch (Throwable ignored) {
            // 面包学自己的飞行永远不会因为这一项崩掉
        }
    }

    /** 该柱顶面的 y（{@code MOTION_BLOCKING_NO_LEAVES} 的第一个空格的 y）。 */
    private static int groundY(ServerLevel root, int blockX, int blockZ) {
        try {
            return root.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, blockX, blockZ);
        } catch (Throwable ignored) {
            return root.getMinBuildHeight();
        }
    }

    /** 掠袭高度，每弹每秒最多一行：{@code cruise: skim height=<v> tick=<n>}。 */
    private static void logSkim(Entity missile, double aboveGround, long tick) {
        long now = System.currentTimeMillis();
        if (now - lastSkimLog < SKIM_LOG_MS) {
            return;
        }
        lastSkimLog = now;
        FireControlCompat.LOGGER.info("cruise: skim height={} tick={} round={}",
                String.format(java.util.Locale.ROOT, "%.2f", aboveGround), tick, missile.getUUID());
    }

    /** 上一 tick 的位置记在这里，下一 tick 才有"两点之间"可以扫。 */
    private static void rememberPosition(Entity missile) {
        try {
            LAST_POS.put(missile.getUUID(), MianbaoMissileCompat.getWorldPosition(missile));
        } catch (Throwable ignored) {
            // 记不住位置只是这一 tick 不扫命中
        }
    }

    /** 上一 tick 记下的世界坐标，没有就是当前位置（日志与落点用）。 */
    private static Vec3 lastPosOf(Entity missile) {
        try {
            Vec3 was = LAST_POS.get(missile.getUUID());
            return was != null ? was : MianbaoMissileCompat.getWorldPosition(missile);
        } catch (Throwable ignored) {
            return missile.position();
        }
    }

    /**
     * 上一 tick → 这一 tick 之间的碰撞点，没有就是 {@code null}。
     *
     * <p>用 {@code level.clip}（{@code Block.COLLIDER}、不扫流体），所以半砖/台阶/水面下的方块
     * 都按碰撞盒算。没有上一 tick 的位置（刚被接管的头一 tick）就不判 —— 那一下没有线段可扫。</p>
     */
    private static Vec3 hitBetween(Entity missile) {
        try {
            Vec3 was = LAST_POS.get(missile.getUUID());
            if (was == null) {
                return null;
            }
            ServerLevel root = MianbaoMissileCompat.getRootServerLevel(missile);
            if (root == null) {
                return null;
            }
            Vec3 now = MianbaoMissileCompat.getWorldPosition(missile);
            if (was.distanceToSqr(now) < 1.0E-8D) {
                return null;
            }
            BlockHitResult hit = root.clip(new ClipContext(was, now,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, missile));
            return hit == null ? null : hit.getLocation();
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 命中 → 生成 SAP 半穿甲战斗部（{@code mach=0.80}、{@code speed=13.6}）。
     *
     * <p>落点优先用碰撞点，其次用上一 tick 的位置，最后才用弹体当前位置 —— 面包学把弹体移掉之后
     * {@code position()} 可能已经被清过。速度方向沿最后的速度向量，所以穿甲方向就是飞行方向。</p>
     *
     * <p>每发弹只炸一次：{@link #BURST} 是那道闸，"自己撞地"与"被移除"两条路径不会各炸一次。</p>
     */
    private static void burst(Entity missile, String cause, Vec3 at, int tick) {
        if (missile == null) {
            return;
        }
        UUID id;
        try {
            id = missile.getUUID();
        } catch (Throwable ignored) {
            return;
        }
        if (!BURST.add(id)) {
            return;
        }
        try {
            ServerLevel root = MianbaoMissileCompat.getRootServerLevel(missile);
            if (root == null) {
                return;
            }
            Vec3 velocity = MianbaoMissileCompat.getWorldVelocity(missile);
            Vec3 direction = velocity.lengthSqr() > 1.0E-6D
                    ? velocity.normalize()
                    : new Vec3(0.0D, -1.0D, 0.0D);
            // 本轮：落点用<b>真的碰撞点</b>（调用方给的那个），没有才退回上一 tick 的位置。
            // 上一版把 {@code LAST_POS} 当成落点，日志里的 {@code at=} 其实一直是"碰撞前的位置"，
            // 于是现场两次 {@code at=} 一模一样、看不出碰撞发生在哪格。
            Vec3 point = at != null ? at : lastPosOf(missile);
            FireControlCompat.LOGGER.info(
                    "cruise: impact cause={} pos={} tick={} mach={} speed={} round={}",
                    cause, point, tick,
                    String.format(java.util.Locale.ROOT, "%.2f", IMPACT_MACH),
                    String.format(java.util.Locale.ROOT, "%.1f",
                            IMPACT_MACH * 17.0D),
                    id);
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("cruise: impact warhead failed round={} error={}",
                    id, String.valueOf(failure));
        }
    }

    /** 收尾一发的全部状态（三个 map + 位置表 + 已炸表），防止服务端越跑越大。 */
    private static void forgetRound(Entity missile) {
        if (missile == null) {
            return;
        }
        forgetState(missile);
        synchronized (FLYING) {
            FLYING.remove(missile);
        }
    }

    /**
     * 只清每发的状态表，<b>不动 {@link #FLYING}</b>。
     *
     * <p>飞行循环里必须用这个：那个集合正被 {@code Iterator} 遍历，绕过迭代器改它会让
     * {@code iterator.remove()} 抛 {@code ConcurrentModificationException}。
     * 循环自己用 {@code iterator.remove()} 出表。</p>
     */
    private static void forgetState(Entity missile) {
        if (missile == null) {
            return;
        }
        try {
            UUID id = missile.getUUID();
            LAST_POS.remove(id);
            BURST.remove(id);
            LAUNCH_AT.remove(id);
            LAUNCH_POINT.remove(id);
            CLEAR_SKIPPED.remove(id);
            release(missile);
        } catch (Throwable ignored) {
            // 收尾失败只是内存里多一条，不影响游戏
        }
    }

    /** The rail each round of ours came off, by round id, so its lock can be re-read every tick. */
    private static final Map<UUID, BlockPos> RAIL = new ConcurrentHashMap<>();

    /** The point every round of ours was last told to fly to, so only a change is printed. */
    private static final Map<UUID, Vec3> LAST_LOCK = new ConcurrentHashMap<>();

    /** Rounds that have reached their point: their aim is not re-created any more. */
    private static final Set<UUID> ARRIVED = ConcurrentHashMap.newKeySet();

    /** One line a second at most, however many rounds are in the air. */
    private static long lastLockLog;

    /**
     * Re-reads the computer's lock for a round already in the air.
     *
     * <h2>Why this exists</h2>
     *
     * <p>The aim was bound once, at the moment the round was claimed: {@code claim} takes
     * {@code newestAim()} - a snapshot of whatever the computer held at launch - and
     * {@code holdSpeed} steered at that one point for the whole flight. A crew that re-locked a
     * different target after the launch watched the round fly on to the old one, which is exactly
     * "the lock does not take". 闈㈠寘瀛?s own air-to-ground rounds re-read the computer's target every
     * tick; this does the same for a round of ours, through the pack's own accessor, so the strike
     * point and a pod lock are both honoured and the pod keeps its precedence (this mod's
     * {@code getAirToGroundTargetSnapshot} hook already answers in that order).</p>
     *
     * <p>Only the length of the velocity is this mod's business elsewhere; the direction is turned
     * towards the live point by {@link #holdSpeed}, so a target that moves is flown to.</p>
     */
    private static void refreshLock(Entity missile) {
        try {
            UUID id = missile.getUUID();
            // A round that has arrived has already had its aim dropped; re-creating it here would
            // make her turn round and circle the impact point instead of going off.
            if (ARRIVED.contains(id)) {
                return;
            }
            BlockPos rail = RAIL.get(id);
            if (rail == null) {
                return;
            }
            ServerLevel root = MianbaoMissileCompat.getRootServerLevel(missile);
            if (root == null) {
                return;
            }
            StabilizerControllerBlockEntity controller = controllerForRail(root, rail);
            if (controller == null || controller.isRemoved()) {
                return;
            }
            // 1) 雷达锁定优先（发射闸也是它，所以飞行中沿用同一个事实：玩家换锁 ⇒ 弹跟着换）。
            RadarLock radar = radarLock(controller);
            if (radar != null && radar.point() != null) {
                applyLiveLock(id, radar.point(), radar.id(), "radar", root.getGameTime());
                return;
            }
            // 2) 雷达锁定还在、但接触这一拍没算出位置 / 根本没有雷达锁定时，才退回吊舱那条链。
            StabilizerControllerBlockEntity.GroundTargetSnapshot snapshot =
                    controller.getAirToGroundTargetSnapshot();
            if (snapshot == null || snapshot.center() == null) {
                return;
            }
            applyLiveLock(id, snapshot.center(), snapshot.id(), radar != null ? "radar-nopos" : "pod",
                    root.getGameTime());
        } catch (Throwable ignored) {
            // the pack's own flight is never worth a crash
        }
    }

    /** 把新落点写进 {@link #AIM}，并且只在真的变了的时候打一行。 */
    private static void applyLiveLock(UUID id, Vec3 live, UUID target, String source, long tick) {
        Vec3 was = LAST_LOCK.put(id, live);
        if (was != null && was.distanceToSqr(live) < 0.25D) {
            return;
        }
        AIM.put(id, live);
        long now = System.currentTimeMillis();
        if (now - lastLockLog < 1000L) {
            return;
        }
        lastLockLog = now;
        FireControlCompat.LOGGER.info(
                "[firecontrolcompat] cruise-lock: target={} point={} source={} updatedTick={}",
                target, live, source, tick);
    }

    /** The computer that holds this rail, found the way the launch aim finds it. */
    private static StabilizerControllerBlockEntity controllerForRail(ServerLevel level, BlockPos pos) {
        BlockEntity rail = level.getBlockEntity(pos);
        for (StabilizerControllerBlockEntity controller : ControllerTracker.loadedControllers()) {
            if (controller == null || controller.getLevel() == null) {
                continue;
            }
            for (BindingRef rack : controller.getAircraftMissileRacks()) {
                if (rack.resolve(controller.getLevel()) == rail || rack.matches(level, pos)) {
                    return controller;
                }
            }
        }
        return null;
    }

    /**
     * Holds every round of ours to the speed its own flight runs at. Fire
     * control has just written the velocity it wants; only the length of it is
     * corrected, so where the round is going stays the computer's business.
     */
    /**
     * Holds the round at its own cruise speed and turns it gently towards its aim.
     *
     * <p>The speed used to be capped only from above, so the drag of an unpowered fall pulled
     * a round down towards a standstill and nothing ever put it back - which is exactly "it
     * keeps slowing until it stops". The speed is now held from both sides: the length of the
     * velocity is set to the cruise figure every tick, and a round that has already been
     * dragged down to nothing is given its own speed again along the direction of its aim.</p>
     */
    /**
     * Holds every round of ours to the speed its own flight runs at. Only the length is
     * capped: where the round is going is the computer's business - and, while this mod's own
     * steering was running here, it was this mod's business instead, which fought the lock.
     */
    /**
     * Holds the round at its own cruise speed and turns it gently towards its aim.
     *
     * <p>Both parts matter: the speed is held from below as well as above, because an unpowered
     * round drags down to a standstill and nothing used to put it back - a crew watched it slow
     * to a halt in mid air - and the direction is turned a little each tick so the round reaches
     * the computer's target while keeping its own speed and its wide, cruise-like turns.</p>
     */
    private static void holdSpeed(Entity missile) {
        Vec3 velocity = MianbaoMissileCompat.getWorldVelocity(missile);
        double speed = velocity.length();
        Vec3 aim = AIM.get(missile.getUUID());
        if (aim != null) {
            Vec3 to = aim.subtract(missile.position());
            if (to.lengthSqr() < 16.0D) {
                AIM.remove(missile.getUUID());
                // Marked so the per-tick lock refresh cannot hand her the same point again and
                // turn her into a round that circles its own impact point.
                ARRIVED.add(missile.getUUID());
            } else {
                Vec3 desired = to.normalize().scale(CRUISE_SPEED);
                Vec3 base = speed < 0.05D ? desired : velocity;
                Vec3 turned = base.add(desired.subtract(base).scale(TURN));
                double length = turned.length();
                if (length > 1.0E-6D) {
                    MianbaoMissileCompat.setWorldVelocity(missile, turned.scale(CRUISE_SPEED / length));
                }
                return;
            }
        }
        if (speed > 1.0E-4D) {
            MianbaoMissileCompat.setWorldVelocity(missile, velocity.scale(CRUISE_SPEED / speed));
        }
    }

    /**
     * Holds the chunks of a round's path: the ones under her kept ticking, so
     * her own flight keeps running while she is far from anyone, and a stretch
     * in front kept loaded, so the ground she is flying over is there.
     */
    private static void keepLoaded(Entity missile) {
        try {
            ServerLevel root = MianbaoMissileCompat.getRootServerLevel(missile);
            if (root == null) {
                return;
            }
            UUID owner = missile.getUUID();
            Path path = PATHS.computeIfAbsent(owner, key -> new Path());
            if (path.level != root) {
                release(path);
                path.level = root;
            }
            path.owner = owner;
            Vec3 worldPosition = MianbaoMissileCompat.getWorldPosition(missile);
            Vec3 worldVelocity = MianbaoMissileCompat.getWorldVelocity(missile);
            Set<ChunkPos> ticking = new HashSet<>();
            ahead(ticking, worldPosition, worldVelocity, TICKING_AHEAD);
            Set<ChunkPos> loaded = new HashSet<>();
            ahead(loaded, worldPosition, worldVelocity, LOADED_AHEAD);
            hold(root, path.ticking, ticking, TICKING_DISTANCE, owner);
            hold(root, path.loaded, loaded, LOADED_DISTANCE, owner);
        } catch (Throwable ignored) {
        }
    }

    /** Writes the chunks a round covers over the next stretch into the set. */
    private static void ahead(Set<ChunkPos> destination, Vec3 from, Vec3 velocity, double reach) {
        destination.add(chunkOf(from.x, from.z));
        double speed = Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
        if (!(speed > 1.0E-4D) || !(reach > 0.0D)) {
            return;
        }
        double stepX = velocity.x / speed * PROBE_STEP;
        double stepZ = velocity.z / speed * PROBE_STEP;
        double x = from.x;
        double z = from.z;
        for (double travelled = 0.0D; travelled < reach; travelled += PROBE_STEP) {
            x += stepX;
            z += stepZ;
            destination.add(chunkOf(x, z));
        }
    }

    private static ChunkPos chunkOf(double x, double z) {
        return new ChunkPos(Mth.floor(x) >> 4, Mth.floor(z) >> 4);
    }

    /** Swaps the chunks one set of tickets holds for another. */
    private static void hold(ServerLevel root, Set<ChunkPos> current, Set<ChunkPos> wanted,
            int distance, UUID owner) {
        for (ChunkPos chunk : current) {
            if (!wanted.contains(chunk)) {
                root.getChunkSource().removeRegionTicket(TICKET, chunk, distance, owner, true);
            }
        }
        for (ChunkPos chunk : wanted) {
            if (!current.contains(chunk)) {
                root.getChunkSource().addRegionTicket(TICKET, chunk, distance, owner, true);
            }
        }
        current.clear();
        current.addAll(wanted);
    }

    /** Lets go of every chunk a round was holding. */
    private static void release(Entity missile) {
        if (missile == null) {
            return;
        }
        release(PATHS.remove(missile.getUUID()));
        // A round that is gone has no lock to refresh any more: all three maps are per round, and
        // leaving the entries behind would grow them for the life of the server.
        RAIL.remove(missile.getUUID());
        LAST_LOCK.remove(missile.getUUID());
        AIM.remove(missile.getUUID());
        ARRIVED.remove(missile.getUUID());
    }

    private static void release(Path path) {
        if (path == null || path.level == null || path.owner == null) {
            return;
        }
        try {
            for (ChunkPos chunk : path.ticking) {
                path.level.getChunkSource().removeRegionTicket(TICKET, chunk, TICKING_DISTANCE, path.owner, true);
            }
            for (ChunkPos chunk : path.loaded) {
                path.level.getChunkSource().removeRegionTicket(TICKET, chunk, LOADED_DISTANCE, path.owner, true);
            }
        } catch (Throwable ignored) {
        }
        path.ticking.clear();
        path.loaded.clear();
        path.level = null;
    }

    /** Forgets a round by hand, for a shot that came to nothing. */
    public static void forget(Entity missile) {
        forgetRound(missile);
    }
}


package com.qkdream.firecontrolcompat;

import com.hooya.stabilizedturret.content.controller.BindingRef;
import com.hooya.stabilizedturret.content.controller.BindingSlot;
import com.hooya.stabilizedturret.content.controller.ControllerTracker;
import com.hooya.stabilizedturret.content.controller.RemoteControlTracker;
import com.hooya.stabilizedturret.content.controller.RemoteControllerCompat;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.entity.InfraredMissileEntity;
import com.qkdream.firecontrolcompat.laser.LaserSpots;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The infrared anti-tank round: fired at a locked ground point, flown over the top of it, and
 * finished with the same shaped charge this mod's HEAT round uses.
 *
 * <h2>What it is</h2>
 *
 * <p>The user asked for a round that is <b>loaded into 面包学's anti-tank launcher</b>, that
 * <b>cannot be fired without an electro-optical lock</b>, that <b>climbs over its target and dives
 * onto the roof</b>, and whose <b>damage is the HEAT family this mod already has</b>. The airframe is
 * the user's own {@code spiker_nlos} model (NLOS = non line of sight, which is exactly the
 * over-the-top profile), so the flight profile and the warhead are the only things that had to be
 * built.</p>
 *
 * <h2>The lock</h2>
 *
 * <p>The lock is the mod's existing designation chain rather than a second one:
 * {@link LaserSpots} is what a pod paints when the crew designates something through the optical
 * head, and {@link #paintedPoint} asks it for the spot nearest the launcher. No spot means no shot -
 * the trigger is not just wasted, it is refused, because a round that is fired blind would climb over
 * nothing and dive on nothing.</p>
 *
 * <h2>The profile</h2>
 *
 * <p>Climb until the round is over the target or close enough to break over, then dive:
 * the aim point is {@code (x, y + CLIMB_HEIGHT, z)} of the locked point while the horizontal range
 * is longer than {@link #PULLDOWN_RANGE} and the round is still below the ceiling, and the locked
 * point itself afterwards. That is the user's own rule - "climb until horizontal distance &lt; X or
 * height &gt; Y, then dive" - with X and Y as the two constants here.</p>
 *
 * <h2>The warhead</h2>
 *
 * <p>HEAT, and the mod's own HEAT at that: {@code MetalJetProjectile} is the shaped-charge jet the
 * 破甲 round fires, so the round spawns one along its own flight direction when it detonates. That
 * reuses the penetration, the mass and the post-penetration burn that family was tuned for instead
 * of inventing a second damage model next to it. The call is made reflectively because that class
 * lives in the CBC Modern Warfare compat package and this mod has to keep loading without it.</p>
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = FireControlCompat.MOD_ID)
public final class IrAtgm {

    private static final String PREFIX = "[firecontrolcompat] ";

    /**
     * 服务器每 tick 推一次电视制导会话（超时、弹体消失的清理）。
     *
     * <h2>1.80 为什么"TV 没生效"（两次根因，第一条已修）</h2>
     *
     * <p><b>第一条：</b>相机状态是"先许诺、后移交"的 —— {@link #beginTvGuidance} 只写
     * {@code TV_PENDING_TAG} 并打一行 {@code camera=on}，真正的发包写在 {@link #tvAimPoint}
     * 的 pending 分支里，而那个方法<b>没有任何调用者</b>。于是服务端从不发包。</p>
     *
     * <p><b>第二条（这次）：</b>玩家的切换键走的是<b>火控学自己的动作 13</b>
     * （{@code MianbaoOpticalMissileHandler.toggleView}），它只认自己那张
     * {@code ACTIVE} 光学弹表 —— 我们的反坦克弹不在表里，于是它打印
     * 「当前没有可操控的光学制导导弹」，并且<b>把已经打开的视角关掉</b>。所以"发了包也没用"。</p>
     *
     * <p>因此这里<b>不再自动抢相机</b>：进入/退出统一由切换键走
     * {@link #toggleTvView(net.minecraft.server.level.ServerPlayer)}（{@code MianbaoOpticalTvToggleMixin}
     * 在火控学的 toggleView 头部接住"它不认识我们的弹"这一种情况）。行为与包体的电视弹一致：
     * 按一下进、再按一下出。</p>
     */
    @net.neoforged.bus.api.SubscribeEvent
    public static void onServerTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        if (event.getServer() == null || TV_PILOTS.isEmpty()) {
            return;
        }
        try {
            tickTvSessions(event.getServer());
        } catch (Throwable ignored) {
            // 相机移交失败不能把服务端 tick 带下去
        }
    }

    /** 见 {@link #onServerTick}。 */
    private static void tickTvSessions(net.minecraft.server.MinecraftServer server) {
        java.util.List<java.util.Map.Entry<UUID, UUID>> entries =
                new java.util.ArrayList<>(TV_PILOTS.entrySet());
        for (java.util.Map.Entry<UUID, UUID> entry : entries) {
            UUID gunnerId = entry.getKey();
            UUID roundId = entry.getValue();
            Entity round = null;
            for (net.minecraft.server.level.ServerLevel level : server.getAllLevels()) {
                round = level.getEntity(roundId);
                if (round != null) {
                    break;
                }
            }
            net.minecraft.server.level.ServerPlayer gunner =
                    server.getPlayerList() == null ? null : server.getPlayerList().getPlayer(gunnerId);
            if (round == null || round.isRemoved() || !round.isAlive()) {
                TV_PILOTS.remove(gunnerId);
                TV_VIEWING.remove(gunnerId);
                sendTvState(gunner, false, null, 0);
                continue;
            }
            CompoundTag data = round.getPersistentData();
            if (data.getBoolean(TV_CLOSED_TAG)) {
                TV_PILOTS.remove(gunnerId);
                TV_VIEWING.remove(gunnerId);
                continue;
            }
            if (data.getBoolean(TV_PENDING_TAG)) {
                // 证据行 ①：会话确实建了（beginTvGuidance 写了 pending、gunner 也认到了）。
                // 这里不抢相机：进/出由切换键（火控学动作 13）决定，和包体的电视弹完全一样 ——
                // 抢相机的话，玩家一按切换键就会被包体那句"没有可操控的…"关掉。
                data.putBoolean(TV_PENDING_TAG, false);
                FireControlCompat.LOGGER.info(
                        "{}ir-atgm tv: ready round={} gunner={} session=created",
                        PREFIX, roundId, gunnerId);
            }
            // 电视制导是"直飞撞击"：每 tick 扫一次这一段航迹，撞上就炸（不走近炸）。
            tvContactSweep(round);
            long born = data.getLong(TV_BORN_TAG);
            long now = round.level() == null ? 0L : round.level().getGameTime();
            if (born != 0L && now - born > TV_GUIDANCE_TICKS) {
                endTvGuidance(round, "timeout");
            }
        }
    }

    /** 这个玩家有没有一条本模组的电视会话（给切换键的证据行用）。 */
    public static boolean hasTvSession(ServerPlayer player) {
        try {
            return player != null && TV_PILOTS.containsKey(player.getUUID());
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 切换键按下时，把"进/出电视制导视角"落到我们这一发弹上。
     *
     * <p>由 {@code MianbaoOpticalTvInputMixin} 在火控学的 {@code toggleView} 头部调用：只有在
     * <b>它自己找不到光学弹</b>、且<b>这个玩家确实有一条我们的电视会话</b>时，才由我们发包并取消
     * 它那句"没有可操控的光学制导导弹"。相机、输入、HUD 仍然全部是火控学那一套（
     * {@code TelevisionGuidanceStatePayload} + {@code ClientTelevisionGuidanceState}）。</p>
     *
     * @return {@code false} 表示这个玩家没有我们的电视弹，交回火控学自己处理
     */
    public static boolean toggleTvView(net.minecraft.server.level.ServerPlayer player) {
        if (player == null) {
            return false;
        }
        try {
            UUID gunnerId = player.getUUID();
            UUID roundId = TV_PILOTS.get(gunnerId);
            if (roundId == null) {
                return false;
            }
            if (!(player.level() instanceof net.minecraft.server.level.ServerLevel level)) {
                return false;
            }
            Entity round = level.getEntity(roundId);
            if (round == null || round.isRemoved() || !round.isAlive()
                    || !isTv(round) || round.getPersistentData().getBoolean(TV_CLOSED_TAG)) {
                TV_PILOTS.remove(gunnerId);
                TV_VIEWING.remove(gunnerId);
                return false;
            }
            boolean wasViewing = TV_VIEWING.remove(gunnerId);
            boolean active = !wasViewing;
            if (wasViewing) {
                sendTvState(player, false, roundId, 0);
            } else {
                TV_VIEWING.add(gunnerId);
                sendTvState(player, true, roundId, TV_GUIDANCE_TICKS);
            }
            // 证据行 ③：我们真的处理了这次按键，并且知道发的是进还是出。
            FireControlCompat.LOGGER.info(
                    "{}ir-atgm tv: toggle -> send active={} round={}", PREFIX, active, roundId);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 当前正在看弹体视角的玩家（服务器侧记账，用来做"按一下进、再按一下出"）。 */
    private static final java.util.Set<UUID> TV_VIEWING =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Marker on a round that was armed as this weapon. */
    public static final String TOP_ATTACK_TAG = "firecontrolcompat:ir_atgm";

    /**
     * The one name this round is shown under, on every slot it can occupy.
     *
     * <p>Both weapon lines 0.9.4 draws are named after the <b>launcher</b> rather than the round -
     * the ground anti-tank slot reads "反坦克导弹" and the aircraft air-to-ground slot reads
     * "普通空对地导弹" - so a rack loaded with this round used to announce the wrong weapon in both
     * cockpits. Keeping the string here means the ground slot
     * ({@code SeekerHudServerSync}) and the air slot ({@code AtgmAirRack}) can never drift apart, and
     * the item's own name ({@code item.firecontrolcompat.ir_atgm}) says the same thing.</p>
     */
    public static final String DISPLAY_NAME = "红外反坦克导弹";

    /** The locked ground point the round was released against. */
    private static final String TARGET_X = "firecontrolcompat:atgm_x";
    private static final String TARGET_Y = "firecontrolcompat:atgm_y";
    private static final String TARGET_Z = "firecontrolcompat:atgm_z";

    /** Whether the round has already broken over and is diving. */
    private static final String DIVING_TAG = "firecontrolcompat:atgm_diving";

    /** The flight phase this round is in, as a {@link Phase} code, and how many ticks it has held it. */
    private static final String PHASE_TAG = "firecontrolcompat:atgm_phase";
    private static final String PHASE_TICKS_TAG = "firecontrolcompat:atgm_phase_ticks";

    /**
     * The entity the lock was resolved to, when one could be resolved.
     *
     * <p>A designation is a point: a pod paint, an optical lock, a ground-target snapshot and a
     * radar contact all arrive here as a {@link Vec3}, and none of them carries the entity it was
     * read from. The point is enough to fly the profile, but not enough to aim at the target's
     * <b>middle</b>: a snapshot taken on a roof, or a radar contact on a hull's top face, is a
     * surface point, so the dive used to stop at the skin of the thing. This tag is the entity the
     * point was matched to at release, so every tick of the terminal legs can aim at
     * {@code getBoundingBox().getCenter()} instead - and a lock that matched nothing keeps the
     * snapshot point it always had.</p>
     */
    private static final String TARGET_UUID_TAG = "firecontrolcompat:atgm_target_uuid";

    /**
     * How far from the locked point an entity may sit and still be taken as that lock, in blocks.
     *
     * <p>Measured to the entity's <b>box</b>, not to its centre, so a point on a roof is zero blocks
     * from the building under it and a point on the ground is zero blocks from the vehicle standing
     * on it. Kept tight on purpose: a designation is a place, and an entity four blocks away from
     * that place is not what the gunner locked.</p>
     */
    private static final double TARGET_SEARCH_RADIUS = 4.0D;

    /** Ticks between two {@code ir-atgm aim:} lines while the round is in its terminal legs. */
    private static final int AIM_REPORT_INTERVAL = 20;

    /**
     * Times the terminal legs may look for the target entity again, when the release could not.
     *
     * <p>The release-time search reads the level around the locked point, and a lock four hundred
     * blocks out is routinely in a chunk that is not loaded at the rail - the entity is simply not
     * there to be found yet. By the time the round is in its dive the target is a few blocks away and
     * its chunk is definitely loaded, so the search is retried there a handful of times and then
     * given up on: a lock on bare ground must not cost a level sweep on every tick of the dive.</p>
     */
    private static final int TARGET_BIND_MAX_TRIES = 8;

    /** Ticks between two late attempts at binding the target entity. */
    private static final int TARGET_BIND_RETRY_TICKS = 10;

    /** Late binding attempts made so far. */
    private static final String TARGET_BIND_TRIES_TAG = "firecontrolcompat:atgm_bind_tries";

    /** Ticks this round has counted for its own aim-point report. */
    private static final String AIM_TICKS_TAG = "firecontrolcompat:atgm_aim_ticks";

    /** How high above the locked point the round crosses the target, in blocks. */
    public static final double CLIMB_HEIGHT = 26.0D;

    /**
     * Horizontal range at which the round stops climbing and dives, in blocks.
     *
     * <p><b>1.80.1：22 → 72.</b> 玩家报告"末端俯冲太晚、打不到"。22 格在 2.6 格/tick 的俯冲段只有
     * 约 8 个 tick，要从 {@link #CLIMB_HEIGHT}（26 格）压到目标头顶根本不够 —— 5°/tick 的转向限制
     * 让弹道在目标前一刻才刚开始弯，于是擦过去。72 格给到约 28 个 tick，足够在不破坏攻顶造型的前提
     * 下把高度换成下沉速度。近距离（&lt;{@link #TERMINAL_RANGE}）的末端修正逻辑不变。</p>
     */
    public static final double PULLDOWN_RANGE = 72.0D;

    /** Horizontal range inside which the seeker takes over for the last correction, in blocks. */
    public static final double TERMINAL_RANGE = 14.0D;

    /** The pitch of the pop-up leg, in degrees above the horizon. */
    public static final double CLIMB_PITCH_DEG = 65.0D;

    /** How far ahead of the round the climb leg's aim point sits, in blocks. */
    private static final double CLIMB_LEAD = 24.0D;

    /**
     * How fast this round may swing its nose round, in degrees per tick, per leg.
     *
     * <h2>Why a cap on top of the overload law</h2>
     *
     * <p>The base class steers by turning the velocity vector at most
     * {@code overloadG * 9.8 / 400 / speed} radians a tick, which is a sensible law for a Mach two
     * beam rider: at seventeen blocks a tick it is about a degree a tick. This round flies at
     * <b>one to two and a half</b> blocks a tick, and the same formula at that speed divides by a
     * tenth of the speed, so it allows tens of degrees a tick - and the wide-authority branch
     * multiplies that by eight again when the heading error passes twenty degrees. The result is
     * exactly what the user photographed: the round snaps from a sixty five degree climb onto the
     * dive in a couple of ticks and leaves a corner in the sky instead of an arc.</p>
     *
     * <p>So the leg's own rate limit is applied <b>on top</b> of the overload law: whatever the law
     * allows, no tick turns this round by more than the number below. Nothing about the aim points
     * changes; a leg change no longer teleports the heading either, because the delta is simply flown
     * out over the next few ticks. The user then asked for the steering to be <b>halved</b> again -
     * 8/6/10 was still snappier than a real round - so the limits are now half of what they were:</p>
     *
     * <ul>
     *   <li>{@link #CLIMB_TURN_DEGREES} - the pop-up; 8 -> <b>4</b> degrees a tick, so the sixty five
     *       degree climb is flown in about sixteen ticks instead of eight;</li>
     *   <li>{@link #CRUISE_TURN_DEGREES} - the level run in, the gentlest leg; 6 -> <b>3</b>;</li>
     *   <li>{@link #DIVE_TURN_DEGREES} - the dive, allowed to be crisper so the terminal correction
     *       still lands on the roof; 10 -> <b>5</b>.</li>
     * </ul>
     */
    public static final double CLIMB_TURN_DEGREES = 4.0D;

    /** Turn limit on the level run in, in degrees per tick. */
    public static final double CRUISE_TURN_DEGREES = 3.0D;

    /** Turn limit in the dive and the terminal correction, in degrees per tick. */
    public static final double DIVE_TURN_DEGREES = 5.0D;

    /**
     * Ticks after release during which the round's own launch window runs, in ticks.
     *
     * <h2>Why there is a launch window at all</h2>
     *
     * <p>Every leg's rate limit is a <b>flight</b> limit: four degrees a tick on the pop-up is what
     * stops a leg change from being a corner in the sky. Applied to the very first tick of the
     * flight it is the wrong law, because at the rail there is no leg to change - the round leaves
     * the tube roughly level and the pop-up wants sixty-five degrees, so a four degree limit spends
     * about fifteen ticks flying flat at a contact it is not yet pointing at. That is the "先僵一下
     * 再拐" the user reported: a stiff round that starts turning late.</p>
     *
     * <p>So the first {@code LAUNCH_TURN_TICKS} ticks of the flight are flown under
     * {@link #LAUNCH_TURN_DEGREES} instead, and the leg limit takes over the moment the window
     * closes. The climb pitch, the ceiling, {@link #PULLDOWN_RANGE} and the dive are untouched: only
     * how fast the nose is allowed to arrive at the climb bearing changes.</p>
     */
    public static final int LAUNCH_TURN_TICKS = 8;

    /**
     * Turn limit inside the launch window, in degrees per tick.
     *
     * <p>Three times the pop-up's own four: sixty-five degrees of nose swing is then flown out in
     * about six ticks instead of sixteen, while the round still turns along an arc rather than
     * snapping (a leg change is still capped by the leg's own limit for the whole flight after the
     * window).</p>
     */
    public static final double LAUNCH_TURN_DEGREES = 12.0D;

    /**
     * Speed held through the launch window, in blocks per tick.
     *
     * <p>The pop-up leg's own 1.4 is the slowest of the three, and it used to be applied from the
     * first tick - so the round both turned slowly <em>and</em> crawled while it did. The window
     * flies it at the cruise speed instead, which shortens the flat stretch the nose takes to come
     * up (about twenty blocks of run before the climb was established, now about ten) without
     * changing the climb angle: the pop-up is the same sixty-five degree line, just reached sooner.
     * </p>
     */
    public static final double LAUNCH_SPEED = 2.0D;

    /**
     * Ticks after release during which this round has <b>no</b> steering authority at all, in ticks.
     *
     * <p>Was the base class's own {@code STEERING_START_TICK = 2}, which every missile in the pack
     * shares. This round is the only one whose first leg is a nose swing from the rail, so it is
     * exempted from that delay and steers from its first flight tick: 2 -> <b>0</b>. The exemption is
     * asked for by {@link #turnLimitDegrees} answering a positive number, so no other round loses
     * the delay.</p>
     */
    public static final int LAUNCH_STIFF_TICKS = 0;

    /** Tick the round was released on, so the launch window is measured in game ticks, not calls. */
    private static final String LAUNCH_TICK_TAG = "firecontrolcompat:atgm_launch_tick";

    /** Ticks between two steering reports. */
    private static final int STEER_REPORT_INTERVAL = 10;

    /** Ticks this round has counted for its own steering report. */
    private static final String STEER_TICKS_TAG = "firecontrolcompat:atgm_steer_ticks";

    /** Ticks the climb leg may run before it breaks over whatever its height, in ticks. */
    public static final int CLIMB_TIMEOUT_TICKS = 200;

    /** Ticks between two "still flying this phase" lines once the transitions are past. */
    private static final int PHASE_REPORT_INTERVAL = 40;

    /**
     * Speed of each leg, in blocks per tick.
     *
     * <p>The profile was first slowed to 0.9 / 1.2 / 1.6 because the round inherited the infrared
     * round's Mach 1 (17 blocks/tick), which crossed a two hundred block shot in a dozen ticks and
     * made an over-the-top attack impossible to watch. The user then asked for the speed <b>back
     * up</b>, roughly in the same proportion on every leg, so the round is not a crawl at long
     * range - a thousand block lock has to be flown in a time a crew will wait for:</p>
     *
     * <ul>
     *   <li>{@link #CLIMB_SPEED} - the pop-up, the slowest leg; 0.9 -> <b>1.4</b> (x1.56);</li>
     *   <li>{@link #CRUISE_SPEED} - the run in over the target; 1.2 -> <b>2.0</b> (x1.67);</li>
     *   <li>{@link #DIVE_SPEED} - the dive, still the quickest leg; 1.6 -> <b>2.6</b> (x1.63).</li>
     * </ul>
     *
     * <p>Reach is checked against {@code IR_ATGM_LIFETIME_TICKS = 1200}: the round's whole lock
     * range is {@link #LOCK_RANGE} (1000 blocks), and a cruise leg alone covers 2.0 x 1200 = 2400
     * blocks, so a round released at the outer edge of the lock can still chase a target that kept
     * moving - the lifetime is deliberately <b>kept</b> rather than shortened, because shortening it
     * is what would cut a long pursuit short.</p>
     */
    public static final double CLIMB_SPEED = 1.4D;

    /** Run-in speed on the ceiling, in blocks per tick. */
    public static final double CRUISE_SPEED = 2.0D;

    /** Dive speed, in blocks per tick. */
    public static final double DIVE_SPEED = 2.6D;

    /** Ticks between two speed reports while the phase is held. */
    private static final int SPEED_REPORT_INTERVAL = 10;

    /**
     * Distance beyond which a lock cannot be real, in blocks.
     *
     * <p>Nothing this round can shoot at is this far away, so a distance above it means the round and
     * its aim point are stored in <b>different spaces</b>: a launcher standing on a Sable structure
     * keeps its blocks, and the round it spawns, in the structure's plot (about twenty million blocks
     * from where the structure is seen), while a lock read from the pod or the computer can be in
     * world coordinates - or the exact opposite. The guidance normalises the difference into a
     * heading, which lands nowhere near either point, so the round leaves the rail and flies off on a
     * line that has nothing to do with the target. This is the threshold that catches that, and it is
     * generous: the lock range is four figures and a mathematical flight is a few thousand blocks at
     * most.</p>
     */
    public static final double SPACE_SUSPECT_DISTANCE = 20000.0D;

    /** Ticks between two "where am I, where is it, which way am I pointing" lines. */
    private static final int NAV_REPORT_INTERVAL = 20;

    /** Ticks this round has counted for its own navigation report. */
    private static final String NAV_TICKS_TAG = "firecontrolcompat:atgm_nav_ticks";

    /** The last space correction applied, so a correction is logged the moment it happens. */
    private static final String NAV_FIX_TAG = "firecontrolcompat:atgm_nav_fix";

    /**
     * How far from the launcher a painted spot is still a lock, in blocks.
     *
     * <p>Raised from four hundred to a thousand at the user's request, and <b>only for this round</b>:
     * the constant is read by {@link #paintedSpot} alone, so the anti-air rounds, the beam rider and
     * everything else keep their own reach. A pod painting a target from a cockpit is routinely
     * several hundred blocks out - the user's own report had {@code nearest=622.7} - and the old
     * figure refused exactly those shots.</p>
     */
    public static final double LOCK_RANGE = 1000.0D;

    /**
     * Distance from which a watching client answers for this round through fire control's remote
     * proxy and this mod's fog-free mark rather than through the airframe itself, in blocks.
     *
     * <p>It is the floor of the handover in {@code client/MissileVisualSupport#horizon}, which takes
     * the smaller of it (risen to the client's fog wall) and the entity type's tracking range: a
     * round nearer than this is drawn by its own renderer, one further away is drawn as a mark
     * ({@code client/MissileFarMarker}). It lives here, on the common side, because the server logs
     * which of the two paths a shot is on ({@code ir-atgm remote: .. via=}) and cannot see a
     * client-only class.</p>
     */
    public static final double PROXY_HANDOVER_FLOOR = 96.0D;

    /** Damage of the round's own contact burst, before the jet is added. */
    public static final float BURST_STRENGTH = 2.0F;

    /**
     * The legs of the over-the-top flight, in the order they are flown.
     *
     * <p>The user's complaint was that the attack <b>did not look like an attack</b>: the round
     * went out flat and, near the target, tipped over. The cause was the profile itself - it aimed
     * at the point <em>above</em> the target from the first tick, so a shot at something three
     * hundred blocks away asked for a climb of twenty-six blocks over three hundred, which is a
     * five degree line: level flight with a wobble.</p>
     *
     * <p>So the flight is four legs now, and each one has its own aim:</p>
     *
     * <ol>
     *   <li><b>CLIMB</b> - straight after release the round pulls up to
     *       {@link #CLIMB_PITCH_DEG} degrees and holds that pitch, so the pop-up is a pop-up
     *       whatever the range is;</li>
     *   <li><b>CRUISE</b> - it levels off on the ceiling it just reached
     *       ({@code targetY + CLIMB_HEIGHT}) and runs in over the target;</li>
     *   <li><b>DIVE</b> - inside {@link #PULLDOWN_RANGE} it puts the nose on the lock itself and
     *       comes down on the roof;</li>
     *   <li><b>TERMINAL</b> - inside {@link #TERMINAL_RANGE} the seeker's own track is blended in
     *       so a target that drove during the climb is still met.</li>
     * </ol>
     */
    public enum Phase {
        /** Pulling up to the pop-up pitch, nose on the sky. */
        CLIMB,
        /** Level on the ceiling, running in over the target. */
        CRUISE,
        /** Nose on the locked point, coming down. */
        DIVE,
        /** Last correction, seeker and lock blended. */
        TERMINAL;

        /** The code stored on the round; {@code 0} means "not decided yet". */
        public int code() {
            return ordinal() + 1;
        }

        /** The phase a stored code names, or {@code null} when it names none. */
        public static Phase of(int code) {
            if (code <= 0 || code > values().length) {
                return null;
            }
            return values()[code - 1];
        }
    }

    private IrAtgm() {
    }

    /** Whether this round is the infrared anti-tank round. */
    public static boolean isTopAttack(Entity round) {
        try {
            return round != null && round.getPersistentData().getBoolean(TOP_ATTACK_TAG);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * The spot a pod has painted for this launcher right now, or null when nothing is designated.
     *
     * <p>{@link LaserSpots#find} with code {@code 0} accepts the nearest spot whatever its code: a
     * round released from a launcher bound to no computer still has to find the pod that is painting
     * beside it, which is the same rule the mod's laser rounds follow.</p>
     */
    public static Vec3 paintedPoint(Level level, BlockPos launcherPos, Vec3 muzzle) {
        LaserSpots.Spot spot = paintedSpot(level, launcherPos, muzzle);
        return spot == null ? null : spot.position();
    }

    /**
     * The painted spot itself, platform and all.
     *
     * <p>The anti-tank round has to tell a pod on a ground vehicle from a pod on an aircraft: the
     * first fires it off the launcher it is loaded in, the second hands it to the aircraft weapon
     * chain. Position alone cannot say which, so the whole {@link LaserSpots.Spot} is handed back
     * and the caller reads the platform off it.</p>
     */
    public static LaserSpots.Spot paintedSpot(Level level, BlockPos launcherPos, Vec3 muzzle) {
        if (level == null || muzzle == null) {
            return null;
        }
        try {
            int code = launcherPos == null ? 0 : LaserSpots.codeNear(level, Vec3.atCenterOf(launcherPos), 64.0D);
            LaserSpots.Spot spot = LaserSpots.find(code, muzzle, LOCK_RANGE);
            if (spot == null) {
                spot = LaserSpots.find(0, muzzle, LOCK_RANGE);
            }
            if (spot == null || spot.position() == null || spot.blocked()) {
                return null;
            }
            return spot;
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("{}ir-atgm: lock lookup failed: {}", PREFIX,
                    failure.toString());
            return null;
        }
    }

    /** Writes the locked point and the warhead onto a freshly created round. */
    public static void armAtgm(InfraredMissileEntity round, Vec3 target) {
        if (round == null || target == null) {
            return;
        }
        CompoundTag data = round.getPersistentData();
        data.putBoolean(TOP_ATTACK_TAG, true);
        data.putDouble(TARGET_X, target.x);
        data.putDouble(TARGET_Y, target.y);
        data.putDouble(TARGET_Z, target.z);
        data.putBoolean(DIVING_TAG, false);
        // A round that is re-armed (or a round type re-used) starts its flight again from the
        // pop-up, so the phase state travels with the release and never with the entity.
        data.remove(PHASE_TAG);
        data.remove(PHASE_TICKS_TAG);
        data.remove(NAV_TICKS_TAG);
        data.remove(NAV_FIX_TAG);
        data.remove(STEER_TICKS_TAG);
        data.remove(AIM_TICKS_TAG);
        // The launch window is measured from the release, on the level's own clock, so a round that
        // is handed to a mathematical flight (whose tick counter is parked) still leaves its window
        // on time.
        noteReleaseTick(round, data);
        // The close-target decision is made once, here, from the release geometry: it is the only
        // moment the distance between the rail and the lock is known before the round moves.
        noteReleaseRange(round, target);
        // The entity behind the designation, resolved once at the rail: every terminal tick then
        // aims at its box centre instead of at the surface point the lock happened to carry.
        bindTargetEntity(round, target);
        round.setBaseDamage(round.getBaseDamage() + 6.0F);
        reportImpactPoint(round, target, "RELEASE");
    }

    /**
     * Tag: this round was released <b>without</b> an electro-optical lock and flies the television
     * shape - straight at a point on the sight ray, no pop-up.
     *
     * <p>Only ever read for the log lines. The shape itself is the direct leg, which is the tag
     * {@link #CLOSE_TARGET_TAG} already carries, so a world that loses this mark still flies the
     * right path - it simply reports it as a close top attack instead of a television shot.</p>
     */
    private static final String TV_TAG = "firecontrolcompat:atgm_tv";

    /** Whether this round was released in television mode (no lock, aimed at the sight). */
    public static boolean isTv(Entity round) {
        try {
            return round != null && round.getPersistentData().getBoolean(TV_TAG);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Arms the round for a shot with <b>no designation</b>: the television shape.
     *
     * <h2>What is the same as {@link #armAtgm}</h2>
     *
     * <p>Everything that makes the round a round: the point it was told, the warhead, the release
     * stamp, the phase state cleared, the base damage. The round is still {@code TOP_ATTACK_TAG} so
     * that {@link #speedFor}, {@link #turnLimitDegrees} and the launch window keep answering for it
     * exactly as they do for a locked shot.</p>
     *
     * <h2>What is different, and why</h2>
     *
     * <ul>
     *   <li><b>The direct leg is pinned</b> ({@link #CLOSE_TARGET_TAG}). The four legs exist to put
     *       the round above the target and come down on its roof; that shape needs a target to be
     *       above. A television shot has a <em>point on the sight ray</em> and no target, so it flies
     *       the direct leg - straight out, with the same small lift a close shot gets, which is the
     *       shallow descent onto the point rather than a climb over nothing. This is also the
     *       existing, proven code path: nothing about the steering maths is new.</li>
     *   <li><b>No entity is bound.</b> {@code armAtgm} searches for whatever stands at the point and
     *       stores its UUID so the terminal leg can aim at its box centre. A television shot is aimed
     *       where the gunner put the crosshair, so the tag is cleared instead and
     *       {@link #impactOf} answers {@code mode=snapshot} for the whole flight - and, because the
     *       direct leg never reaches {@link #rebindLate}, nothing can bind one later.</li>
     * </ul>
     */
    public static void armAtgmTv(InfraredMissileEntity round, Vec3 target) {
        if (round == null || target == null) {
            return;
        }
        CompoundTag data = round.getPersistentData();
        data.putBoolean(TV_TAG, true);
        data.putBoolean(TOP_ATTACK_TAG, true);
        data.putDouble(TARGET_X, target.x);
        data.putDouble(TARGET_Y, target.y);
        data.putDouble(TARGET_Z, target.z);
        data.putBoolean(DIVING_TAG, false);
        // Same fresh-flight bookkeeping armAtgm does, so a re-used entity cannot inherit a phase.
        data.remove(PHASE_TAG);
        data.remove(PHASE_TICKS_TAG);
        data.remove(NAV_TICKS_TAG);
        data.remove(NAV_FIX_TAG);
        data.remove(STEER_TICKS_TAG);
        data.remove(AIM_TICKS_TAG);
        noteReleaseTick(round, data);
        // The shape, pinned at the rail: direct leg, and the horizontal range kept for the report.
        double horizontal = Math.hypot(target.x - round.getX(), target.z - round.getZ());
        data.putBoolean(CLOSE_TARGET_TAG, true);
        data.putDouble(CLOSE_RANGE_TAG, horizontal);
        // No entity binding, on purpose (see the class doc above): the point is the designation.
        data.remove(TARGET_UUID_TAG);
        data.remove(TARGET_BIND_TRIES_TAG);
        round.setBaseDamage(round.getBaseDamage() + 6.0F);
        reportImpactPoint(round, target, "RELEASE-TV");
    }

    // -------------------------------------------------------------------------------------------
    // Television guidance: the human in the loop
    // -------------------------------------------------------------------------------------------

    /**
     * The player flying this round, whose camera and mouse are the round's controls.
     *
     * <h2>What is reused, and why nothing new was built</h2>
     *
     * <p>面包学's television-guided round is not steered by a key of its own: it is steered by the
     * gunner's <b>own mouse look</b>. Its flight procedure
     * ({@code RocketVisualGuidedTansheTrailProcedure}) reads {@code owner.getLookAngle()} every tick
     * and turns the round's velocity onto the point
     * {@code eye + look * (distance + 5)} - and the round a gunner sees on screen is the round he is
     * looking at, because he never leaves his own view. So "same keys as the TV round" means the
     * ordinary look controls, and "the picture" means the ordinary camera.</p>
     *
     * <p>The camera takeover and the input path are 火控's own
     * ({@code ClientTelevisionGuidanceState}): the server tells the client to look through a missile
     * with {@code TelevisionGuidanceStatePayload}, the client puts its camera on that entity, cancels
     * the player's own turn and re-sends the mouse delta as a <b>direction</b> every five ticks on
     * {@code TelevisionGuidanceInputPayload}, which 火控 lands in
     * {@code MianbaoOpticalMissileHandler.acceptGuidanceDirection}. That last method is where this
     * round taps the wire (see {@code MianbaoOpticalTvInputMixin}): the packet path, the camera, the
     * HUD and the mouse handling are all the ones the pack's own television rounds use, so a crew
     * needs to learn nothing twice.</p>
     */
    private static final String TV_GUNNER_TAG = "firecontrolcompat:atgm_tv_gunner";

    /** The steering direction the gunner's mouse last sent, in world space. */
    private static final String TV_DIR_X = "firecontrolcompat:atgm_tv_dir_x";
    private static final String TV_DIR_Y = "firecontrolcompat:atgm_tv_dir_y";
    private static final String TV_DIR_Z = "firecontrolcompat:atgm_tv_dir_z";

    /** Game tick the television session opened on, so it can time out like the pack's own. */
    private static final String TV_BORN_TAG = "firecontrolcompat:atgm_tv_born";

    /** Set once the exit line has been printed, so one session cannot log two exits. */
    private static final String TV_CLOSED_TAG = "firecontrolcompat:atgm_tv_closed";

    /** Set while the camera has been promised but not yet handed over (see {@link #tvAimPoint}). */
    private static final String TV_PENDING_TAG = "firecontrolcompat:atgm_tv_pending";

    /** Ticks this round has counted for its own television steer report. */
    private static final String TV_STEER_TICKS_TAG = "firecontrolcompat:atgm_tv_steer_ticks";

    /**
     * 兜底半径：计算机的操作员一个都找不到时，"最近的玩家"最远在多远还算射手，格。
     *
     * <p>1.80 这里是 48，而<b>真正该拿镜头的人是操作员</b>（坐席 / 线控 / 全键盘），他常常在
     * 48 格外（在掩体后面开镜、在船的另一头按遥控）。现在解析顺序是"绑定操作员 → 遥控操作员 →
     * 96 格内最近的人"，这条只是最后一道兜底。</p>
     */
    public static final double TV_GUNNER_RANGE = 96.0D;

    /**
     * Ticks a television session may run for.
     *
     * <p>面包学's own visual round steers between ticks 10 and 300 and discards itself after 300, so
     * the same window is used here: a gunner's authority runs out exactly where the pack's does,
     * and a session that is abandoned cannot hold the camera for ever.</p>
     */
    public static final int TV_GUIDANCE_TICKS = 300;

    /** Speed a television round is flown at, in blocks per tick (the flat direct leg's own 2.6). */
    public static final double TV_SPEED = 2.6D;

    /**
     * Turn limit of a television round, in degrees per tick.
     *
     * <p>Higher than the automatic legs' 3..5 because the turn is now the gunner's, not the
     * autopilot's: a mouse that has to wait ten ticks to swing ten degrees feels broken. It is still
     * a limit, so a hard yank is flown as an arc rather than as a corner.</p>
     */
    public static final double TV_TURN_DEGREES = 6.0D;

    /** How far ahead of the round the manual aim point is put, in blocks. */
    private static final double TV_AIM_LEAD = 64.0D;

    /** Ticks between two {@code ir-atgm tv: steer} lines. */
    private static final int TV_STEER_REPORT_INTERVAL = 20;

    /**
     * The round each gunner is flying, so the input packet can be routed back to it.
     *
     * <p>Keyed by the player, because that is all the input packet carries: 火控's handler is
     * handed a player and a direction and nothing else. The entry is removed on every exit path, so
     * the map is bounded by the sessions actually in the air.</p>
     */
    private static final java.util.Map<UUID, UUID> TV_PILOTS =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Opens the television session for a round that was released without a designation.
     *
     * <p>The gunner is the nearest player to the launcher: an anti-tank launcher is a crew-served
     * weapon, so whoever is standing at it is the one who gets the picture. With nobody within
     * {@link #TV_GUNNER_RANGE} the round still flies - it keeps the line it was released on - and
     * the log says {@code gunner=none camera=off}, which is the difference between "the mode is
     * broken" and "nobody was there to steer it".</p>
     */
    public static void beginTvGuidance(Entity round, Level level, BlockPos launcherPos) {
        if (round == null || !(level instanceof ServerLevel server)) {
            return;
        }
        try {
            Vec3 from = launcherPos == null ? round.position() : Vec3.atCenterOf(launcherPos);
            // 射手解析（1.80 的"gunner=none"根因）：不再只问"48 格内有没有人"。先找这座发射器
            // 所属的那台计算机，再问"谁在操作它"（坐操作席 / 拿线控遥控器 / 全键盘遥控器），
            // 都不行才退回 96 格内最近的玩家。
            TvGunner resolved = resolveTvGunner(server, launcherPos, from);
            ServerPlayer gunner = resolved.player();
            CompoundTag data = round.getPersistentData();
            data.putLong(TV_BORN_TAG, server.getGameTime());
            data.remove(TV_CLOSED_TAG);
            data.remove(TV_STEER_TICKS_TAG);
            data.remove(TV_DIR_X);
            data.remove(TV_DIR_Y);
            data.remove(TV_DIR_Z);
            FireControlCompat.LOGGER.info(
                    "{}ir-atgm tv: gunner={} via={} controller={}", PREFIX,
                    gunner == null ? "none" : gunner.getUUID(), resolved.via(),
                    resolved.controller() == null ? "-" : resolved.controller().toShortString());
            if (gunner == null) {
                FireControlCompat.LOGGER.info(
                        "{}ir-atgm tv: enter round={} gunner=none camera=off reason=no-gunner"
                                + " range={} at={}",
                        PREFIX, round.getUUID(),
                        String.format(Locale.ROOT, "%.0f", TV_GUNNER_RANGE), from);
                return;
            }
            data.putUUID(TV_GUNNER_TAG, gunner.getUUID());
            TV_PILOTS.put(gunner.getUUID(), round.getUUID());
            // The camera is promised here and handed over on the round's first tick: the client can
            // only put its camera on an entity it already has, and the tracking packet for a round
            // that has just joined the level is sent at the end of this tick. Promising it now and
            // sending it one tick later is what stops the client from being told to look through a
            // missile it cannot find.
            data.putBoolean(TV_PENDING_TAG, true);
            FireControlCompat.LOGGER.info(
                    "{}ir-atgm tv: enter round={} gunner={} camera=on ticks={} speed={} turn={}deg"
                            + " from={} dist={} via={}",
                    PREFIX, round.getUUID(), gunner.getName().getString(), TV_GUIDANCE_TICKS,
                    String.format(Locale.ROOT, "%.2f", TV_SPEED),
                    String.format(Locale.ROOT, "%.1f", TV_TURN_DEGREES), from,
                    String.format(Locale.ROOT, "%.1f", resolved.distance()), resolved.via());
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("{}ir-atgm tv: enter skipped: {}", PREFIX,
                    failure.toString());
        }
    }

    /**
     * 一次射手解析的结果。
     *
     * @param via {@code bound-operator}（坐在该计算机的操作席）/ {@code remote}（线控或全键盘
     *            遥控器正开着它）/ {@code nearby}（兜底：96 格内最近的玩家）/ {@code none}
     */
    private record TvGunner(ServerPlayer player, String via, BlockPos controller, double distance) {
    }

    /**
     * 谁该拿到这发电视弹的镜头。
     *
     * <ol>
     *   <li><b>bound-operator</b>：这台发射器所属计算机的操作席上坐着的人
     *       （{@code ControllerTracker.findForVehicle(level, player.getVehicle()) == controller}）；</li>
     *   <li><b>remote</b>：正用线控遥控器（普通/高级）或全键盘遥控器操作该计算机的人
     *       （{@code RemoteControlTracker.findActivePlayers(controller)}）；</li>
     *   <li><b>nearby</b>：兜底，{@link #TV_GUNNER_RANGE}（96）格内最近的玩家 —— 1.80 之前只有
     *       这一条、而且半径是 48，于是"坐在席位上/拿遥控器的人在 48 格外"就整条电视制导失效
     *       （日志 {@code gunner=none}）。</li>
     * </ol>
     */
    private static TvGunner resolveTvGunner(ServerLevel server, BlockPos launcherPos, Vec3 from) {
        StabilizerControllerBlockEntity controller = controllerOfLauncher(server, launcherPos);
        if (controller != null) {
            ServerPlayer seated = seatedOperator(server, controller, launcherPos);
            if (seated != null) {
                return new TvGunner(seated, "bound-operator", controller.getBlockPos(),
                        seated.position().distanceTo(from));
            }
            ServerPlayer remote = remoteOperator(controller);
            if (remote != null) {
                return new TvGunner(remote, "remote", controller.getBlockPos(),
                        remote.position().distanceTo(from));
            }
        }
        ServerPlayer nearest = null;
        double best = Double.MAX_VALUE;
        for (ServerPlayer player : server.players()) {
            if (player == null || player.isRemoved() || !player.isAlive() || player.isSpectator()) {
                continue;
            }
            double distance = player.position().distanceTo(from);
            if (distance <= TV_GUNNER_RANGE && distance < best) {
                best = distance;
                nearest = player;
            }
        }
        return new TvGunner(nearest, nearest == null ? "none" : "nearby",
                controller == null ? null : controller.getBlockPos(),
                nearest == null ? -1.0D : best);
    }

    /**
     * 这座发射器挂在哪台计算机上：遍历已加载的计算机，看有没有哪一个绑定槽正好指向它。
     *
     * <p>用 {@code BindingSlot.values()} 全扫一遍而不是记住"反坦克发射器用的是哪个槽"：这个 mod
     * 既绑过地面反坦克发射器、也绑过机载挂架，槽位会随包体版本增加；一次发射扫一遍（几十个槽位）
     * 的成本可以忽略。</p>
     */
    private static StabilizerControllerBlockEntity controllerOfLauncher(ServerLevel server, BlockPos pos) {
        if (pos == null) {
            return null;
        }
        try {
            for (StabilizerControllerBlockEntity controller : ControllerTracker.loadedControllers()) {
                if (controller == null || controller.isRemoved() || controller.getLevel() != server) {
                    continue;
                }
                for (BindingSlot slot : BindingSlot.values()) {
                    try {
                        BindingRef ref = controller.getBinding(slot);
                        if (ref != null && pos.equals(ref.pos())) {
                            return controller;
                        }
                    } catch (Throwable ignored) {
                        // 某个槽位读不出来只跳过它
                    }
                }
            }
        } catch (Throwable ignored) {
            return null;
        }
        return null;
    }

    /** 坐在该计算机操作席上的玩家（和声呐/雷达开关用的是同一套判定）。 */
    private static ServerPlayer seatedOperator(ServerLevel server,
            StabilizerControllerBlockEntity controller, BlockPos launcherPos) {
        try {
            for (ServerPlayer player : server.players()) {
                if (player == null || player.isRemoved() || !player.isAlive() || player.isSpectator()) {
                    continue;
                }
                if (ControllerTracker.findForVehicle(server, player.getVehicle()) == controller) {
                    return player;
                }
            }
        } catch (Throwable ignored) {
            return null;
        }
        return null;
    }

    /** 正用遥控器操作该计算机的玩家：普通线控、高级线控、全键盘三个通道都问一遍。 */
    private static ServerPlayer remoteOperator(StabilizerControllerBlockEntity controller) {
        try {
            for (RemoteControllerCompat.Type type : RemoteControllerCompat.Type.values()) {
                ServerPlayer player = RemoteControlTracker.findActivePlayer(controller, type);
                if (player != null && !player.isRemoved() && player.isAlive() && !player.isSpectator()) {
                    return player;
                }
            }
        } catch (Throwable ignored) {
            return null;
        }
        return null;
    }

    /**
     * The steering order the gunner's mouse sent, taken off 火控's own input packet.
     *
     * @return whether this direction belongs to one of this mod's television rounds; {@code true}
     *         means the packet was consumed and 火控's own handler must not run
     */
    public static boolean acceptTvDirection(ServerPlayer player, Vec3 direction) {
        if (player == null) {
            return false;
        }
        try {
            UUID roundId = TV_PILOTS.get(player.getUUID());
            if (roundId == null || !(player.level() instanceof ServerLevel server)) {
                return false;
            }
            Entity round = server.getEntity(roundId);
            if (round == null || round.isRemoved() || !round.isAlive() || !isTv(round)) {
                TV_PILOTS.remove(player.getUUID());
                return false;
            }
            if (direction == null || !finite(direction) || direction.lengthSqr() < 1.0E-8D) {
                return true;
            }
            Vec3 unit = direction.normalize();
            CompoundTag data = round.getPersistentData();
            data.putDouble(TV_DIR_X, unit.x);
            data.putDouble(TV_DIR_Y, unit.y);
            data.putDouble(TV_DIR_Z, unit.z);
            reportTvSteer(round, unit, "pilot");
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * The aim point of a television round: straight along the gunner's steering, no pop-up.
     *
     * <p>Every automatic leg is skipped - the television round has no target to get above, so the
     * four-leg aim never applies to it. The point handed back is
     * {@link #TV_AIM_LEAD} blocks along the direction the gunner is holding, which the base class
     * then flies with its ordinary turn limiter; the round therefore keeps one steering law, and the
     * manual mode only chooses where it points.</p>
     *
     * @return the point to steer at, or {@code null} to keep the course the round was released on
     */
    public static Vec3 tvAimPoint(Entity round) {
        if (round == null || !isTv(round)) {
            return null;
        }
        try {
            // Server only. The round ticks on both sides, and the session is the server's: a camera
            // is only ever handed over from there, and a client that ran this would try to send a
            // packet to a player it is not the server of.
            if (round.level() == null || round.level().isClientSide()) {
                return null;
            }
            if (round.isRemoved() || !round.isAlive()) {
                endTvGuidance(round, "round-gone");
                return null;
            }
            CompoundTag data = round.getPersistentData();
            if (data.getBoolean(TV_CLOSED_TAG)) {
                return null;
            }
            if (data.getBoolean(TV_PENDING_TAG)) {
                data.putBoolean(TV_PENDING_TAG, false);
                sendTvState(serverPlayer(round, data.contains(TV_GUNNER_TAG)
                        ? data.getUUID(TV_GUNNER_TAG) : null), true, round.getUUID(),
                        TV_GUIDANCE_TICKS);
            }
            long now = round.level() == null ? 0L : round.level().getGameTime();
            long born = data.getLong(TV_BORN_TAG);
            if (born != 0L && now - born > TV_GUIDANCE_TICKS) {
                endTvGuidance(round, "timeout");
                return null;
            }
            Vec3 direction = tvDirectionOf(data);
            String source = "pilot";
            if (direction == null) {
                // No packet yet (or the client is not sending): fall back to the gunner's own sight
                // line, which is exactly what the pack's visual round flies on, so the round is
                // steerable even before the first input arrives.
                direction = tvGunnerLook(round, data);
                source = "look";
            }
            if (direction == null) {
                return null;
            }
            reportTvSteer(round, direction, source);
            return round.position().add(direction.scale(TV_AIM_LEAD));
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** The direction the gunner's last packet carried, or null before the first one. */
    private static Vec3 tvDirectionOf(CompoundTag data) {
        if (data == null || !data.contains(TV_DIR_X) || !data.contains(TV_DIR_Y)
                || !data.contains(TV_DIR_Z)) {
            return null;
        }
        Vec3 direction = new Vec3(data.getDouble(TV_DIR_X), data.getDouble(TV_DIR_Y),
                data.getDouble(TV_DIR_Z));
        if (!finite(direction) || direction.lengthSqr() < 1.0E-8D) {
            return null;
        }
        return direction.normalize();
    }

    /**
     * The gunner's sight line, or null when the gunner has gone.
     *
     * <p>A gunner who logs out, dies or walks away from the launcher ends the session: the round
     * keeps flying on the last direction it was given rather than turning back onto a player who is
     * no longer there, and {@link #endTvGuidance} hands the camera back.</p>
     */
    private static Vec3 tvGunnerLook(Entity round, CompoundTag data) {
        try {
            if (!data.contains(TV_GUNNER_TAG)) {
                return null;
            }
            UUID gunnerId = data.getUUID(TV_GUNNER_TAG);
            if (gunnerId == null) {
                return null;
            }
            ServerPlayer gunner = serverPlayer(round, gunnerId);
            if (gunner == null || gunner.isRemoved() || !gunner.isAlive()
                    || gunner.isSpectator()) {
                endTvGuidance(round, "gunner-lost");
                return null;
            }
            Vec3 look = gunner.getLookAngle();
            if (look == null || !finite(look) || look.lengthSqr() < 1.0E-8D) {
                return null;
            }
            return look.normalize();
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** The player with that id, if they are still on the server the round is flying in. */
    private static ServerPlayer serverPlayer(Entity round, UUID id) {
        try {
            if (round == null || !(round.level() instanceof ServerLevel level)) {
                return null;
            }
            return level.getServer() == null ? null : level.getServer().getPlayerList().getPlayer(id);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Closes the session: the camera goes back, the routing entry is dropped, one line is printed.
     *
     * <p>Idempotent on purpose. A session ends on four different paths - the round detonating, the
     * round being discarded, the gunner leaving, and the timeout - and a gunner who is left staring
     * through a missile that no longer exists is the failure this guards against.</p>
     */
    public static void endTvGuidance(Entity round, String reason) {
        if (round == null) {
            return;
        }
        try {
            CompoundTag data = round.getPersistentData();
            if (data.getBoolean(TV_CLOSED_TAG)) {
                return;
            }
            data.putBoolean(TV_CLOSED_TAG, true);
            UUID gunnerId = data.contains(TV_GUNNER_TAG) ? data.getUUID(TV_GUNNER_TAG) : null;
            long age = -1L;
            try {
                long born = data.getLong(TV_BORN_TAG);
                long now = round.level() == null ? 0L : round.level().getGameTime();
                age = born == 0L ? -1L : now - born;
            } catch (Throwable ignored) {
                // an unreadable clock only costs the age field
            }
            if (gunnerId != null) {
                TV_PILOTS.remove(gunnerId);
                TV_VIEWING.remove(gunnerId);
                ServerPlayer gunner = serverPlayer(round, gunnerId);
                if (gunner != null) {
                    sendTvState(gunner, false, null, 0);
                }
            }
            FireControlCompat.LOGGER.info("{}ir-atgm tv: exit round={} reason={} age={} at={}",
                    PREFIX, round.getUUID(), reason, age, round.position());
        } catch (Throwable ignored) {
            // a session that cannot be closed must never take the round down with it
        }
    }

    /**
     * Tells the client to look through this round, or to stop looking through it.
     *
     * <p>This is 火控's own packet, not one of ours: the camera, the mouse capture, the HUD frame and
     * the automatic restore on disconnect are all already behind it, which is the whole reason the
     * television round feels the same as the pack's.</p>
     */
    private static void sendTvState(ServerPlayer player, boolean active, UUID round, int ticks) {
        if (player == null) {
            return;
        }
        try {
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                    new com.hooya.stabilizedturret.network.TelevisionGuidanceStatePayload(
                            active, round, ticks));
            FireControlCompat.LOGGER.info(
                    "{}ir-atgm tv: send round={} gunner={} active={} ticks={}",
                    PREFIX, round, player.getUUID(), active, ticks);
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("{}ir-atgm tv: camera {} failed: {}", PREFIX,
                    active ? "enter" : "exit", failure.toString());
        }
    }

    /**
     * One {@code ir-atgm tv: steer} line: the direction held and the angles it corresponds to.
     *
     * <p>Throttled to one line every {@link #TV_STEER_REPORT_INTERVAL} ticks, plus the first, so a
     * session can be read as "this is the bearing the gunner held" without twenty lines a second.
     * {@code src=} says whether that bearing came off the network packet or off the gunner's own
     * sight line, which is the field that separates "the input path is broken" from "the gunner is
     * not moving the mouse".</p>
     */
    private static void reportTvSteer(Entity round, Vec3 direction, String source) {
        try {
            CompoundTag data = round.getPersistentData();
            int ticks = data.getInt(TV_STEER_TICKS_TAG) + 1;
            data.putInt(TV_STEER_TICKS_TAG, ticks);
            if (ticks > 1 && ticks % TV_STEER_REPORT_INTERVAL != 0) {
                return;
            }
            double horizontal = Math.hypot(direction.x, direction.z);
            FireControlCompat.LOGGER.info(
                    "{}ir-atgm tv: steer yaw={} pitch={} src={} at={} v={}",
                    PREFIX,
                    String.format(Locale.ROOT, "%.1f",
                            Math.toDegrees(Math.atan2(-direction.x, direction.z))),
                    String.format(Locale.ROOT, "%.1f",
                            Math.toDegrees(Math.atan2(-direction.y, Math.max(horizontal, 1.0E-6D)))),
                    source, round.position(),
                    String.format(Locale.ROOT, "%.2f", round.getDeltaMovement().length()));
        } catch (Throwable ignored) {
            // a diagnostic line is never worth a crash
        }
    }

    /** Stamps the release tick, and the pop-up the round has to fly from the heading it left with. */
    private static void noteReleaseTick(Entity round, CompoundTag data) {
        try {
            Level level = round.level();
            if (level != null) {
                data.putLong(LAUNCH_TICK_TAG, level.getGameTime());
            }
        } catch (Throwable ignored) {
            // A round without the stamp simply has no launch window and flies the leg limits.
        }
    }

    /**
     * Ticks since this round was released, or {@code -1} when the release was never stamped.
     *
     * <p>Read off the level's game time rather than off a counter this class increments: the round
     * can be ticked by the entity path, by fire control's mathematical path or by both, and only the
     * level's own clock gives the same answer on all three.</p>
     */
    private static long launchAgeTicks(Entity round) {
        try {
            if (round == null || round.level() == null) {
                return -1L;
            }
            CompoundTag data = round.getPersistentData();
            if (!data.contains(LAUNCH_TICK_TAG)) {
                return -1L;
            }
            return round.level().getGameTime() - data.getLong(LAUNCH_TICK_TAG);
        } catch (Throwable ignored) {
            return -1L;
        }
    }

    /** Whether this round is still inside its launch window (see {@link #LAUNCH_TURN_TICKS}). */
    public static boolean inLaunchWindow(Entity round) {
        if (!isTopAttack(round)) {
            return false;
        }
        long age = launchAgeTicks(round);
        return age >= 0L && age < LAUNCH_TURN_TICKS;
    }

    /**
     * Files the entity the lock belongs to, so the terminal legs can aim at its geometric centre.
     *
     * <p>The designation is only ever a point, so the entity is looked for <b>at</b> that point: the
     * nearest live entity whose box is within {@link #TARGET_SEARCH_RADIUS} blocks of it wins, and
     * nothing is stored when no entity is that close. A round released on a spot on the ground with
     * nothing standing on it therefore behaves exactly as before - it flies the snapshot.</p>
     */
    private static void bindTargetEntity(Entity round, Vec3 target) {
        try {
            Level level = round.level();
            if (!(level instanceof ServerLevel server) || !finite(target)) {
                return;
            }
            AABB search = new AABB(target, target).inflate(TARGET_SEARCH_RADIUS);
            Entity best = null;
            double bestDistance = Double.MAX_VALUE;
            for (Entity candidate : server.getEntities(round,
                    search, entity -> entity != null && entity.isAlive() && !entity.isRemoved()
                            && !entity.isSpectator())) {
                double distance = distanceToBox(candidate.getBoundingBox(), target);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = candidate;
                }
            }
            if (best == null) {
                return;
            }
            round.getPersistentData().putUUID(TARGET_UUID_TAG, best.getUUID());
            FireControlCompat.LOGGER.info(
                    "{}ir-atgm target: bound entity={} type={} box={} centre={} lock={} off={}",
                    PREFIX, best.getUUID(), best.getType().toShortString(), best.getBoundingBox(),
                    best.getBoundingBox().getCenter(), target,
                    String.format(Locale.ROOT, "%.2f", bestDistance));
        } catch (Throwable ignored) {
            // A lock that cannot be matched to an entity is flown as the point it carries.
        }
    }

    /** Distance from a point to the nearest face of a box, in blocks; zero inside it. */
    private static double distanceToBox(AABB box, Vec3 point) {
        double dx = Math.max(Math.max(box.minX - point.x, 0.0D), point.x - box.maxX);
        double dy = Math.max(Math.max(box.minY - point.y, 0.0D), point.y - box.maxY);
        double dz = Math.max(Math.max(box.minZ - point.z, 0.0D), point.z - box.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * One more try at finding the target entity, in the legs that actually arrive.
     *
     * <p>A lock four hundred blocks out is often in a chunk that is not loaded at the rail, so the
     * release-time search finds nothing and the round would fly the snapshot for the whole shot. By
     * the dive the target is right there and its chunk is loaded, so the search is repeated a few
     * times - throttled, and capped by {@link #TARGET_BIND_MAX_TRIES} - and then left alone: a lock
     * on bare ground must not cost a level sweep on every tick.</p>
     */
    private static void rebindLate(Entity round, Vec3 lock, Phase phase, Phase previous, int held) {
        try {
            CompoundTag data = round.getPersistentData();
            if (data.contains(TARGET_UUID_TAG)) {
                return;
            }
            if (phase == previous && held % TARGET_BIND_RETRY_TICKS != 0) {
                return;
            }
            int tries = data.getInt(TARGET_BIND_TRIES_TAG);
            if (tries >= TARGET_BIND_MAX_TRIES) {
                return;
            }
            data.putInt(TARGET_BIND_TRIES_TAG, tries + 1);
            bindTargetEntity(round, lock);
        } catch (Throwable ignored) {
            // a round that will not take the retry flies the snapshot it has
        }
    }

    /**
     * The point the round should actually hit, with the mode it was worked out in.
     *
     * <p><b>Entity locked</b> - the target's own box centre, read fresh every tick, so a vehicle that
     * drives during the climb is still met in its middle and the dive goes <em>through</em> the top
     * of the hull instead of stopping on it. <b>Snapshot only</b> - the point the designation carried,
     * which is all there is when the lock was a pod paint, a radar contact or an entity that has since
     * died. Both keep the approach from above: the aim point is the entry point, the geometry only
     * decides how deep the round is aiming.</p>
     */
    private static Impact impactOf(Entity round, Vec3 snapshot) {
        String label = pointLabel(snapshot);
        try {
            Level level = round == null ? null : round.level();
            CompoundTag data = round == null ? null : round.getPersistentData();
            if (level instanceof ServerLevel server && data != null && data.contains(TARGET_UUID_TAG)) {
                UUID id = data.getUUID(TARGET_UUID_TAG);
                if (id != null) {
                    label = id.toString();
                    Entity target = server.getEntity(id);
                    if (target != null && target.isAlive() && !target.isRemoved()) {
                        Vec3 centre = target.getBoundingBox().getCenter();
                        // The same space guard the lock itself is flown under: a centre twenty
                        // million blocks away is a Sable plot mix-up, not an aim point.
                        if (finite(centre)
                                && centre.distanceTo(round.position()) <= SPACE_SUSPECT_DISTANCE) {
                            return new Impact(centre, "geometry", label);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
            // fall through to the snapshot
        }
        return new Impact(snapshot, "snapshot", label);
    }

    /** The point to hit and where it came from: {@code geometry} (a box centre) or {@code snapshot}. */
    private record Impact(Vec3 point, String mode, String target) {
    }

    /** A point in the shape the aim line prints it, so a UUID and a coordinate read alike. */
    private static String pointLabel(Vec3 point) {
        if (point == null) {
            return "-";
        }
        return String.format(Locale.ROOT, "(%.2f,%.2f,%.2f)", point.x, point.y, point.z);
    }

    /**
     * One {@code ir-atgm aim:} line: what the round is aiming at, where the centre of it is, and
     * whether that centre came from an entity's box or from the point the designation carried.
     *
     * <p>This is the line the "打在几何中心" request is graded by: a shot on a locked vehicle has to
     * print {@code mode=geometry} in the dive, and a shot on bare ground has to print
     * {@code mode=snapshot} with the same point it was released against. Throttled by a per-round
     * counter (never by a subtraction from {@code Long.MIN_VALUE}), plus one line on every phase
     * change.</p>
     */
    private static void reportImpactPoint(Entity round, Vec3 snapshot, String phase) {
        if (round == null) {
            return;
        }
        try {
            Impact impact = impactOf(round, snapshot);
            reportAim(round, impact, snapshot, phase, true);
        } catch (Throwable ignored) {
            // a diagnostic line is never worth a crash
        }
    }

    /** Emits one aim line, throttled; {@code force} prints it on a phase change. */
    private static void reportAim(Entity round, Impact impact, Vec3 snapshot, String phase,
            boolean force) {
        try {
            CompoundTag data = round.getPersistentData();
            int ticks = data.getInt(AIM_TICKS_TAG) + 1;
            data.putInt(AIM_TICKS_TAG, ticks);
            if (!force && ticks % AIM_REPORT_INTERVAL != 0) {
                return;
            }
            Vec3 centre = impact.point();
            FireControlCompat.LOGGER.info(
                    "{}ir-atgm aim: target={} centre={} mode={} top-attack={} phase={} snapshot={}"
                            + " range={}",
                    PREFIX, impact.target(),
                    String.format(Locale.ROOT, "(%.2f,%.2f,%.2f)", centre.x, centre.y, centre.z),
                    impact.mode(), isTopAttack(round), phase, snapshot,
                    String.format(Locale.ROOT, "%.1f", centre.distanceTo(round.position())));
        } catch (Throwable ignored) {
            // a diagnostic line is never worth a crash
        }
    }

    /**
     * Horizontal distance inside which a top attack is not worth flying, in blocks.
     *
     * <h2>Why a short shot must not pop up</h2>
     *
     * <p>The four legs exist to put the round <b>above</b> the target and come down on its roof: the
     * pop-up climbs {@link #CLIMB_HEIGHT} (twenty-six blocks) and only then runs in. That is a good
     * shape for a long shot and a bad one for a close one. At twenty blocks the climb is steeper than
     * the range, the round spends its whole flight going up, and by the time it breaks over it is
     * past the target with the seeker looking at empty ground - which is what "it flew up and
     * missed" is. A shot this short is simply a direct one: point the nose at the lock and fly.</p>
     *
     * <p>Measured <b>horizontally</b>, not as a straight line: what makes a pop-up pointless is
     * having no run-in, and a launcher on a hill two hundred blocks above its target still has none
     * however long the straight line is.</p>
     *
     * <p><b>Why the limit is one hundred blocks (2026-10-27).</b> It was thirty. The user's report
     * was that anything but a knife-range shot still climbed, and a hundred blocks is where the
     * pop-up starts paying for itself: the climb is {@link #CLIMB_HEIGHT} (twenty-six blocks), so
     * below a hundred the round is still climbing for a quarter of the run-in and the terminal dive
     * is a short one. Everything from a hundred out flies the four legs exactly as before.</p>
     */
    public static final double CLOSE_TARGET_RANGE = 100.0D;

    /**
     * Height the close shot holds above the lock, tapering to nothing at the target.
     *
     * <p>The direct leg still gets a small lift: a flat line from a rail a metre off the ground to a
     * point on it clips terrain on the way and gives the fuze no room. Lifting by
     * {@code min(this, 0.35 * range)} — about four blocks at thirty, one and a bit at three — makes
     * the flight a shallow descent onto the target instead of a scrape along the ground, and it is
     * still nothing like a climb.</p>
     */
    private static final double CLOSE_LIFT_HEIGHT = 4.0D;

    /** Tag: this round was released inside {@link #CLOSE_TARGET_RANGE} and flies the direct leg. */
    private static final String CLOSE_TARGET_TAG = "firecontrolcompat:atgm_close";

    /** Tag: the horizontal release range, kept for the report line. */
    private static final String CLOSE_RANGE_TAG = "firecontrolcompat:atgm_close_range";

    /**
     * Decides the direct leg for a short shot, and says so once.
     *
     * <p>Called from {@link #armAtgm} only. A round that is re-armed for a long shot clears the flag
     * again, so the same entity type used for both cases cannot inherit the last release's shape.</p>
     */
    private static void noteReleaseRange(Entity round, Vec3 target) {
        try {
            Vec3 at = round.position();
            double horizontal = Math.hypot(target.x - at.x, target.z - at.z);
            boolean close = horizontal < CLOSE_TARGET_RANGE;
            CompoundTag data = round.getPersistentData();
            data.putBoolean(CLOSE_TARGET_TAG, close);
            data.putDouble(CLOSE_RANGE_TAG, horizontal);
            if (close) {
                FireControlCompat.LOGGER.info(
                        "{}ir-atgm: top-attack skipped reason=close-target dist={} limit={} target={} from={}",
                        PREFIX, String.format(Locale.ROOT, "%.1f", horizontal), CLOSE_TARGET_RANGE,
                        target, at);
            }
        } catch (Throwable ignored) {
            // a round that will not take the flag flies the four-leg shape, which is the old behaviour
        }
    }

    /** Whether this round was released close enough to skip the pop-up. */
    public static boolean isCloseTarget(Entity round) {
        try {
            return round != null && round.getPersistentData().getBoolean(CLOSE_TARGET_TAG);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** The locked point this round was released against, or null when it carries none. */
    public static Vec3 targetOf(Entity round) {
        if (!isTopAttack(round)) {
            return null;
        }
        CompoundTag data = round.getPersistentData();
        if (!data.contains(TARGET_X) || !data.contains(TARGET_Y) || !data.contains(TARGET_Z)) {
            return null;
        }
        Vec3 point = new Vec3(data.getDouble(TARGET_X), data.getDouble(TARGET_Y), data.getDouble(TARGET_Z));
        return finite(point) ? point : null;
    }

    /**
     * Moves the locked point this round was released against, without touching anything else.
     *
     * <p>Used when the round is handed to fire control's mathematical flight: that mode flies in
     * <b>world</b> coordinates, while a round released from a structure is spawned - and its point
     * worked out - in the structure's own stored coordinates. Both have to move together, or the
     * climb-and-dive maths would be comparing a point twenty million blocks away from the round.</p>
     */
    public static void retarget(Entity round, Vec3 target) {
        if (round == null || target == null || !finite(target)) {
            return;
        }
        try {
            CompoundTag data = round.getPersistentData();
            data.putDouble(TARGET_X, target.x);
            data.putDouble(TARGET_Y, target.y);
            data.putDouble(TARGET_Z, target.z);
        } catch (Throwable ignored) {
            // a round that will not take the write keeps the point it had
        }
    }

    /**
     * The aim point for one tick of this round's flight, with the top attack applied.
     *
     * <p>{@code base} is whatever the round's own seeker would fly at - the tracked contact, or
     * nothing at all while it is still searching. Both are superseded here: the locked point is the
     * whole reason the round was released, and it is a ground point a heat seeker cannot see at all,
     * so the round flies the lock and the seeker only refines it once the dive has begun.</p>
     *
     * <p>The phase is advanced here, once per tick, and each phase answers with its own aim point -
     * see {@link Phase} for why a single "fly at the point above the target" answer was not enough
     * to make the attack visible.</p>
     *
     * @return the point to steer at, or null to let the round keep its course
     */
    public static Vec3 topAttackPoint(Entity round, Vec3 base) {
        Aim aim = aimOf(round);
        if (aim == null || !aim.sane()) {
            // A lock that cannot be brought into the round's own space is not flown at: normalising
            // twenty million blocks of difference into a heading is how a round leaves the rail and
            // heads off into the map. Keeping the course is the safe answer, and the navigation line
            // says so on every report.
            return base;
        }
        Vec3 lock = aim.point();
        Phase previous = phaseOf(round);
        double dx = lock.x - round.getX();
        double dz = lock.z - round.getZ();
        double horizontal = Math.hypot(dx, dz);
        double ceiling = lock.y + CLIMB_HEIGHT;
        int held = phaseTicks(round, previous);
        if (isCloseTarget(round)) {
            // A short shot flies the direct leg: no pop-up, no run-in, no ceiling. The phase is
            // pinned to DIVE rather than decided tick by tick, so a round released at
            // twenty-nine blocks can never decide mid-flight that it has room to climb - the shape
            // is fixed at the rail, where the distance is known.
            Phase phase = Phase.DIVE;
            reportNav(round, aim, phase, horizontal);
            storePhase(round, phase, phase == previous ? held + 1 : 0);
            if (phase != previous || held % PHASE_REPORT_INTERVAL == 0) {
                reportPhase(round, phase, previous, lock, horizontal, ceiling);
            }
            // What the round is aiming to hit: the target's box centre when the lock resolved to an
            // entity, the snapshot point when it did not (see {@link #impactOf}).
            Impact impact = impactOf(round, lock);
            reportAim(round, impact, lock, phase.name(),
                    phase != previous || held % PHASE_REPORT_INTERVAL == 0);
            return closeAim(impact.point(), horizontal);
        }
        Phase phase = nextPhase(previous, round, lock, horizontal, ceiling, held);
        reportNav(round, aim, phase, horizontal);
        storePhase(round, phase, phase == previous ? held + 1 : 0);
        if (phase != previous) {
            reportPhase(round, phase, previous, lock, horizontal, ceiling);
        } else if (held % PHASE_REPORT_INTERVAL == 0) {
            // A phase that lasts must still be visible in the log: "the round never climbed" and
            // "the round climbed and the log only recorded the transition" have to be told apart.
            reportPhase(round, phase, previous, lock, horizontal, ceiling);
        }
        if (phase == Phase.DIVE || phase == Phase.TERMINAL) {
            // The legs that actually arrive: one line on entering each, then one every
            // AIM_REPORT_INTERVAL ticks, saying which point the round is coming down on. The climb
            // and the run-in never reach the target, so they do not pay for the lookup at all.
            rebindLate(round, lock, phase, previous, held);
            Impact arriving = impactOf(round, lock);
            reportAim(round, arriving, lock, phase.name(), phase != previous);
            return aimFor(phase, round, arriving.point(), lock, base, dx, dz, horizontal, ceiling);
        }
        // Climbing and running in: the leg wants the locked point itself (the ceiling, the bearing),
        // never the impact point.
        return aimFor(phase, round, lock, lock, base, dx, dz, horizontal, ceiling);
    }

    /**
     * The lock, brought into the space the round is flying in.
     *
     * <p>A round released off a launcher standing on a Sable structure is spawned in the structure's
     * plot and then moved out to the world (or the other way round, depending on which side Sable
     * finishes on), while the lock it was armed with was read in whichever space the pod or the
     * computer happened to report. The two answers are twenty million blocks apart, and a heading
     * normalised out of that difference points nowhere: the round leaves the rail, turns onto it and
     * flies away from everything. That is the whole of the user's "it fires but it does not fly at
     * the target".</p>
     *
     * <p>So the point is offered in three readings - as stored, projected out of the sub-level, and
     * inverted into the sub-level the round itself stands in - and the one nearest the round wins,
     * which is the same rule the designation chain already uses. A point that is already in the
     * round's space is never moved (its other readings are twenty million blocks away and lose), so
     * this cannot corrupt a good lock. When a reading does win it is written back onto the round, so
     * the conversion happens once instead of on every tick.</p>
     */
    private static Aim aimOf(Entity round) {
        if (round == null) {
            return null;
        }
        Vec3 raw = targetOf(round);
        if (raw == null) {
            return null;
        }
        Vec3 position = round.position();
        double distance = raw.distanceTo(position);
        Vec3 point = raw;
        String fix = "none";
        try {
            Level level = round.level();
            if (level != null && distance > SPACE_SUSPECT_DISTANCE) {
                Vec3 world = SubLevelPositions.worldPosition(level, raw);
                Vec3 stored = SubLevelPositions.plotPosition(level, raw, position);
                double best = distance;
                if (world != null && world.distanceTo(position) < best - 1.0D) {
                    point = world;
                    best = world.distanceTo(position);
                    fix = "world";
                }
                if (stored != null && stored.distanceTo(position) < best - 1.0D) {
                    point = stored;
                    best = stored.distanceTo(position);
                    fix = "stored";
                }
                if (point != raw) {
                    distance = best;
                    retarget(round, point);
                }
            }
        } catch (Throwable ignored) {
            // a round that will not take the correction is flown on what it has
        }
        String space = "world";
        try {
            if (SubLevelPositions.inPlotSpace(round.level(), point)) {
                space = "sublevel";
            }
        } catch (Throwable ignored) {
            // the label is cosmetic; the distance is what decides
        }
        return new Aim(point, space, fix, distance <= SPACE_SUSPECT_DISTANCE);
    }

    /**
     * One navigation line, and the reason this session needed one.
     *
     * <p>The previous rounds of this feature were diagnosed from the phase line alone, which prints
     * how far the round still has to go horizontally but not <b>where the point it is aiming at
     * is</b>. A lock left in the wrong space therefore looked like "a round with a long way to go"
     * rather than "a round aiming at nothing". This line prints the round, its aim point, its own
     * heading and the space the aim point was read in, so the next report can be read at a glance:
     * a {@code dist} in the tens of millions with {@code fix=none} and {@code sane=false} is the
     * space bug, and a {@code dist} that falls by about a block a tick is a round on its way in.</p>
     *
     * <p>Throttled by a counter stored on the round, never by a subtraction from
     * {@code Long.MIN_VALUE}: the first tick of every round prints, then one line every
     * {@link #NAV_REPORT_INTERVAL} ticks, plus one line the moment a space correction lands.</p>
     */
    private static void reportNav(Entity round, Aim aim, Phase phase, double horizontal) {
        try {
            CompoundTag data = round.getPersistentData();
            int ticks = data.getInt(NAV_TICKS_TAG) + 1;
            data.putInt(NAV_TICKS_TAG, ticks);
            String previousFix = data.getString(NAV_FIX_TAG);
            boolean changed = !aim.fix().equals(previousFix);
            data.putString(NAV_FIX_TAG, aim.fix());
            if (!changed && ticks % NAV_REPORT_INTERVAL != 0) {
                return;
            }
            Vec3 heading = round.getDeltaMovement();
            FireControlCompat.LOGGER.info(
                    "{}ir-atgm nav: phase={} pos={} target={} dir={} space={} dist={} horiz={} fix={} sane={}",
                    PREFIX, phase == null ? "NONE" : phase.name(), round.position(), aim.point(),
                    heading.lengthSqr() < 1.0E-9D ? Vec3.ZERO : heading.normalize(),
                    aim.space(),
                    String.format(Locale.ROOT, "%.1f", aim.point().distanceTo(round.position())),
                    String.format(Locale.ROOT, "%.1f", horizontal),
                    aim.fix(), aim.sane());
        } catch (Throwable ignored) {
            // a diagnostic line is never worth a crash
        }
    }

    /** The aim point with the space it was read in, whether it had to be moved and whether it is usable. */
    private record Aim(Vec3 point, String space, String fix, boolean sane) {
    }

    /** Which of the four legs this tick belongs to. */
    private static Phase nextPhase(Phase previous, Entity round, Vec3 lock, double horizontal,
            double ceiling, int held) {
        double y = round.getY();
        boolean overTheTop = y >= ceiling;
        boolean closeEnough = horizontal <= PULLDOWN_RANGE;
        Phase next = firecontrolcompat$decide(previous, closeEnough, overTheTop, y, lock, horizontal, held);
        if (next == Phase.DIVE && previous != Phase.DIVE && previous != Phase.TERMINAL) {
            // 每次进俯冲一行，用来调参：dist= 是当时距目标的水平距离，phase= 是从哪一段转过来的。
            try {
                FireControlCompat.LOGGER.info("{}ir-atgm dive: start dist={} phase={} tick={} pulldown={}",
                        PREFIX, String.format(Locale.ROOT, "%.1f", horizontal),
                        previous == null ? "NONE" : previous.name(),
                        round.level() == null ? 0L : round.level().getGameTime(),
                        String.format(Locale.ROOT, "%.0f", PULLDOWN_RANGE));
            } catch (Throwable ignored) {
                // 一行调参日志不值得打断飞行
            }
        }
        return next;
    }

    /** 相位判定本体（拆出来只为让"进俯冲"那行日志只在一处）。 */
    private static Phase firecontrolcompat$decide(Phase previous, boolean closeEnough,
            boolean overTheTop, double y, Vec3 lock, double horizontal, int held) {
        if (previous == null) {
            // First tick of the flight: a ground release starts with the pop-up; a release that is
            // already above its ceiling (a bomb bay at altitude) starts level.
            if (closeEnough) {
                return Phase.DIVE;
            }
            return overTheTop ? Phase.CRUISE : Phase.CLIMB;
        }
        switch (previous) {
            case CLIMB -> {
                if (closeEnough) {
                    return Phase.DIVE;
                }
                if (overTheTop || held >= CLIMB_TIMEOUT_TICKS) {
                    return Phase.CRUISE;
                }
                return Phase.CLIMB;
            }
            case CRUISE -> {
                if (closeEnough || y <= lock.y + 2.0D) {
                    return Phase.DIVE;
                }
                return Phase.CRUISE;
            }
            default -> {
                if (horizontal <= TERMINAL_RANGE || y <= lock.y + 3.0D) {
                    return Phase.TERMINAL;
                }
                return Phase.DIVE;
            }
        }
    }

    /**
     * The aim point of a close shot: the lock, held a little above it so the flight is a shallow
     * descent onto the target rather than a scrape along the ground.
     *
     * <p>The lift tapers with the remaining range ({@code min(CLOSE_LIFT_HEIGHT, 0.35 * range)}),
     * so a round released at twenty-nine blocks approaches at about eight degrees and one released
     * at three blocks approaches at almost nothing - and both arrive at the lock itself, which is
     * the point the pilot designated.</p>
     */
    private static Vec3 closeAim(Vec3 lock, double horizontal) {
        double lift = Math.min(CLOSE_LIFT_HEIGHT, Math.max(0.0D, horizontal) * 0.35D);
        return new Vec3(lock.x, lock.y + lift, lock.z);
    }

    /**
     * The point each leg asks for.
     *
     * <p>{@code lock} is the point the designation carried and stays the reference for the legs that
     * build the shape (the ceiling is {@code lock.y + CLIMB_HEIGHT}). {@code impact} is what the
     * round is coming down on - the target's box centre when the lock was resolved to an entity, the
     * snapshot point otherwise - and only the legs that arrive use it: the dive and the terminal
     * correction, plus the close shot's direct leg. That is the whole of the "aim at the geometric
     * centre" change: the approach is still from above at the same angles, the entry point is the
     * middle of the thing instead of a point on its skin.</p>
     */
    private static Vec3 aimFor(Phase phase, Entity round, Vec3 impact, Vec3 lock, Vec3 base,
            double dx, double dz, double horizontal, double ceiling) {
        if (phase == null) {
            return base;
        }
        switch (phase) {
            case CLIMB -> {
                double pitch = Math.toRadians(CLIMB_PITCH_DEG);
                double horizontalShare = Math.cos(pitch);
                double hx;
                double hz;
                if (horizontal > 1.0E-3D) {
                    hx = dx / horizontal;
                    hz = dz / horizontal;
                } else {
                    // Straight overhead: keep the heading the round already has rather than pick one.
                    Vec3 velocity = round.getDeltaMovement();
                    double flat = Math.hypot(velocity.x, velocity.z);
                    hx = flat > 1.0E-6D ? velocity.x / flat : 0.0D;
                    hz = flat > 1.0E-6D ? velocity.z / flat : 1.0D;
                }
                return new Vec3(round.getX() + hx * horizontalShare * CLIMB_LEAD,
                        round.getY() + Math.sin(pitch) * CLIMB_LEAD,
                        round.getZ() + hz * horizontalShare * CLIMB_LEAD);
            }
            case CRUISE -> {
                // Level on the ceiling the pop-up reached, running in over the target.
                return new Vec3(lock.x, ceiling, lock.z);
            }
            case DIVE -> {
                // Straight down onto the middle of the target, from the ceiling it is crossing.
                return impact;
            }
            default -> {
                // Last correction: the impact point, pulled toward the seeker's track so a moving
                // target is still hit in the middle.
                return base != null ? blend(impact, base) : impact;
            }
        }
    }

    /** The phase this round is flying, or {@code null} before the first tick decided it. */
    public static Phase phaseOf(Entity round) {
        try {
            return round == null ? null : Phase.of(round.getPersistentData().getInt(PHASE_TAG));
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Ticks the round has held {@code phase}, or {@code 0} when it has just entered it. */
    private static int phaseTicks(Entity round, Phase phase) {
        if (round == null || phase == null) {
            return 0;
        }
        try {
            return Math.max(0, round.getPersistentData().getInt(PHASE_TICKS_TAG));
        } catch (Throwable ignored) {
            return 0;
        }
    }

    /** Files the tick's phase on the round. */
    private static void storePhase(Entity round, Phase phase, int ticks) {
        if (round == null || phase == null) {
            return;
        }
        try {
            CompoundTag data = round.getPersistentData();
            data.putInt(PHASE_TAG, phase.code());
            data.putInt(PHASE_TICKS_TAG, Math.max(0, ticks));
            data.putBoolean(DIVING_TAG, phase == Phase.DIVE || phase == Phase.TERMINAL);
        } catch (Throwable ignored) {
            // a round that will not take the tag simply re-decides next tick
        }
    }

    /**
     * One line per leg, in the shape the crew reads it: which leg, how steep it is pointed, how high
     * the round is and how far it still has to go.
     */
    private static void reportPhase(Entity round, Phase phase, Phase previous, Vec3 lock,
            double horizontal, double ceiling) {
        try {
            double y = round.getY();
            double pitch;
            if (phase == Phase.CLIMB) {
                pitch = CLIMB_PITCH_DEG;
            } else if (phase == Phase.CRUISE) {
                pitch = Math.toDegrees(Math.atan2(ceiling - y, Math.max(horizontal, 1.0E-3D)));
            } else {
                pitch = Math.toDegrees(Math.atan2(lock.y - y, Math.max(horizontal, 1.0E-3D)));
            }
            FireControlCompat.LOGGER.info(
                    "{}ir-atgm: top-attack phase={} pitch={} y={} targetY={} ceiling={} dist={} from={} speed={} at={}",
                    PREFIX, phase, String.format(Locale.ROOT, "%+.1f", pitch),
                    String.format(Locale.ROOT, "%.1f", y),
                    String.format(Locale.ROOT, "%.1f", lock.y),
                    String.format(Locale.ROOT, "%.1f", ceiling),
                    String.format(Locale.ROOT, "%.1f", horizontal),
                    previous == null ? "-" : previous.name(),
                    String.format(Locale.ROOT, "%.2f", round.getDeltaMovement().length()),
                    round.position());
        } catch (Throwable ignored) {
            // a diagnostic line is never worth a crash
        }
    }

    /** Diving: the lock, pulled toward the seeker's track so a moving target is still hit. */
    private static Vec3 blend(Vec3 lock, Vec3 track) {
        return lock.add(track.subtract(lock).scale(0.5D));
    }

    /**
     * The speed this round should be flying, from the leg it is on, in blocks per tick.
     *
     * <p>The launch window is the one exception: for its first {@link #LAUNCH_TURN_TICKS} ticks the
     * round is flown at {@link #LAUNCH_SPEED} rather than at the pop-up's own 1.4, so the nose swing
     * off the rail and the start of the climb are not also the slowest part of the shot.</p>
     */
    public static double speedFor(Entity round) {
        if (isTv(round)) {
            // A television round is flown at one speed for the whole shot: the gunner is correcting
            // continuously, and a leg change under his hands would read as the round lurching.
            return TV_SPEED;
        }
        if (inLaunchWindow(round)) {
            return LAUNCH_SPEED;
        }
        return speedFor(phaseOf(round));
    }

    /** The speed a leg is flown at, in blocks per tick. */
    public static double speedFor(Phase phase) {
        if (phase == null) {
            return CLIMB_SPEED;
        }
        return switch (phase) {
            case CLIMB -> CLIMB_SPEED;
            case CRUISE -> CRUISE_SPEED;
            case DIVE, TERMINAL -> DIVE_SPEED;
        };
    }

    /**
     * The turn this round may make in one tick, in degrees, or a non-positive number when the
     * entity is not this round.
     *
     * <p>Answered per leg, and only for a round carrying {@link #TOP_ATTACK_TAG}: every other round
     * of this mod's family keeps the base class's overload law untouched, so a change here can never
     * make an air-defense round or a beam rider turn worse. The caller clamps its own limit with this
     * one - never replaces it - so the tighter of the two always wins.</p>
     *
     * <p>Inside the launch window (see {@link #LAUNCH_TURN_TICKS}) the answer is the higher of the
     * leg's own limit and {@link #LAUNCH_TURN_DEGREES}: the round has just left a rail pointing
     * roughly level and the pop-up wants sixty-five degrees, so the first few ticks are the one part
     * of the flight where the leg limit is the wrong law. The window closes on its own and the leg
     * limits then apply for the rest of the shot, unchanged.</p>
     */
    public static double turnLimitDegrees(Entity round) {
        if (!isTopAttack(round)) {
            return -1.0D;
        }
        if (isTv(round)) {
            // Manual steering gets its own authority (see TV_TURN_DEGREES): the leg limits answer
            // for an autopilot that is chasing a point, not for a gunner chasing a vehicle.
            return TV_TURN_DEGREES;
        }
        double leg = legTurnLimitDegrees(phaseOf(round));
        if (inLaunchWindow(round)) {
            return Math.max(leg, LAUNCH_TURN_DEGREES);
        }
        return leg;
    }

    /** The leg's own rate limit, in degrees per tick; {@code null} means "not decided yet". */
    private static double legTurnLimitDegrees(Phase phase) {
        if (phase == null) {
            return CLIMB_TURN_DEGREES;
        }
        return switch (phase) {
            case CLIMB -> CLIMB_TURN_DEGREES;
            case CRUISE -> CRUISE_TURN_DEGREES;
            case DIVE, TERMINAL -> DIVE_TURN_DEGREES;
        };
    }

    /**
     * One steering line: the limit, the heading it turned from, the heading it turned to and how much
     * of the requested turn it was actually allowed.
     *
     * <p>This is the line that makes "no more corners" verifiable from a log rather than by eye: every
     * {@code turned} value is at or below its own {@code limit}, and a {@code wanted} far above the
     * limit with {@code turned} pinned at the limit is a leg change being flown out smoothly instead
     * of snapped. Throttled by a per-round counter (never by a subtraction from
     * {@code Long.MIN_VALUE}).</p>
     */
    public static void reportSteer(Entity round, Vec3 from, Vec3 to, double wantedDegrees,
            double limitDegrees) {
        if (round == null) {
            return;
        }
        try {
            CompoundTag data = round.getPersistentData();
            int ticks = data.getInt(STEER_TICKS_TAG) + 1;
            data.putInt(STEER_TICKS_TAG, ticks);
            if (ticks % STEER_REPORT_INTERVAL != 0) {
                return;
            }
            double turned = Math.toDegrees(Math.atan2(
                    from.cross(to).length(), Math.max(-1.0D, Math.min(1.0D, from.dot(to)))));
            FireControlCompat.LOGGER.info(
                    "{}ir-atgm steer: phase={} limit={}deg from={} to={} turned={}deg wanted={}deg at={}",
                    PREFIX, phaseOf(round) == null ? "NONE" : phaseOf(round).name(),
                    String.format(Locale.ROOT, "%.1f", limitDegrees), from, to,
                    String.format(Locale.ROOT, "%.2f", turned),
                    String.format(Locale.ROOT, "%.1f", wantedDegrees), round.position());
        } catch (Throwable ignored) {
            // a diagnostic line is never worth a crash
        }
    }

    /**
     * Puts the round on the speed of its leg, and reports it.
     *
     * <p>The speed is <b>set</b> rather than ramped: the base class's acceleration ramp only ever
     * speeds a round up, and this round is slower than the round it is derived from, so a ramp
     * would leave it coasting at the infrared round's launch speed for a hundred ticks. Setting the
     * magnitude each tick also holds the dive speed through the fire control's own drag.</p>
     *
     * <p>The report is <b>per leg</b>: a line every {@link #SPEED_REPORT_INTERVAL} ticks plus one on
     * every change, so a log can be read as "this shot climbed at nine tenths of a block a tick and
     * came down at one and six tenths", which is the whole point of the request.</p>
     */
    public static void applySpeed(Entity round) {
        if (round == null) {
            return;
        }
        try {
            Phase phase = phaseOf(round);
            double wanted = speedFor(round);
            Vec3 velocity = round.getDeltaMovement();
            double measured = velocity.length();
            if (measured > 1.0E-4D) {
                round.setDeltaMovement(velocity.scale(wanted / measured));
            }
            int held = phaseTicks(round, phase);
            // A television round has no phase, so its phase counter stays 0 and this gate would
            // print a line every tick. The television steer line already carries the speed, so the
            // television round is simply left out of the per-leg report.
            if (!isTv(round) && held % SPEED_REPORT_INTERVAL == 0) {
                FireControlCompat.LOGGER.info("{}ir-atgm speed: phase={} v={} real={} y={} at={}",
                        PREFIX, phase == null ? "NONE" : phase.name(),
                        String.format(Locale.ROOT, "%.2f", wanted),
                        String.format(Locale.ROOT, "%.2f", measured),
                        String.format(Locale.ROOT, "%.1f", round.getY()), round.position());
            }
        } catch (Throwable ignored) {
            // a round that will not take a speed keeps the one it has
        }
    }

    /**
     * The shaped charge, along the round's own flight direction.
     *
     * <p>Reflective on purpose: {@code MetalJetProjectile} is ours but it extends a CBC Modern
     * Warfare class, so a world without that mod must not fail to load this one. A missing jet is
     * reported and the round's own burst (already detonated by the caller) stands on its own.</p>
     */
    public static void heatWarhead(Entity round, Vec3 position) {
        if (round == null || position == null || !(round.level() instanceof ServerLevel level)) {
            return;
        }
        Vec3 nose = round.getDeltaMovement();
        if (nose == null || nose.lengthSqr() < 1.0E-6) {
            nose = new Vec3(0.0D, -1.0D, 0.0D);
        }
        try {
            Class<?> jet = Class.forName(
                    "com.qkdream.firecontrolcompat.compat.cbcmodernwarfare.entity.MetalJetProjectile");
            java.lang.reflect.Method spawn = jet.getMethod("spawnFrom", Level.class, Position.class,
                    Vec3.class, Entity.class);
            Object created = spawn.invoke(null, level, position, nose.normalize(), round);
            FireControlCompat.LOGGER.info(
                    "{}ir-atgm: damage=heat jet={} at={} dir={} target={}",
                    PREFIX, created != null, position,
                    nose.normalize(), targetOf(round));
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info(
                    "{}ir-atgm: damage=heat jet=unavailable at={} reason={}",
                    PREFIX, position, failure.toString());
        }
    }

    /** One line per release, so a shot that never climbs can be told from one that never fired. */
    public static void reportLaunch(Entity round, Vec3 target, boolean topAttack) {
        FireControlCompat.LOGGER.info(
                "{}ir-atgm: locked=true target={} launch={} top-attack={} damage=heat round={}",
                PREFIX, target, round == null ? null : round.position(), topAttack,
                round == null ? "-" : Integer.toString(round.getId()));
        reportLaunchWindow(round);
    }

    /**
     * The release line of a shot with <b>no designation</b>: {@code locked=false}, and what was aimed
     * at instead.
     *
     * <p>Separate from {@link #reportLaunch} rather than a flag on it, because {@code locked=} is the
     * one field a reader uses to tell a locked shot from an unlocked one at a glance, and printing
     * {@code locked=true} over a television release would be a lie in the only line that matters.</p>
     */
    public static void reportLaunchTv(Entity round, Vec3 target) {
        FireControlCompat.LOGGER.info(
                "{}ir-atgm: locked=false mode=tv target={} launch={} top-attack=flat-direct"
                        + " damage=heat round={}",
                PREFIX, target, round == null ? null : round.position(),
                round == null ? "-" : Integer.toString(round.getId()));
        reportLaunchWindow(round);
    }

    /**
     * The launch line: how long the round is stiff, how fast it may swing its nose and how fast it
     * leaves, with the pop-up that has to be flown from the heading it actually left with.
     *
     * <p>{@code stiff-ticks} is the count of ticks after release with no steering authority at all;
     * {@code turn-limit} is the limit the launch window answers with, {@code speed} the speed it
     * holds; {@code popup-ticks} is {@code (CLIMB_PITCH_DEG - release pitch) / turn-limit} rounded
     * up, which is how long the nose takes to arrive at the climb bearing. It is the number the
     * "先僵一下再拐" report was about: sixteen ticks before, about six now.</p>
     */
    private static void reportLaunchWindow(Entity round) {
        if (round == null) {
            return;
        }
        try {
            double launchPitch = 0.0D;
            Vec3 velocity = round.getDeltaMovement();
            if (velocity != null && velocity.lengthSqr() > 1.0E-8D) {
                double flat = Math.hypot(velocity.x, velocity.z);
                launchPitch = Math.toDegrees(Math.atan2(velocity.y, Math.max(flat, 1.0E-6D)));
            }
            double swing = Math.max(0.0D, CLIMB_PITCH_DEG - launchPitch);
            FireControlCompat.LOGGER.info(
                    "{}ir-atgm launch: stiff-ticks={} turn-limit={}deg speed={} window={}t"
                            + " popup={}deg popup-ticks={} climb-speed={} close-limit={}",
                    PREFIX, LAUNCH_STIFF_TICKS, String.format(Locale.ROOT, "%.1f", LAUNCH_TURN_DEGREES),
                    String.format(Locale.ROOT, "%.2f", LAUNCH_SPEED), LAUNCH_TURN_TICKS,
                    String.format(Locale.ROOT, "%.1f", swing),
                    (int) Math.ceil(swing / LAUNCH_TURN_DEGREES),
                    String.format(Locale.ROOT, "%.2f", CLIMB_SPEED), (int) CLOSE_TARGET_RANGE);
        } catch (Throwable ignored) {
            // a diagnostic line is never worth a crash
        }
    }

    private static boolean finite(Vec3 vector) {
        return Double.isFinite(vector.x) && Double.isFinite(vector.y) && Double.isFinite(vector.z);
    }

    /**
     * 电视弹的<b>碰炸</b>：把这一 tick 走过的线段与方块/实体各测一次，命中且已过保险就引爆。
     *
     * <p>为什么不靠 {@code onHitBlock/onHitEntity}：本模组的弹道是自己写位置飞出来的（不是原版
     * {@code move()} 的移动积分），命中回调不一定产生；TV 又是直飞，必须"穿到就炸"。</p>
     *
     * <ul>
     *   <li>方块：{@code level.clip(COLLIDER, NONE)}；</li>
     *   <li>实体：线段的包围盒里做 {@code AABB.clip} 相交；</li>
     *   <li>保险：{@code firecontrolcompat$armed()}（{@code SAFETY_FUSE_DISTANCE=40} 格飞行距离）
     *       为假时<b>只记一行不引爆</b>，所以发射瞬间不会自爆。</li>
     * </ul>
     */
    private static void tvContactSweep(Entity round) {
        try {
            if (!(round instanceof com.qkdream.firecontrolcompat.entity.BeamRidingMissileEntity missile)) {
                return;
            }
            if (!(round.level() instanceof ServerLevel level)) {
                return;
            }
            Vec3 to = round.position();
            Vec3 from = to.subtract(round.getDeltaMovement());
            if (from.distanceToSqr(to) < 1.0E-6D) {
                return;
            }
            boolean armed = missile.firecontrolcompat$armed();
            net.minecraft.world.phys.BlockHitResult blockHit = level.clip(
                    new net.minecraft.world.level.ClipContext(from, to,
                            net.minecraft.world.level.ClipContext.Block.COLLIDER,
                            net.minecraft.world.level.ClipContext.Fluid.NONE, round));
            if (blockHit != null && blockHit.getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
                reportTvImpact(round, "block", blockHit.getLocation(), armed);
                if (armed) {
                    missile.detonate(blockHit.getLocation(), "tv-contact-block");
                }
                return;
            }
            net.minecraft.world.phys.AABB sweep = new net.minecraft.world.phys.AABB(from, to).inflate(0.6D);
            for (Entity other : level.getEntities(round, sweep,
                    candidate -> candidate != null && candidate != round && candidate.isAlive())) {
                java.util.Optional<Vec3> crossing = other.getBoundingBox().inflate(0.2D).clip(from, to);
                if (crossing.isPresent()) {
                    reportTvImpact(round, "entity", other.position(), armed);
                    if (armed) {
                        missile.detonate(other.position(), "tv-contact-entity");
                    }
                    return;
                }
            }
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("ir-atgm tv: impact sweep failed: {}", failure.toString());
        }
    }

    /** {@code ir-atgm tv: impact kind=<block|entity> pos=<…> dist=<d> armed=<bool>}，每次撞击一行。 */
    private static void reportTvImpact(Entity round, String kind, Vec3 pos, boolean armed) {
        try {
            double travelled = round instanceof com.qkdream.firecontrolcompat.entity.BeamRidingMissileEntity missile
                    ? missile.firecontrolcompat$flightDistance() : -1.0D;
            FireControlCompat.LOGGER.info("ir-atgm tv: impact kind={} pos={} dist={} armed={}",
                    kind,
                    pos == null ? "-" : String.format(Locale.ROOT, "%.1f,%.1f,%.1f", pos.x, pos.y, pos.z),
                    String.format(Locale.ROOT, "%.1f", travelled), armed);
        } catch (Throwable ignored) {
            // 一行证据不值得打断撞击
        }
    }
}

package com.qkdream.firecontrolcompat.missile;

import com.hooya.stabilizedturret.content.controller.GuidedMissileMode;
import com.hooya.stabilizedturret.content.controller.MathematicalMissileManager;
import com.qkdream.firecontrolcompat.BombRackCompat;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.StartupProbe;
import com.qkdream.firecontrolcompat.SubLevelPositions;
import com.qkdream.firecontrolcompat.entity.BeamRidingMissileEntity;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * 让本模组的制导弹进入火控学的<b>数学飞行</b>（1.80 起只剩"资格 + 接管标记 + 发射收据"）。
 *
 * <h2>1.80 删掉了这一层里的"驱动"</h2>
 *
 * <p>以前这里还有一个 {@code onTick}：每 server tick 把我们的弹拿过来，调
 * {@link BeamRidingMissileEntity#firecontrolcompat$mathTick} 跑一遍自己的引导，再调
 * {@code MathematicalMissileManager.advance} 推进。1.0.5 起面包学自己的每个 guidance handler
 * 都会在它自己的 tick 里 {@code MianbaoMissileCompat.advance(...)}（空防 / 显示器 / 机载 /
 * 巡航 / 对抗 五条都有，javap + 源码实证），而且 {@code advance} 内部按
 * {@code Shot.advanced == gameTime} 幂等 —— 同一 tick 第二次调用直接返回 false。
 * 于是那套驱动对"已被接管"的弹只剩一份额外载荷，真正推它的是面包学。
 * 驱动连同它带的自研引导/尾迹/BVR 载荷/{@code heavy-nav} 行一起删除，
 * 弹改由面包学的接管链飞（与涅瓦河完全相同的一条路）。</p>
 *
 * <h2>留下的三件事（都不能删）</h2>
 *
 * <ol>
 *   <li><b>资格</b>：{@code GuidedMissileMode.eligible} 只认面包学自己的家族，
 *       {@link com.qkdream.firecontrolcompat.mixin.GuidedMissileModeEligibleMixin} 用它放宽；
 *       {@link #isMathEligible} 是两处共用的唯一判据。</li>
 *   <li><b>接管</b>：{@code capture} 还要弹身上有"这发弹被交给火控"的标记。
 *       {@link #onJoin} 在最高优先级写（{@code capture} 在最低优先级读）。</li>
 *   <li><b>收据</b>：{@link #spawned} —— 被 capture 的弹不会进入世界，{@code addFreshEntity}
 *       对它返回 false，而发射器要据此扣弹/清管/报发射成功。</li>
 * </ol>
 *
 * <p>被接管后本类不再 tick 任何东西：位置/碰撞/引爆都由面包学的管理器负责，
 * 客户端也由它自己的 {@code MathematicalMissilePayload} 同步。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID)
public final class MathGuidedMissiles {

    /** Startup cost probe: opens the static initialisation window. */
    static {
        StartupProbe.staticBegin("MathGuidedMissiles");
    }

    private static final String PREFIX = "[firecontrolcompat] ";

    /** Registry namespace the three rounds live in. */
    private static final String NAMESPACE = "firecontrolcompat";

    /**
     * 仍然走"数学飞行"的两发弹（按<b>实体</b>注册名，不是物品名）。
     *
     * <p>1.80 起只有这两发：它们由面包学的空防 / 显示器 guidance handler 接管，
     * 那些 handler 自己会 {@code MianbaoMissileCompat.advance(...)}（空防 / 显示器两条都在
     * {@code MianbaoMissileCompat.advance} 的调用方清单里），所以不需要我们再驱动。</p>
     *
     * <p>红外弹（{@code infrared_tanshe}）与红外反坦克弹（{@code ir_atgm_tanshe}）<b>不在</b>这里：
     * 面包学没有任何 handler 会推进它们，一旦被 capture 就没人推、没人引导 —— 上一版正是靠本类的
     * 驱动替它们推进。删掉驱动后让它们走自己的 {@code tick()}（实体模式），那才是它们的原生飞行。
     * 旧的 {@code "infrared_missile"} 一项是物品名，与实体注册名对不上，从来没生效过。</p>
     */
    private static final Set<String> PATHS = Set.of("heavy_aa_tanshe", "neva_tanshe");

    /** 面包学's namespace, for the bombs this mod releases off its own racks. */
    private static final String BOMB_NAMESPACE = "mianbaos_modernwarfare";

    /** The bombs this mod releases that are flown mathematically. */
    private static final Set<String> BOMB_PATHS = Set.of("glidebombtanshe");

    /** Pack tag that makes {@code MathematicalMissileManager.capture} adopt the round. */
    private static final String ADOPTED_TAG = "CreateFireControlAaGuided";

    /** This mod's own marker: the round is being flown mathematically. */
    public static final String MATH_TAG = "firecontrolcompat:math_guided";

    /** Engine counter the pack's motor curve reads; parked past its window (see the class doc). */
    private static final String PACK_ENGINE_TAG = "fadongji1";

    /** Value that puts {@code fadongji1} outside every motor curve in the pack's table. */
    private static final double PACK_ENGINE_PARKED = 900.0D;

    private MathGuidedMissiles() {
    }

    /**
     * Whether this round is one the mod flies mathematically.
     *
     * <p>Answered from the registry key, not from the Java class, so a round re-registered under a
     * different class - or an add-on that registers one of these names - is treated the same way.
     * A sub-level round answers the same, because the type is the type wherever it was spawned.</p>
     */
    public static boolean isMathEligible(Entity entity) {
        if (!isMathCandidate(entity)) {
            return false;
        }
        if (isMathBomb(entity)) {
            // A bomb of 面包学's is eligible only once this mod has adopted it: the pack has a
            // mathematical bomb drive of its own, and widening eligibility for bombs in general would
            // hand it bombs the pack itself released - the same bomb would then be claimed by both
            // drives. The adoption mark is written by this class before fire control's capture reads
            // the answer, so our own bombs still qualify.
            return isMathGuided(entity);
        }
        return entity instanceof BeamRidingMissileEntity;
    }

    /** 当前由面包学的数学飞行驱动的弹数（判据用）。 */
    public static int trackedCount() {
        try {
            return MathematicalMissileManager.activeCount();
        } catch (Throwable ignored) {
            return -1;
        }
    }

    /** Whether the entity's type is one this class has any business flying. */
    public static boolean isMathCandidate(Entity entity) {
        if (entity == null) {
            return false;
        }
        ResourceLocation key;
        try {
            EntityType<?> type = entity.getType();
            key = type == null ? null : BuiltInRegistries.ENTITY_TYPE.getKey(type);
        } catch (Throwable ignored) {
            return false;
        }
        if (key == null) {
            return false;
        }
        if (NAMESPACE.equals(key.getNamespace())) {
            return entity instanceof BeamRidingMissileEntity && PATHS.contains(key.getPath());
        }
        if (BOMB_NAMESPACE.equals(key.getNamespace())) {
            return BOMB_PATHS.contains(key.getPath());
        }
        return false;
    }

    /** Whether this round is one of 面包学's bombs that this mod flies mathematically. */
    public static boolean isMathBomb(Entity entity) {
        if (entity == null) {
            return false;
        }
        try {
            ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
            return key != null && BOMB_NAMESPACE.equals(key.getNamespace()) && BOMB_PATHS.contains(key.getPath());
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Whether a round is already flying mathematically, by this mod's own mark. */
    public static boolean isMathGuided(Entity entity) {
        try {
            return entity != null && entity.getPersistentData().getBoolean(MATH_TAG);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Whether a launch succeeded, given what the level said.
     *
     * <p>{@code addFreshEntity} answers <b>false</b> for a round the pack captured: the join event
     * was cancelled, so the round really did not enter the level - that is the whole mechanism, not
     * a failure. Every launcher in this mod checks that answer before spending ammo, clearing its
     * tube or reporting a miss, so a captured round has to read as launched there and the manager
     * holding it is the real receipt. Anything the manager does not hold keeps the level's answer.</p>
     */
    public static boolean spawned(Entity missile, boolean addedByLevel) {
        if (addedByLevel) {
            return true;
        }
        try {
            return missile != null && MathematicalMissileManager.contains(missile);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Marks our rounds adopted before the pack decides whether to capture them.
     *
     * <p>{@code HIGHEST} is the whole point of this hook: {@code capture} runs at {@code LOWEST}, so
     * this is the last word before the join is cancelled. Anything that is not one of the three
     * rounds is left completely alone.</p>
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onJoin(EntityJoinLevelEvent event) {
        try {
            if (event == null || event.getLevel() == null || event.getLevel().isClientSide()) {
                return;
            }
            Entity entity = event.getEntity();
            if (!isMathCandidate(entity)) {
                return;
            }
            if (isMathBomb(entity)) {
                // A bomb of 面包学's flies mathematically only when this mod's own rack threw it, and
                // its aim point has to be handed over here - the pack writes it after the spawn, which
                // a captured bomb never reaches. The route is <b>not</b> asked for first, because fire
                // control's own answer for a bomb is "not eligible" until the mark below exists; the
                // answer is read by its capture step, one priority later, after this hook has marked
                // it.
                Vec3 target = BombRackCompat.claimMathRelease(event.getLevel(), entity);
                if (target == null) {
                    return;
                }
                entity.getPersistentData().putBoolean(ADOPTED_TAG, true);
                entity.getPersistentData().putBoolean(MATH_TAG, true);
                entity.getPersistentData().putDouble(PACK_ENGINE_TAG, PACK_ENGINE_PARKED);
                reportJoined(entity, event.getLevel());
                return;
            }
            // The route is asked for before anything is written onto the round: in "entity" mode the
            // pack does not capture it, so the round flies itself and must be left exactly as it was
            // - the parked engine counter below would otherwise look like an expired flight to a round
            // whose own tick reads it.
            boolean mathematical;
            try {
                mathematical = GuidedMissileMode.mathematical(entity);
            } catch (Throwable ignored) {
                return;
            }
            if (!mathematical) {
                return;
            }
            firecontrolcompat$worldSpaceTarget(entity, event.getLevel());
            entity.getPersistentData().putBoolean(ADOPTED_TAG, true);
            entity.getPersistentData().putBoolean(MATH_TAG, true);
            // See the class doc: this is what keeps the pack's generic motor curve off the round.
            entity.getPersistentData().putDouble(PACK_ENGINE_TAG, PACK_ENGINE_PARKED);
            reportJoined(entity, event.getLevel());
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("{}math-guided: join hook skipped: {}", PREFIX,
                    failure.toString());
        }
    }

    /**
     * Moves a round's own locked point into the world, where the mathematical flight lives.
     *
     * <p>A top-attack round released off a launcher standing on a structure is spawned - and armed -
     * in that structure's <b>stored</b> coordinates, twenty million blocks from where the structure
     * is seen. {@code MathematicalMissileManager.capture} moves the round itself out to the world;
     * the point it was told to fly at has to make the same move, or the climb and the dive are aimed
     * at nothing. Done before the join event returns, which is before {@code capture} (at the lowest
     * priority) reads the position.</p>
     */
    private static void firecontrolcompat$worldSpaceTarget(Entity entity, net.minecraft.world.level.Level level) {
        try {
            Vec3 target = com.qkdream.firecontrolcompat.IrAtgm.targetOf(entity);
            if (target == null || !SubLevelPositions.inPlotSpace(level, target)) {
                return;
            }
            Vec3 world = SubLevelPositions.worldPosition(level, target);
            if (world == null || world.distanceToSqr(target) < 1.0E-6D) {
                return;
            }
            com.qkdream.firecontrolcompat.IrAtgm.retarget(entity, world);
            FireControlCompat.LOGGER.info(
                    "{}math-guided: target space=world stored={} world={} round={}",
                    PREFIX, target, world, nameOf(entity));
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("{}math-guided: target space skipped: {}", PREFIX,
                    failure.toString());
        }
    }

    /** Rounds already reported as mathematically flown, so the line appears once per round. */
    private static final Set<String> REPORTED = new LinkedHashSet<>();

    private static void reportJoined(Entity entity, net.minecraft.world.level.Level level) {
        String id = entity.getUUID().toString();
        if (!REPORTED.add(id)) {
            return;
        }
        if (REPORTED.size() > 256) {
            REPORTED.clear();
            REPORTED.add(id);
        }
        FireControlCompat.LOGGER.info(
                "{}math-guided: type={} eligible=true root={} pos={} speed={}",
                PREFIX, nameOf(entity), level.dimension().location(),
                String.format(Locale.ROOT, "%.1f,%.1f,%.1f", entity.getX(), entity.getY(), entity.getZ()),
                String.format(Locale.ROOT, "%.3f", entity.getDeltaMovement().length()));
    }

    private static String nameOf(Entity entity) {
        try {
            ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
            return key == null ? entity.getType().toString() : key.toString();
        } catch (Throwable ignored) {
            return "?";
        }
    }
}

package com.qkdream.firecontrolcompat.entity;

import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.SubLevelPositions;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 火箭助推深水炸弹：飞行阶段与引信继承 {@link BeamRidingMissileEntity}。
 *
 * <h2>入水之后</h2>
 *
 * <ul>
 *   <li><b>entering</b>：入水那一刻记一次日志；水平速度每 tick 衰减 25%；</li>
 *   <li><b>sinking</b>：竖直速度钳在 -0.08 格/tick（约 1.6 格/秒，缓慢下沉）；</li>
 *   <li>入水后每 4 tick 检查一次：7 格内有 Sable 结构就起爆。</li>
 * </ul>
 *
 * <p>TODO(fcc): 音效仍复用现有水下鱼雷的入水/爆炸声（专用素材未到）。</p>
 */
public class RocketDepthChargeEntity extends BeamRidingMissileEntity {

    /** 起爆半径，格。 */
    private static final double DETONATE_RADIUS = 7.0D;

    /**
     * 起爆威力（方块破坏口径）。
     *
     * <p>来源：Create Big Cannons 的 HE 弹配置
     * {@code data/createbigcannons/munition_properties/projectiles/he_shell.json}：
     * {@code block_damaging_explosive_power = 8}、{@code entity_damaging_explosive_power = 12}
     * （由 {@code HEShellProjectile} 把这两个值分别传给 {@code ShellExplosion} 的
     * {@code blockDamagePower}/{@code entityDamagePower}）。</p>
     *
     * <p>这里用原版 {@code Level#explode}，只有一个 power 值，取<b>方块</b>口径 8.0；
     * 实体伤害口径 12.0 记录在 {@link #ENTITY_POWER} 备用。</p>
     */
    private static final float POWER = 8.0F;

    /** CBC HE 弹的实体伤害口径（记录用，原版 explode 不区分）。 */
    private static final float ENTITY_POWER = 12.0F;

    /** 入水后竖直速度上限（负值 = 下沉）。 */
    private static final double SINK_SPEED = -0.08D;

    /**
     * 空中每 tick 的下坠增量（格/tick²）。
     *
     * <p>火箭深弹是<b>抛射</b>的：出膛后必须看得见一条抛物线，不能像反坦克弹那样平直。
     * 原版箭有 {@code 0.05} 的重力、但 {@code RocketDepthChargeEntity} 出生时
     * {@code setNoGravity(false)} 也可能被上游 procedure 覆盖成 true，所以这里<b>自己累加</b>，
     * 不依赖任何外部标志：每 tick 竖直速度减去这个值，水平速度按 {@link #AIR_KEEP} 衰减。</p>
     *
     * <p>取值依据：面包学 {@code MediumrocketpodgoProcedure} 的 {@code shoot(…, 7.0F)} 出膛，
     * 以 {@code 0.06}/tick 累加时约 40 tick 走完 1.4 格落差、弹道在 60 格外明显下垂 ——
     * 既是可见的抛物线，又不至于让火箭深弹打不到 200 格。</p>
     */
    private static final double AIR_GRAVITY = 0.06D;

    /** 空中每 tick 的水平速度保留比例（空气阻力，让抛物线收得更明显）。 */
    private static final double AIR_KEEP = 0.995D;

    /** 空中竖直速度的下限，避免一路加速变成垂直落体。 */
    private static final double AIR_TERMINAL = -1.2D;

    /** 水平速度每 tick 保留比例。 */
    private static final double HORIZONTAL_KEEP = 0.75D;

    /** 是否已经入水。 */
    private boolean firecontrolcompat$entered;

    /** 空中下坠的累计值（只用于日志）。 */
    private double firecontrolcompat$drop;

    public RocketDepthChargeEntity(EntityType<? extends AbstractArrow> type, Level level) {
        super(type, level);
        // 自己算下坠，不跟原版箭的重力叠加（叠加会变成两倍下坠）
        this.setNoGravity(true);
    }

    /**
     * 飞行与引信。
     *
     * <p><b>注意</b>：开火路径现在 spawn 的是面包学的 {@code rocket_he_tanshe}（见
     * {@code RocketDepthChargeFire}），由 {@code RocketHeDepthChargeMixin} 叠加同样的入水行为；
     * 所以"飞行/尾焰/尾烟/命中爆炸"全部继承面包学，本类<b>不再自己 spawn 任何粒子</b>。
     * 这个类保留下来是因为它的实体类型与渲染器仍然注册着、物品图标也指着它，
     * 若将来要独立使用，行为是一致的。</p>
     */
    @Override
    public void tick() {
        super.tick();
        try {
            if (this.level().isClientSide()) {
                return;
            }
            boolean wet = this.isInWater() || this.isInWaterOrBubble();
            if (!this.firecontrolcompat$entered && wet) {
                this.firecontrolcompat$entered = true;
                FireControlCompat.LOGGER.info("depth-charge: entering water at {} tick={} drop={}",
                        this.position(), this.tickCount,
                        String.format(java.util.Locale.ROOT, "%.2f", this.firecontrolcompat$drop));
            }
            if (!this.firecontrolcompat$entered) {
                // 空中：显式抛物线。每 tick 竖直 -0.06 累加，水平缓缓衰减。
                Vec3 velocity = this.getDeltaMovement();
                double vy = Math.max(AIR_TERMINAL, velocity.y - AIR_GRAVITY);
                this.firecontrolcompat$drop += AIR_GRAVITY;
                this.setDeltaMovement(new Vec3(velocity.x * AIR_KEEP, vy, velocity.z * AIR_KEEP));
                return;
            }
            // 水平急减速 + 缓慢下沉
            Vec3 velocity = this.getDeltaMovement();
            double vy = Math.max(velocity.y, SINK_SPEED);
            this.setDeltaMovement(new Vec3(velocity.x * HORIZONTAL_KEEP, vy,
                    velocity.z * HORIZONTAL_KEEP));
            // 每 4 tick 检查一次附近结构
            if (this.tickCount % 4 == 0 && firecontrolcompat$foundStructureWithin(DETONATE_RADIUS)) {
                firecontrolcompat$detonate();
            }
        } catch (Throwable ignored) {
            // 入水/下坠逻辑失败不影响飞行
        }
    }

    /** 半径内是否有 Sable 结构（用它们的 plot 中心投影到世界坐标算距离）。 */
    private boolean firecontrolcompat$foundStructureWithin(double radius) {
        try {
            if (!(this.level() instanceof ServerLevel server)) {
                return false;
            }
            SubLevelContainer container = SubLevelContainer.getContainer((Level) server);
            if (container == null) {
                return false;
            }
            Vec3 eye = this.position();
            double limit = radius * radius;
            for (SubLevel sub : container.getAllSubLevels()) {
                if (sub == null) {
                    continue;
                }
                BlockPos localCentre = sub.getPlot().getCenterBlock();
                Vec3 worldCentre = SubLevelPositions.worldCenter(this.level(), localCentre);
                if (worldCentre != null && worldCentre.distanceToSqr(eye) <= limit) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
            return false;
        }
        return false;
    }

    /** 起爆：用原版 explosion 入口（与 TNT 同一条路径），随后移除自身。 */
    private void firecontrolcompat$detonate() {
        try {
            this.level().explode(this, this.getX(), this.getY(), this.getZ(), POWER,
                    Level.ExplosionInteraction.TNT);
            FireControlCompat.LOGGER.info("depth-charge: detonate at {} tick={}",
                    this.position(), this.tickCount);
        } catch (Throwable ignored) {
            // 爆炸失败也要把自己移除
        }
        // 特效一律交给面包学的火箭弹（本类现在不再被开火路径 spawn，见 RocketDepthChargeFire
        // 的注释），这里只留 explosion 本身与一行日志，不自己 spawn 粒子。
        try {
            FireControlCompat.LOGGER.info(
                    "depth-charge detonate: power={} at={} tick={} fx=vanilla-explosion",
                    String.format(java.util.Locale.ROOT, "%.1f", POWER),
                    this.position(), this.tickCount);
        } catch (Throwable ignored) {
            // 诊断行不值得一次崩溃
        }
        this.discard();
    }
}

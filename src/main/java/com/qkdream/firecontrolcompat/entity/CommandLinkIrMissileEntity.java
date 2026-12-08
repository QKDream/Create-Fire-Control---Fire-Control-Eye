package com.qkdream.firecontrolcompat.entity;

import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.SubLevelPositions;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 指令线红外弹：前 {@link #BEAM_TICKS} tick 完全由 {@link BeamRidingMissileEntity} 的架束驱动，
 * 之后沿发射瞬间快照的 {@link #firecontrolcompat$searchAxis 前向}搜索半角 {@link #CONE_HALF_DEG}°、
 * {@link #SEARCH_RANGE} 格内的 Sable 结构；找到就脱离架束直飞，找不到就继续架束并每 20 tick 重试。
 *
 * <p>近炸/引信/速度全部继承父类 —— 这里只改"朝向"。</p>
 */
public class CommandLinkIrMissileEntity extends BeamRidingMissileEntity {

    /*
     * RETIRED（1.80）：指令线红外弹不再 spawn 这个实体，改用面包学原生 AA 弹
     * （AntiairmissiletansheEntity）—— 尾烟粒子与架束都在它 tick() 里调的
     * AntiairmissiletrailProcedure 中，自定义实体继承火控学的 beam 基类拿不到，
     * 所以自造实体注定没有尾焰/尾烟。"5 秒后 60°/200 格搜 Sable → 直飞"改由
     * com.qkdream.firecontrolcompat.mixin.CommandLinkNativeEntityMixin 叠在原生实体上。
     *
     * 类本身保留注册：旧存档里已经在飞的弹仍属这个类型，删类型会让存档开不起来。
     * 新发射路径见 ControllerFireAaMixin 的 COMMAND_IR 分支。
     */

    /** 前 5 秒（100 tick）纯架束。 */
    private static final int BEAM_TICKS = 100;

    /** 搜索锥半角（60° ⇒ 全锥 120°）。 */
    private static final double CONE_HALF_DEG = 60.0D;

    /** 搜索距离，格。 */
    private static final double SEARCH_RANGE = 200.0D;

    /** 直飞阶段的转向限幅，弧度/tick。 */
    private static final double TURN_LIMIT = 0.05D;

    /** 发射瞬间的前向（不随速度改变）。 */
    private Vec3 firecontrolcompat$searchAxis;

    /** 已存活 tick。 */
    private int firecontrolcompat$ticksAlive;

    /** 已锁定的 Sable 结构 id（null = 未锁定）。 */
    private UUID firecontrolcompat$homingTarget;

    public CommandLinkIrMissileEntity(EntityType<? extends AbstractArrow> type, Level level) {
        super(type, level);
    }

    /** 发射时写入搜索前向。 */
    public void firecontrolcompat$setSearchAxis(Vec3 axis) {
        this.firecontrolcompat$searchAxis = axis == null || axis.lengthSqr() < 1.0E-6D
                ? null : axis.normalize();
    }

    @Override
    public void tick() {
        super.tick();
        if (++this.firecontrolcompat$ticksAlive < BEAM_TICKS) {
            return;
        }
        if (this.firecontrolcompat$homingTarget != null) {
            firecontrolcompat$steer();
            return;
        }
        if (this.firecontrolcompat$ticksAlive % 20 != 0) {
            return;
        }
        UUID found = firecontrolcompat$findSableInCone();
        if (found != null) {
            this.firecontrolcompat$homingTarget = found;
            FireControlCompat.LOGGER.info("aa-cmd-ir: switch target={} tick={}",
                    found, this.firecontrolcompat$ticksAlive);
        }
    }

    /** 沿快照前向找最近的结构（半角 60°、≤200 格）。 */
    private UUID firecontrolcompat$findSableInCone() {
        try {
            if (!(this.level() instanceof ServerLevel server)) {
                return null;
            }
            if (this.firecontrolcompat$searchAxis == null) {
                return null;
            }
            SubLevelContainer container = SubLevelContainer.getContainer((net.minecraft.world.level.Level) server);
            if (container == null) {
                return null;
            }
            Vec3 eye = this.position();
            double cosLimit = Math.cos(Math.toRadians(CONE_HALF_DEG));
            UUID best = null;
            double bestDist = SEARCH_RANGE;
            for (SubLevel sub : container.getAllSubLevels()) {
                if (sub == null) {
                    continue;
                }
                Vec3 worldCentre = firecontrolcompat$centreOfSub(sub);
                if (worldCentre == null) {
                    continue;
                }
                Vec3 toTarget = worldCentre.subtract(eye);
                double dist = toTarget.length();
                if (dist > SEARCH_RANGE || dist < 1.0E-3D) {
                    continue;
                }
                if (toTarget.normalize().dot(this.firecontrolcompat$searchAxis) < cosLimit) {
                    continue;
                }
                if (dist < bestDist) {
                    bestDist = dist;
                    best = sub.getUniqueId();
                }
            }
            return best;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 结构局部中心 → 世界中心。 */
    private Vec3 firecontrolcompat$centreOfSub(SubLevel sub) {
        try {
            BlockPos localCentre = sub.getPlot().getCenterBlock();
            return SubLevelPositions.worldCenter(this.level(), localCentre);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 按 UUID 找该结构当前的世界中心（找不到返回 null）。 */
    private Vec3 firecontrolcompat$centreOf(ServerLevel server, UUID id) {
        try {
            SubLevelContainer container = SubLevelContainer.getContainer((net.minecraft.world.level.Level) server);
            if (container == null) {
                return null;
            }
            for (SubLevel sub : container.getAllSubLevels()) {
                if (sub != null && id.equals(sub.getUniqueId())) {
                    return firecontrolcompat$centreOfSub(sub);
                }
            }
        } catch (Throwable ignored) {
            return null;
        }
        return null;
    }

    /** 直飞：只改朝向，限幅 {@link #TURN_LIMIT} rad/tick；速度/引信交给父类。 */
    private void firecontrolcompat$steer() {
        try {
            if (!(this.level() instanceof ServerLevel server) || this.firecontrolcompat$homingTarget == null) {
                return;
            }
            Vec3 target = firecontrolcompat$centreOf(server, this.firecontrolcompat$homingTarget);
            if (target == null) {
                return;
            }
            Vec3 current = this.getDeltaMovement();
            double speed = current.length();
            if (speed < 1.0E-4D) {
                return;
            }
            Vec3 desired = target.subtract(this.position());
            if (desired.lengthSqr() < 1.0E-6D) {
                return;
            }
            desired = desired.normalize().scale(speed);
            double cos = current.normalize().dot(desired.normalize());
            double angle = Math.acos(Math.max(-1.0D, Math.min(1.0D, cos)));
            double t = angle <= TURN_LIMIT ? 1.0D : (TURN_LIMIT / angle);
            this.setDeltaMovement(current.lerp(desired, t));
        } catch (Throwable ignored) {
            // 转向失败不影响飞行
        }
    }
}

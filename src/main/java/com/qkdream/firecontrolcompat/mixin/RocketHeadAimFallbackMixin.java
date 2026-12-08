package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.BindingRef;
import com.hooya.stabilizedturret.content.controller.BindingSlot;
import com.hooya.stabilizedturret.content.controller.CannonBallisticsCompat;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.BeamMissileCompat;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.RocketArtilleryTable;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 火箭炮头瞄：把 {@code isHeadAimReady()} 缺的那两个条件补上。
 *
 * <h2>缺的是哪一个（javap 1.0.3 实证，不是猜）</h2>
 *
 * <p>{@code StabilizerControllerBlockEntity#isHeadAimReady()} 的字节码是四个条件的与：</p>
 *
 * <pre>
 *   headAimEnabled
 *     &amp;&amp; level != null
 *     &amp;&amp; ( bindings.containsKey(YAW) &amp;&amp; bindings.containsKey(PITCH)
 *          || !remoteWeaponStations.isEmpty() )
 *     &amp;&amp; getMeasuredAimDirection().lengthSqr() &gt; 1E-8
 * </pre>
 *
 * <p>而 {@code getMeasuredAimDirection()} 只从 <b>turret group</b> 里量方向；turret group 由
 * {@code turretGroups()} 生成，它遍历的是 {@code pitchBearings}，把每个 {@code cannonMounts}
 * 挂到 {@code closestParentBearing(mount, pitchBearings)} 下面。远火/中型火箭炮只被
 * {@code StabilizerBindingHandlerMixin} 认成 {@code CANNON_MOUNT}（{@code detectBindingSlot} 返回
 * {@code CANNON_MOUNT}），<b>没有任何 YAW/PITCH 轴承</b>，于是：</p>
 *
 * <ul>
 *   <li>{@code pitchBearings} 为空 → {@code turretGroups()} 为空 → 量不出方向（条件 3 不成立）；</li>
 *   <li>{@code bindings} 里没有 YAW/PITCH、{@code remoteWeaponStations} 也为空（条件 2 不成立）。</li>
 * </ul>
 *
 * <p>玩家在聊天栏看到的那一句就是上游 {@code getHeadAimStatusMessage()} 的第 2 条：
 * <b>「头瞄未工作：没有绑定方向机轴承」</b>（{@code message.create_fire_control.head_aim.yaw_missing}，
 * 从 1.0.3 的 {@code assets/create_fire_control/lang/zh_cn.json} 里读到的原文）。</p>
 *
 * <h2>做法：两条新分支，共用条件一个字都不改</h2>
 *
 * <ol>
 *   <li>{@code getMeasuredAimDirection} 的 RETURN：<b>只有上游返回空</b>、且这一台控制器的
 *       {@code CANNON_MOUNT} 是火箭炮底座时，返回那个底座的朝向
 *       （{@code CannonBallisticsCompat.getCurrentForward}，拿不到退回方块 facing）；</li>
 *   <li>{@code isHeadAimReady} 的 RETURN：<b>只有上游判 false</b>、且
 *       {@code headAimEnabled}、{@code level} 非空、{@code CANNON_MOUNT} 是火箭炮底座、
 *       且现在能量出非零方向时，返回 true。</li>
 * </ol>
 *
 * <p>两条都只对"绑了火箭炮底座"的控制器生效；真火炮、真轴承的控制器拿到的一直是上游答案。
 * 日志：{@code rocket mount: aim-dir fallback=…} 与 {@code rocket mount: head-aim ready=true …}，
 * 一个控制器各打一次。</p>
 */
@Mixin(StabilizerControllerBlockEntity.class)
public abstract class RocketHeadAimFallbackMixin {

    /** 已经打过"补方向"的控制器。 */
    private static final Set<Long> AIM_DIR_LOGGED = ConcurrentHashMap.newKeySet();

    /** 已经打过"补就绪"的控制器。 */
    private static final Set<Long> READY_LOGGED = ConcurrentHashMap.newKeySet();

    /**
     * 上游量不出方向时，用火箭炮底座自己的朝向顶上。
     *
     * <p>{@code require = 0}：方法名在本版上游是唯一的，但拿不到也不能让整个 mixin 挂掉。</p>
     */
    @Inject(method = "getMeasuredAimDirection", at = @At("RETURN"), cancellable = true, require = 0)
    private void firecontrolcompat$rocketAimDirection(CallbackInfoReturnable<Vec3> cir) {
        // 总开关关着 ⇒ 服务端不伪造瞄准方向
        if (!com.qkdream.firecontrolcompat.RocketMounts.enabled()) {
            return;
        }
        try {
            Vec3 upstream = cir.getReturnValue();
            if (upstream != null && upstream.lengthSqr() > 1.0E-8D) {
                // 上游量出来了（真炮塔 / 遥控武器站）：一点都不碰
                return;
            }
            StabilizerControllerBlockEntity self = (StabilizerControllerBlockEntity) (Object) this;
            Level level = self.getLevel();
            if (level == null) {
                return;
            }
            BindingRef mount = self.getBinding(BindingSlot.CANNON_MOUNT);
            if (mount == null || mount.pos() == null) {
                return;
            }
            if (RocketArtilleryTable.forMount(level, mount.pos()) == null) {
                // 不是火箭炮底座：保持上游的"量不出来"
                return;
            }
            Vec3 forward = firecontrolcompat$mountForward(level, mount);
            if (forward == null || forward.lengthSqr() < 1.0E-8D) {
                return;
            }
            cir.setReturnValue(forward);
            firecontrolcompat$logAimDir(self, level, mount, forward);
        } catch (Throwable ignored) {
            // 补不上就保持上游结果
        }
    }

    /**
     * 上游判 false 时，只有"绑的是火箭炮底座"这一种控制器补成 true。
     *
     * <p>这正是 {@code isHeadAimReady()} 的第二条（YAW+PITCH / remoteWeaponStations）在火箭炮上
     * 恒不成立的那一处：火箭炮没有轴承，也就不该要求它有。</p>
     */
    @Inject(method = "isHeadAimReady", at = @At("RETURN"), cancellable = true, require = 0)
    private void firecontrolcompat$rocketHeadAimReady(CallbackInfoReturnable<Boolean> cir) {
        // 总开关关着 ⇒ 服务端不把 ready 抬成 true
        if (!com.qkdream.firecontrolcompat.RocketMounts.enabled()) {
            return;
        }
        try {
            if (Boolean.TRUE.equals(cir.getReturnValue())) {
                return;
            }
            StabilizerControllerBlockEntity self = (StabilizerControllerBlockEntity) (Object) this;
            Level level = self.getLevel();
            if (level == null || !self.isHeadAimEnabled()) {
                // 头瞄开关本身没开：不是这一条能补的
                return;
            }
            BindingRef mount = self.getBinding(BindingSlot.CANNON_MOUNT);
            if (mount == null || mount.pos() == null) {
                return;
            }
            if (RocketArtilleryTable.forMount(level, mount.pos()) == null) {
                return;
            }
            Vec3 direction = self.getMeasuredAimDirection();
            if (direction == null || direction.lengthSqr() < 1.0E-8D) {
                return;
            }
            cir.setReturnValue(Boolean.TRUE);
            firecontrolcompat$logReady(self, level, mount, direction);
        } catch (Throwable ignored) {
            // 补不上就保持上游的 false
        }
    }

    /** 底座的朝向：先问上游的炮口前向，再退回方块 facing。 */
    private static Vec3 firecontrolcompat$mountForward(Level level, BindingRef mount) {
        try {
            Vec3 forward = CannonBallisticsCompat.getCurrentForward(level, mount);
            if (forward != null && forward.lengthSqr() > 1.0E-8D) {
                return forward.normalize();
            }
        } catch (Throwable ignored) {
            // 上游拿不到就退回 facing
        }
        try {
            net.minecraft.core.Direction facing = BeamMissileCompat.facing(level, mount.pos());
            Vec3 forward = new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ());
            return forward.lengthSqr() < 1.0E-8D ? null : forward.normalize();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void firecontrolcompat$logAimDir(StabilizerControllerBlockEntity self,
            Level level, BindingRef mount, Vec3 forward) {
        long key = self.getBlockPos().asLong();
        if (AIM_DIR_LOGGED.size() >= 64 || !AIM_DIR_LOGGED.add(key)) {
            return;
        }
        try {
            FireControlCompat.LOGGER.info(
                    "rocket mount: aim-dir fallback=({},{},{}) source={} mount={} pos={} block={}",
                    String.format(java.util.Locale.ROOT, "%.3f", forward.x),
                    String.format(java.util.Locale.ROOT, "%.3f", forward.y),
                    String.format(java.util.Locale.ROOT, "%.3f", forward.z),
                    "CannonBallisticsCompat.getCurrentForward",
                    mount.pos(), self.getBlockPos(),
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(
                            level.getBlockState(mount.pos()).getBlock()));
        } catch (Throwable ignored) {
            // 诊断行不值得一次崩溃
        }
    }

    private static void firecontrolcompat$logReady(StabilizerControllerBlockEntity self,
            Level level, BindingRef mount, Vec3 direction) {
        long key = self.getBlockPos().asLong();
        if (READY_LOGGED.size() >= 64 || !READY_LOGGED.add(key)) {
            return;
        }
        try {
            FireControlCompat.LOGGER.info(
                    "rocket mount: head-aim ready=true reason=rocket-mount-fallback"
                            + " yaw=missing pitch=missing remote-stations=0 dir=({},{},{})"
                            + " mount={} block={} msg={}",
                    String.format(java.util.Locale.ROOT, "%.3f", direction.x),
                    String.format(java.util.Locale.ROOT, "%.3f", direction.y),
                    String.format(java.util.Locale.ROOT, "%.3f", direction.z),
                    mount.pos(),
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(
                            level.getBlockState(mount.pos()).getBlock()),
                    self.getHeadAimStatusMessage().getString());
        } catch (Throwable ignored) {
            // 同上
        }
    }
}

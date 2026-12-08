package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.BindingRef;
import com.hooya.stabilizedturret.content.controller.CannonBallisticsCompat;
import com.qkdream.firecontrolcompat.BeamMissileCompat;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.RocketArtilleryTable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 给绑成 {@code CANNON_MOUNT} 的火箭炮一条<b>自己的弹道档案</b>。
 *
 * <h2>上游是怎么算的（javap 1.0.3 定位）</h2>
 *
 * <p>整条火炮数据链只有一个档案工厂：
 * {@code CannonBallisticsCompat.analyze(Level, BindingRef)} → {@code CannonBallisticsCompat$ShotProfile}。
 * 后面三步全部吃这个档案，没有第二个取值点：</p>
 *
 * <ul>
 *   <li>初速/重力/阻力：{@code ShotProfile#muzzleSpeed()}/{@code gravity()}/{@code drag()}/{@code quadraticDrag()}</li>
 *   <li>提前量：{@code CannonBallisticsCompat.solveMovingTarget(ShotProfile, Vec3, Vec3)}、
 *       {@code CannonLeadSolver.solve(ShotProfile, …)}</li>
 *   <li>激光测距补偿：{@code LaserRangeCompensation.measure(ShotProfile, Vec3)}、
 *       {@code LaserRangeCompensation.launchDirection(ShotProfile, …)}</li>
 *   <li>炮口点：{@code CannonBallisticsCompat.getMuzzlePosition(Level, BindingRef)}</li>
 * </ul>
 *
 * <p>所以远火/中型火箭炮要按<b>火箭弹</b>的弹道算提前量，只需要在这一个点上给它们一份档案，
 * 下游的测距与提前量自动就跟着用火箭参数 —— 不需要、也不应该去改那三个消费方。</p>
 *
 * <h2>这条分支的边界</h2>
 *
 * <p>只做"上游给不出档案时补一份"这件事（{@code analyze} 返回 {@code null}）。上游如果已经给
 * 出了档案（真火炮，或面包学哪天自己认了火箭炮），一律原样返回、绝不覆盖：真正的火炮提前量
 * 一点都不能被这条分支碰到。</p>
 */
@Mixin(targets = "com.hooya.stabilizedturret.content.controller.CannonBallisticsCompat")
public abstract class CannonBallisticsRocketMixin {

    private static boolean firecontrolcompat$rocketProfileLogged;

    @Inject(method = "analyze", at = @At("RETURN"), cancellable = true, require = 0)
    private static void firecontrolcompat$rocketShotProfile(
            Level level, BindingRef ref,
            CallbackInfoReturnable<CannonBallisticsCompat.ShotProfile> cir) {
        // 总开关关着 ⇒ 不为火箭炮造弹道档案，上游拿它自己的结果
        if (!com.qkdream.firecontrolcompat.RocketMounts.enabled()) {
            return;
        }
        try {
            CannonBallisticsCompat.ShotProfile upstream = cir.getReturnValue();
            if (ref == null || ref.pos() == null) {
                return;
            }
            BlockPos pos = ref.pos();
            RocketArtilleryTable.Spec spec = RocketArtilleryTable.ballisticsFor(level, pos);
            if (spec == null) {
                // 不是火箭炮底座：一点都不碰上游的火炮档案。
                return;
            }
            if (upstream != null) {
                // 上游已经认这门炮：保留它的结果，只记一行，方便下一轮判断要不要接管。
                if (!firecontrolcompat$rocketProfileLogged) {
                    firecontrolcompat$rocketProfileLogged = true;
                    FireControlCompat.LOGGER.info(
                            "rocket ballistics: mount={} source=upstream muzzleSpeed={} gravity={} drag={} kept=true",
                            blockId(level, pos), upstream.muzzleSpeed(), upstream.gravity(), upstream.drag());
                }
                return;
            }
            Vec3 muzzle = CannonBallisticsCompat.getMuzzlePosition(level, ref);
            if (muzzle == null) {
                muzzle = Vec3.atCenterOf(pos);
            }
            Vec3 forward = CannonBallisticsCompat.getCurrentForward(level, ref);
            if (forward == null || forward.lengthSqr() < 1.0E-6D) {
                forward = Vec3.atCenterOf(pos).subtract(muzzle);
                forward = forward.lengthSqr() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : forward.normalize();
            }
            // ShotProfile 是 record，分量顺序见 analyze 的返回类型（15 个分量，javap 已核）。
            CannonBallisticsCompat.ShotProfile profile = new CannonBallisticsCompat.ShotProfile(
                    muzzle,
                    forward,
                    Vec3.ZERO,                 // carrierVelocity：地面底座不带速度
                    spec.muzzleVelocity(),     // muzzleSpeed：火箭弹初速（格/tick）
                    spec.gravityPerTick(),     // gravity
                    spec.dragPerTick(),        // drag
                    false,                     // quadraticDrag
                    "firecontrolcompat_rocket",
                    "rocket_artillery",
                    0,                         // barrelLength
                    0,                         // propellantCount
                    400,                       // maxFlightTicks
                    0.0D,                      // propellantCharge
                    0.0D,                      // projectileMass
                    0.0D);                     // recoil
            cir.setReturnValue(profile);
            if (!firecontrolcompat$rocketProfileLogged) {
                firecontrolcompat$rocketProfileLogged = true;
                FireControlCompat.LOGGER.info(
                        "rocket ballistics: mount={} source=table muzzleSpeed={} gravity={} drag={} muzzle={} forward={}",
                        blockId(level, pos), spec.muzzleVelocity(), spec.gravityPerTick(), spec.dragPerTick(),
                        muzzle, forward);
            }
        } catch (Throwable ignored) {
            // 拿不到档案就保持上游结果：宁可没有火箭参数，也不能让火炮提前量算错
        }
    }

    private static String blockId(Level level, BlockPos pos) {
        try {
            return String.valueOf(BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()));
        } catch (Throwable ignored) {
            return "-";
        }
    }
}

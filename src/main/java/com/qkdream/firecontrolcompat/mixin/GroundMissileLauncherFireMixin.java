package com.qkdream.firecontrolcompat.mixin;

import com.qkdream.firecontrolcompat.HeavyAirDefenseCompat;
import com.qkdream.firecontrolcompat.SiloLaunch;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * silo 的开火入口 <b>①：我们自己的那条</b>。
 *
 * <h2>2026-11 第八轮：以前这里是"立刻发射"，绕过了仓盖</h2>
 *
 * <p>这个 mixin 原本在 HEAD 处直接调 {@code HeavyAirDefenseCompat.tryLaunchSilo(...)} 就
 * {@code ci.cancel()} —— 结果是<b>弹当场飞出、仓盖根本不动</b>，而另一个挂在同一方法上的
 * 延迟版（{@code SiloHatchLaunchMixin}）即使跑到了也拿不到执行权。
 * 这就是用户日志里 {@code silo launch:} 0 条的直接原因之一。</p>
 *
 * <p>现在改成登记延迟发射：走面包学的 {@code requestLaunch(Runnable)} —— 开仓盖、
 * 等 {@code HATCH_ANIMATION_TICKS}(20) 、再执行 {@code tryLaunchSilo}。
 * 真正"立刻发射"的那一次发生在延迟回调里，见 {@link SiloLaunch}。</p>
 *
 * <p>只有登记成功才取消；槽里没有已注册弹药时返回 false，面包学自己的巡航导弹照旧立刻发射。</p>
 */
@Mixin(targets = "net.mcreator.myfirstmod.procedures.GroundmissilelaunchergoProcedure")
public abstract class GroundMissileLauncherFireMixin {

    @Inject(
            method = "execute(Lnet/minecraft/world/level/LevelAccessor;DDDLnet/minecraft/world/level/block/state/BlockState;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private static void firecontrolcompat$fireHeavyMissile(
            LevelAccessor world, double x, double y, double z, BlockState blockstate,
            CallbackInfo ci) {
        try {
            if (SiloLaunch.requestDelayedLaunch(world, x, y, z, "ours")) {
                ci.cancel();
                return;
            }
            // 兜底：登记不了（例如没有仓盖 API）就保持旧行为 —— 立刻发射，绝不让它哑火
            if (HeavyAirDefenseCompat.tryLaunchSilo(world, x, y, z)) {
                ci.cancel();
            }
        } catch (Throwable ignored) {
            // 任何异常都不取消：面包学自己会把这一发打出去
        }
    }
}

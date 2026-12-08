package com.qkdream.firecontrolcompat.mixin;

import com.qkdream.firecontrolcompat.RocketDepthChargeLoad;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 让面包学中型火箭炮接受本模组的火箭助推深水炸弹。
 *
 * <h2>目标（2.7.0 实证）</h2>
 *
 * <p>{@code MediumrocketslauncherBlock#useWithoutItem} 唯一调用的装填入口是
 * {@code net.mcreator.myfirstmod.procedures.MediumrocketpodreloadProcedure#execute}，签名</p>
 *
 * <pre>public static void execute(LevelAccessor, double, double, double, BlockState, Entity) </pre>
 *
 * <p>它用 {@code ItemStack#getItem() == MianbaosModernwarfareModItems.ROCKETS.get()} 与
 * {@code ...ROCKETS_VISUAL_GUIDED.get()} 两个严格相等比较决定收不收，所以深弹被静默忽略。
 * 描述符按上面这个写死（只写方法名在多重重载时会因"命中 &gt;1"被 Mixin 静默跳过）。</p>
 *
 * <h2>做法</h2>
 *
 * <p><b>HEAD + 独立分支</b>：只有"手里是深弹 且 槽 0 是空的或也是深弹 且 没满"这一种情况才在
 * {@link RocketDepthChargeLoad} 里写槽 0 并 {@code ci.cancel()}；其余一切（包括面包学自己的两种
 * 火箭弹）原样交给上游 procedure 跑，共用条件一个都没改。</p>
 */
@Mixin(targets = "net.mcreator.myfirstmod.procedures.MediumrocketpodreloadProcedure")
public abstract class MediumRocketDepthChargeLoadMixin {

    @Inject(
            method = "execute(Lnet/minecraft/world/level/LevelAccessor;DDDLnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/Entity;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private static void firecontrolcompat$loadDepthCharge(
            LevelAccessor level, double x, double y, double z, BlockState state, Entity actor,
            CallbackInfo ci) {
        try {
            if (actor == null || !(level instanceof Level real)) {
                return;
            }
            if (RocketDepthChargeLoad.tryLoad(real, BlockPos.containing(x, y, z), state, actor)) {
                ci.cancel();
            }
        } catch (Throwable ignored) {
            // 装不进去就是没装：绝不打断上游
        }
    }
}

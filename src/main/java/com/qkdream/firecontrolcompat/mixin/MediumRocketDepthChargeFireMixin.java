package com.qkdream.firecontrolcompat.mixin;

import com.qkdream.firecontrolcompat.RocketDepthChargeFire;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 让装进面包学中型火箭炮 / 中型火箭巢的火箭助推深水炸弹从这门炮里打出去。
 *
 * <h2>目标为什么是 {@code MediumrocketpodgoProcedure} 而不是
 * {@code Medium_rockets_launcher_fireProcedure}</h2>
 *
 * <p>交接说明点名的是后者。把它 javap 出来，方法体确实是"读 {@code getDouble("rockets")} →
 * spawn {@code rocket_launcher}"，但<b>整包扫常量池的结论是：除了它自己的
 * {@code $1}…{@code $14}，没有任何类引用 {@code Medium_rockets_launcher_fireProcedure}</b>
 * —— 2.7.0 里它是死代码，注入在那里永远不会被调用（日志一条都不会出，看起来像"注入没生效"）。</p>
 *
 * <p>真正活着的那一条：{@code MediumrocketslauncherBlock#neighborChanged}（红石）调用</p>
 *
 * <pre>net.mcreator.myfirstmod.procedures.MediumrocketpodgoProcedure
 *     .execute(LevelAccessor, double, double, double, BlockState)</pre>
 *
 * <p>同一个 procedure 被四种火箭方块共用（{@code mediumrocketslauncher}、{@code mediumrocketpod}、
 * {@code medium_rocket_pod_type_1/2/3}）。它的物品闸是
 * {@code itemFromBlockInventory(level, pos, 0).copy().getItem()}
 * 严格等于 {@code MianbaosModernwarfareModItems.ROCKETS} 或 {@code ROCKETS_VISUAL_GUIDED}，
 * 两个都不是就 {@code if_acmpne} 跳到方法末尾 —— 深弹因此"装得进、打不出"。</p>
 *
 * <p>描述符按上面那个写死（只写方法名在重载时会因"命中 &gt;1"被 Mixin 静默跳过）。</p>
 *
 * <h2>做法</h2>
 *
 * <p><b>HEAD + 独立分支</b>：槽 0 是深弹时由 {@link RocketDepthChargeFire} 在同一出膛点、同一朝向
 * 放出本模组自己的实体，扣槽 1 发、同步 {@code rockets} 计数、补发射音，然后 {@code ci.cancel()}；
 * <b>槽 0 是别的弹种时立刻返回</b>，上游的共用闸门（物品比较、粒子、音效、扣数、spawn）
 * 一个都没改。</p>
 *
 * <p>客户端不拦：上游的客户端分支只放一声发射音，拦掉会变成没声音。</p>
 */
@Mixin(targets = "net.mcreator.myfirstmod.procedures.MediumrocketpodgoProcedure")
public abstract class MediumRocketDepthChargeFireMixin {

    @Inject(
            method = "execute(Lnet/minecraft/world/level/LevelAccessor;DDDLnet/minecraft/world/level/block/state/BlockState;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private static void firecontrolcompat$fireDepthCharge(
            LevelAccessor level, double x, double y, double z, BlockState state, CallbackInfo ci) {
        try {
            if (RocketDepthChargeFire.tryFire(level, x, y, z, state, "redstone")) {
                ci.cancel();
            }
        } catch (Throwable ignored) {
            // 打不出去就走上游：宁可打出一发面包学火箭弹，也不能什么都不发生
        }
    }
}

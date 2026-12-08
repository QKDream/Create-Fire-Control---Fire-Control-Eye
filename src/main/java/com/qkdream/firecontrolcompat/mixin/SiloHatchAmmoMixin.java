package com.qkdream.firecontrolcompat.mixin;

import com.qkdream.firecontrolcompat.SiloLaunch;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 让面包学的 silo 认得<b>本模组的重弹</b>已经装填 —— 只加这一种弹的判定。
 *
 * <h2>上游的判定（javap 实证）</h2>
 *
 * <pre>
 * GroundMissileLauncherSupport.hasLoadedMissile(BlockEntity be):
 *     return !ammo(be).isEmpty()
 *         || !be.getPersistentData().getString("CreateFireControlCruiseMissileType").isEmpty();
 * </pre>
 *
 * <p>换句话说它只认"面包学自己的巡航导弹（ammo 字符串 / 那个 tag）"，<b>不认我们的物品</b>。
 * 而 {@code GroundmissilelauncherheadBlockEntity#requestLaunch(Runnable)} 的闸门里就有它 ——
 * 不补这一条，我们的重弹永远拿不到"开仓盖 + 延迟"那套动画。</p>
 *
 * <h2>这里只做什么</h2>
 *
 * <p>上游返回 {@code false}、且容器里确实装着 {@code firecontrolcompat:heavy_air_defense_missile}
 * 时，返回 {@code true}。<b>上游返回 true 时一个字都不碰</b>，所以面包学自己的巡航导弹、
 * 以及它那个 tag 的语义完全没变。</p>
 *
 * <p>没有去写它的 {@code CreateFireControlCruiseMissileType} tag：那个字符串会被面包学自己的
 * 开火 procedure 拿去 {@code stackFor(type)} 找弹，写一个它不认识的类型有让<b>它</b>打空的风险。
 * 用一条只在"我们的弹"上生效的返回值分支，风险面最小。</p>
 */
@Mixin(targets = "net.mcreator.myfirstmod.procedures.GroundMissileLauncherSupport")
public abstract class SiloHatchAmmoMixin {

    @Inject(method = "hasLoadedMissile", at = @At("RETURN"), cancellable = true, require = 0)
    private static void firecontrolcompat$acceptHeavyMissile(BlockEntity blockEntity,
            CallbackInfoReturnable<Boolean> cir) {
        try {
            if (Boolean.TRUE.equals(cir.getReturnValue())) {
                return;
            }
            if (SiloLaunch.holdsLaunchable(blockEntity)) {
                cir.setReturnValue(Boolean.TRUE);
            }
        } catch (Throwable ignored) {
            // 补不上就保持上游答案
        }
    }
}

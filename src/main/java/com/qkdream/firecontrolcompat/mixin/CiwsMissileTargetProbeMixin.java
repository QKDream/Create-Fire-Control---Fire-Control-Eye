package com.qkdream.firecontrolcompat.mixin;

import net.mcreator.myfirstmod.procedures.CIWSmissile_targetProcedure;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 只读探针：CIWSmissile 的选目标入口（见 {@code esm/CiwsProbe}）。 */
@Mixin(CIWSmissile_targetProcedure.class)
public abstract class CiwsMissileTargetProbeMixin {

    static {
        // 同 aa-gate：并进目标类 ⇒ 打印即"目标 procedure 被加载"。
        try {
            System.out.println("ciws-probe: ready proc=CIWSmissile");
        } catch (Throwable ignored) {
            // 早期日志失败不影响加载
        }
    }

    @Inject(method = "execute", at = @At("HEAD"), require = 0)
    private static void firecontrolcompat$probe(LevelAccessor level, double x, double y, double z,
            Entity shooter, CallbackInfoReturnable<Boolean> cir) {
        com.qkdream.firecontrolcompat.esm.CiwsProbe.probe("CIWSmissile", level, x, y, z, shooter);
    }
}
package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.CannonMountCompat;
import com.qkdream.firecontrolcompat.RocketDepthChargeFire;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 火控学"火炮底座开火"入口上的深弹分支。
 *
 * <h2>为什么必须在这里补（字节码定位）</h2>
 *
 * <p>火控开一门 {@code CANNON_MOUNT} 不是调用哪个方法，而是<b>往方块的布尔属性上写一个虚拟开火
 * 信号</b>。3 参重载 {@code applyVirtualFireSignal(BlockEntity, boolean, int)} 的第一条指令就是</p>
 *
 * <pre>readBooleanProperty(blockEntity.getBlockState(), "fire_powered")</pre>
 *
 * <p>真火炮方块有 {@code fire_powered}，<b>面包学的 {@code mediumrocketslauncher} /
 * {@code mediumrocketpod*} 只有 {@code facing}</b> —— 属性读出来是 {@code null}，信号被丢掉。
 * 于是"绑成火炮底座的火箭炮在火控面板上按开火"的结果是一片寂静。这就是"无法发射"的机制级原因。</p>
 *
 * <h2>两个重载都要挂</h2>
 *
 * <p>2 参 {@code (BlockEntity,Z)Z} 只是把 15 当 tick 数转给 3 参；而 {@code onServerTickPost}
 * 里<b>直接调 3 参</b>（javap：偏移 226 处 {@code invokestatic applyVirtualFireSignal:(…;ZI)Z}）。
 * 只挂 2 参会漏掉每一 tick 的主路径，所以两个重载各一条 HEAD。</p>
 *
 * <h2>为什么写死完整描述符</h2>
 *
 * <p>{@code applyVirtualFireSignal} 在这个类里<b>确实有两个重载</b>（本项目审计脚本实测
 * {@code RESOLVED(2)}）。只写方法名会因"命中 &gt;1"被 Mixin 静默跳过 —— 这个坑本项目已经踩过
 * （见 {@code MediumRocketDepthChargeLoadMixin} 的注释）。</p>
 */
@Mixin(CannonMountCompat.class)
public abstract class CannonMountVirtualFireDepthChargeMixin {

    /** 3 参重载：{@code onServerTickPost} 每 tick 走的就是这条。 */
    @Inject(
            method = "applyVirtualFireSignal(Lnet/minecraft/world/level/block/entity/BlockEntity;ZI)Z",
            at = @At("HEAD"),
            require = 0)
    private static void firecontrolcompat$virtualFireDepthChargePower(
            BlockEntity blockEntity, boolean fire, int power, CallbackInfoReturnable<Boolean> cir) {
        firecontrolcompat$fire(blockEntity, fire);
    }

    /** 2 参重载：其它调用点（javap 偏移 164 / 177）走这条。 */
    @Inject(
            method = "applyVirtualFireSignal(Lnet/minecraft/world/level/block/entity/BlockEntity;Z)Z",
            at = @At("HEAD"),
            require = 0)
    private static void firecontrolcompat$virtualFireDepthCharge(
            BlockEntity blockEntity, boolean fire, CallbackInfoReturnable<Boolean> cir) {
        firecontrolcompat$fire(blockEntity, fire);
    }

    private static void firecontrolcompat$fire(BlockEntity blockEntity, boolean fire) {
        try {
            if (!fire || blockEntity == null || blockEntity.getLevel() == null) {
                return;
            }
            // 返回值故意不看：上游就算"没找到 fire_powered"（false）也已经打出去了。
            // 冷却闸（10 tick/方块）在 RocketDepthChargeFire 里，两个重载同时命中也不会双发。
            RocketDepthChargeFire.tryFire(blockEntity.getLevel(), blockEntity.getBlockPos(),
                    "firecontrol-virtual");
        } catch (Throwable ignored) {
            // 打不出去就让上游原样跑
        }
    }
}

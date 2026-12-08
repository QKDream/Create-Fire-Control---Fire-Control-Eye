package com.qkdream.firecontrolcompat.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.qkdream.firecontrolcompat.client.SiloMissileRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 在<b>原方块实体渲染器画完之后</b>追加绘制 silo 里那发重弹 —— 不注册、不替换。
 *
 * <h2>为什么不在 {@code RegisterRenderers} 里注册</h2>
 *
 * <p>上一版用 {@code registerBlockEntityRenderer(type, ourProvider)} 注册自己的 BER，那是
 * <b>替换</b>语义：面包学自己的 silo 模型、以及里面那几发巡航导弹全部不再绘制。
 * 这是用户报的回归。</p>
 *
 * <p>{@code BlockEntityRenderDispatcher#render(E, float, PoseStack, MultiBufferSource)} 是
 * "把一个方块实体画一遍"的唯一入口，且是每次绘制都会被调用的。在这个方法的 <b>RETURN</b> 处动手，
 * 前一句就是原渲染器（先查表、取不到就跳过），所以：</p>
 *
 * <ul>
 *   <li><b>面包学的模型与巡航导弹一定已经画过</b> —— 我们只是往上再叠一层；</li>
 *   <li>不需要反射去偷原 provider，也不受两个 mod 的注册顺序影响；</li>
 *   <li>面包学缺席时这个注入照样安全（它只对 silo 坐标做一次容器检查）。</li>
 * </ul>
 *
 * <p>描述符写死（{@code render} 是泛型方法，擦除后参数就是这四样），避免只有方法名时命中不确定。</p>
 */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class SiloMissileChainMixin {

    @Inject(
            method = "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("RETURN"),
            require = 0)
    private void firecontrolcompat$appendSiloMissile(BlockEntity blockEntity, float partialTick,
            PoseStack poseStack, MultiBufferSource bufferSource, CallbackInfo ci) {
        try {
            SiloMissileRenderer.drawAfterOriginal(blockEntity, partialTick, poseStack, bufferSource);
        } catch (Throwable ignored) {
            // 叠一层画不出来，绝不能影响原渲染器已经画好的东西
        }
    }
}

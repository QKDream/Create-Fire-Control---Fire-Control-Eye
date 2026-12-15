package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.vestalihy.item.PhotoreceiverItem;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 光电接收器（Vestalihy Photoreceiver）可以右键绑定到火控计算机。
 *
 * <p>原本它只认 Vestalihy 的瞄准/光电方块（{@code AimingBlock / OpticsModuleBlock /
 * CommanderScopeBlock}），这里在它的 {@code useOn} 最前面补一条：点的是火控计算机时，
 * 把 {@code scope_pos} 写进物品 NBT（复用 Vestalihy 自己的 {@code setScopePos}），
 * 9M119 发射后就能按这个位置找到火控计算机并按它的瞄准线飞。</p>
 */
@Mixin(PhotoreceiverItem.class)
public abstract class PhotoreceiverBindMixin {

    @Inject(method = "useOn(Lnet/minecraft/world/item/context/UseOnContext;)Lnet/minecraft/world/InteractionResult;",
            at = @At("HEAD"), cancellable = true)
    private void firecontrolcompat$bindController(UseOnContext context,
            CallbackInfoReturnable<InteractionResult> cir) {
        try {
            Level level = context.getLevel();
            BlockPos pos = context.getClickedPos();
            if (level == null || pos == null) {
                return;
            }
            if (!(level.getBlockEntity(pos) instanceof StabilizerControllerBlockEntity controller)) {
                return;
            }
            ItemStack stack = context.getItemInHand();
            PhotoreceiverItem.setScopePos(stack, pos.immutable());
            boolean ok = pos.equals(PhotoreceiverItem.getScopePos(stack));
            FireControlCompat.LOGGER.info("firecontrol-bound: receiver={} controller={} ok={}",
                    pos.toShortString(), controller.getBlockPos().toShortString(), ok);
            if (context.getPlayer() != null && !level.isClientSide) {
                context.getPlayer().displayClientMessage(
                        Component.literal("光电接收器已绑定到火控计算机"), true);
            }
            cir.setReturnValue(InteractionResult.sidedSuccess(level.isClientSide));
        } catch (Throwable ignored) {
            // 失败就交回 Vestalihy 原逻辑
        }
    }
}

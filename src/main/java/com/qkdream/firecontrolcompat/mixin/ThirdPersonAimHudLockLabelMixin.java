package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.client.ClientAimState;
import com.hooya.stabilizedturret.client.ThirdPersonAimHudRenderer;
import com.qkdream.firecontrolcompat.client.LeadArrowRenderer;
import com.qkdream.firecontrolcompat.client.LockFrameHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the lead indicator at the centre of the optical lock box.
 *
 * <p>Fire control 0.9.3 draws the optical lock through a package private frame class instead of the
 * old corner and connected squares, so the box is left entirely to the pack and this hook only adds
 * the arrow: the optical lock's point is projected with the pack's own projection and the arrow is
 * drawn there. The target category is drawn by the radar HUD alone, so an optical lock and a radar
 * lock never stack two labels.</p>
 */
@Mixin(ThirdPersonAimHudRenderer.class)
public abstract class ThirdPersonAimHudLockLabelMixin {

    /** 同上：第三人称瞄准 HUD 的入口探针。 */
    @Inject(
            method = "render(Lnet/neoforged/neoforge/client/event/RenderGuiEvent$Post;)V",
            at = @At("HEAD"),
            require = 0
    )
    private static void firecontrolcompat$opticalHudProbe(
            net.neoforged.neoforge.client.event.RenderGuiEvent.Post event, CallbackInfo ci) {
        try {
            net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
            if (minecraft != null && minecraft.level != null
                    && minecraft.level.getGameTime() % 100L == 0L) {
                com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                        "lock frame: hook=optical-render hit=true");
            }
        } catch (Throwable ignored) {
            // 一行判据不值得打断 HUD
        }
    }

    /**
     * 判据（1.80）：进入瞄准界面即打，说明这一层在跑、且框由上游画。
     *
     * <p>我们自绘的橙色括号（{@code 0xFFFFB300}）+ 白十字已在 1.80 删除；上游的框来自
     * {@code TargetLockFrame}（贴图 + 绿色线 0x0000FF00），所以"橙色框"只可能来自旧版客户端。</p>
     */
    @Inject(method = "renderOpticalMarkers", at = @At("HEAD"), require = 0)
    private static void firecontrolcompat$opticalFrameProbe(
            net.minecraft.client.gui.GuiGraphics graphics,
            net.minecraft.client.Minecraft minecraft,
            int mouseX,
            int mouseY,
            float partialTick,
            int width,
            int height,
            org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        try {
            if (minecraft != null && minecraft.level != null
                    && minecraft.level.getGameTime() % 100L == 0L) {
                com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                        "lock frame: hook=renderOpticalMarkers hit=true upstream-drawn=true ours=false");
            }
        } catch (Throwable ignored) {
            // 一行判据不值得打断 HUD
        }
    }

    @Inject(method = "renderOpticalMarkers", at = @At("TAIL"), require = 0)
    private static void firecontrolcompat$drawLeadAtLock(
            GuiGraphics graphics, Minecraft minecraft, int mouseX, int mouseY, float partialTick,
            int width, int height, CallbackInfo ci) {
        try {
            if (!ClientAimState.isOpticalLockActive()) {
                return;
            }
            int[] point = new int[2];
            if (!LockFrameHud.projectOpticalLock(minecraft, point)) {
                return;
            }
            Vec3 aim = ClientAimState.getOpticalLockDisplayPoint(1.0F);
            if (aim == null) {
                return;
            }
            Vec3 velocity = LeadArrowRenderer.velocityFor(aim);
            if (velocity == null) {
                return;
            }
            LeadArrowRenderer.draw(graphics, point[0], point[1], minecraft,
                    minecraft.getTimer().getGameTimeDeltaTicks(), aim, velocity);
        } catch (Throwable ignored) {
            // A missing lead must never take the HUD down.
        }
    }
}

package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.MianbaoOpticalMissileHandler;
import com.qkdream.firecontrolcompat.IrAtgm;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Puts this mod's television round on 火控's own television input wire.
 *
 * <h2>Why this exact method</h2>
 *
 * <p>The television mode of the infrared anti-tank round is the same mode 面包学 flies its
 * visual-guided rounds in, and the whole of that mode already exists in 火控:</p>
 *
 * <ol>
 *   <li>the server sends {@code TelevisionGuidanceStatePayload(active, missileId, ticks)} and the
 *       client puts its camera on that entity ({@code ClientTelevisionGuidanceState.accept});</li>
 *   <li>while the session is live the client cancels the player's own turn
 *       ({@code EntityTurnMixin} on {@code Entity#turn}) and feeds the mouse delta into
 *       {@code ClientTelevisionGuidanceState.turn}, which turns it into a <b>direction</b>;</li>
 *   <li>that direction goes back on {@code TelevisionGuidanceInputPayload} at most every five
 *       ticks, and lands - on the server - in the one method below.</li>
 * </ol>
 *
 * <p>So the camera, the mouse handling, the HUD frame, the packet and its rate limit are all the
 * pack's, and the only thing this mod has to do is answer for the direction when the missile it is
 * flying is one of ours. That is what this hook does: if the player is flying an infrared anti-tank
 * round in television mode the packet is consumed here; otherwise the pack's own handling is left
 * alone, which keeps its optical missile working exactly as before.</p>
 *
 * <p>{@code require = 0} on purpose: the pack has moved this class once already (the {@code
 * MianbaoOpticalMissileHandler} of 0.9.4 hands the direction to the same method, but a future pack
 * may not), and a missed hook must cost the steering and nothing else.</p>
 */
@Mixin(MianbaoOpticalMissileHandler.class)
public abstract class MianbaoOpticalTvInputMixin {

    @Inject(
            method = "acceptGuidanceDirection(Lnet/minecraft/server/level/ServerPlayer;"
                    + "Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void firecontrolcompat$tvSteer(ServerPlayer player, Vec3 direction,
            CallbackInfo ci) {
        try {
            if (IrAtgm.acceptTvDirection(player, direction)) {
                ci.cancel();
            }
        } catch (Throwable ignored) {
            // An unreadable steer must never cost the pack its own guidance.
        }
    }

    /**
     * 让火控学的"进入/退出电视制导视角"（输入动作 13）也认本模组的电视弹。
     *
     * <h2>1.80 第二次"TV 没生效"的根因</h2>
     *
     * <p>玩家按的切换键不是我们的键，是火控学自己的动作 13，落到
     * {@code toggleView(player, controller)}。它只在 {@code MianbaoOpticalMissileHandler.ACTIVE}
     * 这张表里找"这一发是谁"，而进表的准入条件是 javap 出来的两道硬条件：弹必须是<b>面包学的机载
     * 光学制导弹</b>（{@code MianbaoAircraftCompat.typeOf → isOpticalGuided}），并且必须<b>经由
     * 机载挂架发射</b>（{@code ControllerTracker.findMianbaoAircraftLaunch} 非空）。反坦克发射器
     * 打出去的本模组弹两条都不满足 ⇒ 它打印「当前没有可操控的光学制导导弹」，并把已经打开的视角
     * 关掉 —— 这也是"发了包也没用"的原因。</p>
     *
     * <p>所以这里在入口补一句：<b>它自己找得到光学弹时一概不动</b>；只有它找不到、而这个玩家确实
     * 有一条本模组的电视会话时，才由 {@link IrAtgm#toggleTvView} 发包并取消它那句提示。相机、
     * 鼠标、方向回传、HUD 仍然是火控学那一套。</p>
     */
    @Inject(method = "toggleView", at = @At("HEAD"), cancellable = true, require = 0)
    private static void firecontrolcompat$tvToggle(
            ServerPlayer player,
            com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity controller,
            CallbackInfo ci
    ) {
        if (player == null) {
            return;
        }
        try {
            // 证据行 ②：这一行出现 = 注入确实挂在 toggleView 上（javap 核过的描述符是
            // (ServerPlayer;StabilizerControllerBlockEntity;)V）；ours= 我们有没有这条会话，
            // theirs= 包体自己有没有光学弹。
            boolean ours = IrAtgm.hasTvSession(player);
            boolean theirs = MianbaoOpticalMissileHandler.hasActiveMissile(controller);
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "ir-atgm tv: toggle-in player={} ours={} theirs={}",
                    player.getUUID(), ours, theirs);
            // 包体自己的光学弹优先：它认得这一发时，整条路径保持原样。
            if (theirs) {
                return;
            }
            if (IrAtgm.toggleTvView(player)) {
                ci.cancel();
            }
        } catch (Throwable ignored) {
            // 一次按键不能把服务端 tick 带下去；失败就让包体按它自己的逻辑报"没有可操控的…"
        }
    }
}

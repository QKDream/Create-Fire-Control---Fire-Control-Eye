package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.client.ClientRadarState;
import com.hooya.stabilizedturret.content.controller.AircraftRadarMode;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.RadarPowerState;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 机载雷达关掉时，把<b>雷达显示区整块</b>不画。
 *
 * <h2>上一版错在哪</h2>
 *
 * <p>上一版只把接触表清空，于是面板还在：一张空网格 + 量程环 + 扫描区，玩家看到的是一台
 * "看起来在扫、但什么都没有"的雷达 —— 他要的是"雷达关了"。</p>
 *
 * <h2>1.0.5 之后挂在哪</h2>
 *
 * <p>火控 1.0.5 把机载雷达屏从 {@code RadarHudRenderer.drawTwsPanel} 整体搬进了
 * {@link AircraftRadarHud}：面板的实时绘制入口是包内的
 * <p>1.0.5 之后挂在哪：火控 1.0.5 把机载雷达屏从 {@code RadarHudRenderer.drawTwsPanel} 整体搬进了
 * {@code AircraftRadarHud}，而那个类是<b>包私有</b>的（javap: {@code final class}，没有 public），
 * 所以这里用 {@code targets = "…AircraftRadarHud"} 的字符串目标来 mixin；handler 的参数类型
 * 全部是公开类型（{@link RenderGuiEvent.Post}、{@link Minecraft}、
 * {@link AircraftRadarMode}、{@link ClientRadarState.Contact}），描述符照样对得上。</p>
 *
 * <p>实时绘制入口是包内的 {@code renderLive(RenderGuiEvent.Post, Minecraft, float,
 * AircraftRadarMode, ClientRadarState.Contact)}（javap 实证），取消它 = 面板 / 扫描区 /
 * 接触网格 / 量程环整块消失，而 RWR 圆盘（{@code RadarHudRenderer.renderRwr}）、飞行读数
 * （{@code renderAircraftFlightInfo}）、武器 HUD 都不在这个方法里，照旧。</p>
 *
 * <p>"RADAR OFF" 那一行由本模组的 {@code RadarPowerClient} 画在屏幕中央偏下，正好占住原先面板的位置。</p>
 *
 * <p>地面计算机不受影响：那条路径走 {@code RadarHudRenderer.renderRadarScope}，而我们的开关在地面侧
 * 本来就让 {@code isRadarActive()} 答假、会话包发 {@code inactive}，整屏自己就不画。</p>
 */
@Mixin(targets = "com.hooya.stabilizedturret.client.AircraftRadarHud")
public abstract class AircraftRadarOffHudMixin {

    @Inject(method = "renderLive", at = @At("HEAD"), cancellable = true, require = 0)
    private static void firecontrolcompat$hideRadarPanelWhenOff(
            RenderGuiEvent.Post event,
            Minecraft minecraft,
            float partialTick,
            AircraftRadarMode mode,
            ClientRadarState.Contact selected,
            CallbackInfo ci) {
        if (event == null || event.getGuiGraphics() == null) {
            return;
        }
        try {
            if (!RadarPowerState.isOff()) {
                return;
            }
            ci.cancel();
            firecontrolcompat$reportHidden(minecraft);
        } catch (Throwable ignored) {
            // 一次读数失败就当雷达开着：宁可多画一块面板，也不要让 HUD 自己消失
        }
    }

    /** 40 tick 一行的证据：面板确实是被我们掐掉的，而不是根本没画。 */
    private static void firecontrolcompat$reportHidden(Minecraft minecraft) {
        try {
            if (minecraft == null || minecraft.level == null) {
                return;
            }
            long now = minecraft.level.getGameTime();
            if (lastHiddenAt != 0L && now - lastHiddenAt < 40L) {
                return;
            }
            lastHiddenAt = now;
            FireControlCompat.LOGGER.info(
                    "radar hud: panel=hidden reason=radar-off aircraft=true rwr=kept weapons=kept");
        } catch (Throwable ignored) {
            // 一行证据不值得打断一帧
        }
    }

    private static long lastHiddenAt;
}

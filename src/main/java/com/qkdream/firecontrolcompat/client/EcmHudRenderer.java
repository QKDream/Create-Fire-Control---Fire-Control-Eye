package com.qkdream.firecontrolcompat.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * 机载雷达 ECM 模式在雷达 HUD 上的那一行状态字。
 *
 * <p><b>绿框不在这里。</b>上一版把绿框画在 TWS 面板的接触网格里（横向按方位角、纵向按距离），
 * 那是"雷达屏上有个框"，而玩家要的是"世界里那部照我的雷达被圈出来了" —— 和锁定框同一种
 * 表达。框现在由 {@link EcmWorldFrame} 按源的物理包围盒投影到屏幕上画，跟着视角和距离走。</p>
 *
 * <p>留在这里的是面板下沿的 {@code ESM: ON/OFF}：面板收起时不画，所以一行会跟着面板出现和
 * 消失，也不会出现"框还在、面板没了"那种前后不一致。</p>
 */
public final class EcmHudRenderer {

    /** 验收点名的绿：0xFF00FF00。 */
    private static final int ECM_GREEN = 0xFF00FF00;

    /** ECM 关掉时状态行用灰，让「关」在 HUD 上也一眼看得出来。 */
    private static final int ECM_OFF_GREY = 0xFF9A9A9A;

    /*
     * 面板内绘图区的四条边：fire control 的 drawTwsPanel 用 57/420 与 71/426 的固定比例切开
     * 474x450 的面板，这里照抄同一组数，状态行才落在它自己的那一行上。
     */
    private static final float PLOT_LEFT = 57.0F / 474.0F;
    private static final float PLOT_BOTTOM = 426.0F / 450.0F;

    private EcmHudRenderer() {
    }

    /**
     * 画一帧 ECM 状态行；由 {@code EcmHudMixin} 在 TWS 面板 TAIL 处调用。
     *
     * @param panelX 面板左上角
     * @param panelY 面板左上角
     * @param width  面板宽（fire control 自己算好的那一份）
     * @param height 面板高
     */
    public static void draw(GuiGraphics graphics, Minecraft minecraft, int panelX, int panelY, int width, int height) {
        int plotLeft = panelX + Math.round(width * PLOT_LEFT);
        int plotBottom = panelY + Math.round(height * PLOT_BOTTOM);
        drawStatus(graphics, minecraft, plotLeft, plotBottom, panelY + height);
    }

    /**
     * 正在被照：满亮绿；淡出中：绿色按剩余 tick 线性降 alpha，到 hold 尽头为 0。
     *
     * <p>世界空间的框（{@link EcmWorldFrame}）也读这一份，两个位置上的绿框不会各淡各的。</p>
     */
    public static int colourFor(int ageTicks) {
        if (EcmState.fresh(ageTicks)) {
            return ECM_GREEN;
        }
        int span = Math.max(1, EcmState.ECM_HOLD_TICKS - EcmState.ECM_FRESH_TICKS);
        double remaining = (double) (EcmState.ECM_HOLD_TICKS - ageTicks) / (double) span;
        int alpha = Mth.clamp((int) Math.round(255.0 * remaining), 0, 255);
        return alpha << 24 | (ECM_GREEN & 0xFFFFFF);
    }

    /**
     * 把 ESM 状态行画在屏幕中央偏下（1.0.5 之后的入口）。
     *
     * <p>火控 1.0.5 把机载雷达面板从 {@code RadarHudRenderer.drawTwsPanel} 搬进
     * {@code AircraftRadarHud}，面板矩形成了包私有 {@code Placement} 的局部量，外部再也拿不到
     * "面板左下角 + 面板底边"这两个数。为了不再挂钩面板几何（每次上游改版都要重算），
     * 状态行改成<b>固定屏幕位置</b>：与 {@code RADAR OFF}、数据链状态行同一区域，各占一行。</p>
     */
    public static void drawCentred(GuiGraphics graphics, Minecraft minecraft) {
        // 1.80 第三轮：可见性只看"有没有绑吊舱"，不看 ECM 此刻是开还是关。
        // 之前把 "idle" 也当成"没绑"，于是吊舱绑好、但没在干扰时整行消失 —— 玩家说的
        // "没法持续显示"就是这一条。开/关两种文字都由 drawStatus 写，所以一行一直在。
        try {
            String mode = ClientEsmState.mode();
            boolean bound = mode != null && !"nojammer".equals(mode);
            boolean on = EcmState.enabled();
            if (minecraft != null && minecraft.level != null
                    && minecraft.level.getGameTime() % 200L == 0L) {
                com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                        "ecm: hud visible={} reason={} jammer={} state={}", bound,
                        bound ? "bound" : "no-jammer", mode == null ? "-" : mode,
                        on ? "on" : "off");
            }
            if (!bound) {
                return;
            }
        } catch (Throwable ignored) {
            // 判据失败也照常决定是否绘制
        }
        if (graphics == null || minecraft == null) {
            return;
        }
        int x = graphics.guiWidth() / 2 - 40;
        int row = graphics.guiHeight() / 2 + 70;
        drawStatus(graphics, minecraft, x, row, row + 12);
    }

    /** 面板下沿的 ESM: ON/OFF；关掉时也写着，玩家才知道为什么没有绿框。 */
    private static void drawStatus(GuiGraphics graphics, Minecraft minecraft, int x, int plotBottom, int panelBottom) {
        boolean on = EcmState.enabled();
        int y = Math.min(plotBottom + 3, panelBottom - 9);
        // 状态行优先：只要 ESM 有进行中的模式（barrage / deceive / suppress），即使 ECM 开关是 OFF
        // 也要把它显示出来 —— 否则玩家按了全屏阻塞，屏上却还是 "ESM: OFF"。
        String mode = ClientEsmState.mode();
        boolean esmActive = "barrage".equals(mode) || "deceive".equals(mode)
                || "suppress".equals(mode);
        if (!on && !esmActive) {
            graphics.drawString(minecraft.font, "ESM: OFF", x, y, ECM_OFF_GREY, false);
            return;
        }
        if ("nojammer".equals(mode)) {
            graphics.drawString(minecraft.font, "ESM: NO JAMMER", x, y, ECM_OFF_GREY, false);
            return;
        }
        StringBuilder line = new StringBuilder("ESM: ");
        line.append(mode);
        int remain = ClientEsmState.remainSeconds();
        if (remain > 0) {
            line.append(' ').append(remain).append('s');
        }
        int cooldown = ClientEsmState.cooldownSeconds();
        if (cooldown > 0) {
            line.append(" cd ").append(cooldown).append('s');
        }
        if ("suppress".equals(mode) && ClientEsmState.target() != null
                && ClientEsmState.target() != net.minecraft.core.BlockPos.ZERO) {
            line.append(" -> ").append(ClientEsmState.target().toShortString());
        }
        graphics.drawString(minecraft.font, line.toString(), x, y, ECM_GREEN, false);
    }
}

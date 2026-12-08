package com.qkdream.firecontrolcompat.client;

import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.network.DatalinkCandidatePayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * 右上角的「数据链节点」候选列表 —— 面板开着也看得见。
 *
 * <h2>为什么需要它</h2>
 *
 * <p>普通扳手右键连接显示器时，上游会打开显示器面板（我们不 cancel）；候选框画在<b>世界层</b>
 * （{@code BindingCandidateHighlighter}），被面板一盖就看不见了。潜行+右键才会取消面板、
 * 只剩世界层画框。玩家要的是"面板开着的时候，屏幕角落也能列出节点"。</p>
 *
 * <p>做法：服务器在 {@code DatalinkBinding.sendDisplayCandidates} 里额外发一份
 * {@link DatalinkCandidatePayload}（只有我们的节点，带距离与频段），这里收进静态表，
 * 两条渲染路径画同一份数据：</p>
 *
 * <ul>
 *   <li>{@link RegisterGuiLayersEvent#registerAboveAll} —— {@code DatalinkCandidateLayer}
 *       （MOD 总线；1.21.1 的 GUI 层 API 叫 "layers"，不是 "overlays"）；</li>
 *   <li>{@link ScreenEvent.Render.Post} —— {@code DatalinkHud}（GAME 总线）里补一次，
 *       这一条保证"面板 + 右上角列表"同时出现。</li>
 * </ul>
 *
 * <p>只画文字，不注册/替换任何渲染器；列表 10 秒没有刷新就自动清掉，避免残留。</p>
 */
public final class DatalinkCandidateHud {

    /** 最多列几行（用户要求 6 行）。 */
    public static final int MAX_LINES = 6;

    /** 多少个界面像素一行。 */
    private static final int LINE_HEIGHT = 10;

    /** 列表多久没刷新就丢掉（毫秒）。 */
    private static final long TTL_MS = 10_000L;

    /** 右上角留白。 */
    private static final int MARGIN = 6;

    private static final int COLOUR_TITLE = 0xFFE8C22A;
    private static final int COLOUR_LINE = 0xFFFFFFFF;

    private static volatile List<DatalinkCandidatePayload.Node> nodes = List.of();
    private static volatile long updatedAt;

    private DatalinkCandidateHud() {
    }

    /** 服务器发来的候选表（只含我们的节点）。 */
    public static void accept(List<DatalinkCandidatePayload.Node> incoming) {
        List<DatalinkCandidatePayload.Node> copy =
                incoming == null ? List.of() : new ArrayList<>(incoming);
        copy.sort((left, right) -> Integer.compare(
                left == null ? Integer.MAX_VALUE : left.distance(),
                right == null ? Integer.MAX_VALUE : right.distance()));
        nodes = copy;
        updatedAt = System.currentTimeMillis();
        Minecraft minecraft = Minecraft.getInstance();
        FireControlCompat.LOGGER.info("binding hud: client accept shown={} panel={} source=payload",
                shown(), minecraft != null && minecraft.screen != null);
    }

    /** 当前该画几行。 */
    public static int shown() {
        return Math.min(nodes.size(), MAX_LINES);
    }

    private static boolean fresh() {
        return System.currentTimeMillis() - updatedAt <= TTL_MS;
    }

    /** 画右上角那份列表（没有可画的就什么都不做）。 */
    public static void draw(GuiGraphics graphics) {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (graphics == null || minecraft == null || minecraft.level == null
                    || minecraft.player == null || minecraft.options.hideGui) {
                return;
            }
            int shown = shown();
            if (!fresh() || shown <= 0) {
                return;
            }
            int right = graphics.guiWidth() - MARGIN;
            Component title = Component.translatable("hud.firecontrolcompat.datalink_candidates.title");
            graphics.drawString(minecraft.font, title, right - minecraft.font.width(title), MARGIN,
                    COLOUR_TITLE, true);
            for (int index = 0; index < shown; index++) {
                DatalinkCandidatePayload.Node node = nodes.get(index);
                if (node == null) {
                    continue;
                }
                Component line = Component.translatable("hud.firecontrolcompat.datalink_candidates.line",
                        index + 1, node.distance(), node.frequency());
                int y = MARGIN + LINE_HEIGHT * (index + 1);
                graphics.drawString(minecraft.font, line, right - minecraft.font.width(line), y,
                        COLOUR_LINE, true);
            }
        } catch (Throwable ignored) {
            // 一行提示不能把一帧带下去
        }
    }
}

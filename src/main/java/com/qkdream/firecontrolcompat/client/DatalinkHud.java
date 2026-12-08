package com.qkdream.firecontrolcompat.client;

import com.hooya.stabilizedturret.client.ClientAimState;
import com.hooya.stabilizedturret.client.ClientRadarState;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.RadarPowerState;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * 数据链的两件屏幕表现：<b>共享接触的虚线框</b> 与 <b>{@code DATALINK: …} 那一行</b>。
 *
 * <h2>虚线框为什么是"叠加"而不是"取消原绘制再自己画"</h2>
 *
 * <p>接触框是火控学自己的 {@code TargetLockFrame.renderRadarContact} 在它自己的循环里画的，那个
 * 循环没有"每个接触之后"的注入点（方法内部只有一个 blit）；要"取消再重画"就得把整个循环复制
 * 一遍，那等于替它维护一份接触绘制逻辑，包体一改就错。所以这里选<b>叠加</b>：原框照旧，我们在
 * 共享接触的<b>同一个投影点</b>上再套一圈虚线。代价是共享接触会多一圈线（正好就是"这是共享来的"
 * 这个信号），好处是原框永不丢失、包体改了也不受影响。</p>
 *
 * <h2>状态行放在哪</h2>
 *
 * <p>与 {@code RADAR OFF}、{@code ESM: ON} 同一区域（屏幕中央偏下），但各占一行、互不遮挡：
 * {@code RADAR OFF} 在 +46 px，数据链那一行在 +58 px。只有"坐在绑定计算机操作席上"时才画。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID, value = Dist.CLIENT)
public final class DatalinkHud {

    /**
     * 原生锁定/接触框的贴图单位：{@code TargetLockFrame.renderRadarContact} 里是
     * {@code blit(radar_contact, -38, -38, 76, 76)}，再乘 {@code guiHeight / 1440}。
     * 虚线框就是按这同一个换换算出的边长画的，所以两者大小一致。
     */
    private static final float LOCK_SPRITE_UNITS = 76.0F;

    /** 贴图缩放基准高度（与包体 {@code scale(guiHeight / 1440)} 一致）。 */
    private static final float SPRITE_BASE_HEIGHT = 1440.0F;

    /** 虚线段长与间隔，像素。 */
    private static final int DASH = 3;

    /** 共享接触虚线框的颜色：与接触一致的琥珀色（不改变接触本身颜色的观感）。 */
    private static final int SHARED_COLOUR = 0xFFE8C22A;

    /** 状态行的三色。 */
    private static final int COLOUR_ON = 0xFF39C06A;
    private static final int COLOUR_JAMMED = 0xFFE04A3A;
    private static final int COLOUR_OFF = 0xFF9A9A9A;

    /** 状态行离屏幕中心的距离，像素（比 RADAR OFF 低一行）。 */
    private static final int LABEL_OFFSET = 58;

    private static long lastLogTick = -1L;

    private DatalinkHud() {
    }

    /**
     * 面板打开时补画右上角的「数据链节点」列表。
     *
     * <p>普通扳手右键显示器不 cancel，上游面板照开；候选框画在世界层，会被面板盖住。
     * GUI 层（{@code DatalinkCandidateLayer}）在界面打开时不一定画，所以这里用界面的
     * {@code Render.Post} 再补一次，保证"面板 + 右上角列表"同时出现。两条路径共用
     * {@link DatalinkCandidateHud#draw}，不会画两遍（同一帧同一位置，第二遍覆盖）。</p>
     */
    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Post event) {
        DatalinkCandidateHud.draw(event.getGuiGraphics());
    }

    @SubscribeEvent
    public static void render(RenderGuiEvent.Post event) {        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || minecraft.level == null || minecraft.player == null
                    || minecraft.options.hideGui || minecraft.screen != null) {
                return;
            }
            GuiGraphics graphics = event.getGuiGraphics();
            if (graphics == null) {
                return;
            }
            boolean seated = ClientAimState.isSeatedAtBoundController();
            if (seated) {
                drawSharedBoxes(graphics, minecraft);
                drawStateLine(graphics, minecraft);
            }
            drawEcmLockFrame(graphics, minecraft);
            drawPodSelectionBox(graphics, minecraft);
            drawEsmSeatHint(graphics, minecraft);
            log(minecraft);
        } catch (Throwable ignored) {
            // 一行提示不能把一帧带下去
        }
    }

    /** 每个共享接触一圈虚线框（叠加在包体自己画的那圈之外）。 */
    private static void drawSharedBoxes(GuiGraphics graphics, Minecraft minecraft) {
        if (ClientDatalinkState.sharedCount() <= 0) {
            return;
        }
        List<ClientRadarState.Contact> contacts = ClientRadarState.getContacts();
        if (contacts == null || contacts.isEmpty()) {
            return;
        }
        int guiWidth = graphics.guiWidth();
        int guiHeight = graphics.guiHeight();
        for (ClientRadarState.Contact contact : contacts) {
            try {
                if (contact == null || !ClientDatalinkState.isShared(contact.id())) {
                    continue;
                }
                int[] point = ScreenProjector.project(minecraft, contact.center(), guiWidth, guiHeight);
                if (point == null) {
                    continue;
                }
                // 与原生框同尺寸：边长 = 76 × guiHeight / 1440，框边就压在原生框的边上。
                int side = Math.max(2, Math.round(LOCK_SPRITE_UNITS * guiHeight / SPRITE_BASE_HEIGHT));
                int half = side / 2;
                dashedBox(graphics, point[0] - half, point[1] - half,
                        point[0] - half + side, point[1] - half + side, SHARED_COLOUR);
            } catch (Throwable ignored) {
                // 一条接触画不出来不影响别的
            }
        }
    }

    /**
     * ECM 当前锁定目标（{@code esm_target_select} 选中的那台雷达源）的<b>红/橙锁定框</b>。
     *
     * <p>与共享目标的琥珀虚线框区分：实线四角加粗 + 中央一个菱形，尺寸仍是
     * {@code 76 × guiHeight / 1440}（同一套换算，叠在同一位置）。只在
     * {@link ClientEsmState#target()} 有效且压制/选择模式时画。</p>
     */


    /** 有活动的干扰会话、但玩家不在被干扰的雷达席位上时，明确告诉他"坐上席才看得见"。 */
    private static void drawEsmSeatHint(GuiGraphics graphics, Minecraft minecraft) {
        try {
            String mode = ClientEsmState.mode();
            if (mode == null || "none".equals(mode) || "idle".equals(mode) || "nojammer".equals(mode)) {
                return;
            }
            if (ClientRadarState.isActive()) {
                return;
            }
            Component text = Component.translatable("message.firecontrolcompat.esm_no_seat");
            int width = minecraft.font.width(text);
            graphics.drawString(minecraft.font, text,
                    (graphics.guiWidth() - width) / 2,
                    graphics.guiHeight() - 64, 0xFFFFD24A, true);
        } catch (Throwable ignored) {
            // 提示失败不影响 HUD
        }
    }



    /** 青色（0xFF30D5C8）的"已选中计算机"框：实线 + 四角加粗，76×guiHeight/1440 与原生框同尺寸。 */
    private static void drawPodSelectionBox(GuiGraphics graphics, Minecraft minecraft) {
        try {
            net.minecraft.core.BlockPos selected = ClientPodSelection.pos();
            if (selected == null) {
                return;
            }
            long now = minecraft.level == null ? 0L : minecraft.level.getGameTime();
            if (!ClientPodSelection.visible(now)) {
                return;
            }
            int guiWidth = graphics.guiWidth();
            int guiHeight = graphics.guiHeight();
            int[] point = ScreenProjector.project(minecraft,
                    net.minecraft.world.phys.Vec3.atCenterOf(selected), guiWidth, guiHeight);
            if (point == null) {
                return;
            }
            int side = Math.max(8, Math.round(LOCK_SPRITE_UNITS * guiHeight / 1440.0F));
            int half = side / 2;
            int x0 = point[0] - half;
            int y0 = point[1] - half;
            int colour = 0xFF30D5C8;
            graphics.renderOutline(x0, y0, side, side, colour);
            int arm = Math.max(3, side / 5);
            int thick = 2;
            graphics.fill(x0, y0, x0 + arm, y0 + thick, colour);
            graphics.fill(x0, y0, x0 + thick, y0 + arm, colour);
            graphics.fill(x0 + side - arm, y0, x0 + side, y0 + thick, colour);
            graphics.fill(x0 + side - thick, y0, x0 + side, y0 + arm, colour);
            graphics.fill(x0, y0 + side - thick, x0 + arm, y0 + side, colour);
            graphics.fill(x0, y0 + side - arm, x0 + thick, y0 + side, colour);
            graphics.fill(x0 + side - arm, y0 + side - thick, x0 + side, y0 + side, colour);
            graphics.fill(x0 + side - thick, y0 + side - arm, x0 + side, y0 + side, colour);
        } catch (Throwable ignored) {
            // 画框失败不影响 HUD
        }
    }

    private static void drawEcmLockFrame(GuiGraphics graphics, Minecraft minecraft) {
        // TODO(disabled): 目标选择已停用，橙框一并停用（保留代码，便于恢复）。
        if (true) {
            return;
        }

        try {
            String mode = ClientEsmState.mode();
            net.minecraft.core.BlockPos target = ClientEsmState.target();
            boolean active = target != null && target != net.minecraft.core.BlockPos.ZERO
                    && ("suppress".equals(mode) || "select".equals(mode) || "deceive".equals(mode));
            if (active != lastLockActive || (active && !target.equals(lastLockTarget))) {
                lastLockActive = active;
                lastLockTarget = target;
                FireControlCompat.LOGGER.info("esm: lock-frame target={} active={}",
                        target == null ? "-" : target.toShortString(), active);
            }
            if (!active) {
                return;
            }
            int[] point = ScreenProjector.project(minecraft,
                    net.minecraft.world.phys.Vec3.atCenterOf(target),
                    graphics.guiWidth(), graphics.guiHeight());
            if (point == null) {
                return;
            }
            int side = Math.max(2, Math.round(LOCK_SPRITE_UNITS * graphics.guiHeight() / SPRITE_BASE_HEIGHT));
            int half = side / 2;
            int left = point[0] - half;
            int top = point[1] - half;
            int right = left + side;
            int bottom = top + side;
            // 实线整框 + 四角加粗
            graphics.fill(left, top, right + 1, top + 1, LOCK_FRAME_COLOUR);
            graphics.fill(left, bottom, right + 1, bottom + 1, LOCK_FRAME_COLOUR);
            graphics.fill(left, top, left + 1, bottom + 1, LOCK_FRAME_COLOUR);
            graphics.fill(right, top, right + 1, bottom + 1, LOCK_FRAME_COLOUR);
            int arm = Math.max(4, side / 3);
            graphics.fill(left, top, left + arm, top + 3, LOCK_FRAME_COLOUR);
            graphics.fill(right - arm + 1, top, right + 1, top + 3, LOCK_FRAME_COLOUR);
            graphics.fill(left, bottom - 2, left + arm, bottom + 1, LOCK_FRAME_COLOUR);
            graphics.fill(right - arm + 1, bottom - 2, right + 1, bottom + 1, LOCK_FRAME_COLOUR);
            // 中央菱形
            int cx = point[0];
            int cy = point[1];
            for (int step = 0; step <= 4; step++) {
                graphics.fill(cx - step, cy + step, cx + step + 1, cy + step + 1, LOCK_FRAME_COLOUR);
                graphics.fill(cx - step, cy - step, cx + step + 1, cy - step + 1, LOCK_FRAME_COLOUR);
            }
        } catch (Throwable ignored) {
            // 一帧画不出来不影响别的
        }
    }

    /** ECM 锁定框的颜色：红/橙，和绿框、琥珀共享框都分得开。 */
    private static final int LOCK_FRAME_COLOUR = 0xFFFF5A1F;

    private static boolean lastLockActive;
    private static net.minecraft.core.BlockPos lastLockTarget = net.minecraft.core.BlockPos.ZERO;

    /** 一个虚线方框：四边都是 3 px 段 + 3 px 间隙，线宽 1 px。 */
    private static void dashedBox(GuiGraphics graphics, int left, int top, int right, int bottom,
            int colour) {
        for (int x = left; x < right; x += DASH * 2) {
            int end = Math.min(x + DASH, right);
            graphics.fill(x, top, end, top + 1, colour);
            graphics.fill(x, bottom, end, bottom + 1, colour);
        }
        for (int y = top; y < bottom; y += DASH * 2) {
            int end = Math.min(y + DASH, bottom);
            graphics.fill(left, y, left + 1, end, colour);
            graphics.fill(right, y, right + 1, end, colour);
        }
    }

    /** {@code DATALINK: FREQ <n> / JAMMED / OFF}。 */
    private static void drawStateLine(GuiGraphics graphics, Minecraft minecraft) {
        String state = ClientDatalinkState.state();
        int frequency = ClientDatalinkState.frequency();
        Component text;
        int colour;
        if ("jammed".equals(state)) {
            text = Component.literal("DATALINK: JAMMED");
            colour = COLOUR_JAMMED;
        } else if ("freq".equals(state) && frequency > 0) {
            text = Component.literal("DATALINK: FREQ " + frequency);
            colour = COLOUR_ON;
        } else {
            text = Component.literal("DATALINK: OFF");
            colour = COLOUR_OFF;
        }
        graphics.drawCenteredString(minecraft.font, text, graphics.guiWidth() / 2,
                graphics.guiHeight() / 2 + LABEL_OFFSET, colour);
    }

    /**
     * {@code datalink: hud shared=<n> of=<m> payload=<k>}，（有人看的时候）一秒一行。
     *
     * <p>口径（本轮统一）：</p>
     * <ul>
     *   <li>{@code shared=} 被标记为"共享来的"接触数；</li>
     *   <li>{@code of=} <b>本机客户端雷达接触表</b>的条数 —— 与 {@code shared=} 同一口径，
     *       都是"屏幕上这一份表"；</li>
     *   <li>{@code payload=} 这次同步里服务端下发的共享 id 数。{@code shared=4 of=0} 这种看起来
     *       矛盾的组合，真正的意思是"服务端共享了 4 条，但本机雷达表这一帧是空的（雷达没开/没收到）"，
     *       两个数放在一起才读得出来。</li>
     * </ul>
     */
    private static void log(Minecraft minecraft) {
        try {
            if (minecraft.level == null) {
                return;
            }
            long now = minecraft.level.getGameTime();
            if (lastLogTick >= 0L && now - lastLogTick < 40L) {
                return;
            }
            lastLogTick = now;
            int total = ClientRadarState.getContacts() == null
                    ? 0 : ClientRadarState.getContacts().size();
            FireControlCompat.LOGGER.info(
                    "datalink: hud shared={} of={} payload={} state={} radar-off={}",
                    ClientDatalinkState.sharedCount(), total,
                    ClientDatalinkState.payloadCount(), ClientDatalinkState.state(),
                    RadarPowerState.isOff());
        } catch (Throwable ignored) {
            // 日志失败不影响 HUD
        }
    }
    /** 退服/换世界时清掉缓存，免得把上一台计算机的数据链贴到下一台上。 */
    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientDatalinkState.forget();
    }
}

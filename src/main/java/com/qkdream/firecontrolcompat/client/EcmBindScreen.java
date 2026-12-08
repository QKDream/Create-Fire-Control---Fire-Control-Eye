package com.qkdream.firecontrolcompat.client;

import com.qkdream.firecontrolcompat.network.EcmBindSetPayload;
import com.qkdream.firecontrolcompat.network.EcmBindSyncPayload;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * ECM 自己的绑定页：上面四槽，下面是<b>终端候选</b>；点一下候选就把它写进当前选中的槽。
 *
 * <p>骨架照 {@link PodBindScreen}（一行一个按钮、点完就发一个 C2S），但这一页要多做两件事：</p>
 *
 * <ol>
 *   <li><b>先选槽，再选键</b>。四槽是 ECM 独有的 {@code wireless / remote1 / remote2 /
 *       remote3}，不是雷达开关那四样。槽按钮上直接写着它现在绑的是什么，所以"哪一槽还空着"
 *       不用翻第二页。</li>
 *   <li><b>列表是分页的</b>。高级遥控器一条就有 25 个键，一屏放不下；每页的行数按窗口高度算，
 *       翻页按钮只在真的有下一页时出现。</li>
 * </ol>
 *
 * <p>页面不改本地状态：点一下只发 {@link EcmBindSetPayload}，等服务端回 {@link EcmBindSyncPayload}
 * （{@link EcmBindSelectState#accept}）再重画。所以这里显示的每一个值都是服务端落库后的真值。</p>
 */
public class EcmBindScreen extends Screen {

    private static final int ROW_HEIGHT = 20;
    private static final int ROW_GAP = 4;

    /** 当前翻到第几页；换槽或重开页面时归零。 */
    private int page;

    public EcmBindScreen() {
        super(Component.translatable("gui.firecontrolcompat.ecm_bind"));
    }

    /** 服务端回显到了：重建一次控件（值变了，槽按钮和 tick 标记都要跟着变）。 */
    public void rebuild() {
        this.rebuildWidgets();
    }

    @Override
    protected void init() {
        super.init();
        int width = Math.min(320, Math.max(180, this.width - 40));
        int left = (this.width - width) / 2;
        int top = Math.max(24, this.height / 2 - 110);
        int half = (width - 6) / 2;

        // 四个槽：两行两列。按钮上写"槽名: 现值"，点一下把它选成当前槽。
        for (int index = 0; index < 4; index++) {
            int slot = index;
            int x = left + (index % 2) * (half + 6);
            int y = top + (index / 2) * (ROW_HEIGHT + ROW_GAP);
            this.addRenderableWidget(Button.builder(this.slotLabel(slot), button -> {
                EcmBindSelectState.select(slot);
                this.page = 0;
                this.rebuildWidgets();
            }).bounds(x, y, half, ROW_HEIGHT).build());
        }

        int listTop = top + 2 * (ROW_HEIGHT + ROW_GAP) + 6;
        // 每页行数按窗口高度算，最少两行；列固定两列。
        int rows = Math.max(2, Math.min(6, (this.height - listTop - 56) / (ROW_HEIGHT + ROW_GAP)));
        int perPage = rows * 2;
        List<EcmBindSyncPayload.Candidate> all =
                EcmBindSelectState.candidatesFor(EcmBindSelectState.slot());
        int pages = Math.max(1, (all.size() + perPage - 1) / perPage);
        if (this.page >= pages) {
            this.page = pages - 1;
        }
        if (this.page < 0) {
            this.page = 0;
        }
        String current = EcmBindSelectState.value(EcmBindSelectState.slot());
        int start = this.page * perPage;
        for (int index = 0; index < perPage; index++) {
            int slotIndex = start + index;
            if (slotIndex >= all.size()) {
                break;
            }
            EcmBindSyncPayload.Candidate candidate = all.get(slotIndex);
            int x = left + (index % 2) * (half + 6);
            int y = listTop + (index / 2) * (ROW_HEIGHT + ROW_GAP);
            boolean bound = candidate.key() != null && candidate.key().equals(current);
            Component label = Component.literal((bound ? "✓ " : "  ")
                    + (candidate.label() == null ? "" : candidate.label()));
            this.addRenderableWidget(Button.builder(label, button -> this.submit(candidate))
                    .bounds(x, y, half, ROW_HEIGHT).build());
        }

        int footerY = listTop + rows * (ROW_HEIGHT + ROW_GAP) + 2;
        int third = (width - 12) / 3;
        if (pages > 1) {
            this.addRenderableWidget(Button.builder(Component.literal("<"), button -> {
                this.page = Math.max(0, this.page - 1);
                this.rebuildWidgets();
            }).bounds(left, footerY, third, ROW_HEIGHT).build());
            this.addRenderableWidget(Button.builder(
                    Component.literal((this.page + 1) + "/" + pages), button -> {
                    }).bounds(left + third + 6, footerY, third, ROW_HEIGHT).build());
            this.addRenderableWidget(Button.builder(Component.literal(">"), button -> {
                this.page = Math.min(pages - 1, this.page + 1);
                this.rebuildWidgets();
            }).bounds(left + (third + 6) * 2, footerY, third, ROW_HEIGHT).build());
        }
        int actionY = footerY + (pages > 1 ? ROW_HEIGHT + 4 : 0);
        this.addRenderableWidget(Button.builder(
                Component.translatable("gui.firecontrolcompat.ecm_clear_slot"),
                button -> this.clearSlot()).bounds(left, actionY, half, ROW_HEIGHT).build());
        this.addRenderableWidget(Button.builder(Component.translatable("gui.done"),
                button -> this.onClose())
                .bounds(left + half + 6, actionY, half, ROW_HEIGHT).build());
    }

    /** 槽按钮上的字：{@code 无线红石: keyUp}。 */
    private Component slotLabel(int slot) {
        String name = Component.translatable(slotKey(slot)).getString();
        String value = EcmBindSelectState.value(slot);
        return Component.literal(name + ": " + (value == null || value.isBlank() ? "-" : value));
    }

    /** 槽号 → 那个槽的人类可读名的 lang 键。 */
    private static String slotKey(int slot) {
        return switch (slot) {
            case EcmBindSetPayload.SLOT_REMOTE1 -> "gui.firecontrolcompat.ecm_slot_remote1";
            case EcmBindSetPayload.SLOT_REMOTE2 -> "gui.firecontrolcompat.ecm_slot_remote2";
            case EcmBindSetPayload.SLOT_REMOTE3 -> "gui.firecontrolcompat.ecm_slot_remote3";
            default -> "gui.firecontrolcompat.ecm_slot_wireless";
        };
    }

    /** 点了一个候选：交给服务端写，页面等回显。 */
    private void submit(EcmBindSyncPayload.Candidate candidate) {
        if (candidate == null || candidate.key() == null) {
            return;
        }
        try {
            PacketDistributor.sendToServer(new EcmBindSetPayload(
                    EcmBindSelectState.controllerPos(), EcmBindSelectState.controllerSubLevel(),
                    EcmBindSelectState.slot(), candidate.key()));
        } catch (Throwable ignored) {
            // 一次点击失败不影响别的行
        }
    }

    /** 清空当前槽。 */
    private void clearSlot() {
        try {
            PacketDistributor.sendToServer(new EcmBindSetPayload(
                    EcmBindSelectState.controllerPos(), EcmBindSelectState.controllerSubLevel(),
                    EcmBindSelectState.slot(), ""));
            EcmBindSelectState.clearValue(EcmBindSelectState.slot());
        } catch (Throwable ignored) {
            // 同上
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, this.height / 2 - 128,
                0xFFE8C22A);
        if (EcmBindSelectState.candidateCount() == 0) {
            graphics.drawCenteredString(this.font,
                    Component.translatable("gui.firecontrolcompat.ecm_bind_none"),
                    this.width / 2, this.height / 2 - 40, 0xFF9A9A9A);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

package com.qkdream.firecontrolcompat.client;

import com.qkdream.firecontrolcompat.datalink.DatalinkBlockEntity;
import com.qkdream.firecontrolcompat.network.DatalinkFreqPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 数据链频段界面：<b>一个输入框</b>，照原生 IFF 的做法输入数字后回车提交。
 *
 * <h2>范围与校验</h2>
 *
 * <p>火控学的 IFF 频道是自由文本（{@code IffTransponderBlockEntity.setChannel(String)}、
 * {@code isValidChannel(String)}、{@code MAX_CHANNEL_LENGTH}），而数据链的频段要参与聚合，
 * 必须是可比较的数字，所以这里固定 <b>1..{@link DatalinkBlockEntity#MAX_FREQUENCY}=8</b> 的整数：</p>
 *
 * <ul>
 *   <li>空 / 非数字 / 超出 1..8 ⇒ 输入框边框变红 + 下方红字提示，不提交；</li>
 *   <li>合法 ⇒ 发 {@code DatalinkFreqPayload(pos, n)}（服务端再校验一次距离与范围）并关闭界面。</li>
 * </ul>
 */
public class DatalinkFreqScreen extends Screen {

    private static final int FIELD_WIDTH = 60;
    private static final int FIELD_HEIGHT = 20;

    private final BlockPos pos;
    private final int initialFrequency;

    private EditBox field;
    /** 上一次提交失败的原因；{@code null} 表示没有错误。 */
    private Component error;

    public DatalinkFreqScreen(BlockPos pos, int frequency) {
        super(Component.translatable("gui.firecontrolcompat.datalink_freq"));
        this.pos = pos;
        this.initialFrequency = frequency;
    }

    @Override
    protected void init() {
        super.init();
        int left = this.width / 2 - FIELD_WIDTH / 2;
        int top = this.height / 2 - 26;
        this.field = new EditBox(this.font, left, top, FIELD_WIDTH, FIELD_HEIGHT,
                Component.literal("1-8"));
        this.field.setMaxLength(2);
        this.field.setValue(String.valueOf(Math.max(1, currentFrequency())));
        this.field.setResponder(text -> this.error = null);
        this.addRenderableWidget(this.field);
        this.setInitialFocus(this.field);
        this.addRenderableWidget(Button.builder(Component.literal("OK"), button -> submit())
                .bounds(left + FIELD_WIDTH + 8, top, 40, FIELD_HEIGHT)
                .build());
    }

    /** 先读客户端那份方块实体（服务端在打开时也给了一次初值）。 */
    private int currentFrequency() {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft != null && minecraft.level != null && this.pos != null
                    && minecraft.level.getBlockEntity(this.pos) instanceof DatalinkBlockEntity node) {
                return node.frequency();
            }
        } catch (Throwable ignored) {
            // 读不到就用打开时服务端报的那个
        }
        return this.initialFrequency;
    }

    /** 回车与 OK 都走这里：校验 → 发包 → 关闭。 */
    private void submit() {
        String text = this.field == null ? "" : this.field.getValue().trim();
        int value;
        try {
            value = Integer.parseInt(text);
        } catch (Throwable ignored) {
            this.fail("firecontrolcompat.datalink.bad");
            return;
        }
        if (value < 1 || value > DatalinkBlockEntity.MAX_FREQUENCY) {
            this.fail("firecontrolcompat.datalink.range");
            return;
        }
        try {
            if (this.pos != null) {
                PacketDistributor.sendToServer(new DatalinkFreqPayload(this.pos, value));
            }
        } catch (Throwable ignored) {
            // 一次发包失败不能让界面崩
        }
        this.onClose();
    }

    private void fail(String key) {
        this.error = Component.translatable(key, DatalinkBlockEntity.MAX_FREQUENCY);
        this.error = Component.literal(this.error.getString());
        if (this.field != null) {
            this.field.setTextColor(0xFFE04A3A);
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 257 || keyCode == 335) {
            // ENTER / 小键盘 ENTER
            submit();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, this.height / 2 - 56,
                0xFFE8C22A);
        int current = currentFrequency();
        Component line = current > 0
                ? Component.literal("DATALINK: FREQ " + current)
                : Component.literal("DATALINK: OFF");
        graphics.drawCenteredString(this.font, line, this.width / 2, this.height / 2 + 30,
                0xFFFFFFFF);
        if (this.error != null) {
            graphics.drawCenteredString(this.font, this.error, this.width / 2,
                    this.height / 2 + 46, 0xFFE04A3A);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
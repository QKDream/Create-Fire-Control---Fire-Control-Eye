package com.qkdream.firecontrolcompat.client;

import com.qkdream.firecontrolcompat.network.PodBindActionPayload;
import com.qkdream.firecontrolcompat.network.PodBindListPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** 吊舱清单：一行一台吊舱，点一下绑定/解绑（服务端写 PodSlot 并回刷新）。 */
public class PodBindScreen extends Screen {

    private static final int ROW_HEIGHT = 20;
    private static final int ROW_GAP = 4;

    private final PodBindListPayload payload;

    public PodBindScreen(PodBindListPayload payload) {
        super(Component.translatable("gui.firecontrolcompat.pod_bind"));
        this.payload = payload;
    }

    @Override
    protected void init() {
        super.init();
        int width = 220;
        int left = (this.width - width) / 2;
        int top = this.height / 2 - 60;
        int count = PodBindClient.entries(this.payload).size();
        for (int index = 0; index < count; index++) {
            PodBindListPayload.Entry entry = PodBindClient.entries(this.payload).get(index);
            int y = top + index * (ROW_HEIGHT + ROW_GAP);
            Component label = Component.literal((entry.bound() ? "✓ " : "  ") + entry.name()
                    + " @ " + entry.distance() + "m");
            this.addRenderableWidget(Button.builder(label, button -> toggle(entry))
                    .bounds(left, y, width, ROW_HEIGHT)
                    .build());
        }
        this.addRenderableWidget(Button.builder(Component.translatable("gui.done"),
                button -> this.onClose())
                .bounds(left, top + count * (ROW_HEIGHT + ROW_GAP) + 6, width, ROW_HEIGHT)
                .build());
    }

    private void toggle(PodBindListPayload.Entry entry) {
        try {
            PacketDistributor.sendToServer(new PodBindActionPayload(this.payload.controllerPos(),
                    this.payload.controllerSubLevel(), entry.pos(), !entry.bound()));
        } catch (Throwable ignored) {
            // 一次点击失败不影响别的行
        }
        this.onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, this.height / 2 - 78,
                0xFFE8C22A);
        if (PodBindClient.entries(this.payload).isEmpty()) {
            graphics.drawCenteredString(this.font,
                    Component.translatable("gui.firecontrolcompat.pod_bind_none"),
                    this.width / 2, this.height / 2 - 40, 0xFF9A9A9A);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
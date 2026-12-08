package com.qkdream.firecontrolcompat.client;

import com.hooya.stabilizedturret.client.ClientAimState;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.RadarPowerState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * 雷达开关的客户端半边：只剩<b>一行状态字</b>。
 *
 * <p>上一版这里还挂着一个独立的 {@code KeyMapping}（{@code RadarPowerKeys}）。它被删掉了：
 * 玩家要的 KeyMapping 根本不成立 —— "雷达开关"要和声呐锁定一样<b>绑到某一台计算机</b>上，
 * 四条路分别是线控普通、线控高级、全键盘遥控器和无线红石（见 {@code RadarPowerInputs}）。
 * 一个全局键位既绑不到具体计算机，又会在控制菜单里多出一条和声呐绑定语义冲突的入口，
 * 所以它连 lang 键一起删了。</p>
 *
 * <p>雷达画面本身是火控学画的：雷达关掉时它收到的是 {@code inactive}，画面直接不画。一块
 * 突然空掉的雷达屏和一台坏掉的雷达长得一模一样，所以这里在视野下方补一行"雷达关闭"，
 * 只在本人坐在绑定的操作席上、且服务器确实说过"关"的时候写。</p>
 *
 * <p>注册在 {@link Dist#CLIENT} 上，专用服务器不会加载这个类。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID, value = Dist.CLIENT)
public final class RadarPowerClient {

    /** 那行字的颜色：暗红，和雷达屏上的告警一致，又不抢准星。 */
    private static final int OFF_COLOR = 0xFFB03A2E;

    /** 那行字离屏幕中心多远，像素。 */
    private static final int OFF_LABEL_OFFSET = 46;

    private RadarPowerClient() {
    }

    /** 雷达关着的时候，在操作席上写一行字说明它为什么是空的。 */
    @SubscribeEvent
    public static void render(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null
                || minecraft.options.hideGui || minecraft.screen != null) {
            return;
        }
        if (!RadarPowerState.isOff()) {
            return;
        }
        if (!ClientAimState.isSeatedAtBoundController()) {
            // 不是操作手就不写：站在别人船边上的路人不需要看这一行。
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        graphics.drawCenteredString(
                minecraft.font,
                Component.translatable("gui.firecontrolcompat.radar_power_off"),
                graphics.guiWidth() / 2,
                graphics.guiHeight() / 2 + OFF_LABEL_OFFSET,
                OFF_COLOR);
    }

    /** 换世界/退服时把回显清掉，免得把上一台计算机的状态贴到下一台上。 */
    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        RadarPowerState.forget();
    }
}

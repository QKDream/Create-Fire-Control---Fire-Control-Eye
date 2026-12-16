package com.qkdream.firecontrolcompat.mixin.client;

import com.hooya.stabilizedturret.client.ClientRadarState;
import com.hooya.stabilizedturret.network.RadarSessionPayload;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.RadarNameState;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.0.6 的 RWR 呼号恢复：挂在 {@code client.RwrHud#drawContacts} 上。
 *
 * <p>1.0.6 把 {code RwrHud} 换成了 400 单位圆盘 + 贴图标签（{@code label(GuiGraphics,float,float,int)}），
 * 旧的 {@code RadarHudRenderer#renderRwr / drawScaledCenteredString} 被删。这里在 {@code drawContacts}
 * 的循环那一次 {@code label(...)} 上做 Redirect：有呼号的威胁改画自己的文字，没呼号的仍调上游贴图标签；
 * 导弹（MSL）保持贴图标（与旧版行为一致）。同一位置的重复标签只画一次。</p>
 */
@Mixin(targets = "com.hooya.stabilizedturret.client.RwrHud")
public abstract class RwrCallsignHudMixin {

    private static int firecontrolcompat$threatIndex;
    private static int firecontrolcompat$drawn;
    private static int firecontrolcompat$callsigns;
    private static long firecontrolcompat$lastLog;

    @Inject(method = "drawContacts(Lnet/minecraft/client/gui/GuiGraphics;Ljava/util/List;FZ)V",
            at = @At("HEAD"), require = 0)
    private static void firecontrolcompat$reset(GuiGraphics graphics,
            List<?> threats, float pixel, boolean flash, CallbackInfo ci) {
        firecontrolcompat$threatIndex = 0;
        firecontrolcompat$drawn = 0;
        firecontrolcompat$callsigns = 0;
    }

    @Inject(method = "drawContacts(Lnet/minecraft/client/gui/GuiGraphics;Ljava/util/List;FZ)V",
            at = @At("RETURN"), require = 0)
    private static void firecontrolcompat$log(GuiGraphics graphics,
            List<?> threats, float pixel, boolean flash, CallbackInfo ci) {
        try {
            long now = System.currentTimeMillis();
            if (now - firecontrolcompat$lastLog >= 2000L && !threats.isEmpty()) {
                firecontrolcompat$lastLog = now;
                FireControlCompat.LOGGER.info("rwr: callsign hud=1.0.6 labels={} callsigns={}",
                        firecontrolcompat$drawn, firecontrolcompat$callsigns);
            }
        } catch (Throwable ignored) {
            // 判据失败不影响绘制
        }
    }

    /** 替换循环里的那一次贴图标签：有呼号就画文字，否则调用上游 label。 */
    @Redirect(
            method = "drawContacts(Lnet/minecraft/client/gui/GuiGraphics;Ljava/util/List;FZ)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/hooya/stabilizedturret/client/RwrHud;label(Lnet/minecraft/client/gui/GuiGraphics;FFI)V"
            ),
            require = 0
    )
    private static void firecontrolcompat$label(GuiGraphics graphics, float x, float y, int row) {
        int index = firecontrolcompat$threatIndex++;
        String callsign = firecontrolcompat$callSignAt(index);
        if (callsign.isEmpty()) {
            firecontrolcompat$drawSprite(graphics, x, y, row);
            firecontrolcompat$drawn++;
            return;
        }
        firecontrolcompat$callsigns++;
        firecontrolcompat$drawn++;
        try {
            Minecraft minecraft = Minecraft.getInstance();
            Font font = minecraft.font;
            float scale = 1.0F;
            try {
                var m = graphics.pose().last().pose();
                scale = (float) Math.sqrt(Math.abs(m.m00() * m.m11()));
                if (scale < 1.0e-3F) {
                    scale = 1.0F;
                }
            } catch (Throwable ignored) {
                scale = 1.0F;
            }
            float inv = 1.0F / scale;
            graphics.pose().pushPose();
            try {
                graphics.pose().translate(x, y, 0);
                graphics.pose().scale(inv, inv, 1.0F);
                int width = font.width(callsign);
                graphics.drawString(font, callsign, -width / 2, -4, 0xFFFFFFFF, false);
            } finally {
                graphics.pose().popPose();
            }
        } catch (Throwable ignored) {
            firecontrolcompat$drawSprite(graphics, x, y, row);
        }
    }

    private static String firecontrolcompat$callSignAt(int index) {
        try {
            List<ClientRadarState.Threat> threats = ClientRadarState.getThreats();
            if (index < 0 || index >= threats.size()) {
                return "";
            }
            ClientRadarState.Threat threat = threats.get(index);
            if (threat.type() == RadarSessionPayload.ThreatType.MSL) {
                return "";
            }
            String name = RadarNameState.threatName(threat.id());
            return name == null ? "" : name;
        } catch (Throwable ignored) {
            return "";
        }
    }

    /** 调用上游自己的贴图标签（私有静态方法，反射）。 */
    private static void firecontrolcompat$drawSprite(GuiGraphics graphics, float x, float y,
            int row) {
        try {
            Class<?> hud = Class.forName("com.hooya.stabilizedturret.client.RwrHud");
            java.lang.reflect.Method label = hud.getDeclaredMethod("label", GuiGraphics.class,
                    float.class, float.class, int.class);
            label.setAccessible(true);
            label.invoke(null, graphics, x, y, row);
        } catch (Throwable ignored) {
            // 上游标签也画不出来时就不画
        }
    }
}

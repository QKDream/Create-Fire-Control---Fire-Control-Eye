package com.qkdream.firecontrolcompat.client;

import com.hooya.stabilizedturret.client.ClientTelevisionGuidanceState;
import com.qkdream.firecontrolcompat.FireControlCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * 电视制导视角的<b>热成像</b>后期链。
 *
 * <h2>怎么挂</h2>
 *
 * <p>进入电视视角（{@link ClientTelevisionGuidanceState#isActive()}）时用
 * {@code gameRenderer.loadEffect(ours)} 把本模组的 post chain 压上去，退出时
 * {@code shutdownEffect()} 还原。只在状态<b>变化</b>的那一帧动手，所以正常游戏画面不会被碰。</p>
 *
 * <h2>怎么判定"加载成功"</h2>
 *
 * <p>{@code loadEffect} 失败不会抛异常（它只是把错误写进日志，并把 {@code effectActive} 留成
 * false），所以加载完之后用反射读一次 {@code GameRenderer.effectActive}：</p>
 *
 * <ul>
 *   <li>为真 ⇒ {@code chain=ours}；</li>
 *   <li>为假 ⇒ 立刻改挂原版 {@code minecraft:shaders/post/desaturate.json}
 *       （灰度，等价"至少像热成像的画面"）⇒ {@code chain=desaturate}；</li>
 *   <li>连原版那条也挂不上 ⇒ {@code chain=none}，画面保持原样。</li>
 * </ul>
 *
 * <p>日志：{@code ir-atgm tv: thermal=<on|off> chain=<ours|desaturate|none>}。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID, value = Dist.CLIENT)
public final class TvThermalEffect {

    private static final ResourceLocation OURS =
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "shaders/post/thermal.json");
    private static final ResourceLocation VANILLA_DESATURATE =
            ResourceLocation.fromNamespaceAndPath("minecraft", "shaders/post/desaturate.json");

    /** 上一帧我们让它处于什么状态；只在翻转时动 gameRenderer。 */
    private static boolean applied;
    /** 当前挂的是哪条链（{@code ours|desaturate|none}）。 */
    private static String chain = "none";

    private TvThermalEffect() {
    }

    @SubscribeEvent
    public static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || minecraft.gameRenderer == null || minecraft.level == null) {
                return;
            }
            boolean want = ClientTelevisionGuidanceState.isActive();
            if (want == applied) {
                return;
            }
            applied = want;
            if (want) {
                enable(minecraft);
            } else {
                disable(minecraft);
            }
        } catch (Throwable ignored) {
            // 后期链出问题最多是画面没变，绝不能让游戏崩
        }
    }

    /** 进电视视角：先挂我们的，不成就退原版灰度。 */
    private static void enable(Minecraft minecraft) {
        chain = "none";
        try {
            minecraft.gameRenderer.loadEffect(OURS);
            chain = effectActive(minecraft) ? "ours" : "none";
        } catch (Throwable ignored) {
            chain = "none";
        }
        if (!"ours".equals(chain)) {
            try {
                minecraft.gameRenderer.loadEffect(VANILLA_DESATURATE);
                chain = effectActive(minecraft) ? "desaturate" : "none";
            } catch (Throwable ignored) {
                chain = "none";
            }
        }
        FireControlCompat.LOGGER.info("ir-atgm tv: thermal=on chain={}", chain);
    }

    /** 退出：还原成没有后期链。 */
    private static void disable(Minecraft minecraft) {
        String previous = chain;
        chain = "none";
        try {
            if (effectActive(minecraft)) {
                minecraft.gameRenderer.shutdownEffect();
            }
        } catch (Throwable ignored) {
            // 关不掉也只是一层滤镜留着，下一次进出会再试
        }
        FireControlCompat.LOGGER.info("ir-atgm tv: thermal=off chain={}", previous);
    }

    /**
     * {@code GameRenderer.effectActive} 是私有字段；读不到就按"没挂上"处理，
     * 这样至少会退到原版那条链。
     */
    private static boolean effectActive(Minecraft minecraft) {
        try {
            java.lang.reflect.Field field =
                    minecraft.gameRenderer.getClass().getDeclaredField("effectActive");
            field.setAccessible(true);
            return field.getBoolean(minecraft.gameRenderer);
        } catch (Throwable ignored) {
            return false;
        }
    }
}

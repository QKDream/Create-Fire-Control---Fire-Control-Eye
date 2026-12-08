package com.qkdream.firecontrolcompat.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.qkdream.firecontrolcompat.FireControlCompat;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;

/**
 * 机载雷达 ECM 模式的每 tick 驱动：读按键、切换开关、把 RWR 的威胁表抄进 ECM 的短表。
 *
 * <p>{@code consumeClick()} 是唯一正确的读键方式：一次按下只触发一次，按住不会每 tick 翻一次。</p>
 *
 * <h2>直读 GLFW 的兜底</h2>
 *
 * <p>如果 {@link EcmKeySetup#toggleEcm()} 是 {@code null}（mod 总线那次登记没跑到、或它在
 * 「选项 → 控制」里根本没进 {@code Options.keyMappings}），玩家就没有任何入口能拨 ECM。这时
 * 退回<b>直读窗口的 J 键</b>：同样是"边沿触发"（上一次没按、这一次按下才算一次），同样不在
 * 有界面的按，所以不会在打字时误翻。日志里留一行 {@code keys: ecm uses the raw J fallback}，
 * 一眼就能看出这一次跑的是哪条路 —— 兜底不是为了掩盖登记失败，是为了让功能在修好之前还能用。</p>
 *
 * <p>整个方法包在 {@code try/catch} 里：ECM 只是一个 HUD 状态，任何一环出问题都不该让一个
 * 客户端 tick 抛出。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID, value = Dist.CLIENT)
public final class EcmClientTick {

    /** 兜底通道上一次是不是按着，用来做边沿检测。 */

    /** 兜底那条日志只打印一次。 */

    private EcmClientTick() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        try {
            aliveLine();
            // 1.80：J 键整段移除（含 raw 轮询与 mapping 消费）。ECM 状态只由服务器按
            // 雷达开关同款绑定（无线红石 / 两种遥控器）同步过来，见 EcmState.setFromSignal。
            EcmState.tick();
            stateLine();
        } catch (Throwable failure) {
            reportFailure(failure);
        }
    }

    private static long lastAliveAt;

    /** 心跳（1.80）：证明 {@code onClientTick} 真的在这个客户端跑，100 tick 一行。 */
    private static void aliveLine() {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || minecraft.level == null) {
                return;
            }
            long now = minecraft.level.getGameTime();
            if (lastAliveAt != 0L && now - lastAliveAt < 100L) {
                return;
            }
            lastAliveAt = now;
            FireControlCompat.LOGGER.info(
                    "ecm: alive tick={} mapping={} passenger={}",
                    now, EcmKeySetup.toggleEcm() == null ? "null" : "J",
                    minecraft.player != null && minecraft.player.isPassenger());
        } catch (Throwable ignored) {
            // 心跳失败不影响 tick
        }
    }

    /** 每 100 tick 一行：状态机 + 客户端看到的干扰吊舱模式。 */
    private static void stateLine() {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || minecraft.level == null) {
                return;
            }
            long now = minecraft.level.getGameTime();
            if (now % 100L != 0L) {
                return;
            }
            String mode = ClientEsmState.mode();
            boolean jammerOk = mode != null && !"nojammer".equals(mode) && !"idle".equals(mode);
            boolean seated = minecraft.player != null && minecraft.player.isPassenger();
            String reason = !EcmState.enabled() ? "mode-off"
                    : !jammerOk ? "no-jammer"
                    : seated ? "seated" : "unseated";
            FireControlCompat.LOGGER.info(
                    "ecm: state enabled={} jammer={} ok={} seated={} reason={}",
                    EcmState.enabled(), mode == null ? "-" : mode, jammerOk, seated, reason);
        } catch (Throwable ignored) {
            // 一行状态不值得打断 tick
        }
    }

    private static long lastFailureAt;

    private static void reportFailure(Throwable failure) {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            long now = minecraft != null && minecraft.level != null
                    ? minecraft.level.getGameTime() : 0L;
            if (lastFailureAt != 0L && now - lastFailureAt < 200L) {
                return;
            }
            lastFailureAt = now;
            FireControlCompat.LOGGER.info("ecm: tick failed={}", failure == null
                    ? "unknown" : failure.getClass().getSimpleName() + ":" + failure.getMessage());
        } catch (Throwable ignored) {
            // 连记录都失败就放弃这一 tick
        }
    }

}

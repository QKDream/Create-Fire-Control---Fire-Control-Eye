package com.qkdream.firecontrolcompat;

import java.util.Locale;

/**
 * 头瞄的<b>服务端</b>一句话判决：{@code headaim: verdict=… by=server reason=…}。
 *
 * <p>这个类是<b>通用（两端都能加载）</b>的：它只碰 {@code Component}/字符串，不引用任何
 * {@code net.minecraft.client} 类型。客户端那半边在
 * {@code com.qkdream.firecontrolcompat.client.HeadAimClientState} 里，单独放是因为
 * {@code ClientAimState}/{@code LocalPlayer} 在专用服务端不存在 —— 混在一个类里会让只跑服务端的
 * 机器在加载这个类时炸掉（本项目已经因为同类问题吃过亏）。</p>
 *
 * <h2>为什么服务端这一侧只是"提示"</h2>
 *
 * <p>javap 实证：{@code isHeadAimReady()} 只被 {@code getHeadAimStatusMessage()}（聊天栏）和
 * {@code ServerAimSessionHandler} 的提示消息闸用到；真正下发客户端的布尔是
 * {@code AimSessionPayload.headAim}，由另一条<b>不含 isHeadAimReady()</b> 的表达式算出。
 * 所以服务端这里只负责把"缺哪个条件"说清楚，功能由客户端自算（见
 * {@code HeadAimClientState}）。</p>
 */
public final class HeadAimSelfCheck {

    private HeadAimSelfCheck() {
    }

    /** 服务端侧的一句话判决，一台控制器一次。 */
    public static void logServerVerdict(boolean enabled, boolean isReady, boolean yaw, boolean pitch,
            boolean remoteStations, boolean hasDirection, String message) {
        String reason;
        String verdict;
        if (!enabled) {
            reason = "head_aim_disabled";
            verdict = "blocked";
        } else if (!isReady && !yaw) {
            reason = "yaw_missing";
            verdict = "blocked";
        } else if (!isReady && !pitch) {
            reason = "pitch_missing";
            verdict = "blocked";
        } else if (!hasDirection) {
            reason = "direction_missing";
            verdict = "blocked";
        } else if (!isReady && !remoteStations) {
            reason = "no_bearings_no_station";
            verdict = "blocked";
        } else {
            reason = "ready";
            verdict = "ready";
        }
        try {
            FireControlCompat.LOGGER.info(
                    "headaim: verdict={} by=server reason={} enabled={} ready={} yaw={} pitch={}"
                            + " stations={} dir={} msg={}",
                    verdict, reason, enabled, isReady, yaw, pitch, remoteStations, hasDirection,
                    String.format(Locale.ROOT, "%s", message));
        } catch (Throwable ignored) {
            // 诊断行不值得一次崩溃
        }
    }
}

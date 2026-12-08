package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.network.RadarSessionPayload;
import com.qkdream.firecontrolcompat.FireControlCompat;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 只读探针：雷达会话包在<b>客户端</b>被处理时打一行。
 *
 * <p>用来区分"服务端发了但客户端没收到/没处理"与"服务端就没发"——
 * 假目标注入后玩家屏幕上一条接触都没有时，先看这一行有没有出现。</p>
 */
@Mixin(RadarSessionPayload.class)
public abstract class RadarSessionProbeMixin {

    @Inject(method = "handle", at = @At("HEAD"), require = 0)
    private static void firecontrolcompat$probeRecv(RadarSessionPayload payload,
            IPayloadContext context, CallbackInfo ci) {
        try {
            FireControlCompat.LOGGER.info("session-recv player={} active={} contacts=n/a range={}",
                    context == null || context.player() == null ? "-" : context.player().getUUID(),
                    payload == null ? "-" : payload.active(),
                    payload == null ? "-" : String.format(java.util.Locale.ROOT, "%.1f", payload.range()));
        } catch (Throwable ignored) {
            // 一行探针不影响会话
        }
    }
}
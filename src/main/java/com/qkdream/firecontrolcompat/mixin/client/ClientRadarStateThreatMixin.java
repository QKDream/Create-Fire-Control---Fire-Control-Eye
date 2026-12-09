package com.qkdream.firecontrolcompat.mixin.client;

import com.hooya.stabilizedturret.client.ClientRadarState;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.client.RwrClientFilter;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * RWR：客户端也把"来自已关雷达"的威胁剔掉。
 *
 * <h2>为什么服务端丢过还要再来一次</h2>
 *
 * <p>服务端在 {@code RwrThreatCollector.collect} 里已经按来源丢过一次（日志
 * {@code rwr: drop emitter=… reason=radar-off} 就是它），但客户端这一份表
 * （{@code ClientRadarState.threats}）是上一个包留下来的，HUD 与告警音都读它 —— 玩家因此
 * "雷达关了还看得见/听得见"。这里在<b>唯一出口</b> {@code getThreats()} 上再过一道，
 * HUD 与音效同时受益，不需要改上游渲染，也不碰它的私有字段。</p>
 *
 * <h2>开销</h2>
 *
 * <p>没有已关辐射源时<b>原样返回</b>（零分配）。有的话按"上游列表身份 + 过滤清单版本号"缓存
 * 结果，{@code getThreats()} 每帧被问很多次也不会反复建表。</p>
 */
@Mixin(ClientRadarState.class)
public abstract class ClientRadarStateThreatMixin {

    /** 上一次过滤看到的源列表（同一实例就复用结果）。 */
    private static List<ClientRadarState.Threat> firecontrolcompat$lastSource;
    /** 上一次的过滤结果。 */
    private static List<ClientRadarState.Threat> firecontrolcompat$lastFiltered;
    /** 上一次过滤时过滤清单的版本号。 */
    private static long firecontrolcompat$lastVersion = -1L;
    /** 判据限频（毫秒）。 */
    private static long firecontrolcompat$lastLogAt;

    /**
     * 判据：{@code rwr: client threats=<n> filtered=<n> reason=<radar-off|none>}，2 秒一行。
     */
    @Inject(method = "getThreats", at = @At("RETURN"), cancellable = true)
    private static void firecontrolcompat$dropOffEmitterThreats(
            CallbackInfoReturnable<List<ClientRadarState.Threat>> cir) {
        try {
            List<ClientRadarState.Threat> threats = cir.getReturnValue();
            if (threats == null) {
                return;
            }
            if (!RwrClientFilter.active()) {
                if (threats == firecontrolcompat$lastSource) {
                    // 源没变、现在也不需要过滤：保持原样（不建表）。
                }
                firecontrolcompat$lastSource = threats;
                firecontrolcompat$lastFiltered = threats;
                firecontrolcompat$lastVersion = RwrClientFilter.version();
                return;
            }
            long version = RwrClientFilter.version();
            if (threats == firecontrolcompat$lastSource
                    && version == firecontrolcompat$lastVersion
                    && firecontrolcompat$lastFiltered != null) {
                cir.setReturnValue(firecontrolcompat$lastFiltered);
                return;
            }
            List<ClientRadarState.Threat> kept = new ArrayList<>(threats.size());
            int filtered = 0;
            for (ClientRadarState.Threat threat : threats) {
                Vec3 position = threat == null ? null : threat.position();
                if (RwrClientFilter.isSuppressed(position)) {
                    filtered++;
                    continue;
                }
                kept.add(threat);
            }
            firecontrolcompat$lastSource = threats;
            firecontrolcompat$lastVersion = version;
            firecontrolcompat$lastFiltered = kept;
            if (filtered > 0) {
                long now = System.currentTimeMillis();
                if (now - firecontrolcompat$lastLogAt >= 2000L) {
                    firecontrolcompat$lastLogAt = now;
                    FireControlCompat.LOGGER.info(
                            "rwr: client threats={} filtered={} reason=radar-off",
                            kept.size(), filtered);
                }
                cir.setReturnValue(kept);
            } else {
                long now = System.currentTimeMillis();
                if (now - firecontrolcompat$lastLogAt >= 2000L) {
                    firecontrolcompat$lastLogAt = now;
                    FireControlCompat.LOGGER.info("rwr: client threats={} filtered=0 reason=none",
                            kept.size());
                }
            }
        } catch (Throwable ignored) {
            // 过滤失败就交回原表：宁可见到一条旧告警，也不要客户端崩。
        }
    }
}

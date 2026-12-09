package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.RwrThreat;
import com.hooya.stabilizedturret.content.controller.RwrThreatCollector;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.IffRadar;
import com.qkdream.firecontrolcompat.RadarEmitters;
import com.qkdream.firecontrolcompat.RadarPower;
import com.qkdream.firecontrolcompat.RwrGate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps own side emitters and own side ordnance off the radar warning
 * receiver. Threat ids are either the emitting computer's deterministic source
 * id or, for missiles, the round's entity id, so the emitter is resolved back
 * to its fire control computer (or its structure) and the IFF channels of that
 * rig are compared with the receiver's own channels.
 */
@Mixin(RwrThreatCollector.class)
public abstract class RwrThreatFilterMixin {

    /** 扫描汇总判据的限频（tick）。 */
    private static long lastDropLog = -1L;

    /**
     * 雷达关掉之后 RWR 整体静音。
     *
     * <p>威胁收集是<b>绕开</b> {@code isRadarActive()} 的：{@code collect} 自己做一次
     * {@code isAircraftRadarActive()} 就往下收集。而"雷达关着"有两个来源：本模组关掉的地面雷达
     * （{@link RadarPower#isOff}），以及机载雷达被火控学本体关掉（{@code isRadarActive()} 为假）。
     * 两种情况都该静音，而机载那一半<b>不是</b>我们拨的 —— 本模组不接管机载开关。</p>
     *
     * <p>这一针在<b>收集之前</b>短路，威胁表为空 ⇒ 客户端既不再响、也不再画新的告警源。</p>
     *
     * <p>描述符写死（{@code collect(StabilizerControllerBlockEntity)List}），避免上游以后
     * 加一个同名重载时静默匹配到别的那个 —— 那正是"功能整段失效"的老坑。</p>
     */
    @Inject(
            method = "collect(Lcom/hooya/stabilizedturret/content/controller/StabilizerControllerBlockEntity;)Ljava/util/List;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void firecontrolcompat$radarOffSilencesRwr(
            StabilizerControllerBlockEntity receiver,
            CallbackInfoReturnable<List<RwrThreat>> cir
    ) {
        try {
            if (RadarPower.silencesRwr(receiver)) {
                cir.setReturnValue(List.of());
            }
        } catch (Throwable ignored) {
            // 短路失败就照常收集：宁可多一声告警，也不要无告警地飞。
        }
    }

    @Inject(method = "collect", at = @At("RETURN"), cancellable = true)
    private static void firecontrolcompat$dropFriendlyThreats(
            StabilizerControllerBlockEntity receiver,
            CallbackInfoReturnable<List<RwrThreat>> cir
    ) {
        List<RwrThreat> threats = cir.getReturnValue();
        Level level = receiver == null ? null : receiver.getLevel();
        if (level == null || threats == null || threats.isEmpty()) {
            return;
        }
        // ---- ① 来源侧 gating：这条威胁是<b>哪台雷达</b>发出来的；那台关了就丢掉 ----
        // RWR 是被动接收机：我自己的雷达关没关，跟"别人还在照我"没有关系。真正该消失的是
        // "来自一台已经关掉的雷达"的那条威胁 —— 这样无论谁在接收，都不会再因它而响。
        List<RwrThreat> alive = new ArrayList<>(threats.size());
        int dropped = 0;
        for (RwrThreat threat : threats) {
            StabilizerControllerBlockEntity emitter = null;
            if (threat != null && threat.type() != RwrThreat.Type.MSL) {
                try {
                    emitter = RadarEmitters.at(level, threat.position());
                } catch (Throwable ignored) {
                    emitter = null;
                }
            }
            if (emitter != null && RadarPower.isOff(emitter)) {
                RwrGate.recordDrop(emitter);
                dropped++;
                continue;
            }
            alive.add(threat);
        }
        if (dropped > 0) {
            // 一次扫描汇总一行（逐条的明细只留 debug）：{@code rwr: drop scanned=<n> dropped=<n>}
            try {
                long now = level.getGameTime();
                if (lastDropLog < 0L || now - lastDropLog >= 40L) {
                    lastDropLog = now;
                    FireControlCompat.LOGGER.info(
                            "rwr: drop scanned={} dropped={} reason=radar-off", threats.size(), dropped);
                }
            } catch (Throwable ignored) {
                // 一行判据不影响过滤
            }
        }
        threats = alive;
        if (threats.isEmpty()) {
            cir.setReturnValue(List.of());
            return;
        }
        Set<String> own = IffRadar.ownChannels(level, receiver);
        if (own.isEmpty()) {
            if (alive.size() != cir.getReturnValue().size()) {
                cir.setReturnValue(List.copyOf(threats));
            }
            return;
        }
        List<RwrThreat> kept = new ArrayList<>(threats.size());
        for (RwrThreat threat : threats) {
            if (!IffRadar.friendlyThreat(level, threat, own)) {
                kept.add(threat);
            }
        }
        if (kept.size() != threats.size()) {
            cir.setReturnValue(List.copyOf(kept));
        }
    }
}

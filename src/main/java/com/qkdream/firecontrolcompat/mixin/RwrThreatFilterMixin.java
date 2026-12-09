package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.RwrThreat;
import com.hooya.stabilizedturret.content.controller.RwrThreatCollector;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.IffRadar;
import com.qkdream.firecontrolcompat.RadarPower;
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
        Set<String> own = IffRadar.ownChannels(level, receiver);
        if (own.isEmpty()) {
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

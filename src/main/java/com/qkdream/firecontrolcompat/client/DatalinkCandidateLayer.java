package com.qkdream.firecontrolcompat.client;

import com.qkdream.firecontrolcompat.FireControlCompat;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

/**
 * 把「数据链节点」那一段文字注册成 GUI 层的最上<!-- -->层（ABOVE 层）。
 *
 * <p>1.21.1 的 NeoForge 提供的是 {@link RegisterGuiLayersEvent}（"layers"），
 * {@code registerAboveAll} 就是"画在所有原版层之上"。只注册一层、只画文字，不替换任何原版层。</p>
 *
 * <p>面板打开时 GUI 层可能不画，所以 {@code DatalinkHud} 里还有一条
 * {@code ScreenEvent.Render.Post} 的补画；两条路径共用 {@link DatalinkCandidateHud#draw}。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID, value = Dist.CLIENT,
        bus = EventBusSubscriber.Bus.MOD)
public final class DatalinkCandidateLayer {

    private DatalinkCandidateLayer() {
    }

    @SubscribeEvent
    public static void register(RegisterGuiLayersEvent event) {
        event.registerAboveAll(
                ResourceLocation.fromNamespaceAndPath(FireControlCompat.MOD_ID, "datalink_candidates"),
                (guiGraphics, deltaTracker) -> DatalinkCandidateHud.draw(guiGraphics));
    }
}

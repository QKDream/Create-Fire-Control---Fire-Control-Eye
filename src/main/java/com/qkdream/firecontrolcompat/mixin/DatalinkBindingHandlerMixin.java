package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.StabilizerBindingHandler;
import com.qkdream.firecontrolcompat.datalink.DatalinkBinding;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 数据链节点的扳手绑定入口（报告 ⑤）。
 *
 * <p>与 {@code SonarBindingHandlerMixin} 同一形状：挂在
 * {@code StabilizerBindingHandler#onRightClickBlock} 的 <b>HEAD</b>，命中就取消。区别是只有"右键落在
 * 数据链节点上"才取消；右键计算机<b>不取消</b>（上游要发它自己的选择界面），
 * 我们只是在 {@link DatalinkBinding#handle} 里把"哪台计算机正在被绑定"记下来。</p>
 *
 * <p>为什么必须抢在 HEAD：上游的 {@code detectBindingSlot} 不认识我们的方块，问下去就是
 * {@code binding.invalid_auto}，而且**绝不能**为了让它认识而借用 {@code FORWARD_INDICATOR}
 * （会挤掉真正的指示器、界面标签还会错）。抢在 HEAD 取消，上游那条判据一次都不会跑。</p>
 *
 * <p>{@code require = 0}：上游改名最多丢这个绑定入口，不能让整合包起不来；真丢了的话日志里
 * {@code datalink: bind … via=wrench} 那行会消失 —— 判据明确。</p>
 */
@Mixin(StabilizerBindingHandler.class)
public abstract class DatalinkBindingHandlerMixin {

    @Inject(method = "onRightClickBlock", at = @At("HEAD"), cancellable = true, require = 0)
    private static void firecontrolcompat$datalinkBinding(
            PlayerInteractEvent.RightClickBlock event, CallbackInfo ci) {
        if (DatalinkBinding.handle(event)) {
            ci.cancel();
        }
    }
}

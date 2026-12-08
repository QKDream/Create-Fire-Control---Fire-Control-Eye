package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.StabilizerBindingHandler;
import com.hooya.stabilizedturret.network.BindingSessionPayload;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * 访问火控学"通用候选收集器"的窄口子。
 *
 * <p>实测（javap {@code StabilizerBindingHandler}）：真正通用的那个候选方法是</p>
 *
 * <pre>
 * private static List&lt;BindingSessionPayload$Candidate&gt; findBindingCandidates(
 *         Level level, BlockPos pos, Set&lt;BoundTarget&gt; bound, boolean flag)
 * </pre>
 *
 * <p>它是 {@code private static}，参数里还带一个包内的 {@code BoundTarget} 类型，所以既不能直接调、
 * 也不该复制它的逻辑（复制就会和上游的候选规则漂移）。这里只用 MiXin 的 {@code @Invoker} 打开它，
 * 参数类型用擦除后的 {@code Set}（描述符就是 {@code Ljava/util/Set;}），不需要引用 {@code BoundTarget}。</p>
 *
 * <p>用途：玩家扳手右键<b>连接显示器</b>时，用同一份候选列表 + 同一个
 * {@code BindingSessionPayload} 下发，客户端画框代码一行不改。</p>
 */
@Mixin(StabilizerBindingHandler.class)
public interface StabilizerBindingCandidatesInvoker {

    /** 调私有 {@code findBindingCandidates(Level, BlockPos, Set, boolean)}。 */
    @Invoker("findBindingCandidates")
    static List<BindingSessionPayload.Candidate> firecontrolcompat$findCandidates(
            Level level, BlockPos pos, Set<?> bound, boolean flag) {
        throw new AssertionError("mixin @Invoker was not applied");
    }
}

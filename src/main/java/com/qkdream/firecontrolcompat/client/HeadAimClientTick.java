package com.qkdream.firecontrolcompat.client;

import com.qkdream.firecontrolcompat.FireControlCompat;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * 头瞄的客户端每 tick 驱动：<b>不等 payload</b>，每 tick 自己判断一次并把头瞄状态顶住。
 *
 * <h2>为什么要有这个 tick，而不是只靠 {@code accept}</h2>
 *
 * <p>{@code accept} 只在服务端发包时跑（{@code ServerAimSessionHandler} 是有节拍的）。而
 * {@code ClientAimState} 的静态 {@code headAim} 会被别的代码路径改写，也可能因为一次
 * {@code active=false} 的包被清掉。要让"坐在火箭炮座椅上"这件事<b>持续</b>成立，就必须每 tick
 * 重新顶一次。</p>
 *
 * <p>每 tick 做的事：{@link HeadAimClientState#ready()} 成立 ⇒
 * {@link HeadAimClientState#forceField()} 把私有静态 {@code headAim} 置 true，
 * 并按 1 秒一次的节拍打 {@code headaim: client …} 那一行。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID, value = Dist.CLIENT)
public final class HeadAimClientTick {

    /** 日志节流由 {@link HeadAimClientState#logClient()} 自己做，这里只留一个计步。 */
    private static int tick;

    private HeadAimClientTick() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        try {
            tick++;
            // 总开关关着 ⇒ 客户端不伪造 headAim，也不打头瞄日志
            if (!com.qkdream.firecontrolcompat.RocketMounts.enabled()) {
                return;
            }
            if (!HeadAimClientState.ready()) {
                return;
            }
            HeadAimClientState.forceField();
            // logClient 自带 1 秒节流 + ready 变化立刻打，所以每 tick 调也只会刷一条有用的
            HeadAimClientState.logClient();
        } catch (Throwable ignored) {
            // 一个客户端 tick 永远不该因为头瞄抛出
        }
    }
}

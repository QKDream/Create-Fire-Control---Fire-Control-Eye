package com.qkdream.firecontrolcompat.client;

import com.qkdream.firecontrolcompat.FireControlCompat;
import net.minecraft.core.BlockPos;

/**
 * 客户端的那份"已选中计算机"：只用于画青色框。
 *
 * <p>服务端说选中就存位置与过期 tick；说清除就清空。{@code expiresTick} 是服务端的世界时间，
 * 客户端只用"到点就消失"这一件事，所以比较的是 {@link #expiresTick()} 与本地同步的世界 tick。</p>
 */
public final class ClientPodSelection {

    private static BlockPos pos;
    private static long expiresTick;
    private static Boolean lastLogged;

    private ClientPodSelection() {
    }

    public static void accept(BlockPos selected, long expires) {
        pos = selected;
        expiresTick = expires;
        if (!Boolean.valueOf(selected != null && expires > 0).equals(lastLogged)) {
            lastLogged = Boolean.valueOf(selected != null && expires > 0);
            FireControlCompat.LOGGER.info("pod-select-hud pos={} active={}",
                    selected == null ? "-" : selected.toShortString(), lastLogged);
        }
    }

    public static BlockPos pos() {
        return pos;
    }

    public static long expiresTick() {
        return expiresTick;
    }

    /** 还该不该画：有位置且未过期。 */
    public static boolean visible(long now) {
        return pos != null && expiresTick > 0 && now < expiresTick;
    }
}

package com.qkdream.firecontrolcompat.client;

import net.minecraft.core.BlockPos;

/**
 * 客户端缓存的 ESM 状态（HUD 那一行）。
 *
 * <p>只有 {@code EsmStatusPayload} 送到才更新，所以这里不会自己变；换世界/退服时清空。</p>
 */
public final class ClientEsmState {

    private static volatile String mode = "idle";
    private static volatile int remainTicks;
    private static volatile int cooldownTicks;
    private static volatile BlockPos target = BlockPos.ZERO;

    private ClientEsmState() {
    }

    public static void accept(String newMode, int remain, int cooldown, BlockPos newTarget) {
        mode = newMode == null || newMode.isBlank() ? "idle" : newMode;
        remainTicks = Math.max(0, remain);
        cooldownTicks = Math.max(0, cooldown);
        target = newTarget == null ? BlockPos.ZERO : newTarget;
    }

    public static String mode() {
        return mode;
    }

    /** 剩余秒数（向上取整）。 */
    public static int remainSeconds() {
        return remainTicks <= 0 ? 0 : (int) Math.ceil(remainTicks / 20.0D);
    }

    /** 冷却秒数（向上取整）。 */
    public static int cooldownSeconds() {
        return cooldownTicks <= 0 ? 0 : (int) Math.ceil(cooldownTicks / 20.0D);
    }

    public static BlockPos target() {
        return target;
    }

    public static void forget() {
        mode = "idle";
        remainTicks = 0;
        cooldownTicks = 0;
        target = BlockPos.ZERO;
    }
}

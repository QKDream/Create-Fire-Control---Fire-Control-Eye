package com.qkdream.firecontrolcompat.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/** 客户端：收到"打开数据链界面"后把界面挂上去。 */
public final class DatalinkClient {

    private DatalinkClient() {
    }

    /** 由 {@code DatalinkOpenPayload} 在客户端线程调用。 */
    public static void open(BlockPos pos, int frequency) {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || pos == null) {
                return;
            }
            minecraft.setScreen(new DatalinkFreqScreen(pos, frequency));
        } catch (Throwable ignored) {
            // 打开失败只丢这一次界面
        }
    }
}

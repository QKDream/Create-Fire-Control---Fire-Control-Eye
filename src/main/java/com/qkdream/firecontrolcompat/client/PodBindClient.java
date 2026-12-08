package com.qkdream.firecontrolcompat.client;

import com.qkdream.firecontrolcompat.network.PodBindListPayload;
import java.util.List;

/** 客户端缓存 + 打开吊舱清单界面（扳手右键计算机那条主路径）。 */
public final class PodBindClient {

    private PodBindClient() {
    }

    public static void accept(PodBindListPayload payload) {
        try {
            net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
            if (minecraft == null || payload == null) {
                return;
            }
            minecraft.setScreen(new PodBindScreen(payload));
        } catch (Throwable ignored) {
            // 开屏失败只丢这一次
        }
    }

    public static List<PodBindListPayload.Entry> entries(PodBindListPayload payload) {
        return payload == null || payload.entries() == null ? List.of() : payload.entries();
    }
}
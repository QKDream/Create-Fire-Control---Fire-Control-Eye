package com.qkdream.firecontrolcompat.client;

/** 客户端缓存：电子干扰吊舱那一行显示的短名字（服务端给的）。 */
public final class ClientPodSlot {

    private static volatile String label = "无";

    private ClientPodSlot() {
    }

    public static void accept(String value) {
        label = value == null || value.isBlank() ? "无" : value;
    }

    public static String label() {
        return label;
    }

    public static void forget() {
        label = "无";
    }
}
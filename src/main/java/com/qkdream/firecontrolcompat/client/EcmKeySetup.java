package com.qkdream.firecontrolcompat.client;

import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

/**
 * ECM 按键登记的遗留类。
 *
 * <p>1.80：ECM <b>不使用任何键盘键位</b>，开关只由它自己的「无线红石频率 + 三种遥控器」触发，
 * 与雷达开关（RadarPower）互不相干。本类没有 {@code @EventBusSubscriber}
 * 也没有注册方法（一旦挂总线而无订阅方法，NeoForge 会抛异常）。</p>
 */
public final class EcmKeySetup {

    /** 旧键名（仅兼容引用，不再注册）。 */
    public static final String ECM_KEY_NAME = "key.firecontrolcompat.ecm";

    /** 旧默认键（不再使用）。 */
    public static final int ECM_DEFAULT_KEY = GLFW.GLFW_KEY_UNKNOWN;

    private EcmKeySetup() {
    }

    /** 永远返回 {@code null}：ECM 没有键位。 */
    public static KeyMapping toggleEcm() {
        return null;
    }
}

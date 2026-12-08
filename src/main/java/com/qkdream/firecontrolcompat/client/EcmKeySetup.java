package com.qkdream.firecontrolcompat.client;

import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

/**
 * ECM 按键登记的遗留类。
 *
 * <p>1.80 起，ECM 不再使用快捷键：开关改由【无线红石信号 / 两种遥控器】触发，
 * 与雷达开关（RadarPower）共用同一套绑定。所以这里没有按键可登记。</p>
 *
 * <h2>为什么这个类既没有 {@code @EventBusSubscriber} 也没有 {@code @SubscribeEvent}</h2>
 *
 * <p>移除 J 键时，本类的唯一订阅方法被删掉了。若仍保留 {@code @EventBusSubscriber} 注解，
 * NeoForge 的自动订阅会抛：</p>
 *
 * <pre>
 * IllegalArgumentException: class ...EcmKeySetup has no @SubscribeEvent methods,
 *                            but register was called anyway.
 * </pre>
 *
 * <p>这会让整个模组构建失败，并连带出现 Sodium 的
 * {@code RuntimeException: Sodium mod config not found}（那是二次崩溃，容易误判成 Sodium 的错）。
 * 因此本类<b>不能</b>再挂总线注解；保留它是因为仍有代码会调用 {@link #toggleEcm()} 做状态说明。</p>
 */
public final class EcmKeySetup {

    /** 按键名（lang 键）。1.80 起不再注册，保留常量只为兼容旧引用。 */
    public static final String ECM_KEY_NAME = "key.firecontrolcompat.ecm";

    /** 类别名（lang 键）。 */
    public static final String ECM_CATEGORY = "key.categories.firecontrolcompat";

    /** 默认键：1.80 起不绑定任何键（由信号触发）。 */
    public static final int ECM_DEFAULT_KEY = GLFW.GLFW_KEY_UNKNOWN;

    private static KeyMapping toggleEcm;

    private EcmKeySetup() {
    }

    /** 按键对象；1.80 起恒为 {@code null}（不再注册）。 */
    public static KeyMapping toggleEcm() {
        return toggleEcm;
    }
}

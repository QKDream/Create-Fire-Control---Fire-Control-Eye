package com.qkdream.firecontrolcompat.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.qkdream.firecontrolcompat.FireControlCompat;
import net.minecraft.client.KeyMapping;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

/**
 * 机载雷达 ECM 模式的按键登记，挂在 <b>mod</b> 总线上。
 *
 * <p>开关做成按键而不是塞进雷达菜单：菜单是包体自己的界面，两边一起改同一个界面最容易互相
 * 覆盖；按键在「选项 → 控制」里可改、可清空，也能在其他界面开着的时候按到。默认 {@code J}，
 * 和包体自带的键位不冲突，玩家想换随手换。</p>
 *
 * <p>{@link Dist#CLIENT} 注解让独立服务端永远不加载这个类（它引用 {@code KeyMapping}）。</p>
 *
 * <h2>为什么这里多了 try/catch 和一行日志</h2>
 *
 * <p>「控制菜单里看不到」这类报告最怕的是"注册调用悄悄没跑到"：{@code RegisterKeyMappingsEvent}
 * 只来一次，跑没跑从外面看不出来。所以登记成功与失败<b>都</b>留下 {@code keys: register ecm …}
 * 一行；真正的"进没进 {@code Options.keyMappings}"由 {@link KeyRegistrationProbe} 在主菜单
 * 之后核对并打出 {@code keys: registered ecm=<true|false> blueprint=<true|false>}。</p>
 *
 * <p>即使这一类登记真的失败，{@link EcmClientTick} 还有一条直读 GLFW 的 {@code J} 兜底，
 * 功能不会因为一个键位没挂上就彻底没有入口。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class EcmKeySetup {

    /** 按键名（lang 键），日志和 {@link KeyRegistrationProbe} 都用它核对。 */
    /** 1.80：按键已移除，这个键名不再注册（保留常量只为兼容旧引用）。 */
    public static final String ECM_KEY_NAME = "key.firecontrolcompat.ecm";

    /** 类别名（lang 键）。 */
    public static final String ECM_CATEGORY = "key.categories.firecontrolcompat";

    /** 默认键：J。 */
    /** 1.80：不再绑定 J；ECM 只由无线红石/遥控器信号触发。 */
    public static final int ECM_DEFAULT_KEY = GLFW.GLFW_KEY_UNKNOWN;

    private static KeyMapping toggleEcm;

    private EcmKeySetup() {
    }

    // 1.80：J 键已彻底移除 —— ECM 只由【无线红石信号 / 两种遥控器】触发（与雷达开关同一套绑定）。
    // 这里保留空类是因为其它代码仍会问 toggleEcm()（心跳日志用它说明"没有按键"）。

    /** 这个是按键对象；还没登记时是 {@code null}。 */
    public static KeyMapping toggleEcm() {
        return toggleEcm;
    }
}

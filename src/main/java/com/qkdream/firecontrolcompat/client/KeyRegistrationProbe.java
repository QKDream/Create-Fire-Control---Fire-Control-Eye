package com.qkdream.firecontrolcompat.client;

import com.qkdream.firecontrolcompat.FireControlCompat;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * 启动自检：本模组的 {@link KeyMapping} 到底有没有进 {@code Options.keyMappings}。
 *
 * <p>为什么需要它：{@code RegisterKeyMappingsEvent}（mod 总线）跑没跑、注册有没有被吞，从
 * 外面看不出来；而「选项 → 控制」里看不看得见，唯一的事实依据是
 * {@code Minecraft.getInstance().options.keyMappings} 里有没有那个对象。**调用过 register 不等于
 * 进了这张表** —— 事件订阅的时机、Dist 判断、类有没有被 FML 扫到，每一步都能悄悄断掉，
 * 断掉以后症状全都一样（菜单里没有）。</p>
 *
 * <p>所以第一次客户端 tick（此时 {@code Minecraft} 和 {@code Options} 都已构造好、按键表也已
 * 定稿）把这几个名字在表里点名一次，打一行：</p>
 *
 * <pre>keys: registered ecm=true blueprint=true ours=2 ecm-key=key.keyboard.j</pre>
 *
 * <p>{@code ecm=false} 就是"控制菜单里看不到"的硬证据，{@code ours=} 是本模组
 * （{@code key.firecontrolcompat.*}）在这一版里进了表的条数。只打一次，之后不再查。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID, value = Dist.CLIENT)
public final class KeyRegistrationProbe {

    /** 蓝图导出那条键（{@code BlueprintClientSetup} 注册），作为"同一只 jar 里成功的那条"对照。 */
    private static final String BLUEPRINT_KEY_NAME = "key.sableblueprintexporter.open";

    /** 前缀：统计本模组进了表的条数。 */
    private static final String OUR_PREFIX = "key.firecontrolcompat.";

    private static boolean checked;

    private KeyRegistrationProbe() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (checked) {
            return;
        }
        checked = true;
        try {
            Minecraft minecraft = Minecraft.getInstance();
            KeyMapping[] mappings = minecraft == null || minecraft.options == null
                    ? null : minecraft.options.keyMappings;
            if (mappings == null) {
                FireControlCompat.LOGGER.info(
                        "keys: registered ecm=false blueprint=false ours=0 reason=no-options");
                return;
            }
            boolean ecm = false;
            boolean blueprint = false;
            int ours = 0;
            String ecmBound = "-";
            for (KeyMapping mapping : mappings) {
                if (mapping == null) {
                    continue;
                }
                String name;
                try {
                    name = mapping.getName();
                } catch (Throwable ignored) {
                    continue;
                }
                if (EcmKeySetup.ECM_KEY_NAME.equals(name)) {
                    ecm = true;
                    try {
                        ecmBound = String.valueOf(mapping.getTranslatedKeyMessage().getString());
                    } catch (Throwable ignored) {
                        ecmBound = "?";
                    }
                } else if (BLUEPRINT_KEY_NAME.equals(name)) {
                    blueprint = true;
                }
                if (name != null && name.startsWith(OUR_PREFIX)) {
                    ours++;
                }
            }
            FireControlCompat.LOGGER.info(
                    "keys: registered ecm={} blueprint={} ours={} total={} ecm-key={}",
                    ecm, blueprint, ours, mappings.length, ecmBound);
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("keys: registered check failed: {}", failure.toString());
        }
    }
}

package com.qkdream.firecontrolcompat;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * {@link SiloLaunchable} 的注册表 —— 垂直发射器这一族的<b>唯一扩展点</b>。
 *
 * <h2>以后加一种新弹（例如后续新增弹种）要改什么</h2>
 *
 * <ol>
 *   <li>写一个 {@code implements SiloLaunchable} 的类（判断"装没装"、怎么 spawn、画哪个 geo）；</li>
 *   <li>在 {@code BeamMissileRegistry} 的静态块里加<b>一行</b>
 *       {@code SiloVehicles.register(new HeavyMissileVehicle())}。</li>
 * </ol>
 *
 * <p>服务端发射（开舱盖 + 延迟）与客户端渲染都只查这张表，所以<b>不需要再动任何 mixin、
 * 不需要再注册渲染器</b>。</p>
 *
 * <p>用 {@link LinkedHashMap}：同一方块里万一同时满足多种弹（理论上不会），先注册的优先，
 * 顺序稳定、日志可复现。</p>
 */
public final class SiloVehicles {

    private static final Map<Item, SiloLaunchable> REGISTRY = new LinkedHashMap<>();

    private SiloVehicles() {
    }

    /**
     * 注册一种可发射弹药。<b>幂等</b>：同一个物品重复注册只保留第一次，避免客户端/服务端
     * 各自的静态初始化跑两遍时把表撑大。
     */
    public static synchronized void register(SiloLaunchable vehicle) {
        if (vehicle == null || vehicle.item() == null) {
            return;
        }
        REGISTRY.putIfAbsent(vehicle.item(), vehicle);
    }

    /** 按物品取；没注册返回 {@code null}。 */
    public static SiloLaunchable forItem(Item item) {
        return item == null ? null : REGISTRY.get(item);
    }

    /**
     * 这个方块实体里装的是哪一种（已注册的）弹药。
     *
     * <p>每种弹药用自己的 {@link SiloLaunchable#present} 判断，所以"记在容器槽里"和
     * "记在方块实体 tag 里"两种表示法都能支持 —— 面包学的 silo 恰好是后者
     * （{@code fcheavy} 这个 double）。</p>
     *
     * @return 命中的第一个；都不是返回 {@code null}
     */
    public static SiloLaunchable forBlockEntity(BlockEntity blockEntity) {
        if (blockEntity == null || REGISTRY.isEmpty()) {
            return null;
        }
        for (SiloLaunchable vehicle : REGISTRY.values()) {
            try {
                if (vehicle.present(blockEntity)) {
                    return vehicle;
                }
            } catch (Throwable ignored) {
                // 这一种判断失败就试下一种
            }
        }
        return null;
    }

    /** 已注册数量（启动日志用）。 */
    public static int size() {
        return REGISTRY.size();
    }

    /**
     * 当前注册的全部弹药（顺序 = 注册顺序，{@code LinkedHashMap} 保证稳定）。
     *
     * <p>给"只需要遍历"的消费者用 —— 目前是 Jade 的 tooltip：它要按弹种各打一行
     * {@code <物品名> ×<n>}，所以得能看到表里所有弹种，而不是只查一种。</p>
     */
    public static java.util.List<SiloLaunchable> all() {
        return java.util.List.copyOf(REGISTRY.values());
    }

    /**
     * 启动时一行：现在有哪些弹能进 silo。
     *
     * <pre>silo vehicles: registered=&lt;n&gt; items=[firecontrolcompat:heavy_air_defense_missile]</pre>
     */
    public static void logRegistered() {
        try {
            StringBuilder ids = new StringBuilder();
            for (SiloLaunchable vehicle : REGISTRY.values()) {
                if (ids.length() > 0) {
                    ids.append(',');
                }
                ids.append(vehicle.itemId());
            }
            FireControlCompat.LOGGER.info("silo vehicles: registered={} items=[{}]",
                    REGISTRY.size(), ids);
        } catch (Throwable ignored) {
            // 诊断行不值得一次崩溃
        }
    }

    /** 一种弹药喜欢的模型缩放；给渲染器做日志用。 */
    public static String describeModel(SiloLaunchable vehicle) {
        if (vehicle == null) {
            return "none";
        }
        ResourceLocation geo = vehicle.modelGeo();
        return geo == null ? "none" : geo.toString();
    }
}

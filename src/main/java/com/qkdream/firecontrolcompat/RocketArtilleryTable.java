package com.qkdream.firecontrolcompat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;

/**
 * 远火（{@code farrocketslauncherhead}）作为火炮底座绑定后的弹道参数。
 *
 * <p>远火现在会被 {@link com.qkdream.firecontrolcompat.mixin.StabilizerBindingHandlerMixin}
 * 当成 {@code CANNON_MOUNT} 交给上游，于是提前量/激光测距走的是<b>火炮那条数据链</b>。
 * 但火箭弹不是炮弹：初速低、阻力大、弹道弯得多，直接套火炮（48N6 那一档）的参数算出来的
 * 提前量会明显偏前。所以这里给远火单独一张表，服务端按<b>绑定槽里的方块</b>取用。</p>
 *
 * <p>参数来源：面包学 2.7.0 火箭弹实体的出膛速度（{@code farrocketslaunchergoProcedure}
 * 里 {@code shoot(…, 1.5F, …)} 与实体自身 gravity/drag），取整后作为标称初速，阻力项按
 * 同口径火箭弹的经验值给，允许按实测再调。</p>
 *
 * <p>用法（服务端）：{@code RocketArtilleryTable.forMount(level, pos)} 拿到表项，
 * 拿不到就返回 {@code null}，调用方应退回火炮默认参数 —— 这样"还没接上"时行为与现在一致。</p>
 */
public final class RocketArtilleryTable {

    /** 一条远火弹道参数。 */
    public record Spec(String blockId, double muzzleVelocity, double dragPerTick,
                       double gravityPerTick, double leadScale) {
    }

    /** 远火：初速约 1.5 格/刻，阻力与重力都明显大于炮弹。 */
    private static final Spec FAR_ROCKETS = new Spec(
            "mianbaos_modernwarfare:farrocketslauncherhead",
            1.5D,   // muzzleVelocity: blocks/tick
            0.008D, // dragPerTick: 速度按此比例衰减
            0.05D,  // gravityPerTick
            1.0D);  // leadScale: 提前量整体缩放（调参用）

    private RocketArtilleryTable() {
    }

    /** 中型火箭炮：管数少、初速略低；数值按标称给，允许实测微调。 */
    private static final Spec MEDIUM_ROCKETS = new Spec(
            "mianbaos_modernwarfare:mediumrocketslauncher",
            1.2D,
            0.010D,
            0.05D,
            1.0D);

    /** 这个方块的火箭弹道参数；不是火箭炮底座返回 {@code null}。 */
    public static Spec forMount(Level level, BlockPos pos) {
        if (level == null || pos == null) {
            return null;
        }
        try {
            String id = String.valueOf(BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()));
            return specForBlockId(id);
        } catch (RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    /**
     * <b>给火控学弹道链用的</b>参数：受 {@link RocketMounts#ROCKET_MOUNT_ENABLED} 门控。
     *
     * <p>开关关着时返回 {@code null}，于是 {@code CannonBallisticsRocketMixin} 不再为火箭炮造
     * 档案、上游照旧用它的火炮口径 —— 这就是"关闭后没有火箭弹道档案"的落点。</p>
     *
     * <p><b>为什么不把 {@link #forMount} 一起关掉</b>：深弹的开火速度取的就是
     * {@code forMount(...).muzzleVelocity()}（与提前量解算同一个数）。把它一起关掉会让深弹在关闭
     * 火箭炮绑定时<b>悄悄换成 7.0 的兜底初速</b>，而要求是"深弹不受影响"。
     * 所以数据留着，只有"造档案"这个动作被门控。</p>
     */
    public static Spec ballisticsFor(Level level, BlockPos pos) {
        if (!RocketMounts.enabled()) {
            return null;
        }
        return forMount(level, pos);
    }

    /**
     * 按方块注册名取参数（{@code blockId} 可带命名空间）。
     *
     * <p>2.7.0 的真实注册名：远火 {@code farrocketslauncherhead}、中型 {@code mediumrocketslauncher}。
     * 只认"头"：{@code …tail} 是底座，不参与弹道。</p>
     */
    public static Spec specForBlockId(String blockId) {
        if (blockId == null) {
            return null;
        }
        String path = blockId.contains(":") ? blockId.substring(blockId.indexOf(':') + 1) : blockId;
        String norm = BeamMissileCompat.normalizeId(path);
        if ("farrocketslauncherhead".equals(norm)) {
            return FAR_ROCKETS;
        }
        if ("mediumrocketslauncher".equals(norm)) {
            return MEDIUM_ROCKETS;
        }
        return null;
    }

    /** 这个方块是不是火箭炮底座（远火 / 中型；只认"头"）。 */
    public static boolean isRocketMount(Level level, BlockPos pos) {
        return forMount(level, pos) != null;
    }

    /** 兼容旧调用名。 */
    public static Spec forBlockId(String blockId) {
        return specForBlockId(blockId);
    }
}

package com.qkdream.firecontrolcompat;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 一种"能装进垂直发射器（silo）并从中发射"的弹药 —— 可复用扩展点。
 *
 * <p>用户要求这条路径可复用（后续新增弹种以后也要走），所以把"装的是谁 / 怎么发射 / 等多久 /
 * 客户端画哪个模型"全部收进这一个接口，具体弹药只是一份注册项：</p>
 *
 * <pre>{@code
 * SiloVehicles.register(new HeavyMissileVehicle());   // 重弹（已注册）
 * SiloVehicles.register(new HeavyMissileVehicle());   // 重型防空导弹
 * }</pre>
 *
 * <p>两个消费方都只认这张表：</p>
 * <ul>
 *   <li>服务端发射：{@link SiloLaunch#requestDelayedLaunch} → 找 {@link SiloVehicles#forBlockEntity}
 *       → 走面包学的 {@code requestLaunch(Runnable)}（开舱盖 + 延迟由它驱动）；</li>
 *   <li>客户端渲染：{@code SiloMissileRenderer} → 同一个查找 → 用 {@link #modelGeo()} /
 *       {@link #modelTexture()} / {@link #modelScale()} 画。</li>
 * </ul>
 */
public interface SiloLaunchable {

    /** 代表这种弹药的物品（也是注册表的键）。 */
    Item item();

    /** 注册名，日志用。 */
    default String itemId() {
        return String.valueOf(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item()));
    }

    /**
     * 这个方块实体里现在有没有这种弹药。
     *
     * <p><b>为什么不是一个"扫容器"就够</b>：面包学的 silo 把重弹记在方块实体的
     * persistent data 里（{@code fcheavy} 这个 double 计数），<b>槽里可能是空的</b>。
     * 所以每种弹药自己决定怎么判断，别在公共代码里写死一种表示法。</p>
     */
    boolean present(BlockEntity blockEntity);

    /** 开舱盖等待的 tick 数；默认取面包学 {@code HATCH_ANIMATION_TICKS} 的同值。 */
    default int hatchDelayTicks() {
        return SiloLaunch.SILO_HATCH_DELAY_TICKS;
    }

    /** 延迟到点后真正生成弹药。返回是否成功。 */
    boolean spawn(ServerLevel level, BlockPos pos, Entity shooter);

    /** 客户端模型：geo 文件。 */
    ResourceLocation modelGeo();

    /** 客户端模型：贴图。 */
    ResourceLocation modelTexture();

    /** 客户端模型：缩放（让模型在 silo 内读作 ~0.8~0.9 格高）。 */
    float modelScale();

    /**
     * 模型自身的<b>实际包围盒</b>（model space，单位 = 方块；GeckoLib 的 geo 是 1 单位 = 1/16 格）。
     *
     * <p>为什么要它：GeckoLib 的模型原点<b>不等于</b>弹体几何中心（48N6 的包围盒中心在
     * {@code (0, 0.125, -0.074)}），而且 {@code GeoObjectRenderer} 自己还会在 pose 里再
     * {@code translate(0.5, 0.51, 0.5)}。想让"弹体中心落在柱体中心"，就得把这两件事一起抵消 ——
     * 用 {@link Transform#pivotX()} 这类值做平移，<b>不写死任何一格偏移</b>。</p>
     *
     * <p>取值来源：直接读 {@code assets/…/geo/48n6.geo.json} 里 53 个 cube 的
     * {@code origin}/{@code size}（cube 自己的 {@code rotation} 绕 <b>bone pivot</b> 转），
     * 取并集后 ÷16。脚本 {@code _sil_geo_bbox.py} 可复算。</p>
     */
    record Bounds(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {

        /** 空包围盒（中心 = 原点）。 */
        public static final Bounds NONE = new Bounds(0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D);

        public double centreX() {
            return (minX + maxX) / 2.0D;
        }

        public double centreY() {
            return (minY + maxY) / 2.0D;
        }

        public double centreZ() {
            return (minZ + maxZ) / 2.0D;
        }

        public double sizeX() {
            return maxX - minX;
        }

        public double sizeY() {
            return maxY - minY;
        }

        public double sizeZ() {
            return maxZ - minZ;
        }
    }

    /**
     * 客户端摆放参数：倾角 / 缩放 / <b>模型包围盒</b> / <b>弹头朝向</b> / <b>顶部下沉量</b>。
     *
     * <p>pose（见 {@code SiloMissileRenderer}）：</p>
     *
     * <pre>{@code
     * translate(柱体中心 - topInset) → YP(-yaw) → XP(+rotX) → scale(scale)
     *                                → translate(-pivot - (0.5, 0.51, 0.5))
     * }</pre>
     *
     * <p>最后那个 translate 干两件事：抵消 {@code GeoObjectRenderer.preRender} 自带的
     * {@code (0.5, 0.51, 0.5)}，并把模型几何中心 {@code pivot} 搬到原点。它在<b>旋转内侧</b>，
     * 所以"弹体中心 = 柱体中心"与倾角无关 —— 转 ±90° 都不需要重新推导补偿方向。</p>
     *
     * @param rotX     绕 X 的旋转角（度，<b>正 = 弹头朝上</b>）：{@code XP(+90)} 把弹头搬到 +Y。
     *                 完全竖直 ⇒ 90。
     * @param scale    统一缩放
     * @param bounds   模型实际包围盒（model space，方块单位）
     * @param noseZ    弹头在模型空间指向的 <b>Z 分量</b>（单位向量）：
     *                 48N6 实测是 <b>-1</b>（弹头朝 -Z，鼻锥 bone {@code frustum_1/frustum_2} 在
     *                 z=-17/-23）。这个符号<b>不能靠猜</b>：用户实测 {@code XP(-90)} 时"尾巴朝上"
     *                 反证了弹头在 -Z。日志 {@code orient nose=} 用它判定。
     * @param topInset 整发弹再<b>往下沉</b>多少格（用户报"顶部略微冒头"）：
     *                 3 格长的弹体在 3 格柱体里正好齐平顶面，视觉上会与仓盖/井口贴住或穿出，
     *                 所以留一点余量。日志 {@code fit-check topOver=} 会验 {@code topOver<=0}。
     */
    record Transform(float rotX, float scale, Bounds bounds, double noseZ, double topInset) {

        /** 只给倾角与缩放：包围盒按原点、弹头按 -Z、不额外下沉。 */
        public static Transform of(float rotX, float scale) {
            return new Transform(rotX, scale, Bounds.NONE, -1.0D, 0.0D);
        }

        /** 包围盒中心 = 模型几何中心（要搬到原点的那个点）。 */
        public double pivotX() {
            return bounds.centreX();
        }

        public double pivotY() {
            return bounds.centreY();
        }

        public double pivotZ() {
            return bounds.centreZ();
        }

        /** 弹体长度（沿模型长轴 = Z，缩放前）。 */
        public double modelLength() {
            return bounds.sizeZ();
        }
    }

    /** 默认摆放：不倾、用 {@link #modelScale()}、包围盒按原点。新弹药按需要覆盖。 */
    default Transform transform() {
        return Transform.of(0.0F, modelScale());
    }
}

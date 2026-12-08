package com.qkdream.firecontrolcompat;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 重型防空导弹作为"可从 silo 发射的弹药"的那份注册项。
 *
 * <h2>装填表示法（这是之前"认不到"的根因）</h2>
 *
 * <p>面包学的 silo 把重弹记在方块实体的 persistent data 里：
 * {@code getPersistentData().getDouble("fcheavy") > 0}（见
 * {@code HeavyAirDefenseCompat.HEAVY_AA_AMMO_KEY}）。<b>容器槽里通常是空的</b> ——
 * 所以早期版本"扫容器找物品"永远返回 false：模型不画、{@code requestLaunch} 的闸门也过不了。
 * {@link #present} 因此<b>两条都认</b>：tag 计数 &gt; 0，或槽里确实有那个物品。</p>
 */
public final class HeavyMissileVehicle implements SiloLaunchable {

    private final Item item;

    public HeavyMissileVehicle(Item item) {
        this.item = item;
    }

    @Override
    public Item item() {
        return item;
    }

    @Override
    public boolean present(BlockEntity blockEntity) {
        if (blockEntity == null) {
            return false;
        }
        // ① 面包学自己的记法：persistent data 的 fcheavy 计数
        try {
            if (blockEntity.getPersistentData().getDouble(HeavyAirDefenseCompat.HEAVY_AA_AMMO_KEY)
                    > 0.0D) {
                return true;
            }
        } catch (Throwable ignored) {
            // 读不到就看槽
        }
        // ② 槽里真的有那个物品（其它装填路径 / 手动放进容器）
        try {
            if (blockEntity instanceof net.minecraft.world.Container container) {
                for (int slot = 0; slot < container.getContainerSize(); slot++) {
                    net.minecraft.world.item.ItemStack stack = container.getItem(slot);
                    if (stack != null && !stack.isEmpty() && stack.getItem() == item
                            && stack.getCount() > 0) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
            // 读不到就当没有
        }
        return false;
    }

    /** 走现有的重弹发射路径，不另写一套。 */
    @Override
    public boolean spawn(ServerLevel level, BlockPos pos, Entity shooter) {
        try {
            return HeavyAirDefenseCompat.tryLaunchSilo(level, pos.getX(), pos.getY(), pos.getZ());
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 与飞行中那一发同源的模型：48N6 的 geo + 贴图。 */
    @Override
    public ResourceLocation modelGeo() {
        return ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "geo/48n6.geo.json");
    }

    @Override
    public ResourceLocation modelTexture() {
        return ResourceLocation.fromNamespaceAndPath("firecontrolcompat",
                "textures/entity/48n6texture.png");
    }

    /**
     * 模型<b>已经是</b> 3.000 格长（geo 的 Z 跨度 48 单位 = 48/16 格），所以缩放就是 1.0。
     *
     * <p>旧值 {@code 3.0/2.94 ≈ 1.02} 来自"geo 约 2.94 格"的估算；实测 {@code 48n6.geo.json}
     * 的 Z 跨度是 <b>48.0</b> 单位（见 {@link #GEO_BOUNDS}），按 2.94 缩放会让弹体变成
     * 3.06 格、比 3 格高的井还长 —— 这是"整发弹偏出井外"的部分原因。</p>
     */
    @Override
    public float modelScale() {
        return 1.0F;
    }

    /**
     * 48N6 的实测包围盒（model space，单位 = 格 = geckolib 单位 ÷ 16）。
     *
     * <h2>怎么算出来的</h2>
     *
     * <p>{@code assets/firecontrolcompat/geo/48n6.geo.json}：5 个 bone、53 个 cube，
     * 每个 cube 取 {@code origin} 与 {@code origin + size} 的 8 个角，并集后 ÷16：</p>
     *
     * <pre>
     * geckolib 单位 min=(-3.706, -2.122, -25.000)  max=(3.706, 6.707, 23.000)
     * 尺寸            ( 7.413,  8.829,  48.000) ⇒ (0.463, 0.552, 3.000) 格
     * 几何中心        ( 0.000,  2.293,  -1.000) ⇒ (0.000, 0.143, -0.0625) 格
     * 弹体轴向 = Z，长度 = 48 单位 = 3 格
     * </pre>
     *
     * <p>{@code origin+size} 是保守盒（不做 cube 自带 rotation 的凸包）：鳍尖再多出约
     * 0.01 格，对居中无影响。复算脚本：{@code _sil_geo_bbox.py}。</p>
     */
    private static final SiloLaunchable.Bounds GEO_BOUNDS = new SiloLaunchable.Bounds(
            -3.706D / 16.0D, -2.122D / 16.0D, -25.000D / 16.0D,
            3.706D / 16.0D, 6.707D / 16.0D, 23.000D / 16.0D);

    /**
     * 顶部下沉量（格）：用户实测"弹体顶部略微冒头"。
     *
     * <p>3 格长的弹体放进 3 格高的柱体，AABB 顶面正好与柱体顶面<b>齐平</b>
     * （{@code fit-check topOver=0.000}）；而包围盒是用 {@code origin+size} 拼的立方体，比真实弹体
     * 粗（鳍尖再多约 0.01 格），井口还有仓盖模型 —— 齐平就等于视觉上顶住/穿出去。
     * 所以整发弹再往下沉 0.05 格（≈1.6 cm），日志验 {@code topOver<=0}。</p>
     *
     * <p>这是唯一的一处参数：玩家还觉得冒头就把它调大，别去动 pose。</p>
     */
    private static final double TOP_INSET = 0.05D;

    /**
     * 用户 2026-11 指定：<b>完全竖直、弹头朝上</b>、长度 3 格、弹体中心落在 3 格高柱体的中心。
     *
     * <h2>① rotX = 90（正号 = 弹头朝上）：弹体轴向是 Z ⇒ 绕 X 转 90° 才竖直</h2>
     *
     * <p>上一版 {@code rotX=80} 只转了 80°，看起来必然斜 10°；现在 90°，完全竖直。</p>
     *
     * <p><b>符号（用户实测倒推出的关键事实）</b>：上一版渲染器取 {@code XP(-90)}，用户看到的是
     * <b>尾巴朝上、弹头朝下</b>。反推：{@code XP(-90)} 把 {@code (0,0,-1)} 映射到 {@code -Y}，
     * 所以 48N6 的<b>弹头在 -Z</b>（鼻锥 bone {@code frustum_1}/{@code frustum_2} 也在
     * z=-17/-23，与几何一致）。{@code HeavyAaMissileRenderer} 注释里写的 "nose towards +Z"
     * 对这个 geo 是错的，别信注释、信实测。</p>
     *
     * <p>于是"弹头朝上"= {@code XP(+90)}：把 {@code (0,0,-1)} 映射到 {@code +Y}。
     * 与 {@code NevaLauncherBlockRenderer}（弹头朝 -Z 的模型用 {@code XP(+90)} 站起来）
     * 是同一个写法。</p>
     *
     * <h2>② scale = 1.0：模型本来就是 3 格</h2>
     *
     * <h2>③ 居中：减掉几何中心</h2>
     *
     * <p>模型原点不是几何中心：包围盒中心在 {@code (0, +0.143, -0.0625)} 格。渲染器把这个补偿
     * 放在 pose 的<b>旋转内侧</b>（{@code scale} 之后、{@code render} 之前），所以
     * "弹体中心 = 柱体中心"与 {@code rotX} 的正负无关 —— 倒转 180° 不需要重新推导补偿方向，
     * 由 {@code world-aabb} 那行自证（中心仍等于柱体中心、{@code inside=true}）。</p>
     *
     * <h2>④ 顶部再下沉 {@link #TOP_INSET}</h2>
     *
     * <p>居中之后顶面正好齐平柱体顶面，视觉上会冒头；往下沉 0.05 格留余量。</p>
     */
    @Override
    public Transform transform() {
        // noseZ = -1.0：弹头朝 -Z（用户实测反推 + 鼻锥 bone 位置双向确认）
        // topInset = 0.05：用户报"顶部略微冒头" ⇒ 整发弹再下沉 0.05 格
        return new Transform(90.0F, 1.0F, GEO_BOUNDS, -1.0D, TOP_INSET);
    }
}

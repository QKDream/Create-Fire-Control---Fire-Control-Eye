package com.qkdream.firecontrolcompat.entity;

import com.qkdream.firecontrolcompat.AaWeaponSlots;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 巡航导弹的<b>专属弹体</b>（{@code firecontrolcompat:cruise_missile}，本轮，方案 A）。
 *
 * <h2>为什么不继续借 {@code heavy_aa_tanshe}</h2>
 *
 * <p>上一版巡航弹直接 spawn 防空弹那一型，于是把防空弹的三件东西一起继承了 —— 而这三件对一枚
 * 掠地巡航弹全都是错的（用户实测「飞一段距离就自爆」）：</p>
 *
 * <ol>
 *   <li><b>近炸引信</b>：起飞 {@code PROXIMITY_ARM_DISTANCE} 格后，任何进入
 *       {@code beamProximityRange()} 的实体/Sable 结构都引爆。巡航弹是掠地飞的，这条等于
 *       「飞过的地形/载具把它自己炸了」。巡航弹唯一的引爆方式是<b>碰炸</b>（
 *       命中交给上游自己的爆炸）。</li>
 *   <li><b>前置点引导</b>（{@code mathTick} 里的 lead/guidancePoint）：会和我们的
 *       {@code steer}（飞向雷达锁定点）抢方向盘。</li>
 *   <li><b>自毁寿命</b>：防空弹 600 tick 的截断；巡航弹要飞几公里，另外它有自己的
 *       {@code maxLifetimeTicks}。</li>
 * </ol>
 *
 * <p>所以这一型把上面三件<b>全部关掉</b>，只保留基类的运动学（速度、朝向、无重力）与我们的驱动
 * （贴地 3 格、飞向锁定点、命中换 SAP 0.8 马赫）。基类里那三处判断都写成虚方法/保护方法，
 * 这里逐个覆写，不需要在别处加分支。</p>
 *
 * <p>渲染暂时复用重型防空弹的渲染器与 48N6 geo（用户口径：先能跑，外观后续再换）。</p>
 */
public class CruiseMissileEntity extends HeavyAirDefenseMissileEntity {

    /** 巡航弹自己的寿命上限，tick（60 s，0.8 马赫下可飞约 8000 格）。 */
    public static final int CRUISE_LIFETIME_TICKS = 1200;

    public CruiseMissileEntity(EntityType<? extends CruiseMissileEntity> type, Level level) {
        super(type, level);
        // 这一型从出生起就是巡航弹，不依赖发射方去写 kind（写不到也照样正确）。
        this.firecontrolcompat$setKind(AaWeaponSlots.Kind.CRUISE);
    }

    /** 不装防空弹的近炸引信：巡航弹只碰炸。 */
    @Override
    protected double initialProximityRadius() {
        return 0.0D;
    }

    /** 没有防空弹的安全引信。 */
    @Override
    protected boolean hasSafetyFuse() {
        return false;
    }

    /** 没有防空弹的起飞助推窗口（那一套是给垂直发射的防空弹用的）。 */
    @Override
    protected boolean hasLaunchBoost() {
        return false;
    }

    /** 不接束：这一型不再由本模组驱动（返回 null 即"没有引导点"）。 */
    @Override
    protected Vec3 guidancePoint() {
        return null;
    }

    /** 自己的寿命上限（见 {@link #CRUISE_LIFETIME_TICKS}）。 */
    @Override
    protected int maxLifetimeTicks() {
        return CRUISE_LIFETIME_TICKS;
    }

    /** 命中时由 SAP 战斗部接管，母弹自己不炸。 */
    @Override
    protected float explosionStrength() {
        return 0.0F;
    }
}

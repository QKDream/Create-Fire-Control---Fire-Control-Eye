package com.qkdream.firecontrolcompat.client.model;

import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * 一个<b>没有实体、没有动画</b>的 GeckoLib 动画宿主，只为了让重弹的 {@code GeoModel}
 * 能在方块实体渲染器（BER）里被画出来。
 *
 * <h2>为什么需要它</h2>
 *
 * <p>{@code GeoModel<T extends GeoAnimatable>} 与 {@code GeoObjectRenderer<T>} 都要求一个
 * {@link GeoAnimatable} 实例 —— 它们只用它取模型/贴图资源与动画控制器，并不要求它是实体。
 * 所以我们不去伪造一个 {@code HeavyAirDefenseMissileEntity}（那要 EntityType + Level，
 * 每个方块实体一份，代价与风险都不合理），而是给一个<b>单例</b>：</p>
 *
 * <ul>
 *   <li>{@link #registerControllers} 空实现 —— 这个模型没有动画文件（
 *       {@code getAnimationResource} 返回 null），注册控制器没有意义；</li>
 *   <li>{@link #getTick} 返回 {@code 0} —— 姿势固定，不随时间变化；</li>
 *   <li>{@link #getAnimatableInstanceCache} 用一个空缓存，满足接口要求。</li>
 * </ul>
 *
 * <p>于是 BER 里画出来的就是<b>重弹本体那份 geo 模型</b>，不是占位盒。</p>
 */
public final class SiloMissileAnimatable implements GeoAnimatable {

    /** 单例：没有状态，所有 silo 共用。 */
    public static final SiloMissileAnimatable INSTANCE = new SiloMissileAnimatable();

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private SiloMissileAnimatable() {
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // 没有动画文件：静态姿势
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    @Override
    public double getTick(Object entity) {
        return 0.0D;
    }
}

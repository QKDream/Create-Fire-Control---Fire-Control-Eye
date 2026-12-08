package com.qkdream.firecontrolcompat.client.model;

import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/**
 * silo 里那发弹的 <b>GeckoLib 模型（参数化）</b>：geo 与贴图由 {@code SiloLaunchable} 注册项给出。
 *
 * <p>这样"重弹用 48N6"不再写死在这个类里 —— 后续新增弹种以后注册自己的 geo/贴图，
 * {@code SiloMissileRenderer} 会给它建一个独立的 {@code GeoObjectRenderer}，不用改一行渲染代码。</p>
 *
 * <p>动画宿主是 {@link SiloMissileAnimatable}（没有实体、姿势固定），
 * 这也是 BER 里能直接调 {@code GeoObjectRenderer#render} 的原因。</p>
 */
public class SiloMissileModel extends GeoModel<SiloMissileAnimatable> {

    private final ResourceLocation model;
    private final ResourceLocation texture;

    public SiloMissileModel(ResourceLocation model, ResourceLocation texture) {
        this.model = model;
        this.texture = texture;
    }

    @Override
    public ResourceLocation getModelResource(SiloMissileAnimatable animatable) {
        return model;
    }

    @Override
    public ResourceLocation getTextureResource(SiloMissileAnimatable animatable) {
        return texture;
    }

    @Override
    public ResourceLocation getAnimationResource(SiloMissileAnimatable animatable) {
        // 没有动画文件：静态姿势（仓盖动画由面包学的 BE 自己播，不在这里）
        return null;
    }
}

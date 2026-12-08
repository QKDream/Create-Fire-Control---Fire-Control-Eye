package com.qkdream.firecontrolcompat.datalink;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;

/** 数据链吊舱：外挂式节点，模型借用面包学的电子干扰吊舱。 */
public class DatalinkPodBlock extends DatalinkBlock {

    public static final MapCodec<DatalinkPodBlock> CODEC = simpleCodec(DatalinkPodBlock::new);

    public DatalinkPodBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }
}
package com.qkdream.firecontrolcompat.datalink;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;

/** 数据链天线：固定式节点，模型借用面包学的反导雷达。 */
public class DatalinkAntennaBlock extends DatalinkBlock {

    public static final MapCodec<DatalinkAntennaBlock> CODEC = simpleCodec(DatalinkAntennaBlock::new);

    public DatalinkAntennaBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }
}
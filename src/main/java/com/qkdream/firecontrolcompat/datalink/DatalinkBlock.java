package com.qkdream.firecontrolcompat.datalink;

import com.qkdream.firecontrolcompat.FireControlCompat;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 数据链节点（吊舱 / 天线）的共同部分：一个朝向、一个方块实体、右键换频段。
 *
 * <h2>为什么是"右键换频段"而不是一个新界面</h2>
 *
 * <p>火控学的 IFF 用的是它自己那块 {@code IffTransponderBlockEntity.setChannel(String)} 屏幕，
 * 那是它自己的 GUI 类，本模组既拿不到也不好替它画。数据链只要"能读能写、写进 BE、蓝图复制带走"，
 * 所以这里用最稳的一条：<b>空手右键把频段 1→8 循环</b>（每次都给一行日志），另外提供
 * {@code /firecontrolcompat datalink <1..8>} 精确设置（看向方块时）。
 * 频段写在 {@code saveAdditional} 里 ⇒ 拆装/存档/蓝图复制都会带走；写的时候 {@code setChanged()} +
 * {@code sendBlockUpdated}，客户端与相邻逻辑立刻看到。</p>
 */
public abstract class DatalinkBlock extends HorizontalDirectionalBlock implements net.minecraft.world.level.block.EntityBlock {

    protected DatalinkBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DatalinkBlockEntity(pos, state);
    }

    /**
     * 右键打开频段界面（1..8 选一个）。
     *
     * <p>绑定<b>不</b>在这里做：数据链节点和火控学的其它部件一样，由计算机自己的绑定界面列出并
     * 点选（见 {@code DatalinkBindableMixin}）。这里只负责频段。</p>
     */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
            // 服务端只负责"请打开界面"，界面本身是客户端的普通 Screen（见 DatalinkFreqScreen）。
            int frequency = 0;
            try {
                if (level.getBlockEntity(pos) instanceof DatalinkBlockEntity node) {
                    frequency = node.frequency();
                }
            } catch (Throwable ignored) {
                frequency = 0;
            }
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(serverPlayer,
                    new com.qkdream.firecontrolcompat.network.DatalinkOpenPayload(pos, frequency));
        }
        return InteractionResult.SUCCESS;
    }
}
package com.qkdream.firecontrolcompat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 把 {@code firecontrolcompat:rocket_depth_charge} 装进面包学中型火箭炮 / 中型火箭巢。
 *
 * <h2>上游的装填入口（2.7.0，javap 实证）</h2>
 *
 * <p>方块 {@code mianbaos_modernwarfare:mediumrocketslauncher}（{@code MediumrocketslauncherBlock}）
 * 的 {@code useWithoutItem} 里只调一次
 * {@code MediumrocketpodreloadProcedure.execute(LevelAccessor, double x, double y, double z,
 * BlockState, Entity)}；那个 procedure 只认两个物品：</p>
 *
 * <ul>
 *   <li>{@code MianbaosModernwarfareModItems.ROCKETS} = {@code mianbaos_modernwarfare:rockets}</li>
 *   <li>{@code MianbaosModernwarfareModItems.ROCKETS_VISUAL_GUIDED} =
 *       {@code mianbaos_modernwarfare:rockets_visual_guided}</li>
 * </ul>
 *
 * <p>两者都走 {@code ItemStack#getItem() == <那个 DeferredHolder>.get()} 的严格相等比较，所以深弹
 * 永远进不去。容量按方块写死：{@code mediumrocketslauncher} 16 发、
 * {@code medium_rocket_pod_type_1} 14、{@code _2} 36、{@code _3} 9；弹药存在方块实体的
 * {@code Container} 槽 0（上游自己也是读/写槽 0，包在 {@code WorldlyContainer} 里）。</p>
 *
 * <h2>这里做什么</h2>
 *
 * <p><b>只加一条独立分支</b>：手里拿的是深弹、槽 0 空着或已经是深弹、且没满，就写进槽 0 并扣手上一发。
 * 任何一条不满足都返回 {@code false}，让上游原样跑 —— 面包学自己的两种火箭弹判定一个字都没改。</p>
 *
 * <p>写回按<b>实际物品</b> {@code held.copyWithCount(after)}，不写死弹种；创造模式按上游口径直接补满
 * 一个弹匣。</p>
 */
public final class RocketDepthChargeLoad {

    /** 中型火箭炮（发射器本体）的弹匣容量。 */
    private static final int MEDIUM_LAUNCHER = 16;

    /** 中型火箭巢三种型号的容量。 */
    private static final int POD_TYPE_1 = 14;
    private static final int POD_TYPE_2 = 36;
    private static final int POD_TYPE_3 = 9;

    private static boolean logged;

    private RocketDepthChargeLoad() {
    }

    /**
     * 尝试把玩家手上的深弹装一发进这个方块的槽 0。
     *
     * @return {@code true} 只有一种情况：已写进槽 0，调用方应当取消上游的装填 procedure
     */
    public static boolean tryLoad(Level level, BlockPos pos, BlockState state, Entity actor) {
        if (level == null || pos == null || state == null || actor == null) {
            return false;
        }
        if (level.isClientSide()) {
            // 客户端只负责音效：让上游去放（它对深弹什么也不做，也不写方块）
            return false;
        }
        ItemStack held = actor instanceof LivingEntity living ? living.getMainHandItem() : ItemStack.EMPTY;
        if (held.isEmpty() || !held.is(BeamMissileRegistry.ROCKET_DEPTH_CHARGE.get())) {
            return false;
        }
        int capacity = capacityOf(state);
        if (capacity <= 0) {
            // 不是中型火箭炮这一族：交给上游
            return false;
        }
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (!(blockEntity instanceof Container container)) {
            return false;
        }
        ItemStack stored = container.getItem(0);
        if (!stored.isEmpty() && !ItemStack.isSameItemSameComponents(stored, held)) {
            // 槽里已经是别的弹种（面包学的 rockets / visual guided）：不抢
            return false;
        }
        int have = stored.isEmpty() ? 0 : stored.getCount();
        if (have >= capacity) {
            return false;
        }
        boolean creative = creative(actor);
        int after = creative ? capacity : have + 1;
        // 写回按实际物品，不写死弹种
        container.setItem(0, held.copyWithCount(after));
        container.setChanged();
        if (!creative) {
            held.shrink(1);
        }
        // 与槽 0 同步上游的 ammo 计数：面包学的开火 procedure 只看 persistent data 的
        // getDouble("rockets")，不写它的话这门炮的 HUD 显示 0 发、开火分支也进不去。
        // 装填这条路只有一种弹种（槽里是别的弹种时上面已经 return），所以计数 = 槽里数量是安全的。
        firecontrolcompat$syncRockets(blockEntity, after);
        firecontrolcompat$log(level, pos, state, after, capacity, creative);
        return true;
    }

    /** 把 {@code rockets} 写成槽 0 的实际数量，让面包学自己的余弹显示与开火分支能对上。 */
    private static void firecontrolcompat$syncRockets(BlockEntity blockEntity, int count) {
        try {
            if (blockEntity != null) {
                blockEntity.getPersistentData().putDouble("rockets", count);
            }
        } catch (Throwable ignored) {
            // 写不进计数不影响装填：开火那边以槽 0 的数量为准
        }
    }

    /**
     * 按方块注册名给容量；不是中型火箭炮这一族返回 0。
     *
     * <p>装填（{@link #tryLoad}）和开火（{@link RocketDepthChargeFire#tryFire}）用的是同一张表，
     * 所以"能装进去"和"能打出来"认的永远是同一批方块。</p>
     */
    public static int capacityOf(BlockState state) {
        try {
            String id = BeamMissileCompat.normalizeId(
                    BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath());
            if ("mediumrocketslauncher".equals(id)) {
                return MEDIUM_LAUNCHER;
            }
            if ("mediumrocketpodtype1".equals(id)) {
                return POD_TYPE_1;
            }
            if ("mediumrocketpodtype2".equals(id)) {
                return POD_TYPE_2;
            }
            if ("mediumrocketpodtype3".equals(id)) {
                return POD_TYPE_3;
            }
        } catch (Throwable ignored) {
            // 读不到注册名：当它不认识
        }
        return 0;
    }

    /** 上游的 {@code getEntityGameType}：服务端看 gameMode，拿不到按生存算。 */
    private static boolean creative(Entity actor) {
        try {
            if (actor instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
                return serverPlayer.gameMode.getGameModeForPlayer() == GameType.CREATIVE;
            }
            if (actor instanceof Player player) {
                return player.isCreative();
            }
        } catch (Throwable ignored) {
            // 读不到就按生存处理：只多扣一发，不会白给
        }
        return false;
    }

    /** 一次一条：进弹成功时把方块 / 物品 / 数量打出来，玩家日志里能直接对账。 */
    private static void firecontrolcompat$log(Level level, BlockPos pos, BlockState state,
            int count, int capacity, boolean creative) {
        if (logged) {
            return;
        }
        logged = true;
        try {
            FireControlCompat.LOGGER.info(
                    "depth-charge load: block={} pos={} slot=0 item={} count={}/{} creative={}",
                    BuiltInRegistries.BLOCK.getKey(state.getBlock()), pos,
                    BeamMissileRegistry.ROCKET_DEPTH_CHARGE.get(),
                    count, capacity, creative);
        } catch (Throwable ignored) {
            // 诊断行不值得一次崩溃
        }
    }
}

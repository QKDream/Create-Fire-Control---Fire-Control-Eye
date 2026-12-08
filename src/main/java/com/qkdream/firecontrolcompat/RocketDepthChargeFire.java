package com.qkdream.firecontrolcompat;

import com.hooya.stabilizedturret.content.controller.BindingRef;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 让装进面包学火箭炮 / 火箭巢的 {@code firecontrolcompat:rocket_depth_charge} 真的能打出去，
 * 并且<b>每一条入口都扣弹</b>。
 *
 * <h2>三条入口（全部由字节码定位）</h2>
 *
 * <ol>
 *   <li><b>红石</b>：{@code MediumrocketslauncherBlock#neighborChanged} /
 *       {@code MediumrocketpodBlock#neighborChanged} → {@code MediumrocketpodgoProcedure.execute}
 *       （{@code (LevelAccessor,DDD,BlockState)V}）。面包学自己的路。</li>
 *   <li><b>火控学火炮底座</b>：{@code CannonMountCompat#applyVirtualFireSignal(BlockEntity, boolean)}
 *       —— 火控把"开火"当成方块的某个布尔属性去写。面包学的火箭方块<b>只有一个 {@code facing} 属性、
 *       没有那个布尔属性</b>，所以这条信号对它们等于石沉大海：绑成 {@code CANNON_MOUNT} 的火箭炮在
 *       火控面板上按开火，什么也不会发生。这里直接在信号点上补一发。</li>
 *   <li><b>火控学火箭巢</b>：{@code MianbaoRocketPodCompat#fireOne(Level, BindingRef)}。
 *       它按 {@code PodFamily.fireProcedure} <b>反射</b>调用面包学的 procedure（{@code MEDIUM} /
 *       {@code TYPE_1/2/3} 的 {@code fireProcedure} 都是 {@code MediumrocketpodgoProcedure}），
 *       所以与第 1 条共用同一个扣弹函数，只是 {@code path=} 不同。</li>
 * </ol>
 *
 * <h2>扣弹</h2>
 *
 * <p>写回按<b>实际物品</b> {@code held.copyWithCount(n)}，不写死弹种；同时把 {@code rockets}
 * 计数一起减，火箭炮的 HUD 余弹与实际弹数不会分叉。每次扣弹一行
 * {@code depth-charge consume: before=… after=… path=…}。</p>
 */
public final class RocketDepthChargeFire {

    /** 出膛点沿朝向的前移量，与上游 procedure 里的 2.6 一致。 */
    private static final double MUZZLE_OFFSET = 2.6D;

    /** 上游 procedure 没给这条路径参数时的兜底初速（格/tick）。 */
    private static final double FALLBACK_SPEED = 7.0D;

    /**
     * 深弹自己的标记键（自定义，避免与面包学已有 tag 冲突）。
     *
     * <p>{@code RocketHeDepthChargeMixin} 只在这个键为 true 时才接管 — 原生火箭弹一个字段都不碰。</p>
     */
    public static final String DEPTH_CHARGE_TAG = "fccDepthCharge";

    /**
     * 同一个方块的发射冷却（tick）。
     *
     * <p>火控的"虚拟开火信号"是<b>每 tick</b> 都来的：没有这个闸，按住开火键就是每 tick 一发。
     * 10 tick = 0.5 秒，与面包学火箭炮自己的节拍同量级。</p>
     */
    private static final int FIRE_COOLDOWN_TICKS = 10;

    /** 每个方块上一次真正出膛的游戏刻。 */
    private static final Map<Long, Long> LAST_FIRE = new ConcurrentHashMap<>();

    /** 已经打过"出膛"日志的方块，一台一次，免得刷屏。 */
    private static final Map<Long, Boolean> FIRE_LOGGED = new ConcurrentHashMap<>();

    /** 已经打过"这条入口没打出去"日志的（方块,入口）组合，最多 8 条。 */
    private static final Map<Long, Boolean> SKIPPED_LOGGED = new ConcurrentHashMap<>();

    private RocketDepthChargeFire() {
    }

    /** 面包学 procedure 那条入口（{@code MediumrocketpodgoProcedure}）：坐标 + 方块状态。 */
    public static boolean tryFire(net.minecraft.world.level.LevelAccessor levelAccessor,
            double x, double y, double z, BlockState state, String path) {
        if (!(levelAccessor instanceof ServerLevel level) || level.isClientSide()) {
            // 客户端只负责音效（上游的客户端分支就是放一声），不动它
            return false;
        }
        return tryFire(level, BlockPos.containing(x, y, z), state, path);
    }

    /** 火控那条入口（{@code CannonMountCompat}）：只给方块坐标。 */
    public static boolean tryFire(Level level, BlockPos pos, String path) {
        if (level == null || pos == null || level.isClientSide()) {
            return false;
        }
        return tryFire(level, pos, level.getBlockState(pos), path);
    }

    /** 火控那条入口的 {@link BindingRef} 版本。 */
    public static boolean tryFire(Level level, BindingRef ref, String path) {
        return ref != null && ref.pos() != null && tryFire(level, ref.pos(), path);
    }

    /**
     * 槽 0 是深弹就替上游打这一发。
     *
     * @return {@code true} = 已经打出并扣弹，调用方必须取消上游；{@code false} = 交给上游
     */
    private static boolean tryFire(Level level, BlockPos pos, BlockState state, String path) {
        if (level.isClientSide() || state == null) {
            return false;
        }
        if (RocketDepthChargeLoad.capacityOf(state) <= 0) {
            // 不是中型火箭炮这一族：不抢
            return false;
        }
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (!(blockEntity instanceof Container container) || container.getContainerSize() <= 0) {
            firecontrolcompat$logSkip(pos, path, "no-container");
            return false;
        }
        ItemStack stored = container.getItem(0);
        if (stored == null || stored.isEmpty()
                || !stored.is(BeamMissileRegistry.ROCKET_DEPTH_CHARGE.get())) {
            // 不是深弹（面包学自己的 rockets / visual guided）：不抢。
            // 但**要把槽 0 到底是什么说出来** —— "某个入口不扣弹"最常见的原因就是那条路拿到的
            // 方块实体不是装着弹的那一个（例如入口给的是尾部/底座的坐标）。
            firecontrolcompat$logSkip(pos, path, stored == null || stored.isEmpty()
                    ? "slot0-empty" : "slot0=" + String.valueOf(
                            net.minecraft.core.registries.BuiltInRegistries.ITEM
                                    .getKey(stored.getItem())));
            return false;
        }
        long now = level.getGameTime();
        Long last = LAST_FIRE.get(pos.asLong());
        if (last != null && now - last < FIRE_COOLDOWN_TICKS) {
            // 冷却中：信号还按着，但这一 tick 不出膛
            return false;
        }
        // ★ 2026-11 第五轮：不再 spawn 本模组自己的实体，而是 spawn **面包学的 HE 火箭弹实体**
        // {@code mianbaos_modernwarfare:rocket_he_tanshe} —— 正是 {@code MediumrocketpodgoProcedure}
        // 在偏移 691 处 {@code new RocketHETansheEntity(...)} 的那一型 —— 再打自定义 tag
        // {@link #DEPTH_CHARGE_TAG}。于是飞行、尾焰、尾烟、命中爆炸、音效全部<b>继承面包学</b>；
        // 我们只在 {@code RocketHeDepthChargeMixin} 里补"入水行为 + 7 格起爆"。
        net.minecraft.world.entity.Entity round;
        try {
            round = net.mcreator.myfirstmod.init.MianbaosModernwarfareModEntities.ROCKET_HE_TANSHE
                    .get().create(level);
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info(
                    "depth-charge fire: path={} spawn-failed={} verdict=aborted", path,
                    String.valueOf(failure));
            return false;
        }
        if (round == null) {
            return false;
        }
        // 打 tag：自定义键，避免与面包学自己的 tag 冲突
        round.getPersistentData().putBoolean(DEPTH_CHARGE_TAG, true);
        Direction facing;
        try {
            facing = BeamMissileCompat.facing(level, pos);
        } catch (Throwable ignored) {
            facing = Direction.NORTH;
        }
        Vec3 direction = new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        if (direction.lengthSqr() < 1.0E-6D) {
            direction = new Vec3(0.0D, 0.0D, 1.0D);
        }
        direction = direction.normalize();
        // ★ 头瞄落地：火箭炮没有可旋转轴承（"头瞄"对它唯一有意义的形态），所以出膛方向
        // 取射手视线；找不到射手才退回方块 facing（原行为）。
        Vec3 aim = HeadAimLaunchDirection.directionFor(level, pos);
        if (aim != null) {
            direction = aim;
        }
        Vec3 muzzle = Vec3.atCenterOf(pos).add(direction.scale(MUZZLE_OFFSET));
        double speed = firecontrolcompat$speed(level, pos);
        round.setPos(muzzle.x, muzzle.y, muzzle.z);
        round.setDeltaMovement(direction.scale(speed));
        if (!level.addFreshEntity(round)) {
            return false;
        }
        // 扣弹：槽 0 与 rockets 计数一起走，不然 HUD 与实物对不上
        int before = stored.getCount();
        int after = Math.max(0, before - 1);
        container.setItem(0, after <= 0 ? ItemStack.EMPTY : stored.copyWithCount(after));
        container.setChanged();
        double rocketBefore = firecontrolcompat$rockets(blockEntity);
        double rocketAfter = Math.max(0.0D, rocketBefore - 1.0D);
        blockEntity.getPersistentData().putDouble("rockets", rocketAfter);
        LAST_FIRE.put(pos.asLong(), now);
        firecontrolcompat$log(level, pos, state, before, after, rocketBefore, rocketAfter,
                direction, speed, muzzle, path);
        // 上游的发射音在物品闸**之后**，我们取消了上游，所以自己补一声。
        try {
            BeamMissileCompat.playLaunchSound(level, pos, 6.0F, 0.85F);
        } catch (Throwable ignored) {
            // 没有声音不影响这一发
        }
        return true;
    }

    /**
     * "这条入口没打出去"的诊断：一句话说明槽 0 到底是什么。
     *
     * <p>同一个方块最多打 8 条，够把三条入口都覆盖到，又不会在每 tick 的开火信号下刷屏。</p>
     */
    private static void firecontrolcompat$logSkip(BlockPos pos, String path, String why) {
        long key = pos.asLong() * 31L + path.hashCode();
        if (SKIPPED_LOGGED.size() >= 8 || SKIPPED_LOGGED.putIfAbsent(key, Boolean.TRUE) != null) {
            return;
        }
        try {
            FireControlCompat.LOGGER.info(
                    "depth-charge consume: path={} skipped={} pos={} note=slot0-holds-no-depth-charge",
                    path, why, pos);
        } catch (Throwable ignored) {
            // 诊断行不值得一次崩溃
        }
    }

    /** 初速：优先用火箭炮那张表（提前量解算用的就是同一个数），拿不到才用上游的 7.0。 */    private static double firecontrolcompat$speed(Level level, BlockPos pos) {
        try {
            RocketArtilleryTable.Spec spec = RocketArtilleryTable.forMount(level, pos);
            if (spec != null && spec.muzzleVelocity() > 0.0D) {
                return spec.muzzleVelocity();
            }
        } catch (Throwable ignored) {
            // 读不到就退回上游口径
        }
        return FALLBACK_SPEED;
    }

    private static double firecontrolcompat$rockets(BlockEntity blockEntity) {
        try {
            CompoundTag data = blockEntity.getPersistentData();
            return data.contains("rockets") ? data.getDouble("rockets") : 0.0D;
        } catch (Throwable ignored) {
            return 0.0D;
        }
    }

    /** 一次一条：扣弹 + 出膛，全都能对账。 */
    private static void firecontrolcompat$log(Level level, BlockPos pos, BlockState state,
            int before, int after, double rocketBefore, double rocketAfter,
            Vec3 direction, double speed, Vec3 muzzle, String path) {
        // 「扣弹」那一行每次都打：这正是"扣弹不正常"时要看的东西
        try {
            FireControlCompat.LOGGER.info(
                    "depth-charge consume: before={} after={} rockets={}->{} path={} block={} pos={}",
                    before, after,
                    String.format(java.util.Locale.ROOT, "%.0f", rocketBefore),
                    String.format(java.util.Locale.ROOT, "%.0f", rocketAfter),
                    path,
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()),
                    pos);
        } catch (Throwable ignored) {
            // 诊断行不值得一次崩溃
        }
        if (FIRE_LOGGED.size() >= 64 || FIRE_LOGGED.putIfAbsent(pos.asLong(), Boolean.TRUE) != null) {
            return;
        }
        try {
            FireControlCompat.LOGGER.info(
                    "depth-charge fire: block={} pos={} path={} dir=({},{},{}) speed={}"
                            + " muzzle=({},{},{}) entity={} verdict=fired",
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()),
                    pos, path,
                    String.format(java.util.Locale.ROOT, "%.2f", direction.x),
                    String.format(java.util.Locale.ROOT, "%.2f", direction.y),
                    String.format(java.util.Locale.ROOT, "%.2f", direction.z),
                    String.format(java.util.Locale.ROOT, "%.2f", speed),
                    String.format(java.util.Locale.ROOT, "%.2f", muzzle.x),
                    String.format(java.util.Locale.ROOT, "%.2f", muzzle.y),
                    String.format(java.util.Locale.ROOT, "%.2f", muzzle.z),
                    BeamMissileRegistry.ROCKET_DEPTH_CHARGE_ENTITY.get());
        } catch (Throwable ignored) {
            // 同上
        }
    }
}

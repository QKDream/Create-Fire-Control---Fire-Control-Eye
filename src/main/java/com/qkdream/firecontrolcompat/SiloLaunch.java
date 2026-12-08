package com.qkdream.firecontrolcompat;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * 重型防空导弹在垂直发射器（silo）里的<b>延迟发射 + 开舱盖</b>，以及这一族路径的公共入口。
 *
 * <h2>照抄面包学的哪一套（javap 实证）</h2>
 *
 * <p>{@code GroundmissilelauncherheadBlockEntity} 本来就把这件事做成了一套<b>公开 API</b>：</p>
 *
 * <ul>
 *   <li>{@code public static final int HATCH_ANIMATION_TICKS} —— {@code ConstantValue} 读出是 <b>20</b>；</li>
 *   <li>{@code public boolean requestLaunch(Runnable)} —— 闸门是"服务端 + 不忙 + 有底座 +
 *       已装弹"，通过后存 {@code pendingLaunch} 并 {@code setHatchOpen(true)}；</li>
 *   <li>{@code public void tickLauncher()} —— 推进 {@code hatchProgress}，开到位才跑 Runnable，再关盖。</li>
 * </ul>
 *
 * <p>所以开盖与延迟我们一行不写，全部由面包学的 BE 自己驱动。</p>
 *
 * <h2>2026-11 第八轮：两个断点的修正</h2>
 *
 * <ol>
 *   <li><b>"装没装弹"认错了地方</b>：silo 把重弹记在 persistent data 的 {@code fcheavy} double 上，
 *       <b>容器槽里通常是空的</b>。早期版本扫容器找物品，所以永远 false ⇒ 仓盖不开、模型不画、
 *       {@code requestLaunch} 的闸门也过不去。现在交给 {@link SiloVehicles#forBlockEntity}
 *       按"每种弹药自己的表示法"判断。</li>
 *   <li><b>开火入口不止面包学的 procedure</b>：我们自己的 mixin 也在 HEAD 处直接调
 *       {@code tryLaunchSilo}，于是立刻发射、绕过了开盖。现在两个入口都走
 *       {@link #requestDelayedLaunch}，并用 {@code entry=} 区分。</li>
 * </ol>
 */
public final class SiloLaunch {

    /** 与面包学 {@code HATCH_ANIMATION_TICKS} 同值（javap ConstantValue = 20）。 */
    public static final int SILO_HATCH_DELAY_TICKS = 20;

    /** 已登记但还没 spawn 的 silo（pos → 登记时的游戏刻）。只用于日志与 pending 计数。 */
    private static final Map<Long, Long> PENDING = new ConcurrentHashMap<>();

    /** 已经打过触发日志的方块。 */
    private static final Map<Long, Boolean> LOGGED = new ConcurrentHashMap<>();

    private SiloLaunch() {
    }

    /** 这个方块实体里装的是不是（已注册的）可发射弹药。 */
    public static boolean holdsLaunchable(BlockEntity blockEntity) {
        return SiloVehicles.forBlockEntity(blockEntity) != null;
    }

    /**
     * 这个方块实体的槽里现在都是什么 —— 一次性探测行，专治"认不到装填"。
     *
     * <pre>silo model: probe pos=… slots=[&lt;item id&gt;:&lt;count&gt;, …] tag=fcheavy=&lt;n&gt; holds=&lt;bool&gt;</pre>
     */
    public static String describeSlots(BlockEntity blockEntity) {
        try {
            StringBuilder sb = new StringBuilder("[");
            if (blockEntity instanceof Container container) {
                for (int slot = 0; slot < container.getContainerSize(); slot++) {
                    ItemStack stack = container.getItem(slot);
                    if (stack == null || stack.isEmpty()) {
                        continue;
                    }
                    if (sb.length() > 1) {
                        sb.append(", ");
                    }
                    sb.append(net.minecraft.core.registries.BuiltInRegistries.ITEM
                            .getKey(stack.getItem())).append(':').append(stack.getCount());
                }
            } else {
                sb.append("not-a-container");
            }
            return sb.append(']').toString();
        } catch (Throwable ignored) {
            return "[unreadable]";
        }
    }

    /** 面包学 {@code fcheavy} 计数的读法，只用于日志。 */
    public static double ammoTag(BlockEntity blockEntity) {
        try {
            return blockEntity.getPersistentData()
                    .getDouble(HeavyAirDefenseCompat.HEAVY_AA_AMMO_KEY);
        } catch (Throwable ignored) {
            return -1.0D;
        }
    }

    /** 面包学 silo 的两个方块 id —— 只做字符串比对，不引用它的类（它缺席也照样安全）。 */
    private static final ResourceLocation SILO_HEAD_ID = ResourceLocation.fromNamespaceAndPath(
            "mianbaos_modernwarfare", "groundmissilelauncherhead");

    private static final ResourceLocation SILO_TAIL_ID = ResourceLocation.fromNamespaceAndPath(
            "mianbaos_modernwarfare", "groundmissilelaunchertail");

    /** 从 head 往 {@code -facing} 最多认几段 tail（3 格结构 = 2 段；留余量给加长版）。 */
    public static final int MAX_SILO_SEGMENTS = 4;

    /**
     * 一根 silo 柱体的<b>实测</b>几何（每次绘制现扫，不缓存、不信"两段 tail 一定在下"的假设）。
     *
     * <h2>坐标约定</h2>
     *
     * <p>全部以<b>本方块实体所在那一格</b>为原点：本格下表面 = {@code y 0}、本格上表面 =
     * {@code y 1}（也就是本格就是 {@code [0,1]}）。</p>
     *
     * <ul>
     *   <li>{@code minY / maxY}：整根柱体的竖向范围（三段竖井里 head 段 = {@code [-2,1]}）；</li>
     *   <li>{@code dx / dy / dz}：把"本格方块中心"搬到"柱体中心"所需的平移，直接加进 pose 的
     *       那个 {@code translate}；</li>
     *   <li>{@code k}：本格是从下往上第几段（0 = 底段）。</li>
     * </ul>
     *
     * @param found    扫到了结构（至少认出了自己是 head / tail 之一）
     * @param part     {@code head} 或 {@code tail} —— 只有 head 段允许绘制
     * @param k        本格从下往上的段下标（顶段 = {@code height-1}）
     * @param height   柱体总格数（head + 2 tail = 3）
     * @param vertical 柱体是否竖直（{@code facing} 为 UP / DOWN）
     */
    public record Column(boolean found, String part, int k, int height, boolean vertical,
            double dx, double dy, double dz, double minY, double maxY) {

        /** 没扫到结构：当作单格、不偏移。 */
        public static final Column NONE =
                new Column(false, "none", 0, 1, true, 0.0D, 0.0D, 0.0D, 0.0D, 1.0D);

        /** 用户给的公式：{@code offY = 1 - k}（三段竖井 head 在顶段 ⇒ {@code -1.0}）。 */
        public double offY() {
            return 1.0D - k;
        }
    }

    /** 从方块实体现扫柱体；读不到就返回 {@link Column#NONE}。 */
    public static Column column(BlockEntity blockEntity) {
        if (blockEntity == null) {
            return Column.NONE;
        }
        try {
            Level level = blockEntity.getLevel();
            if (level == null) {
                return Column.NONE;
            }
            return column(level, blockEntity.getBlockPos(), blockEntity.getBlockState());
        } catch (Throwable ignored) {
            return Column.NONE;
        }
    }

    /**
     * 实测柱体：找到 head，再从 head 往 {@code -facing} 数 {@code groundmissilelaunchertail}。
     *
     * <h2>javap 实证出来的拓扑（2.7.0）</h2>
     *
     * <ol>
     *   <li>{@code GroundMissileLauncherSupport.hasBody}：
     *       {@code for (i=1;i<=2;i++) pos.relative(facing.getOpposite(), i)} 必须都是
     *       {@code groundmissilelaunchertail} 且 FACING 相同 ⇒ <b>head + 2 段 tail = 3 格</b>；</li>
     *   <li>{@code hasLegacyBody}：本格 below(1)、below(2) 都是 tail ⇒ 竖着搭的那种，
     *       {@code launchDirection} 退化成 {@code UP}；</li>
     *   <li>{@code GroundmissilelaunchertailBlock.MIDDLE}（{@code hasTailBehind}）：
     *       只有"头上还有一段 tail"的那一段是 {@code MIDDLE=true} ⇒ <b>tail 恰好 1 中段 + 1 底段</b>；</li>
     *   <li>{@code FACING = getNearestLookingDirection().getOpposite()}：玩家低头放 ⇒
     *       {@code facing=UP} ⇒ 2 段 tail 在<b>下方</b> ⇒ <b>head 是顶段（k=2）</b>。</li>
     * </ol>
     *
     * <p>但 {@code FACING} 取决于玩家视角，所以这里不写死：按实际方块现扫，扫出来是几段、
     * head 在第几段，就按那个居中。</p>
     */
    public static Column column(LevelAccessor level, BlockPos pos, BlockState state) {
        try {
            // 只认 silo 的两个方块；别的方块直接当"没结构"，免得谎报 part=tail
            String part = SILO_HEAD_ID.equals(blockId(state)) ? "head"
                    : (SILO_TAIL_ID.equals(blockId(state)) ? "tail" : null);
            if (part == null) {
                return Column.NONE;
            }
            Direction facing = siloFacing(state);
            boolean vertical = facing.getAxis().isVertical();
            // ① 找 head：自己是 head 就用自己；是 tail 就沿 +facing 往上找（最多 MAX 段）
            BlockPos headPos = pos;
            if (!"head".equals(part)) {
                for (int step = 1; step <= MAX_SILO_SEGMENTS; step++) {
                    BlockPos up = pos.relative(facing, step);
                    BlockState upState = level.getBlockState(up);
                    if (SILO_HEAD_ID.equals(blockId(upState))) {
                        headPos = up;
                        break;
                    }
                    if (!SILO_TAIL_ID.equals(blockId(upState))
                            || siloFacing(upState) != facing) {
                        break;
                    }
                }
            }
            // ② 从 head 往 -facing 数 tail（hasBody 的那套判据）
            int tails = 0;
            for (int step = 1; step <= MAX_SILO_SEGMENTS; step++) {
                BlockState next = level.getBlockState(headPos.relative(facing.getOpposite(), step));
                if (!SILO_TAIL_ID.equals(blockId(next)) || siloFacing(next) != facing) {
                    break;
                }
                tails = step;
            }
            // ③ 逐段算"相对本格的位移"，再取包围盒 —— 不依赖任何朝向假设
            int minDX = 0;
            int maxDX = 1;
            int minDY = 0;
            int maxDY = 1;
            int minDZ = 0;
            int maxDZ = 1;
            for (int j = 0; j <= tails; j++) {
                BlockPos cell = headPos.relative(facing.getOpposite(), j);
                int ddx = cell.getX() - pos.getX();
                int ddy = cell.getY() - pos.getY();
                int ddz = cell.getZ() - pos.getZ();
                minDX = Math.min(minDX, ddx);
                maxDX = Math.max(maxDX, ddx + 1);
                minDY = Math.min(minDY, ddy);
                maxDY = Math.max(maxDY, ddy + 1);
                minDZ = Math.min(minDZ, ddz);
                maxDZ = Math.max(maxDZ, ddz + 1);
            }
            int alongMin = facing.getAxis() == Direction.Axis.Y ? minDY
                    : (facing.getAxis() == Direction.Axis.X ? minDX : minDZ);
            // 从下往上编号：底段 = 世界坐标最小的一段（竖直时就是 -minDY）
            int k = -alongMin;
            int height = tails + 1;
            double dx = (minDX + maxDX) / 2.0D - 0.5D;
            double dy = (minDY + maxDY) / 2.0D - 0.5D;
            double dz = (minDZ + maxDZ) / 2.0D - 0.5D;
            return new Column(true, part, k, height, vertical, dx, dy, dz,
                    (double) minDY, (double) maxDY);
        } catch (Throwable ignored) {
            return Column.NONE;
        }
    }

    /** 方块 id；读不到返回 {@code null}。 */
    private static ResourceLocation blockId(BlockState state) {
        try {
            return BuiltInRegistries.BLOCK.getKey(state.getBlock());
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * silo 的 {@code FACING}。<b>不改共用条件，只加分支</b>：没有 facing 属性时才退回
     * {@code NORTH} —— 与面包学 {@code GroundMissileLauncherSupport.facing} 的兜底逐字一致。
     */
    private static Direction siloFacing(BlockState state) {
        try {
            Property<?> property = state.getBlock().getStateDefinition().getProperty("facing");
            if (property instanceof DirectionProperty dp) {
                Direction dir = state.getValue(dp);
                if (dir != null) {
                    return dir;
                }
            }
        } catch (Throwable ignored) {
            // 读不到就用兜底
        }
        return Direction.NORTH;
    }

    /**
     * 把"spawn 这种弹药"交给面包学的开火请求：它会开仓盖、等
     * {@code HATCH_ANIMATION_TICKS} 后执行 Runnable、再关仓盖。
     *
     * @param entry 哪个入口进来的：{@code ours} = 我们自己的 mixin；{@code mianbao} = 面包学 procedure
     * @return {@code true} = 已经登记（调用方必须取消原本的开火）
     */
    public static boolean requestDelayedLaunch(LevelAccessor world, double x, double y, double z,
            String entry) {
        if (!(world instanceof Level level) || level.isClientSide()) {
            return false;
        }
        if (!(world.getBlockEntity(BlockPos.containing(x, y, z))
                instanceof net.mcreator.myfirstmod.block.entity.GroundmissilelauncherheadBlockEntity silo)) {
            return false;
        }
        SiloLaunchable vehicle = SiloVehicles.forBlockEntity(silo);
        if (vehicle == null) {
            // 没有已注册的弹药：一点都不碰，面包学的巡航导弹照旧
            return false;
        }
        long now = level.getGameTime();
        BlockPos pos = silo.getBlockPos();
        int delay = vehicle.hatchDelayTicks();
        try {
            boolean accepted = silo.requestLaunch(() -> {
                boolean spawned = false;
                try {
                    PENDING.remove(pos.asLong());
                    if (level instanceof ServerLevel server) {
                        spawned = vehicle.spawn(server, pos, null);
                    }
                } catch (Throwable failure) {
                    FireControlCompat.LOGGER.info(
                            "silo launch: spawned=false pos={} error={}", pos,
                            String.valueOf(failure));
                }
                FireControlCompat.LOGGER.info(
                        "silo launch: spawned={} pos={} tick={} entity={} route=requestLaunch"
                                + " entry={} item={}",
                        spawned, pos, level.getGameTime(),
                        BeamMissileRegistry.HEAVY_AA_TANSHE.get(), entry, vehicle.itemId());
            });
            if (!accepted) {
                FireControlCompat.LOGGER.info(
                        "silo launch: trigger=signal entry={} pos={} delay={} anim=none pending={}"
                                + " tick={} accepted=false reason=busy-or-no-body item={}",
                        entry, pos, delay, PENDING.size(), now, vehicle.itemId());
                return false;
            }
            PENDING.put(pos.asLong(), now);
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("silo launch: trigger=signal entry={} pos={} error={}",
                    entry, pos, String.valueOf(failure));
            return false;
        }
        if (LOGGED.size() < 64 && LOGGED.putIfAbsent(pos.asLong(), Boolean.TRUE) == null) {
            FireControlCompat.LOGGER.info(
                    "silo launch: trigger=signal entry={} pos={} delay={} anim=field pending={}"
                            + " tick={} field=hatchOpen source=HATCH_ANIMATION_TICKS item={}",
                    entry, pos, delay, PENDING.size(), now, vehicle.itemId());
        }
        return true;
    }
}

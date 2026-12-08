package com.qkdream.firecontrolcompat.datalink;

import com.qkdream.firecontrolcompat.FireControlCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 一个数据链节点的状态：<b>频段</b>、<b>绑定的计算机</b>、<b>被干扰到什么时候</b>。
 *
 * <h2>绑定的存储（蓝图复制为什么能带走）</h2>
 *
 * <p>两类键一起写在方块实体自己的 {@code saveAdditional} 里：</p>
 *
 * <ul>
 *   <li>{@code bound_pos} + {@code bound_dimension}：绑定目标的<b>绝对</b>坐标（同世界直接命中）；</li>
 *   <li>{@code bound_dx/dy/dz}：<b>节点 → 计算机</b>的相对偏移。</li>
 * </ul>
 *
 * <p>蓝图复制会把 BE 的 NBT 原样带过去，但<b>绝对坐标仍指向旧位置</b>。所以解析时先试绝对坐标，
 * 那里已经没有计算机（或维度不同）就退回 {@code 节点新位置 + 相对偏移} —— 复制出来的整段结构里
 * 节点与计算机的相对关系不变，于是"复制到别处绑定照旧有效"。这也是为什么这里不需要另建一张
 * SavedData 索引：绑定只被这一个节点使用，BE 自己就是唯一的真相。</p>
 */
public class DatalinkBlockEntity extends BlockEntity {

    /** 数据链最多几个频段。 */
    public static final int MAX_FREQUENCY = 8;

    /** 被 EMP 打掉多少 tick（30 秒）。 */
    public static final int JAM_TICKS = 600;

    private static final String TAG_FREQ = "firecontrolcompat:datalink_freq";
    private static final String TAG_DISABLED_UNTIL = "firecontrolcompat:datalink_disabled_until";
    private static final String TAG_BOUND_POS = "firecontrolcompat:datalink_bound_pos";
    private static final String TAG_BOUND_DIMENSION = "firecontrolcompat:datalink_bound_dimension";
    private static final String TAG_BOUND_OFFSET_X = "firecontrolcompat:datalink_bound_dx";
    private static final String TAG_BOUND_OFFSET_Y = "firecontrolcompat:datalink_bound_dy";
    private static final String TAG_BOUND_OFFSET_Z = "firecontrolcompat:datalink_bound_dz";

    /** 1..8；0 表示这台节点被关掉。 */
    private int frequency = 1;

    /** 干扰到哪个 gameTime 为止；0 或已过期就是没被干扰。 */
    private long disabledUntil;

    /** 绑定的计算机（绝对坐标 + 维度），没有就是 null。 */
    private BlockPos boundPos;
    private ResourceLocation boundDimension;
    /** 节点 → 计算机的相对偏移，蓝图复制后靠它重新解析。 */
    private int boundDx;
    private int boundDy;
    private int boundDz;

    public DatalinkBlockEntity(BlockPos pos, BlockState state) {
        super(DatalinkBlocks.DATALINK_BE.get(), pos, state);
    }

    /** {@code pod} 或 {@code antenna}，只用于日志。 */
    public String kind() {
        BlockState state = this.getBlockState();
        if (state != null && state.getBlock() instanceof DatalinkAntennaBlock) {
            return "antenna";
        }
        return "pod";
    }

    public int frequency() {
        return this.frequency;
    }

    /** 现在能不能收发：频段非零、且不在 EMP 干扰窗口里。 */
    public boolean active() {
        return this.frequency > 0 && !this.jammed(this.getLevel());
    }

    /** 是否还在 EMP 黑屏里。 */
    public boolean jammed(Level level) {
        if (this.disabledUntil <= 0L) {
            return false;
        }
        long now = 0L;
        try {
            Level own = level != null ? level : this.getLevel();
            if (own != null) {
                now = own.getGameTime();
            }
        } catch (Throwable ignored) {
            return true;
        }
        if (now >= this.disabledUntil) {
            this.disabledUntil = 0L;
            this.setChanged();
            FireControlCompat.LOGGER.info("datalink: recovered be={} freq={}",
                    this.worldPosition.toShortString(), this.frequency);
            return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ 绑定

    /** 绑定的绝对坐标（可能已被复制到别处而失效，用 {@link #resolvedBound()} 取有效值）。 */
    public BlockPos boundPos() {
        return this.boundPos;
    }

    /** 有没有绑定（不论还能不能解析到）。 */
    public boolean bound() {
        return this.boundPos != null;
    }

    /**
     * 解析出真正的那台计算机：先试绝对坐标，再退回"新位置 + 相对偏移"（蓝图复制的情况）。
     *
     * @return 绑定目标的坐标，解析不到就 null
     */
    public BlockPos resolvedBound() {
        Level level = this.getLevel();
        if (this.boundPos == null) {
            return null;
        }
        if (level == null) {
            return this.boundPos;
        }
        try {
            if (this.boundDimension != null
                    && !this.boundDimension.equals(level.dimension().location())) {
                // 维度都变了（蓝图复制到别的维度）：直接用相对偏移。
                return this.worldPosition.offset(this.boundDx, this.boundDy, this.boundDz);
            }
            if (isController(level, this.boundPos)) {
                return this.boundPos;
            }
            BlockPos relative = this.worldPosition.offset(this.boundDx, this.boundDy, this.boundDz);
            if (isController(level, relative)) {
                return relative;
            }
        } catch (Throwable ignored) {
            // 读不出来就当没绑定
        }
        return null;
    }

    private static boolean isController(Level level, BlockPos pos) {
        return pos != null && level.getBlockEntity(pos)
                instanceof com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
    }

    /** 绑定到一台计算机；把绝对坐标与相对偏移一起记下来。 */
    public void bind(BlockPos controller, String by) {
        if (controller == null) {
            return;
        }
        this.boundPos = controller.immutable();
        Level level = this.getLevel();
        if (level != null) {
            this.boundDimension = level.dimension().location();
        }
        this.boundDx = controller.getX() - this.worldPosition.getX();
        this.boundDy = controller.getY() - this.worldPosition.getY();
        this.boundDz = controller.getZ() - this.worldPosition.getZ();
        this.setChanged();
        this.sync();
        FireControlCompat.LOGGER.info("datalink: bind node={} controller={} freq={} by={}",
                this.worldPosition.toShortString(), controller.toShortString(), this.frequency, by);
    }

    /** 解绑。 */
    public void unbind() {
        this.boundPos = null;
        this.boundDimension = null;
        this.boundDx = 0;
        this.boundDy = 0;
        this.boundDz = 0;
        this.setChanged();
        this.sync();
        FireControlCompat.LOGGER.info("datalink: unbind node={}", this.worldPosition.toShortString());
    }

    // ------------------------------------------------------------------ 频段 / 干扰

    /** 空手右键：频段 1→8 循环。 */
    public void cycleFrequency(net.minecraft.world.entity.player.Player player) {
        int next = this.frequency >= MAX_FREQUENCY ? 1 : Math.max(1, this.frequency) + 1;
        this.setFrequency(next, player == null ? "?" : player.getName().getString(), "cycle");
    }

    /** 写频段（0 = 关）。 */
    public void setFrequency(int value, String by, String via) {
        this.frequency = Math.max(0, Math.min(MAX_FREQUENCY, value));
        this.setChanged();
        this.sync();
        FireControlCompat.LOGGER.info("datalink: node be={} kind={} freq={} state={} by={} via={}",
                this.worldPosition.toShortString(), this.kind(), this.frequency,
                this.stateName(), by, via);
    }

    /** 被 EMP 打掉：{@code now + JAM_TICKS} 之前不参与聚合。 */
    public void jam(Level level) {
        long now = 0L;
        try {
            Level own = level != null ? level : this.getLevel();
            if (own != null) {
                now = own.getGameTime();
            }
        } catch (Throwable ignored) {
            // 读不到时钟就只记一个非零值
        }
        this.disabledUntil = now + JAM_TICKS;
        this.setChanged();
        this.sync();
        FireControlCompat.LOGGER.info("datalink: jammed be={} freq={} until={}",
                this.worldPosition.toShortString(), this.frequency, this.disabledUntil);
    }

    /** {@code off|freq|jammed}：HUD 的三句状态就是这三个码。 */
    public String stateCode() {
        if (this.frequency <= 0) {
            return "off";
        }
        if (this.jammed(this.getLevel())) {
            return "jammed";
        }
        return this.bound() ? "freq" : "off";
    }

    /** 日志用的一句话状态。 */
    public String stateName() {
        String code = this.stateCode();
        return "freq".equals(code) ? "active" : code;
    }

    private void sync() {
        Level level = this.getLevel();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), 3);
        }
    }

    // ------------------------------------------------------------------ BE 生命周期

    @Override
    public void onLoad() {
        super.onLoad();
        DatalinkNetwork.register(this);
    }

    @Override
    public void setRemoved() {
        DatalinkNetwork.unregister(this);
        // 破坏即清账（本轮）：账本按坐标记，方块被拆之后不清账，放回同一坐标就会"自动又连上"。
        // 这里把节点从两本账（计算机那条 + 显示器那条）里删掉，并清掉它服务过的显示器的共享记账。
        try {
            if (this.level instanceof net.minecraft.server.level.ServerLevel server) {
                java.util.List<BlockPos> served =
                        DatalinkLinks.get(server).displaysLinkedTo(this.worldPosition);
                int removed = DatalinkLinks.get(server).removeNode(this.worldPosition);
                for (BlockPos display : served) {
                    DatalinkNetwork.purgeDisplayShared(display);
                }
                FireControlCompat.LOGGER.info(
                        "datalink: node removed pos={} nodes={} displays={}",
                        this.worldPosition.toShortString(), removed, served.size());
            }
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("datalink: node removed pos={} failed={}",
                    this.worldPosition.toShortString(), String.valueOf(failure));
        }
        super.setRemoved();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(TAG_FREQ, this.frequency);
        tag.putLong(TAG_DISABLED_UNTIL, this.disabledUntil);
        if (this.boundPos != null) {
            tag.putLong(TAG_BOUND_POS, this.boundPos.asLong());
            if (this.boundDimension != null) {
                tag.putString(TAG_BOUND_DIMENSION, this.boundDimension.toString());
            }
            tag.putInt(TAG_BOUND_OFFSET_X, this.boundDx);
            tag.putInt(TAG_BOUND_OFFSET_Y, this.boundDy);
            tag.putInt(TAG_BOUND_OFFSET_Z, this.boundDz);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.frequency = tag.contains(TAG_FREQ) ? tag.getInt(TAG_FREQ) : 1;
        this.disabledUntil = tag.getLong(TAG_DISABLED_UNTIL);
        if (tag.contains(TAG_BOUND_POS)) {
            this.boundPos = BlockPos.of(tag.getLong(TAG_BOUND_POS));
            this.boundDimension = tag.contains(TAG_BOUND_DIMENSION)
                    ? ResourceLocation.tryParse(tag.getString(TAG_BOUND_DIMENSION)) : null;
            this.boundDx = tag.getInt(TAG_BOUND_OFFSET_X);
            this.boundDy = tag.getInt(TAG_BOUND_OFFSET_Y);
            this.boundDz = tag.getInt(TAG_BOUND_OFFSET_Z);
        } else {
            this.boundPos = null;
            this.boundDimension = null;
            this.boundDx = 0;
            this.boundDy = 0;
            this.boundDz = 0;
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        this.saveAdditional(tag, registries);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}

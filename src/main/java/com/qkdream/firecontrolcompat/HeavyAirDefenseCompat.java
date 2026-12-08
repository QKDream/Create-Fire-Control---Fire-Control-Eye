package com.qkdream.firecontrolcompat;

import com.hooya.stabilizedturret.content.controller.BindingRef;
import com.qkdream.firecontrolcompat.entity.HeavyAirDefenseMissileEntity;
import com.qkdream.firecontrolcompat.missile.DisplayAaHandoff;
import net.mcreator.myfirstmod.util.MissileGuidanceData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 垂直发射井里的重型防空导弹：装填 + 发射。
 *
 * <h2>发射流程照着涅瓦河抄（本轮重写）</h2>
 *
 * <p>用户现场结论是"涅瓦河发射完全正常"。涅瓦河没有一行自己的制导：它只做
 * spawn → 写弹种 → {@code shoot(0,2,0)} → {@code MissileGuidanceData.copyFromLauncher}
 * → {@code addFreshEntity}，剩下的<b>目标、转向、区块票</b>全部由面包学的
 * {@code AutoDefenseMissileGuidance} 在 {@code EntityJoinLevelEvent} 里接管。</p>
 *
 * <p>重弹以前在这里多做了三件自研的事：{@code BeamLeadMark.arm/applyTo} 写自己的
 * {@code FireControlEyeLeadTarget}、{@code PENDING_ARM} 延迟装订、以及把 adapter 的 Level
 * 换成根世界。这三件都已经删除 —— 它们绕过面包学的接管，于是弹身上没有
 * {@code CreateFireControlDisplayGuided} / {@code CreateFireControlAaTarget}，
 * 也就没有区块票，只剩"没有目标"的数学飞行。</p>
 *
 * <p>唯一的差别是开盖：垂直发射井要等 {@code HATCH_ANIMATION_TICKS} 才出弹，
 * 而面包学的接管窗口只有 2 tick，所以出弹前要用 {@link DisplayAaHandoff#rearmFor}
 * 把显示器那一份 {@code armNext} 重挂一次（内容仍是面包学自己的，见那个类）。</p>
 */
public final class HeavyAirDefenseCompat {

    public static final String HEAVY_AA_AMMO_KEY = "fcheavy";

    private static final String MOD_ID = "mianbaos_modernwarfare";
    private static final ResourceLocation SILO_HEAD = ResourceLocation.fromNamespaceAndPath(MOD_ID, "groundmissilelauncherhead");
    private static final ResourceLocation SILO_TAIL = ResourceLocation.fromNamespaceAndPath(MOD_ID, "groundmissilelaunchertail");

    private HeavyAirDefenseCompat() {
    }

    public static boolean isSiloHead(BlockState state) {
        return matches(state, SILO_HEAD, "groundmissilelauncherhead");
    }

    public static boolean isSiloTail(BlockState state) {
        return matches(state, SILO_TAIL, "groundmissilelaunchertail");
    }

    /**
     * 认一个垂直发射井方块：先按完整 {@link ResourceLocation} 比（2.6.9/2.7.0 都还是
     * {@code groundmissilelauncherhead/tail}），再退一步按"同命名空间 + 归一化路径"比，
     * 这样面包学哪天把井也改成 {@code ground_missile_launcher_head} 这类下划线名也能命中。
     */
    private static boolean matches(BlockState state, ResourceLocation exact, String normalizedPath) {
        if (state == null) {
            return false;
        }
        try {
            ResourceLocation key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
            if (exact.equals(key)) {
                return true;
            }
            return key != null
                    && MOD_ID.equals(key.getNamespace())
                    && normalizedPath.equals(BeamMissileCompat.normalizeId(key.getPath()));
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    /** Head with the two native tail blocks directly underneath. */
    public static boolean isVerticalSilo(LevelAccessor world, BlockPos head) {
        return world != null && head != null
                && isSiloHead(world.getBlockState(head))
                && isSiloTail(world.getBlockState(head.below()))
                && isSiloTail(world.getBlockState(head.below(2)));
    }

    public static boolean isHeavyMissile(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() == BeamMissileRegistry.HEAVY_AIR_DEFENSE_MISSILE.get();
    }

    /** Resolves a binding ref to a silo head carrying the heavy air-defense missile. */
    public static boolean hasHeavyAmmo(Level level, BindingRef ref) {
        if (level == null || ref == null) {
            return false;
        }
        BlockEntity blockEntity = ref.resolve(level);
        if (blockEntity == null) {
            blockEntity = ref.resolveRebuiltAirDefenseLauncher(level);
        }
        return blockEntity != null
                && isSiloHead(blockEntity.getBlockState())
                && blockEntity.getPersistentData().getDouble(HEAVY_AA_AMMO_KEY) > 0.0;
    }

    /**
     * Loads the held heavy air-defense missile into the vertical silo at the
     * given head position. Capacity is one; the silo must be structurally
     * complete and free of native cruise ammunition.
     */
    public static boolean tryLoadSilo(LevelAccessor world, double x, double y, double z, Entity entity) {
        // 后续新增弹种走自己那一条（自己的 fcaship 计数 + 面包学 silo 的装填内模型 tag）。
        // 只认它自己的物品，手里是重弹时这里返回 false，下面的重弹逻辑一个字都不变。
        if (!isHeavyMissile(BeamMissileCompat.heldItem(entity))) {
            return false;
        }
        BlockPos pos = BlockPos.containing(x, y, z);
        if (world.isClientSide()) {
            return true;
        }
        if (!isVerticalSilo(world, pos)) {
            BeamMissileCompat.message(entity, "垂直发射器结构不完整");
            return true;
        }
        BlockEntity blockEntity = world.getBlockEntity(pos);
        if (blockEntity == null) {
            return true;
        }
        double nativeAmmo = blockEntity.getPersistentData().getDouble("loadmissile")
                + blockEntity.getPersistentData().getDouble("loadmissile2")
                + blockEntity.getPersistentData().getDouble("loadmissile3")
                + blockEntity.getPersistentData().getDouble("loadmissile4");
        double heavy = blockEntity.getPersistentData().getDouble(HEAVY_AA_AMMO_KEY);
        if (nativeAmmo > 0.0 || heavy > 0.0) {
            BeamMissileCompat.message(entity, "发射井已占用，请先清空");
            return true;
        }
        blockEntity.getPersistentData().putDouble(HEAVY_AA_AMMO_KEY, 1.0);
        blockEntity.setChanged();
        BeamMissileCompat.consumeHeld(entity);
        BeamMissileCompat.playLoadSound(world, pos);
        BeamMissileCompat.message(entity, "已装填重型防空导弹");
        BeamMissileCompat.sendBlockUpdated(world, pos);
        return true;
    }

    /** 待消费的近炸设定（下一发用）：range<=0 表示"没设过，用默认"。 */
    private static volatile double pendingFuse = -1.0D;

    /** pendingFuse 的来源标签（display / controller / legacy）。 */
    private static volatile String pendingFuseEntry = "legacy";

    /** 发射方在开火前登记"这一发用多远的近炸"。 */
    public static void requestFuse(double range, String entry) {
        if (range > 0.0D) {
            pendingFuse = range;
            pendingFuseEntry = entry == null ? "legacy" : entry;
        }
    }

    /**
     * Fires the heavy air-defense missile from the silo head — the very same steps as
     * {@code NevaLaunchCompat.tryLaunch}: spawn, kind, vertical shot, launcher data,
     * join. Everything after the join (target, steering, chunk tickets) belongs to the
     * pack's {@code AutoDefenseMissileGuidance}.
     */
    public static boolean tryLaunchSilo(LevelAccessor world, double x, double y, double z) {
        if (world.isClientSide() || !(world instanceof ServerLevel level)) {
            return false;
        }
        BlockPos pos = BlockPos.containing(x, y, z);
        if (!isVerticalSilo(world, pos)) {
            return false;
        }
        BlockEntity blockEntity = world.getBlockEntity(pos);
        if (blockEntity == null || blockEntity.getPersistentData().getDouble(HEAVY_AA_AMMO_KEY) < 1.0) {
            return false;
        }
        HeavyAirDefenseMissileEntity missile = BeamMissileRegistry.HEAVY_AA_TANSHE.get().create(level);
        if (missile != null) {
            // 弹种写入：让实体按重型档位（5 马赫 / 80G）限制速度与转向。
            missile.firecontrolcompat$setKind(AaWeaponSlots.Kind.HEAVY);
            com.qkdream.firecontrolcompat.FireControlCompat.debugLog(
                    "aa-profile: kind=HEAVY speed=85.0 turn=0.023061");
        }
        if (missile == null) {
            return false;
        }
        missile.markLaunchSource(pos);
        BeamMissileCompat.markLaunchSubLevel(missile, level, pos);
        missile.setPos(x + 0.5, y + 1.0, z + 0.5);
        missile.shoot(0.0, 2.0, 0.0, 2.0F, 0.0F);
        missile.setBaseDamage(20.0F);
        missile.setSilent(true);
        MissileGuidanceData.copyFromLauncher(world, pos, missile);
        // 涅瓦河同款：出弹前把面包学的接管窗口刷新一次（开盖 20 tick 会把它熬过期）。
        boolean rearmed = DisplayAaHandoff.rearmFor(level, pos);
        boolean added = level.addFreshEntity(missile);
        // See NevaLaunchCompat: a mathematically flown round is captured on its way in, so the
        // level's answer is false for a launch that did happen.
        added = com.qkdream.firecontrolcompat.missile.MathGuidedMissiles.spawned(missile, added);
        blockEntity.getPersistentData().putDouble(HEAVY_AA_AMMO_KEY, 0.0);
        blockEntity.setChanged();
        BeamMissileCompat.playLaunchSound(world, pos, 12.0F, 0.8F);
        BeamMissileCompat.sendBlockUpdated(world, pos);
        double fuse = pendingFuse;
        String fuseEntry = pendingFuseEntry;
        pendingFuse = -1.0D;
        pendingFuseEntry = "legacy";
        String fuseSource = fuse > 0.0D ? "ui" : "default";
        if (fuse > 0.0D) {
            missile.firecontrolcompat$setProximityRadius(fuse);
        }
        // 判据（本轮，一行定生死）：面包学有没有接管这一发。
        // adopt=true + display=true ⇒ 走的就是涅瓦河那条链（目标 + 13°/tick + 区块票）。
        try {
            net.minecraft.nbt.CompoundTag data = missile.getPersistentData();
            FireControlCompat.LOGGER.info(
                    "heavy-flight: spawn pos={} adopt={} display={} target={} rearm={} delta={} round={}",
                    missile.position(), data.getBoolean("CreateFireControlAaGuided"),
                    data.getBoolean("CreateFireControlDisplayGuided"),
                    data.hasUUID("CreateFireControlAaTarget")
                            ? data.getUUID("CreateFireControlAaTarget")
                            : (data.contains("CreateFireControlDisplayContact") ? "display-contact" : "none"),
                    rearmed, missile.getDeltaMovement(), missile.getUUID());
            java.util.Set<String> keys = data.getAllKeys();
            FireControlCompat.LOGGER.info("heavy-flight: keys-at-spawn round={} keys={} count={}",
                    missile.getUUID(), keys, keys.size());
        } catch (Throwable ignored) {
            // 取证失败不影响发射
        }
        FireControlCompat.LOGGER.info(
                "silo fuse: entry={} fuse={} source={} applied={}",
                fuseEntry, String.format(java.util.Locale.ROOT, "%.2f",
                        missile.firecontrolcompat$proximityRadius()), fuseSource,
                fuse > 0.0D);
        FireControlCompat.LOGGER.info(
                "[firecontrolcompat] heavy air-defense missile fired added={} pos={} delta={} removed={}",
                added, missile.position(), missile.getDeltaMovement(), missile.isRemoved());
        return added;
    }
}

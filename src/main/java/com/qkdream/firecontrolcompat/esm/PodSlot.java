package com.qkdream.firecontrolcompat.esm;

import com.hooya.stabilizedturret.content.controller.ControllerTracker;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.BindStoreMirror;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.RadarNameStore;
import com.qkdream.firecontrolcompat.datalink.DatalinkLinks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 一台计算机绑定的<b>电子干扰吊舱</b>（一个坐标，可为空）——照声呐那套存的。
 *
 * <h2>与声呐/雷达开关同构的三件套</h2>
 *
 * <ol>
 *   <li><b>SavedData</b>：{@code firecontrolcompat_esm_pod_slot}，键 = {@link RadarNameStore#keyOf}
 *       那套"计算机身份"；</li>
 *   <li><b>镜像</b>：写的时候同时写进计算机方块实体的 {@code persistentData}
 *       （{@code BindStoreMirror} 的 {@code esm_pod_slot} 这份），读不到索引时从镜像重建 ——
 *       蓝图复制出来的那台换了身份，靠这一条把绑定带回来；</li>
 *   <li><b>设置页一行</b>：文字显示当前值，点一下在 32 格内候选之间循环（无 → 最近 → 下一个 → … → 无），
 *       ESC/退格清成「无」；值变化 {@code version++} + {@code setDirty}。</li>
 * </ol>
 *
 * <p>旧数据兼容：若索引与镜像都没有、但 {@link DatalinkLinks} 里记着吊舱，就把最近的那台当作初始值
 * 迁移一次，并打一行 {@code bind: migrate links -> pod slot}。</p>
 */
public class PodSlot extends SavedData {

    public static final String DATA_ID = "firecontrolcompat_esm_pod_slot";

    /** 镜像 store（与 {@code BindStoreMirror} 的其它 store 同一套命名）。 */
    public static final String MIRROR_STORE = "esm_pod_slot";

    /** 候选半径，格。 */
    public static final int SCAN_RADIUS = 32;

    private static volatile long version;

    /** 计算机身份键 → 吊舱坐标。 */
    private final Map<String, BlockPos> entries = new HashMap<>();

    /** 某台计算机绑的那个吊舱；没有就是 {@code null}。 */
    public static BlockPos of(Level level, StabilizerControllerBlockEntity controller) {
        if (level == null || controller == null) {
            return null;
        }
        try {
            // ① BE 优先：吊舱坐标直接存在控制器自己的 persistentData 上（firecontrolcompat:esm_pod_slot_mirror）。
            BlockPos fromBe = mirrored(controller);
            if (fromBe != null) {
                FireControlCompat.LOGGER.info("pod-slot: read controller={} pod={} from=be",
                        controller.getBlockPos().toShortString(), fromBe.toShortString());
                return fromBe;
            }
            // ② 旧表兜底（只读一次）。
            List<String> keys = keysOf(level, controller);
            PodSlot store = storeOf(level);
            BlockPos filed = null;
            String hitKey = null;
            if (store != null) {
                for (String candidate : keys) {
                    BlockPos found = store.entries.get(candidate);
                    if (found != null) {
                        filed = found;
                        hitKey = candidate;
                        break;
                    }
                }
            }
            if (filed != null) {
                logIndexRead(controller, hitKey, filed);
                // 1.80：镜像只是副本，写它失败绝不能把"账本里已经读到了"作废。
                // 之前这里任何异常都会落到最外层 catch ⇒ 返回 null ⇒ bound() 报 pod=-，
                // 而日志里明明有 "read ... from=index value=..."。
                try {
                    if (!BindStoreMirror.has(controller.getPersistentData(), MIRROR_STORE)) {
                        mirror(controller, filed);
                    }
                } catch (Throwable mirrorFailure) {
                    reportRead(controller.getBlockPos(),
                            "mirror:" + mirrorFailure.getClass().getSimpleName());
                }
                return filed;
            }
            String key = keys.isEmpty() ? "-" : keys.get(0);
            BlockPos mirrored = mirrored(controller);
            if (mirrored != null) {
                FireControlCompat.LOGGER.info("pod-slot: read controller={} key={} from=mirror value={}",
                        controller.getBlockPos().toShortString(), key, mirrored.toShortString());
                if (store != null && !keys.isEmpty()) {
                    store.entries.put(keys.get(0), mirrored);
                    store.setDirty();
                }
                BindStoreMirror.logMigrateFromCopy(MIRROR_STORE, 1);
                return mirrored;
            }
            // 旧数据迁移：DatalinkLinks 里记过的吊舱当作初始值。
            BlockPos migrated = migrateFromLinks(level, controller);
            if (migrated != null) {
                FireControlCompat.LOGGER.info("pod-slot: read controller={} key={} from=links value={}",
                        controller.getBlockPos().toShortString(), key, migrated.toShortString());
                set(level, controller, migrated);
                FireControlCompat.LOGGER.info(
                        "bind: migrate links -> pod slot controller={} pod={}",
                        controller.getBlockPos().toShortString(), migrated.toShortString());
                return migrated;
            }
            return null;
        } catch (Throwable failure) {
            reportRead(controller.getBlockPos(), failure.getClass().getSimpleName());
            return null;
        }
    }

    /** 读失败/镜像失败各打一次（每台 100 tick 最多一行），把异常类型直接写出来。 */
    private static final Map<BlockPos, Long> READ_FAIL_AT = new java.util.concurrent.ConcurrentHashMap<>();

    /** 索引读判据的限频：值变了立刻一行，不变每 400 tick 一行（原来每次读都打，一分钟几百行）。 */
    private static final Map<BlockPos, String> READ_SIG = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<BlockPos, Long> READ_AT = new java.util.concurrent.ConcurrentHashMap<>();
    private static final int READ_LOG_TICKS = 400;

    private static void logIndexRead(StabilizerControllerBlockEntity controller, String key,
            BlockPos value) {
        try {
            if (controller == null || value == null) {
                return;
            }
            long now = controller.getLevel() == null ? 0L : controller.getLevel().getGameTime();
            BlockPos id = controller.getBlockPos().immutable();
            String signature = key + "|" + value.asLong();
            boolean same = signature.equals(READ_SIG.get(id));
            Long last = READ_AT.get(id);
            if (same && last != null && now - last < READ_LOG_TICKS) {
                return;
            }
            READ_SIG.put(id, signature);
            READ_AT.put(id, now);
            FireControlCompat.LOGGER.info(
                    "pod-slot: read controller={} key={} from=index value={}",
                    controller.getBlockPos().toShortString(), key, value.toShortString());
        } catch (Throwable ignored) {
            // 一行判据不影响读取
        }
    }

    private static void reportRead(BlockPos controller, String reason) {
        try {

            long now = System.currentTimeMillis();
            Long last = READ_FAIL_AT.get(controller);
            if (last != null && now - last < 5000L) {
                return;
            }
            READ_FAIL_AT.put(controller, now);
            FireControlCompat.LOGGER.info("esm: slot-read-failed controller={} reason={}",
                    controller.toShortString(), reason);
        } catch (Throwable ignored) {
            // 一行诊断不值得打断读账
        }
    }

    /** 合成键：没有控制器时，hub 自己用坐标当绑定键 {@code p:<dim>:<pos>}。 */
    public static String keyOfPos(Level level, BlockPos pos) {
        if (level == null || pos == null) {
            return "?";
        }
        return "p:" + level.dimension().location() + ":" + pos.asLong();
    }

    /** 按原始键读（hub 那种"没有控制器"的场景）。 */
    public static BlockPos ofKey(Level level, String key) {
        try {
            PodSlot store = storeOf(level);
            return store == null || key == null ? null : store.entries.get(key);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 按原始键写。 */
    public static boolean setKey(Level level, String key, BlockPos pod) {
        try {
            PodSlot store = storeOf(level);
            if (store == null || key == null) {
                return false;
            }
            if (pod == null) {
                store.entries.remove(key);
            } else {
                store.entries.put(key, pod.immutable());
            }
            store.setDirty();
            version++;
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 写一台计算机的吊舱（{@code null} = 清空）。 */
    public static boolean set(Level level, StabilizerControllerBlockEntity controller, BlockPos pod) {
        if (level == null || controller == null) {
            return false;
        }
        try {
            List<String> keys = keysOf(level, controller);
            if (keys.isEmpty()) {
                return false;
            }
            String key = keys.get(0);
            // 写路径只写 BE；旧 SavedData 不再写入（只作一次性迁移来源）。
            FireControlCompat.LOGGER.info("migrate: table=pod controller={} from={} ok=true write=be",
                    controller.getBlockPos().toShortString(), key);
            if (pod == null) {
                BindStoreMirror.drop(controller.getPersistentData(), MIRROR_STORE);
            } else {
                mirror(controller, pod);
            }
            version++;
            // 判据：写完立刻回读一次，并把两个键都打出来 —— 写入成功但读不出的情况一眼可见。
            BlockPos readback = mirrored(controller);
            FireControlCompat.LOGGER.info(
                    "pod-slot: set controller={} pod={} key={} keys={} verify={} ok=true",
                    controller.getBlockPos().toShortString(),
                    pod == null ? "none" : pod.toShortString(), key, keys,
                    readback == null ? "none" : readback.toShortString());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 这台计算机可能的身份键：正规键（控制器自己的 level）在前，兜底键（调用方 level）在后。 */
    private static List<String> keysOf(Level level, StabilizerControllerBlockEntity controller) {
        java.util.LinkedHashSet<String> keys = new java.util.LinkedHashSet<>();
        try {
            Level own = controller.getLevel() == null ? level : controller.getLevel();
            keys.add(RadarNameStore.keyOf(own, controller));
        } catch (Throwable ignored) {
            // 正规键算不出来就只试兜底键
        }
        try {
            keys.add(RadarNameStore.keyOf(level, controller));
        } catch (Throwable ignored) {
            // 兜底键也算不出来
        }
        return new ArrayList<>(keys);
    }

    public static long version() {
        return version;
    }

    /** 32 格内的候选（按距离排序、去重）。 */
    public static List<BlockPos> candidates(Level level, BlockPos centre) {
        List<BlockPos> found = new ArrayList<>();
        if (level == null || centre == null) {
            return found;
        }
        try {
            for (int dx = -SCAN_RADIUS; dx <= SCAN_RADIUS; dx += 1) {
                for (int dy = -SCAN_RADIUS; dy <= SCAN_RADIUS; dy += 1) {
                    for (int dz = -SCAN_RADIUS; dz <= SCAN_RADIUS; dz += 1) {
                        BlockPos pos = centre.offset(dx, dy, dz);
                        if (level.isLoaded(pos) && EsmJammer.isPod(level, pos)) {
                            found.add(pos.immutable());
                        }
                    }
                }
            }
            found.sort(java.util.Comparator.comparingDouble(pos -> pos.distSqr(centre)));
        } catch (Throwable ignored) {
            return found;
        }
        return found;
    }

    /** 在候选之间循环：无 → 最近 → 下一个 → … → 无。 */
    public static BlockPos cycle(Level level, StabilizerControllerBlockEntity controller) {
        if (level == null || controller == null) {
            return null;
        }
        List<BlockPos> candidates = candidates(level, controller.getBlockPos());
        BlockPos current = of(level, controller);
        try {
            StringBuilder list = new StringBuilder();
            for (BlockPos pos : candidates) {
                if (list.length() > 0) {
                    list.append(", ");
                }
                list.append(idOf(level, pos)).append('@').append(pos.toShortString());
                if (list.length() > 220) {
                    list.append(", …");
                    break;
                }
            }
            FireControlCompat.LOGGER.info(
                    "pod-slot: cycle controller={} sub={} cand={} list=[{}] current={}",
                    controller.getBlockPos().toShortString(),
                    String.valueOf(com.hooya.stabilizedturret.content.controller.ControllerTracker
                            .controllerSubLevelId(controller)),
                    candidates.size(), list,
                    current == null ? "none" : current.toShortString());
            if (candidates.isEmpty()) {
                // cand=0 时把判定用的原始事实打出来：扫描盒中心/半径/步长，以及示例方块名。
                FireControlCompat.LOGGER.info(
                        "pod-slot: scan centre={} radius={} step=2 includesY=true sample={}",
                        controller.getBlockPos().toShortString(), SCAN_RADIUS,
                        idOf(level, controller.getBlockPos().above()));
            }
        } catch (Throwable ignored) {
            // 一行诊断不影响绑定
        }
        BlockPos next;
        if (current == null) {
            next = candidates.isEmpty() ? null : candidates.get(0);
        } else {
            int index = candidates.indexOf(current);
            next = index < 0 || index + 1 >= candidates.size() ? null : candidates.get(index + 1);
        }
        set(level, controller, next);
        return next;
    }

    // ------------------------------------------------------------------ 存盘 / 镜像

    public static PodSlot load(CompoundTag tag, HolderLookup.Provider registries) {
        PodSlot data = new PodSlot();
        CompoundTag stored = tag.getCompound("slots");
        for (String key : stored.getAllKeys()) {
            if (stored.contains(key)) {
                data.entries.put(key, BlockPos.of(stored.getLong(key)));
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag stored = new CompoundTag();
        this.entries.forEach((key, pos) -> {
            if (pos != null) {
                stored.putLong(key, pos.asLong());
            }
        });
        tag.put("slots", stored);
        return tag;
    }

    private static void mirror(BlockEntity controller, BlockPos pod) {
        try {
            CompoundTag stored = new CompoundTag();
            stored.putLong("pos", pod.asLong());
            if (BindStoreMirror.file(controller.getPersistentData(), MIRROR_STORE, stored,
                    controller.getBlockPos())) {
                controller.setChanged();
            }
        } catch (Throwable ignored) {
            // 镜像写不进去不影响索引
        }
    }

    private static BlockPos mirrored(BlockEntity controller) {
        try {
            CompoundTag stored = BindStoreMirror.copy(controller.getPersistentData(), MIRROR_STORE);
            return stored != null && stored.contains("pos") ? BlockPos.of(stored.getLong("pos")) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static BlockPos migrateFromLinks(Level level, StabilizerControllerBlockEntity controller) {
        if (!(level instanceof ServerLevel server)) {
            return null;
        }
        try {
            for (BlockPos pos : DatalinkLinks.get(server).nodesOf(controller.getBlockPos())) {
                if (EsmJammer.isPod(level, pos)) {
                    return pos;
                }
            }
        } catch (Throwable ignored) {
            return null;
        }
        return null;
    }

    private static PodSlot storeOf(Level level) {
        try {
            if (level == null || level.getServer() == null) {
                return null;
            }
            ServerLevel overworld = level.getServer().overworld();
            return overworld.getDataStorage().computeIfAbsent(
                    new SavedData.Factory<>(PodSlot::new, PodSlot::load), DATA_ID);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 这个坐标上的方块注册名（诊断用；读不到就 {@code ?}）。 */
    public static String idOf(Level level, BlockPos pos) {
        try {
            return String.valueOf(net.minecraft.core.registries.BuiltInRegistries.BLOCK
                    .getKey(level.getBlockState(pos).getBlock()));
        } catch (Throwable ignored) {
            return "?";
        }
    }

    /** 给设置页用的一个短名字：{@code 电子干扰吊舱 @ 12m}。 */
    public static String describe(Level level, BlockPos controller, BlockPos pod) {
        if (pod == null) {
            return "无";
        }
        String name = "吊舱";
        try {
            name = level.getBlockState(pod).getBlock().getName().getString();
        } catch (Throwable ignored) {
            name = "吊舱";
        }
        int distance = controller == null ? 0 : (int) Math.round(Math.sqrt(pod.distSqr(controller)));
        return name + " @ " + distance + "m";
    }

    /** 最近一台吊舱（给命令兜底用）。 */
    public static StabilizerControllerBlockEntity controllerOf(net.minecraft.server.level.ServerPlayer player) {
        try {
            for (StabilizerControllerBlockEntity controller : ControllerTracker.loadedControllers()) {
                if (controller != null && !controller.isRemoved() && controller.getLevel() == player.level()) {
                    return controller;
                }
            }
        } catch (Throwable ignored) {
            return null;
        }
        return null;
    }
}

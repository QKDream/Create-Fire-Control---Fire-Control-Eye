package com.qkdream.firecontrolcompat.esm;

import com.qkdream.firecontrolcompat.FireControlCompat;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 远火底座的绑定记录：<b>按维度分键</b>并持久化到 {@link SavedData}。
 *
 * <p>与吊舱（{@link PodSlot}）完全解耦：不碰它的键与序列化，所以旧存档不受影响。</p>
 *
 * <p>键带维度：主世界与下界同坐标互不覆盖。客户端没有 SavedData ⇒ 查询返回 false
 * （只保证服务端正确；需要客户端显示时再走 S2C 同步）。</p>
 */
public final class RocketMountBindings {

    /** 绑定种类。 */
    public enum Kind {
        POD,
        ROCKET_MOUNT
    }

    /** 维度 + 坐标。 */
    public record Key(ResourceKey<Level> dimension, BlockPos pos) {
    }

    private RocketMountBindings() {
    }

    private static RocketMountSavedData data(Level level) {
        try {
            if (level instanceof ServerLevel server) {
                return server.getDataStorage().computeIfAbsent(
                        new SavedData.Factory<>(RocketMountSavedData::new,
                                RocketMountSavedData::load, null),
                        "firecontrolcompat_rocket_mounts");
            }
        } catch (Throwable ignored) {
            // 客户端/异常时退化为"查不到"
        }
        return null;
    }

    /** 记录一条绑定。 */
    public static void bind(Level level, BlockPos mount, Kind kind) {
        try {
            RocketMountSavedData store = data(level);
            if (store == null || mount == null || kind == null || level == null) {
                return;
            }
            store.bound.put(new Key(level.dimension(), mount.immutable()), kind);
            store.setDirty();
        } catch (Throwable ignored) {
            // 记录失败不影响绑定流程
        }
    }

    /** 解绑（不存在时返回 false）。 */
    public static boolean unbind(Level level, BlockPos mount) {
        try {
            RocketMountSavedData store = data(level);
            if (store == null || mount == null || level == null) {
                return false;
            }
            boolean removed = store.bound.remove(new Key(level.dimension(), mount.immutable())) != null;
            if (removed) {
                store.setDirty();
            }
            return removed;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 该位置是否已绑定远火。 */
    public static boolean isRocketMount(Level level, BlockPos mount) {
        try {
            RocketMountSavedData store = data(level);
            if (store == null || mount == null || level == null) {
                return false;
            }
            return store.bound.get(new Key(level.dimension(), mount)) == Kind.ROCKET_MOUNT;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 该维度已绑定的远火数量。 */
    public static int count(Level level) {
        try {
            RocketMountSavedData store = data(level);
            if (store == null || level == null) {
                return 0;
            }
            int total = 0;
            for (Map.Entry<Key, Kind> entry : store.bound.entrySet()) {
                if (entry.getValue() == Kind.ROCKET_MOUNT
                        && level.dimension().equals(entry.getKey().dimension())) {
                    total++;
                }
            }
            return total;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    /** 清空该维度的记录（调试/解绑全部用）。 */
    public static void clear(Level level, String reason) {
        try {
            RocketMountSavedData store = data(level);
            if (store == null || level == null) {
                return;
            }
            int before = store.bound.size();
            store.bound.entrySet().removeIf(entry -> level.dimension().equals(entry.getKey().dimension()));
            store.setDirty();
            FireControlCompat.LOGGER.info("rocket-mount: clear reason={} removed={}", reason,
                    before - store.bound.size());
        } catch (Throwable ignored) {
            // 清理失败不致命
        }
    }

    /** 持久化载体：dimension|posLong → kind 名。 */
    public static final class RocketMountSavedData extends SavedData {

        private final Map<Key, Kind> bound = new HashMap<>();

        public static RocketMountSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
            RocketMountSavedData loaded = new RocketMountSavedData();
            CompoundTag entries = tag.getCompound("bounds");
            for (String key : entries.getAllKeys()) {
                try {
                    String[] parts = key.split("\\|", 2);
                    if (parts.length != 2) {
                        continue;
                    }
                    ResourceLocation dimension = ResourceLocation.parse(parts[0]);
                    BlockPos pos = BlockPos.of(Long.parseLong(parts[1]));
                    Kind kind = Kind.valueOf(entries.getString(key));
                    loaded.bound.put(new Key(ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                            dimension), pos), kind);
                } catch (Throwable ignored) {
                    // 单条坏数据跳过，不影响其它条目
                }
            }
            return loaded;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            CompoundTag entries = new CompoundTag();
            for (Map.Entry<Key, Kind> entry : this.bound.entrySet()) {
                Key key = entry.getKey();
                entries.putString(key.dimension().location() + "|" + key.pos().asLong(),
                        entry.getValue().name());
            }
            tag.put("bounds", entries);
            return tag;
        }
    }
}

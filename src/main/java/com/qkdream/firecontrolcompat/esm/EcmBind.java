package com.qkdream.firecontrolcompat.esm;

import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.BindStoreMirror;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.RadarNameStore;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * ECM 自己的触发源绑定表（与雷达开关的 {@code RadarPowerBind} <b>完全独立</b>，不共用字段/表）。
 *
 * <h2>四槽</h2>
 * <ul>
 *   <li>{@code wireless} —— 无线红石频率键（火控学 {@code Type.WIRELESS} 通道的键，字符串）</li>
 *   <li>{@code remote1 / remote2 / remote3} —— 三种遥控器，各存一个 UUID 字符串</li>
 * </ul>
 *
 * <p>按【控制器坐标 + 子层】定位：key 用 {@link RadarNameStore#keyOf}（与吊舱账本同一个键），
 * 所以一台控制器一个条目、不广播。存储两道：{@link SavedData}（{@link #DATA_ID}）+ 控制器
 * {@code persistentData} 里的 {@link BindStoreMirror} 镜像（拆掉重建也能读回）。</p>
 *
 * <p>判据行：{@code ecm: bind-read controller=<pos> wireless=<k|none> r1=<uuid|none> r2=… r3=…}</p>
 */
public class EcmBind extends SavedData {

    public static final String DATA_ID = "firecontrolcompat_ecm_bind";

    /** 镜像槽名（控制器 persistentData 里那一份）。 */
    public static final String MIRROR_STORE = "ecm_bind";

    public static final String SLOT_WIRELESS = "wireless";
    public static final String SLOT_REMOTE1 = "remote1";
    public static final String SLOT_REMOTE2 = "remote2";
    public static final String SLOT_REMOTE3 = "remote3";

    /** 一台控制器的四个槽；空串代表未绑定。 */
    public record EcmInput(String wireless, String remote1, String remote2, String remote3) {

        public static final EcmInput EMPTY = new EcmInput("", "", "", "");

        public boolean configured() {
            return !wireless.isBlank() || !remote1.isBlank() || !remote2.isBlank()
                    || !remote3.isBlank();
        }

        public boolean hasRemote() {
            return !remote1.isBlank() || !remote2.isBlank() || !remote3.isBlank();
        }

        public String slot(String name) {
            if (SLOT_WIRELESS.equals(name)) {
                return wireless;
            }
            if (SLOT_REMOTE1.equals(name)) {
                return remote1;
            }
            if (SLOT_REMOTE2.equals(name)) {
                return remote2;
            }
            if (SLOT_REMOTE3.equals(name)) {
                return remote3;
            }
            return "";
        }

        public EcmInput with(String name, String value) {
            String v = value == null ? "" : value;
            if (SLOT_WIRELESS.equals(name)) {
                return new EcmInput(v, remote1, remote2, remote3);
            }
            if (SLOT_REMOTE1.equals(name)) {
                return new EcmInput(wireless, v, remote2, remote3);
            }
            if (SLOT_REMOTE2.equals(name)) {
                return new EcmInput(wireless, remote1, v, remote3);
            }
            if (SLOT_REMOTE3.equals(name)) {
                return new EcmInput(wireless, remote1, remote2, v);
            }
            return this;
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("wireless", wireless);
            tag.putString("remote1", remote1);
            tag.putString("remote2", remote2);
            tag.putString("remote3", remote3);
            return tag;
        }

        public static EcmInput load(CompoundTag tag) {
            if (tag == null) {
                return EMPTY;
            }
            return new EcmInput(tag.getString("wireless"), tag.getString("remote1"),
                    tag.getString("remote2"), tag.getString("remote3"));
        }
    }

    private static volatile long version;

    /** 控制器键 → 四槽。 */
    private final Map<String, EcmInput> entries = new HashMap<>();

    public static long version() {
        return version;
    }

    /** 某台控制器当前的四槽（读不到就给 {@link EcmInput#EMPTY}，永不为 null）。 */
    public static EcmInput of(Level level, StabilizerControllerBlockEntity controller) {
        if (level == null || controller == null) {
            return EcmInput.EMPTY;
        }
        try {
            String key = RadarNameStore.keyOf(level, controller);
            EcmBind store = storeOf(level);
            EcmInput filed = store == null ? null : store.entries.get(key);
            if (filed != null) {
                try {
                    if (!BindStoreMirror.has(controller.getPersistentData(), MIRROR_STORE)) {
                        mirror(controller, filed);
                    }
                } catch (Throwable ignored) {
                    // 镜像只是副本，写失败不作废已读到的值
                }
                return filed;
            }
            CompoundTag copied = BindStoreMirror.copy(controller.getPersistentData(), MIRROR_STORE);
            if (copied != null) {
                EcmInput restored = EcmInput.load(copied);
                if (restored.configured()) {
                    if (store != null) {
                        store.entries.put(key, restored);
                        store.setDirty();
                    }
                    BindStoreMirror.logMigrateFromCopy(MIRROR_STORE, 1);
                    return restored;
                }
            }
            return EcmInput.EMPTY;
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("ecm: bind-read-failed controller={} err={}",
                    controller.getBlockPos().toShortString(), failure.getClass().getSimpleName());
            return EcmInput.EMPTY;
        }
    }

    /** 写一个槽；{@code value} 为空串表示清空。返回是否真的写成功。 */
    public static boolean set(Level level, StabilizerControllerBlockEntity controller, String slot,
            String value) {
        if (level == null || controller == null || slot == null) {
            return false;
        }
        try {
            String key = RadarNameStore.keyOf(level, controller);
            EcmInput current = of(level, controller);
            EcmInput next = current.with(slot, value);
            EcmBind store = storeOf(level);
            if (store != null) {
                if (!next.configured()) {
                    store.entries.remove(key);
                } else {
                    store.entries.put(key, next);
                }
                store.setDirty();
            }
            if (!next.configured()) {
                BindStoreMirror.drop(controller.getPersistentData(), MIRROR_STORE);
            } else {
                mirror(controller, next);
            }
            version++;
            FireControlCompat.LOGGER.info(
                    "ecm: bind slot={} value={} ok=true controller={}",
                    slot, value == null || value.isBlank() ? "cleared" : value,
                    controller.getBlockPos().toShortString());
            logRead(controller, next);
            return true;
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("ecm: bind slot={} ok=false controller={} err={}",
                    slot, controller.getBlockPos().toShortString(),
                    failure.getClass().getSimpleName());
            return false;
        }
    }

    /** 判据行：这台控制器现在四个槽各是什么。 */
    public static void logRead(StabilizerControllerBlockEntity controller, EcmInput input) {
        if (controller == null) {
            return;
        }
        FireControlCompat.LOGGER.info(
                "ecm: bind-read controller={} wireless={} r1={} r2={} r3={}",
                controller.getBlockPos().toShortString(),
                blankToNone(input.wireless()), blankToNone(input.remote1()),
                blankToNone(input.remote2()), blankToNone(input.remote3()));
    }

    private static String blankToNone(String value) {
        return value == null || value.isBlank() ? "none" : value;
    }

    private static void mirror(BlockEntity controller, EcmInput input) {
        try {
            if (BindStoreMirror.file(controller.getPersistentData(), MIRROR_STORE, input.save(),
                    controller.getBlockPos())) {
                controller.setChanged();
            }
        } catch (Throwable ignored) {
            // 镜像写不进去不影响主表
        }
    }

    private static EcmBind storeOf(Level level) {
        try {
            if (level == null || level.getServer() == null) {
                return null;
            }
            ServerLevel overworld = level.getServer().overworld();
            return overworld.getDataStorage().computeIfAbsent(
                    new SavedData.Factory<>(EcmBind::new, EcmBind::load), DATA_ID);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static EcmBind load(CompoundTag tag, HolderLookup.Provider registries) {
        EcmBind data = new EcmBind();
        CompoundTag map = tag.getCompound("entries");
        for (String key : map.getAllKeys()) {
            data.entries.put(key, EcmInput.load(map.getCompound(key)));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag map = new CompoundTag();
        for (Map.Entry<String, EcmInput> entry : this.entries.entrySet()) {
            map.put(entry.getKey(), entry.getValue().save());
        }
        tag.put("entries", map);
        return tag;
    }

    /** 供调试/日志：某台控制器现在绑了几槽。 */
    public static int slotCount(Level level, StabilizerControllerBlockEntity controller) {
        EcmInput input = of(level, controller);
        int count = 0;
        for (String value : new String[] {input.wireless(), input.remote1(), input.remote2(),
                input.remote3()}) {
            if (value != null && !value.isBlank()) {
                count++;
            }
        }
        return count;
    }

    /** 便于其它类打印：某台控制器的四槽快照。 */
    public static String describe(Level level, StabilizerControllerBlockEntity controller) {
        EcmInput input = of(level, controller);
        return "wireless=" + blankToNone(input.wireless())
                + " r1=" + blankToNone(input.remote1())
                + " r2=" + blankToNone(input.remote2())
                + " r3=" + blankToNone(input.remote3());
    }

    /** 清空控制器的全部 ECM 绑定（潜行右键四槽时用）。 */
    public static boolean clearAll(Level level, StabilizerControllerBlockEntity controller) {
        if (level == null || controller == null) {
            return false;
        }
        boolean ok = true;
        for (String slot : new String[] {SLOT_WIRELESS, SLOT_REMOTE1, SLOT_REMOTE2, SLOT_REMOTE3}) {
            ok &= set(level, controller, slot, "");
        }
        return ok;
    }

    /** 某台控制器是否绑定了任何 ECM 触发源。 */
    public static boolean bound(Level level, StabilizerControllerBlockEntity controller) {
        return of(level, controller).configured();
    }

    /** 当前有多少台控制器绑了 ECM 触发源（日志用）。 */
    public int size() {
        return this.entries.size();
    }
}

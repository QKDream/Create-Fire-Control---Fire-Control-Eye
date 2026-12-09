package com.qkdream.firecontrolcompat.esm;

import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.BindStoreMirror;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.RadarNameStore;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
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
 * ECM 自己的触发源绑定表（与雷达开关的 {@code RadarPowerBind} <b>完全独立</b>，不共用字段/表）。
 *
 * <h2>五槽</h2>
 * <ul>
 *   <li>{@code wirelessA / wirelessB} —— 无线红石的两个键（与雷达开关「无线红石·A / ·B」同构）</li>
 *   <li>{@code remote1 / remote2 / remote3} —— 三种遥控器，各存一个信号键</li>
 * </ul>
 *
 * <p>按【控制器坐标 + 子层】定位：key 用 {@link RadarNameStore#keyOf}（与吊舱账本同一个键），
 * 所以一台控制器一个条目、不广播。存储两道：{@link SavedData}（{@link #DATA_ID}）+ 控制器
 * {@code persistentData} 里的 {@link BindStoreMirror} 镜像（拆掉重建也能读回）。</p>
 *
 * <h2>身份键一律按"控制器自己的 level"算</h2>
 *
 * <p>{@link RadarNameStore#keyOf} 在<b>没有子层</b>时把 {@code level.dimension()} 写进键里。
 * 写入方（网络包）手里是<b>玩家</b>的 level，读取方（求值/设置页）手里是<b>控制器</b>的 level；
 * 两者在子层/跨维度时会不一样，于是"绑了却读不到"。所以 {@link #set} 与 {@link #of} 都先把
 * level 归一到控制器自己的那一个；读的时候再对另一种键做一次兜底查找（救回已经写歪的旧条目）。</p>
 *
 * <p>判据行：{@code ecm: bind-read controller=<pos> wirelessA=<k|none> wirelessB=… r1=… r2=… r3=…}</p>
 */
public class EcmBind extends SavedData {

    public static final String DATA_ID = "firecontrolcompat_ecm_bind";

    /** 镜像槽名（控制器 persistentData 里那一份）。 */
    public static final String MIRROR_STORE = "ecm_bind";

    public static final String SLOT_WIRELESS_A = "wirelessA";
    public static final String SLOT_WIRELESS_B = "wirelessB";
    public static final String SLOT_REMOTE1 = "remote1";
    public static final String SLOT_REMOTE2 = "remote2";
    public static final String SLOT_REMOTE3 = "remote3";

    /** 五个槽的名字，顺序固定（判据、设置页、候选表都按它走）。 */
    public static final String[] SLOTS = {SLOT_WIRELESS_A, SLOT_WIRELESS_B, SLOT_REMOTE1,
            SLOT_REMOTE2, SLOT_REMOTE3};

    /** 一台控制器的五个槽；空串代表未绑定。 */
    public record EcmInput(String wirelessA, String wirelessB, String remote1, String remote2,
            String remote3) {

        public static final EcmInput EMPTY = new EcmInput("", "", "", "", "");

        public boolean configured() {
            return !wirelessA.isBlank() || !wirelessB.isBlank() || !remote1.isBlank()
                    || !remote2.isBlank() || !remote3.isBlank();
        }

        public boolean hasRemote() {
            return !remote1.isBlank() || !remote2.isBlank() || !remote3.isBlank();
        }

        /** 无线红石有没有绑（A/B 任意一半）。 */
        public boolean hasWireless() {
            return !wirelessA.isBlank() || !wirelessB.isBlank();
        }

        public String slot(String name) {
            if (SLOT_WIRELESS_A.equals(name)) {
                return wirelessA;
            }
            if (SLOT_WIRELESS_B.equals(name)) {
                return wirelessB;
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
            if (SLOT_WIRELESS_A.equals(name)) {
                return new EcmInput(v, wirelessB, remote1, remote2, remote3);
            }
            if (SLOT_WIRELESS_B.equals(name)) {
                return new EcmInput(wirelessA, v, remote1, remote2, remote3);
            }
            if (SLOT_REMOTE1.equals(name)) {
                return new EcmInput(wirelessA, wirelessB, v, remote2, remote3);
            }
            if (SLOT_REMOTE2.equals(name)) {
                return new EcmInput(wirelessA, wirelessB, remote1, v, remote3);
            }
            if (SLOT_REMOTE3.equals(name)) {
                return new EcmInput(wirelessA, wirelessB, remote1, remote2, v);
            }
            return this;
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("wirelessA", wirelessA);
            tag.putString("wirelessB", wirelessB);
            tag.putString("remote1", remote1);
            tag.putString("remote2", remote2);
            tag.putString("remote3", remote3);
            // 旧档兼容：1.80 只有单槽 wireless，读旧档时并进 A。
            tag.putString("wireless", wirelessA);
            return tag;
        }

        public static EcmInput load(CompoundTag tag) {
            if (tag == null) {
                return EMPTY;
            }
            String a = tag.getString("wirelessA");
            if (a.isBlank()) {
                // 旧档（只有 wireless）⇒ 当成 A，不丢玩家的绑定。
                a = tag.getString("wireless");
            }
            return new EcmInput(a, tag.getString("wirelessB"), tag.getString("remote1"),
                    tag.getString("remote2"), tag.getString("remote3"));
        }
    }

    private static volatile long version;

    /** 控制器键 → 五槽。 */
    private final Map<String, EcmInput> entries = new HashMap<>();

    public static long version() {
        return version;
    }

    /**
     * 这台计算机<b>自己的</b> level：身份键一律按它算，写入方和读取方才不会算出两个键。
     */
    private static Level ownLevel(Level fallback, BlockEntity controller) {
        try {
            Level own = controller == null ? null : controller.getLevel();
            if (own != null) {
                return own;
            }
        } catch (Throwable ignored) {
            // 退回到调用方给的 level
        }
        return fallback;
    }

    /**
     * 这台计算机可能的身份键：正规键（控制器自己的 level）+ 兜底键（调用方给的 level）。
     *
     * <p>两者通常相同（有子层时都是 {@code s:<uuid>}）。不同只可能发生在"没有子层且两边 level
     * 不同"的场合 —— 那时旧版本已经按错误键写进去过，读的时候兜一下就能救回来。</p>
     */
    private static List<String> keysOf(Level level, StabilizerControllerBlockEntity controller) {
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        try {
            keys.add(RadarNameStore.keyOf(ownLevel(level, controller), controller));
        } catch (Throwable ignored) {
            // 算不出正规键就只试兜底键
        }
        try {
            keys.add(RadarNameStore.keyOf(level, controller));
        } catch (Throwable ignored) {
            // 兜底键也算不出（极致情况）：返回已有的
        }
        return new ArrayList<>(keys);
    }

    /** 某台控制器当前的五槽（读不到就给 {@link EcmInput#EMPTY}，永不为 null）。 */
    public static EcmInput of(Level level, StabilizerControllerBlockEntity controller) {
        if (level == null || controller == null) {
            return EcmInput.EMPTY;
        }
        try {
            EcmBind store = storeOf(level);
            if (store == null) {
                return EcmInput.EMPTY;
            }
            for (String key : keysOf(level, controller)) {
                EcmInput filed = store.entries.get(key);
                if (filed == null) {
                    continue;
                }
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
                    String key = keysOf(level, controller).get(0);
                    store.entries.put(key, restored);
                    store.setDirty();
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
            List<String> keys = keysOf(level, controller);
            if (keys.isEmpty()) {
                return false;
            }
            EcmInput current = of(level, controller);
            EcmInput next = current.with(slot, value);
            EcmBind store = storeOf(level);
            if (store != null) {
                if (!next.configured()) {
                    for (String key : keys) {
                        store.entries.remove(key);
                    }
                } else {
                    // 双写：正规键 + 兜底键。读的时候任一个命中都算，跨子层不会再"写进去读不出来"。
                    for (String key : keys) {
                        store.entries.put(key, next);
                    }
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
                    "ecm: bind slot={} value={} ok=true controller={} key={}",
                    slot, value == null || value.isBlank() ? "cleared" : value,
                    controller.getBlockPos().toShortString(), keys.get(0));
            logRead(controller, next);
            return true;
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("ecm: bind slot={} ok=false controller={} err={}",
                    slot, controller.getBlockPos().toShortString(),
                    failure.getClass().getSimpleName());
            return false;
        }
    }

    /** 判据行：这台控制器现在五个槽各是什么。 */
    public static void logRead(StabilizerControllerBlockEntity controller, EcmInput input) {
        if (controller == null) {
            return;
        }
        FireControlCompat.LOGGER.info(
                "ecm: bind-read controller={} wirelessA={} wirelessB={} r1={} r2={} r3={}",
                controller.getBlockPos().toShortString(),
                blankToNone(input.wirelessA()), blankToNone(input.wirelessB()),
                blankToNone(input.remote1()), blankToNone(input.remote2()),
                blankToNone(input.remote3()));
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

    /** 供调试/日志：这台控制器现在绑了几槽。 */
    public static int slotCount(Level level, StabilizerControllerBlockEntity controller) {
        EcmInput input = of(level, controller);
        int count = 0;
        for (String name : SLOTS) {
            String value = input.slot(name);
            if (value != null && !value.isBlank()) {
                count++;
            }
        }
        return count;
    }

    /** 便于其它类打印：这台控制器的五槽快照。 */
    public static String describe(Level level, StabilizerControllerBlockEntity controller) {
        EcmInput input = of(level, controller);
        return "wirelessA=" + blankToNone(input.wirelessA())
                + " wirelessB=" + blankToNone(input.wirelessB())
                + " r1=" + blankToNone(input.remote1())
                + " r2=" + blankToNone(input.remote2())
                + " r3=" + blankToNone(input.remote3());
    }

    /** 清空控制器的全部 ECM 绑定。 */
    public static boolean clearAll(Level level, StabilizerControllerBlockEntity controller) {
        if (level == null || controller == null) {
            return false;
        }
        boolean ok = true;
        for (String slot : SLOTS) {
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

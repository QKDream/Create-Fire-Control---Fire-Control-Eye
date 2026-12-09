package com.qkdream.firecontrolcompat;

import com.hooya.stabilizedturret.content.controller.ControllerTracker;
import com.hooya.stabilizedturret.content.controller.DriveByWireCompat;
import com.hooya.stabilizedturret.content.controller.RemoteControllerCompat;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 一台火控计算机的<b>雷达开关</b>答应的输入：和声呐选频<b>完全同构</b>的四条路。
 *
 * <p>玩家原话：「雷达开关键位要和先前做的声呐锁定一样，可以绑定键位 / 无线红石 / 两种线控
 * 遥控器」。所以这份文件是 {@code SonarSelectInputStore} 的逐条复制，只把动作从"声呐选频"
 * 换成"雷达开关"，四条路一条不少：</p>
 *
 * <ol>
 *   <li><b>线控遥控器（普通）</b> —— 火控学 {@code RemoteControllerCompat.Type.NORMAL}；</li>
 *   <li><b>线控遥控器（高级）</b> —— {@code Type.ADVANCED}；</li>
 *   <li><b>全键盘遥控器</b> —— {@code Type.WIRELESS}，火控学自己的全键盘通道（不是 Minecraft
 *       的 {@code KeyMapping}，也不是设置页里敲一个键）；</li>
 *   <li><b>无线红石</b> —— Create 的频点对（{@code First}/{@code Second} 两半，一次一半）。</li>
 * </ol>
 *
 * <h2>存哪儿</h2>
 *
 * <p>和声呐那一套一样是两处：一张 {@link SavedData}（按计算机身份索引，见
 * {@link RadarNameStore#keyOf}）是设置页读写的索引；同一份绑定再<b>镜像到计算机方块实体自己的
 * {@code persistentData}</b> 上（{@link #MIRROR_KEY}），于是蓝图复制、拆装、区块卸载都不会把
 * 绑定弄丢 —— 复制出来的那台换了身份，{@link #of} 会从它自己身上的镜像把索引重建回来。</p>
 *
 * <p>一台什么都没绑的计算机不听任何输入，也没有开销：驱动器
 * （{@link RadarPowerInputs}）看到 {@link Input#configured()} 为假就整台跳过。</p>
 */
public final class RadarPowerBind extends SavedData {

    public static final String DATA_ID = "firecontrolcompat_radar_power_bindings";

    /**
     * 镜像用的 store 名：键名由 {@link BindStoreMirror} 统一生成为
     * {@code firecontrolcompat:radar_power_select_mirror}，日志也和另外五个 store 同一套说法。
     *
     * <p>刻意和声呐那份（{@code firecontrolcompat:sonar_select}）分开：两台动作可以绑不同的
     * 频点和键，共用一份就把它们绑在一起了。</p>
     */
    public static final String MIRROR_STORE = BindStoreMirror.RADAR_POWER_SELECT;

    /** 镜像在计算机方块实体上的实际键名。 */
    public static final String MIRROR_KEY = BindStoreMirror.keyOf(MIRROR_STORE);

    /**
     * 一台计算机为<b>一个</b>动作（雷达开关）绑的四样东西：无线红石的两半、三条遥控通道各一个键。
     *
     * <p>{@code wirelessKey} 是火控学的全键盘通道（{@code Type.WIRELESS}），不是键盘键位：
     * 它是全键盘遥控物品/界面报上来的信号，读取路径和另外两条遥控通道一模一样。</p>
     */
    public record Input(ItemStack first, ItemStack second, String normalKey, String advancedKey,
            String wirelessKey) {

        /** 某一类通道答应的是哪个键，没绑就是空串。 */
        public String key(RemoteControllerCompat.Type type) {
            if (type == RemoteControllerCompat.Type.WIRELESS) {
                return this.wirelessKey;
            }
            return type == RemoteControllerCompat.Type.ADVANCED ? this.advancedKey : this.normalKey;
        }

        /** 无线红石频点有没有绑，两半任意一半算数。 */
        public boolean hasWireless() {
            return !this.first.isEmpty() || !this.second.isEmpty();
        }

        /** 四样全空 = 这台计算机的雷达开关不听任何遥控输入。 */
        public boolean configured() {
            return this.hasWireless() || !this.normalKey.isEmpty() || !this.advancedKey.isEmpty()
                    || !this.wirelessKey.isEmpty();
        }
    }

    /** 什么都没绑的绑定。 */
    public static Input plain() {
        return new Input(ItemStack.EMPTY, ItemStack.EMPTY, "", "", "");
    }

    /**
     * 绑定表被改过几次。
     *
     * <p>驱动器（{@link RadarPowerInputs}）每 tick 每台计算机都要问"它答应什么"，而 {@link #of}
     * 要走一次 {@code SavedData} 查找 + 身份键。为了不把这件事变成每 tick 每台的固定开销，驱动器
     * 把答案连同这个版本号一起缓存；设置页写一次绑定就推一次版本号，于是"改完立刻生效"和
     * "平时不查表"两头都占。</p>
     */
    private static volatile long version;

    /** 当前的绑定表版本号。 */
    public static long version() {
        return version;
    }

    /**
     * 所有者键 -> （动作 -> 绑定）。
     *
     * <p>1.80.1 起这张表按<b>动作</b>分格：{@link com.qkdream.firecontrolcompat.esm.BindAction#RADAR_POWER}
     * 是老的雷达开关（对外 API 一个字没变，仍走 {@link #of}），另外四个是 ESM 的四条动作。
     * 旧存档里"键 → 一条 Input"的扁平结构在 {@link #load} 里被塞进 {@code RADAR_POWER}，
     * 所以升级不需要玩家做任何操作。</p>
     */
    private final Map<String, Map<com.qkdream.firecontrolcompat.esm.BindAction, Input>> entries =
            new HashMap<>();

    /**
     * 身份键一律按<b>控制器自己的 level</b> 算（子层控制器就是子层那份）。
     *
     * <p>写侧原来用 `player.serverLevel()`（玩家所在=根世界），读侧用控制器 level（子层）——
     * 两边在"没有子层"时会算出两个键（`p:dim:pos` vs `p:dim:pos`），在现场表现为
     * `dump owner=s:<uuid>` 而 `read configured=false`。现在写/读都先归一到控制器自己的 level。</p>
     */
    private static Level ownLevel(Level fallback, net.minecraft.world.level.block.entity.BlockEntity controller) {
        try {
            Level own = controller == null ? null : controller.getLevel();
            if (own != null) {
                return own;
            }
        } catch (Throwable ignored) {
            // 退回调用方给的 level
        }
        return fallback;
    }

    /** 这台计算机可能的身份键：正规键（控制器自己的 level）在前，兜底键（调用方 level）在后。 */
    private static java.util.List<String> keysOf(Level level,
            StabilizerControllerBlockEntity controller) {
        java.util.LinkedHashSet<String> keys = new java.util.LinkedHashSet<>();
        try {
            keys.add(RadarNameStore.keyOf(ownLevel(level, controller), controller));
        } catch (Throwable ignored) {
            // 正规键算不出来就只试兜底键
        }
        try {
            keys.add(RadarNameStore.keyOf(level, controller));
        } catch (Throwable ignored) {
            // 兜底键也算不出来
        }
        return new java.util.ArrayList<>(keys);
    }

    /** 正规身份键（诊断/判据用）。 */
    public static String identityOf(Level level, StabilizerControllerBlockEntity controller) {
        try {
            return RadarNameStore.keyOf(ownLevel(level, controller), controller);
        } catch (Throwable ignored) {
            return "-";
        }
    }

    /** 旧表迁移只尝试一次（内存标记，防每 tick 重迁移）。 */
    private static final java.util.Map<Object, Boolean> MIGRATION_TRIED =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** 迁移成功后在 BE 上留下的标记（重启后不再查旧表）。 */
    public static final String MIGRATED_KEY = "firecontrolcompat:migrated_radar_power";

    /** 这台计算机这个动作的绑定；没有就是 {@link #plain()}。 */
    public static Input of(Level level, StabilizerControllerBlockEntity controller,
            com.qkdream.firecontrolcompat.esm.BindAction action) {
        com.qkdream.firecontrolcompat.esm.BindAction wanted = action == null
                ? com.qkdream.firecontrolcompat.esm.BindAction.RADAR_POWER : action;
        if (controller == null) {
            return plain();
        }
        try {
            // ① BE 优先：数据直接挂在控制器自己的 persistentData 上（随结构/子层/存档走，没有身份键）。
            Input fromBe = mirrored(controller, wanted);
            if (fromBe != null && fromBe.configured()) {
                return fromBe;
            }
            // ② 旧表兜底：每台控制器只尝试一次（内存 + BE 标记），否则会每 tick 重迁移（现场 10237 行）。
            if (MIGRATION_TRIED.put(controller, Boolean.TRUE) != null
                    || controller.getPersistentData().getBoolean(MIGRATED_KEY)) {
                return plain();
            }
            java.util.List<String> keys = keysOf(level, controller);
            for (String key : keys) {
                Input filed = table(level, key).get(wanted);
                if (filed != null) {
                    boolean migrated = !hasMirror(controller, wanted)
                            && mirror(controller, wanted, filed);
                    if (migrated) {
                        BindStoreMirror.logMigrateFromTable(BindStoreMirror.storeOf(wanted), 1);
                    }
                    // 迁移成功 ⇒ 旧表那一条删掉（只保留 BE 一份，判据里不再出现 s:/p: 键）。
                    if (migrated) {
                        try {
                            RadarPowerBind legacy = storeOf(level);
                            if (legacy != null) {
                                java.util.Map<com.qkdream.firecontrolcompat.esm.BindAction, Input> perKey =
                                        legacy.entries.get(key);
                                if (perKey != null) {
                                    perKey.remove(wanted);
                                    if (perKey.isEmpty()) {
                                        legacy.entries.remove(key);
                                    }
                                    legacy.setDirty();
                                }
                            }
                        } catch (Throwable ignored) {
                            // 清不掉不影响读取
                        }
                    }
                    if (migrated || hasMirror(controller, wanted)) {
                        try {
                            controller.getPersistentData().putBoolean(MIGRATED_KEY, true);
                            controller.setChanged();
                        } catch (Throwable ignored) {
                            // 标记写不进去只会多试一次
                        }
                    }
                    FireControlCompat.LOGGER.info(
                            "migrate: table=radar controller={} from={} ok={}",
                            controller.getBlockPos().toShortString(), key, migrated
                                    || hasMirror(controller, wanted));
                    return filed;
                }
            }
            String canonical = keys.isEmpty() ? RadarNameStore.keyOf(level, controller) : keys.get(0);
            return rebuild(level, controller, canonical, wanted);
        } catch (Throwable ignored) {
            return plain();
        }
    }

    public static RadarPowerBind load(CompoundTag tag, HolderLookup.Provider registries) {
        RadarPowerBind store = new RadarPowerBind();
        CompoundTag stored = tag.getCompound("inputs");
        boolean migrated = false;
        for (String key : stored.getAllKeys()) {
            CompoundTag entry = stored.getCompound(key);
            Map<com.qkdream.firecontrolcompat.esm.BindAction, Input> perKey = new HashMap<>();
            if (entry.contains("first") || entry.contains("normal") || entry.contains("advanced")
                    || entry.contains("wireless")) {
                // 旧档：一个键下就是一条扁平 Input ⇒ 当成 RADAR_POWER。
                perKey.put(com.qkdream.firecontrolcompat.esm.BindAction.RADAR_POWER, readInput(entry, registries));
                migrated = true;
            } else {
                for (String actionId : entry.getAllKeys()) {
                    com.qkdream.firecontrolcompat.esm.BindAction action =
                            com.qkdream.firecontrolcompat.esm.BindAction.of(actionId);
                    if (action != null) {
                        perKey.put(action, readInput(entry.getCompound(actionId), registries));
                    }
                }
            }
            if (!perKey.isEmpty()) {
                store.entries.put(key, perKey);
            }
        }
        if (migrated) {
            FireControlCompat.LOGGER.info("bind: migrate legacy input -> RADAR_POWER");
        }
        return store;
    }

    /** 一条 Input 的读取（新档旧档同一套键名）。 */
    private static Input readInput(CompoundTag entry, HolderLookup.Provider registries) {
        return new Input(
                ItemStack.parseOptional(registries, entry.getCompound("first")),
                ItemStack.parseOptional(registries, entry.getCompound("second")),
                entry.getString("normal"),
                entry.getString("advanced"),
                entry.getString("wireless"));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag stored = new CompoundTag();
        this.entries.forEach((key, perKey) -> {
            CompoundTag one = new CompoundTag();
            perKey.forEach((action, input) -> one.put(action.id(), writeInput(input, registries)));
            stored.put(key, one);
        });
        tag.put("inputs", stored);
        return tag;
    }

    /** 一条 Input 的写入。 */
    private static CompoundTag writeInput(Input input, HolderLookup.Provider registries) {
        CompoundTag one = new CompoundTag();
        one.put("first", input.first().saveOptional(registries));
        one.put("second", input.second().saveOptional(registries));
        one.putString("normal", input.normalKey());
        one.putString("advanced", input.advancedKey());
        one.putString("wireless", input.wirelessKey());
        return one;
    }

    /**
     * 一台计算机的绑定；没有就是 {@link #plain()}。
     *
     * <p><b>对外 API 没变</b>：这条永远指 {@code RADAR_POWER}（雷达开关），
     * {@code RadarPowerInputs} 与设置页都仍然照旧调用它，所以子步 A 只是把存储换成了按动作分格。</p>
     */
    public static Input of(Level level, StabilizerControllerBlockEntity controller) {
        return of(level, controller, com.qkdream.firecontrolcompat.esm.BindAction.RADAR_POWER);
    }

    /**
     * 一台刚被复制出来的计算机：索引里没有它的新身份，但绑定在它自己身上。
     *
     * <p>读回来、按新键重新归档、报一行。这就是"蓝图复制之后绑定照旧有效"那一条。</p>
     */
    private static Input rebuild(Level level, StabilizerControllerBlockEntity controller, String key,
            com.qkdream.firecontrolcompat.esm.BindAction action) {
        Input mirrored = mirrored(controller, action);
        if (mirrored == null || !mirrored.configured()) {
            return plain();
        }
        try {
            RadarPowerBind store = storeOf(level);
            if (store != null) {
                store.entries.computeIfAbsent(key, unused -> new HashMap<>()).put(action, mirrored);
                store.setDirty();
            }
            BindStoreMirror.logMigrateFromCopy(BindStoreMirror.storeOf(action), 1);
        } catch (Throwable ignored) {
        }
        return mirrored;
    }

    /** 把 {@code RADAR_POWER} 的绑定写到计算机自己身上（旧签名，保持兼容）。 */
    public static boolean mirror(BlockEntity controller, Input input) {
        return mirror(controller, com.qkdream.firecontrolcompat.esm.BindAction.RADAR_POWER, input);
    }

    /**
     * 把<b>某个动作</b>的绑定写到计算机自己身上；写不进去返回 {@code false}。
     *
     * <p>镜像按 {@code BindAction.id()} 分键（store 名见
     * {@code BindStoreMirror.storeOf(action)}），所以一台计算机身上可以同时带五个动作的副本，
     * 蓝图复制时一起走、复制后 {@link #of(Level, StabilizerControllerBlockEntity, com.qkdream.firecontrolcompat.esm.BindAction)}
     * 各读各的。</p>
     */
    public static boolean mirror(BlockEntity controller,
            com.qkdream.firecontrolcompat.esm.BindAction action, Input input) {
        if (controller == null || input == null) {
            return false;
        }
        try {
            HolderLookup.Provider registries = registries(controller);
            if (registries == null) {
                return false;
            }
            CompoundTag stored = new CompoundTag();
            stored.put("first", normalize(input.first()).saveOptional(registries));
            stored.put("second", normalize(input.second()).saveOptional(registries));
            stored.putString("normal", input.normalKey() == null ? "" : input.normalKey());
            stored.putString("advanced", input.advancedKey() == null ? "" : input.advancedKey());
            stored.putString("wireless", input.wirelessKey() == null ? "" : input.wirelessKey());
            // 走共用工具：键名、日志（bind-store: save …）和另外五个 store 完全一致。
            String store = BindStoreMirror.storeOf(action);
            boolean filed = BindStoreMirror.file(
                    controller.getPersistentData(), store, stored, controller.getBlockPos());
            if (filed) {
                controller.setChanged();
            }
            return filed;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 计算机自己身上的 {@code RADAR_POWER} 绑定（旧签名，保持兼容）。 */
    public static Input mirrored(BlockEntity controller) {
        return mirrored(controller, com.qkdream.firecontrolcompat.esm.BindAction.RADAR_POWER);
    }

    /** 计算机自己身上某个动作的绑定，没有就是 {@code null}。 */
    public static Input mirrored(BlockEntity controller,
            com.qkdream.firecontrolcompat.esm.BindAction action) {
        if (controller == null) {
            return null;
        }
        try {
            CompoundTag stored = BindStoreMirror.copy(controller.getPersistentData(),
                    BindStoreMirror.storeOf(action));
            if (stored == null) {
                return null;
            }
            HolderLookup.Provider registries = registries(controller);
            if (registries == null) {
                return null;
            }
            return new Input(
                    ItemStack.parseOptional(registries, stored.getCompound("first")),
                    ItemStack.parseOptional(registries, stored.getCompound("second")),
                    stored.getString("normal"),
                    stored.getString("advanced"),
                    stored.getString("wireless"));
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 绑无线红石的一半天线，一次一半，空手（或空栈）清掉这一半。
     *
     * <p>和声呐那一页同一个手势：手上拿着什么就是什么频点，按的是"A"还是"B"由页面说。</p>
     */
    public static boolean setWireless(
            ServerPlayer player, BlockPos pos, UUID subLevel, boolean first, ItemStack stack) {
        return setWireless(player, pos, subLevel,
                com.qkdream.firecontrolcompat.esm.BindAction.RADAR_POWER, first, stack);
    }

    /** 按动作写无线红石的一半。 */
    public static boolean setWireless(ServerPlayer player, BlockPos pos, UUID subLevel,
            com.qkdream.firecontrolcompat.esm.BindAction action, boolean first, ItemStack stack) {
        StabilizerControllerBlockEntity controller = controllerOf(player, pos, subLevel);
        if (controller == null) {
            return false;
        }
        ItemStack one = stack == null ? ItemStack.EMPTY : stack.copy();
        one.setCount(one.isEmpty() ? 0 : 1);
        boolean filed = edit(player, controller, action, input -> new Input(
                first ? one : input.first(),
                first ? input.second() : one,
                input.normalKey(),
                input.advancedKey(),
                input.wirelessKey()));
        if (filed) {
            FireControlCompat.LOGGER.info(
                    "radar power bind: wireless half={} freq={} be={}",
                    first ? "first" : "second", describe(one),
                    controller.getBlockPos().toShortString());
        }
        return filed;
    }

    /**
     * 绑某一条遥控通道的键；空键清掉，遥控器根本发不出来的信号直接拒绝。
     *
     * @param type {@code NORMAL} / {@code ADVANCED} / {@code WIRELESS}（全键盘通道）
     */
    public static boolean setRemoteKey(
            ServerPlayer player, BlockPos pos, UUID subLevel, RemoteControllerCompat.Type type, String key) {
        return setRemoteKey(player, pos, subLevel,
                com.qkdream.firecontrolcompat.esm.BindAction.RADAR_POWER, type, key);
    }

    /** 按动作写某一条遥控通道的键。 */
    public static boolean setRemoteKey(ServerPlayer player, BlockPos pos, UUID subLevel,
            com.qkdream.firecontrolcompat.esm.BindAction action, RemoteControllerCompat.Type type,
            String key) {
        StabilizerControllerBlockEntity controller = controllerOf(player, pos, subLevel);
        if (controller == null) {
            return false;
        }
        String signal = key == null ? "" : key;
        if (!signal.isEmpty() && !DriveByWireCompat.accepts(type, signal)) {
            return false;
        }
        boolean advanced = type == RemoteControllerCompat.Type.ADVANCED;
        boolean wireless = type == RemoteControllerCompat.Type.WIRELESS;
        boolean filed = edit(player, controller, action, current -> new Input(
                current.first(),
                current.second(),
                advanced || wireless ? current.normalKey() : signal,
                advanced ? signal : current.advancedKey(),
                wireless ? signal : current.wirelessKey()));
        if (filed) {
            FireControlCompat.LOGGER.info(
                    "radar power bind: channel={} key={} be={}",
                    type, signal.isEmpty() ? "-" : signal, controller.getBlockPos().toShortString());
        }
        return filed;
    }

    /** 旧签名：写 {@code RADAR_POWER}。 */
    private static boolean edit(ServerPlayer player, StabilizerControllerBlockEntity controller,
            java.util.function.UnaryOperator<Input> change) {
        return edit(player, controller,
                com.qkdream.firecontrolcompat.esm.BindAction.RADAR_POWER, change);
    }

    /** 按动作写一格并推版本号。 */
    private static boolean edit(ServerPlayer player, StabilizerControllerBlockEntity controller,
            com.qkdream.firecontrolcompat.esm.BindAction action,
            java.util.function.UnaryOperator<Input> change) {
        com.qkdream.firecontrolcompat.esm.BindAction wanted = action == null
                ? com.qkdream.firecontrolcompat.esm.BindAction.RADAR_POWER : action;
        if (player == null) {
            return false;
        }
        try {
            Level keyLevel = ownLevel(player.serverLevel(), controller);
            ServerLevel level = IffRadar.serverLevelOf(keyLevel) == null
                    ? player.serverLevel() : IffRadar.serverLevelOf(keyLevel);
            RadarPowerBind store = store(level);
            java.util.List<String> keys = keysOf(level, controller);
            String key = keys.isEmpty() ? RadarNameStore.keyOf(level, controller) : keys.get(0);
            Input updated = change.apply(of(level, controller, wanted));
            // 写路径只写 BE（mirror 在下面）；旧表不再写，避免两套并存。
            // 同时写到计算机自己身上（按动作分键），蓝图复制才带得走。
            mirror(controller, wanted, updated);
            store.setDirty();
            // 推一次版本号：驱动器下一次 tick 就会重读这台计算机的绑定。
            version++;
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static StabilizerControllerBlockEntity controllerOf(ServerPlayer player, BlockPos pos, UUID subLevel) {
        if (player == null || pos == null) {
            return null;
        }
        try {
            return ControllerTracker.findLoadedForSettings(player, pos, subLevel);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean hasMirror(BlockEntity controller,
            com.qkdream.firecontrolcompat.esm.BindAction action) {
        try {
            return controller != null && BindStoreMirror.has(controller.getPersistentData(),
                    BindStoreMirror.storeOf(action));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 一个频点读得懂的名字：物品 id，空的就是 {@code -}。 */
    public static String describe(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return "-";
        }
        try {
            return String.valueOf(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()));
        } catch (Throwable ignored) {
            return String.valueOf(stack.getItem());
        }
    }

    /** 一对频点，日志用。 */
    public static String describe(ItemStack first, ItemStack second) {
        return describe(first) + "|" + describe(second);
    }

    private static ItemStack normalize(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack one = stack.copy();
        one.setCount(1);
        return one;
    }

    private static HolderLookup.Provider registries(BlockEntity controller) {
        try {
            Level level = controller == null ? null : controller.getLevel();
            return level == null ? null : level.registryAccess();
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 这台计算机的全部动作绑定；没有就是空表。 */
    private static Map<com.qkdream.firecontrolcompat.esm.BindAction, Input> table(Level level,
            String key) {
        RadarPowerBind store = storeOf(level);
        if (store == null) {
            return Map.of();
        }
        Map<com.qkdream.firecontrolcompat.esm.BindAction, Input> perKey = store.entries.get(key);
        return perKey == null ? Map.of() : perKey;
    }

    private static RadarPowerBind storeOf(Level level) {
        ServerLevel server = IffRadar.serverLevelOf(level);
        return server == null ? null : store(server);
    }

    private static RadarPowerBind store(ServerLevel level) {
        MinecraftServer server = level.getServer();
        ServerLevel overworld = server == null ? level : server.overworld();
        return overworld.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(RadarPowerBind::new, RadarPowerBind::load, null), DATA_ID);
    }

    /**
     * 原始表转储：把绑定表里<b>每一条</b>（owner 键 × 动作 × 五个通道）原样交出去。
     *
     * <p>只读、不修改。用于回答"UI 写进去了吗 / 读的时候是不是同一张表 / action id 是否逐字一致"。</p>
     */
    public static void dump(Level level, java.util.function.Consumer<String> sink) {
        if (sink == null) {
            return;
        }
        try {
            // 只读 BE（与 read/触发同源），不再读旧 SavedData；也不再打印 s:/p: 身份键。
            int lines = 0;
            for (StabilizerControllerBlockEntity controller
                    : ControllerTracker.loadedControllers()) {
                if (controller == null || controller.isRemoved()) {
                    continue;
                }
                String sub = "none";
                try {
                    java.util.UUID id = ControllerTracker.controllerSubLevelId(controller);
                    if (id != null) {
                        sub = id.toString();
                    }
                } catch (Throwable ignored) {
                    sub = "?";
                }
                for (com.qkdream.firecontrolcompat.esm.BindAction action
                        : com.qkdream.firecontrolcompat.esm.BindAction.values()) {
                    Input be = mirrored(controller, action);
                    boolean configured = be != null && be.configured();
                    if (!configured) {
                        continue;
                    }
                    sink.accept("controller=" + controller.getBlockPos().toShortString()
                            + " sublevel=" + sub + " action=" + action.id()
                            + " configured=true normal=" + blankToDash(be.normalKey())
                            + " advanced=" + blankToDash(be.advancedKey())
                            + " wireless=" + blankToDash(be.wirelessKey())
                            + " first=" + describe(be.first())
                            + " second=" + describe(be.second()));
                    if (++lines >= 60) {
                        sink.accept("... truncated at 60 lines");
                        return;
                    }
                }
            }
            if (lines == 0) {
                sink.accept("store=empty controllers=" + ControllerTracker.loadedControllers().size());
            }
        } catch (Throwable failure) {
            sink.accept("dump failed: " + failure.getClass().getSimpleName());
        }
    }

    private static String blankToDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    // ------------------------------------------------------- 同一个键绑了几台（判据用）

    /**
     * 一条已经生效的通道：哪一类遥控器、哪个键。
     *
     * <p>只读 {@code RADAR_POWER}（雷达开关）那一格 —— ECM 有自己的账本，不在这张表里。</p>
     */
    public record Bound(RemoteControllerCompat.Type type, String key) {

        public boolean configured() {
            return this.type != null && this.key != null && !this.key.isBlank();
        }
    }

    /** 什么都没绑。 */
    public static final Bound NO_BOUND = new Bound(null, "");

    /**
     * 这台计算机的雷达开关此刻"听的第一个键"（普通 → 高级 → 全键盘的顺序）。
     *
     * <p>判据 {@code radar-power: trigger key=…} 里的 {@code key} 就是它。一台计算机三条通道各绑
     * 各的键时，先报普通那条：那是玩家最先绑、也最常按的一条。</p>
     */
    public static Bound activeBinding(Level level, StabilizerControllerBlockEntity controller) {
        try {
            Input input = of(level, controller);
            if (input == null) {
                return NO_BOUND;
            }
            if (input.normalKey() != null && !input.normalKey().isBlank()) {
                return new Bound(RemoteControllerCompat.Type.NORMAL, input.normalKey());
            }
            if (input.advancedKey() != null && !input.advancedKey().isBlank()) {
                return new Bound(RemoteControllerCompat.Type.ADVANCED, input.advancedKey());
            }
            if (input.wirelessKey() != null && !input.wirelessKey().isBlank()) {
                return new Bound(RemoteControllerCompat.Type.WIRELESS, input.wirelessKey());
            }
        } catch (Throwable ignored) {
            // 读不出来就是"没绑"
        }
        return NO_BOUND;
    }

    /**
     * 有多少台<b>已加载</b>的计算机把雷达开关绑在同一个通道的同一个键上。
     *
     * <p>这个数就是判据里的 {@code shared-key}：{@code 1} 表示按一下只会有一台应声；
     * 大于 1 说明同一个键被多台共用，触发时必须挑出唯一一台（见
     * {@code RadarPowerTrigger}），否则一按会拨掉一排雷达。</p>
     */
    public static int shareCount(Level level, com.qkdream.firecontrolcompat.esm.BindAction action,
            RemoteControllerCompat.Type type, String key) {
        return sharers(level, action, type, key).size();
    }

    /**
     * 所有把 {@code action} 的这个通道绑在 {@code key} 上的已加载计算机。
     *
     * <p>扫的是 {@link ControllerTracker#loadedControllers()} 而不是绑定表里的键：表里的键是身份
     * 字符串（坐标 + 子层），拿不到方块实体本身；判据要报世界里的<b>坐标</b>，也只能从方块实体拿。</p>
     */
    public static java.util.List<StabilizerControllerBlockEntity> sharers(Level level,
            com.qkdream.firecontrolcompat.esm.BindAction action,
            RemoteControllerCompat.Type type, String key) {
        java.util.List<StabilizerControllerBlockEntity> out = new java.util.ArrayList<>();
        if (level == null || type == null || key == null || key.isBlank()) {
            return out;
        }
        try {
            for (StabilizerControllerBlockEntity controller : ControllerTracker.loadedControllers()) {
                if (controller == null || controller.isRemoved() || controller.getLevel() == null) {
                    continue;
                }
                if (controller.getLevel().isClientSide) {
                    continue;
                }
                String bound = of(controller.getLevel(), controller, action).key(type);
                if (key.equals(bound)) {
                    out.add(controller);
                }
            }
        } catch (Throwable ignored) {
            // 扫不动就当作只有自己这一台：宁可少拨一台，也不要一按全拨。
        }
        return out;
    }
}

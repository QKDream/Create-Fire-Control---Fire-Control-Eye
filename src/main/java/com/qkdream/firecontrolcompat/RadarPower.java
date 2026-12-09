package com.qkdream.firecontrolcompat;

import com.hooya.stabilizedturret.content.controller.BindingRef;
import com.hooya.stabilizedturret.content.controller.BindingSlot;
import com.hooya.stabilizedturret.content.controller.ControllerTracker;
import com.hooya.stabilizedturret.content.controller.RemoteControlTracker;
import com.hooya.stabilizedturret.content.controller.RemoteControllerCompat;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.network.RadarPowerSyncPayload;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 雷达电源：一台<b>地面</b>火控计算机的雷达可以关掉，关掉以后它就是一部哑巴铁架子。
 *
 * <p><b>机载雷达不在本模组管的范围内</b>：机载雷达的开关是火控学本体的功能，本模组既不写它的
 * 开关、也不让它和 RWR 耦合（{@link #isOff} 对机载雷达恒为假，{@link #apply} 直接跳过）。</p>
 *
 * <h2>状态存在哪里</h2>
 *
 * <p>状态是<b>服务器侧、按计算机</b>的一份 NBT：控制器方块实体的
 * {@code getPersistentData()} 里的 {@link #KEY}（默认 {@code true}，也就是没碰过的雷达
 * 照旧工作）。跟着方块实体走，所以存档、拆装、区块卸载再加载都不会把开关弄丢，也不占
 * 存档里的一张新表。</p>
 *
 * <h2>关掉以后谁都不认它</h2>
 *
 * <p>火控学自己的"雷达开着"就是<b>雷达轴承在转</b>（{@code isRadarActive()}），整条链都
 * 挂在那个回答上，所以这里只需要在源头上把同一个回答改掉，所有下游自动跟着变：</p>
 *
 * <ul>
 *   <li>{@code updateRadarScan}：{@code isRadarActive()} 为假时自己就把接触表清空并停扫，
 *       <b>不产生接触、不能锁定</b>。</li>
 *   <li><b>RWR</b>：威胁是从各计算机的接触表里反推出来的（{@code ControllerTracker
 *       .collectRwrRadarThreats}），接触没了就没有"被照射"，谁的仪表都不会响。</li>
 *   <li><b>反辐射导弹（ARM）</b>：目标挑选读的是 {@code GroundRadarEmitters.active} /
 *       {@code isEmitting}，这两处对本 mod 关掉的雷达改答"不在发射"，所以 ARM 不会挑它。</li>
 *   <li><b>ECM</b>：同一处发射源枚举（{@link #suppressed}）就是给电子对抗用的；
 *       任何按"这部雷达在发射"来响应的逻辑都应该过这一道，本 mod 自己的 ECM 也走这里。</li>
 *   <li><b>HUD</b>：{@code RadarSessionPayload.inactive()} 让雷达画面显示为关闭，
 *       再叠一条 {@link RadarPowerState} 驱动的"雷达关闭"字样。</li>
 * </ul>
 *
 * <p>注意这条闸门<b>只读服务器侧</b>（{@link #isOff} 在客户端恒为 false）：客户端的方块
 * 实体副本没有 {@code persistentData}，让一次本地的误读把雷达关掉比不关更糟。</p>
 *
 * <h2>谁能拨这个开关</h2>
 *
 * <p>和声呐锁定<b>完全同构</b>：开关绑在<b>某一台计算机</b>上，四条输入通道各绑一个 ——
 * 线控遥控器（普通）、线控遥控器（高级）、火控学的全键盘遥控器、无线红石的频点对
 * （{@link RadarPowerBind} 存，{@link RadarPowerInputs} 每 tick 读）。</p>
 *
 * <p>这里<b>没有</b> {@code KeyMapping}：上一版那个独立键位既绑不到具体计算机，又在控制菜单里
 * 多出一条和声呐绑定语义冲突的入口，已经连 lang 键一起删掉。{@code via=} 因此只有四个值：
 * {@code wireline-normal} / {@code wireline-advanced} / {@code full-keyboard} /
 * {@code wireless-redstone}，其它调用方（例如命令）写 {@code command}。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID)
public final class RadarPower {

    /** 控制器方块实体 NBT 里的键。缺省 = 开。 */
    public static final String KEY = "firecontrolcompat:radar_on";

    /** 多少 tick 把开/关状态回灌给操作手一次（HUD 靠它）。 */
    private static final int SYNC_PERIOD = 10;

    /** 每个玩家上一次收到的状态，值变了才发。 */
    private static final Map<UUID, Boolean> SENT = new HashMap<>();

    /** 上一次被清过表的玩家数，超过就顺手清一次，防止表无限长。 */
    private static final int SENT_PRUNE = 64;

    // 发射源抑制表：一部关掉的雷达可能有两条绑定（地面雷达轴承 / 机载雷达），都算它自己的。
    // 每 tick 只重建一次，因为 isEmitting 被 RWR 和 ARM 按"每部计算机"调用，逐调用重建会变成 O(n^2)。
    private static boolean offRefsValid;
    private static Level offRefsLevel;
    private static long offRefsTick;
    private static Set<BindingRef> offRefs = Set.of();

    /** RWR 判据限频：一台计算机至少隔这么多 tick 才再打一行。 */
    private static final int RWR_LOG_TICKS = 20;

    /** 每台计算机上一次打 {@code rwr: gated off …} 那行的 tick。 */
    private static final Map<StabilizerControllerBlockEntity, Long> RWR_GATED_AT =
            new IdentityHashMap<>();

    /** 每台机载雷达上一次打"本模组不接管你的开关"那行的 tick。 */
    private static final Map<StabilizerControllerBlockEntity, Long> AIRCRAFT_SKIPPED_AT =
            new IdentityHashMap<>();

    /** 每台计算机上一次打 kind 判据那行的 tick。 */
    private static final Map<StabilizerControllerBlockEntity, Long> KIND_LOGGED_AT =
            new IdentityHashMap<>();

    private RadarPower() {
    }

    // ------------------------------------------------------------------ 状态

    /** 这部机器的雷达开着吗。没有这个键 = 开。 */
    public static boolean isOn(BlockEntity blockEntity) {
        if (blockEntity == null) {
            return true;
        }
        try {
            CompoundTag data = blockEntity.getPersistentData();
            if (data == null || !data.contains(KEY)) {
                return true;
            }
            return data.getBoolean(KEY);
        } catch (Throwable ignored) {
            return true;
        }
    }

    /**
     * 这部计算机的雷达关掉了吗。
     *
     * <p>客户端恒为 {@code false}：客户端方块实体上没有 {@code persistentData}，那里的
     * "读不到"必须是"照旧工作"，否则一部开着的雷达会在画面上自己瞎掉。</p>
     *
     * <p><b>机载雷达恒为 {@code false}</b>：机载雷达的开关是火控学<b>本体</b>的功能，本模组
     * 不接管（接管过一次的后果就是"我们的雷达开关变成了开关 RWR"）。所以这一整条链
     * —— 写开关、RWR 静音、发射源抑制 —— 对机载雷达一概不生效，机载那边怎么开关、RWR 响不响，
     * 完全由上游自己决定。</p>
     */
    public static boolean isOff(StabilizerControllerBlockEntity controller) {
        if (controller == null) {
            return false;
        }
        try {
            Level level = controller.getLevel();
            if (level != null && level.isClientSide) {
                return false;
            }
        } catch (Throwable ignored) {
            return false;
        }
        if (isAircraftRadar(controller)) {
            return false;
        }
        return !isOn(controller);
    }

    /**
     * 这是不是一台<b>纯机载雷达</b>计算机 —— 判据照抄上游自己那一套，不用 {@code isAircraftRadarMode()}。
     *
     * <h2>为什么不看 isAircraftRadarMode()</h2>
     *
     * <p>1.0.5.1 的字节码：{@code isAircraftRadarMode()} 直接 {@code return isAircraftRadarActive();}，
     * 而 {@code isAircraftRadarActive() = aircraftRadarPowered && hasAircraftRadar()}。也就是说它回答的是
     * "<b>机载雷达此刻是否在工作</b>"，<b>不是</b>"这台机器是不是机载"。一台地面计算机只要
     * {@code AIRCRAFT_RADAR} 这个绑定槽上有东西（玩家用它接过雷达），就会被这个回答误判成机载 ——
     * 我们的开关于是整台失效，RWR / 反辐射 / ECM 三条 gating 都不再出现（现场那条
     * {@code radar power: skip aircraft=…} 就是这么来的）。</p>
     *
     * <h2>上游真正用来区分机载/地面的东西</h2>
     *
     * <p>{@code isRadarActive()}（字节码）：{@code hasAircraftRadar() ? aircraftRadarPowered : <地面
     * RADAR_BEARING 解析>}。两个判定都建立在<b>绑定槽</b>上：{@code AIRCRAFT_RADAR} 与
     * {@code RADAR_BEARING}。所以这里也只看这两个槽：</p>
     *
     * <ul>
     *   <li>只有 {@code AIRCRAFT_RADAR} 有效绑定 ⇒ 机载；</li>
     *   <li>有 {@code RADAR_BEARING} 有效绑定（含两个槽都绑的那种）⇒ 地面 —— 现场那台正属此类，
     *       我们的地面开关必须继续管它。</li>
     * </ul>
     */
    public static boolean isAircraftRadar(StabilizerControllerBlockEntity controller) {
        if (controller == null) {
            return false;
        }
        try {
            if (!controller.hasAircraftRadar()) {
                return false;
            }
            // 两个槽都有效 ⇒ 用户实际在用的那台是地面雷达（他明确说"那台是地面雷达"），按地面处理。
            return !groundBearingBound(controller);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 地面雷达轴承槽有没有有效绑定（与上游 {@code isRadarActive} 的非机载分支同一判据）。 */
    public static boolean groundBearingBound(StabilizerControllerBlockEntity controller) {
        if (controller == null) {
            return false;
        }
        try {
            BindingRef ref = controller.getBinding(BindingSlot.RADAR_BEARING);
            return ref != null && ref.isSameTarget(controller.getLevel());
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 判据：这台计算机被本模组判成哪一类，以及用的是上游哪一个字段。
     *
     * <p>{@code radar power: kind=<aircraft|ground> controller=<pos> via=<上游字段名>}，每台 100 tick
     * 一行（只在本模组真的在管它的开关时才打）。</p>
     */
    public static void logKind(StabilizerControllerBlockEntity controller) {
        try {
            if (controller == null) {
                return;
            }
            Level level = controller.getLevel();
            if (level == null || level.isClientSide) {
                return;
            }
            long now = level.getGameTime();
            Long last = KIND_LOGGED_AT.get(controller);
            if (last != null && now - last < 200L) {
                return;
            }
            KIND_LOGGED_AT.put(controller, now);
            boolean aircraft = isAircraftRadar(controller);
            FireControlCompat.LOGGER.info("radar power: kind={} controller={} via={}",
                    aircraft ? "aircraft" : "ground",
                    controller.getBlockPos().toShortString(),
                    aircraft ? "hasAircraftRadar" : "RADAR_BEARING");
        } catch (Throwable ignored) {
            // 一行判据不值得打断
        }
    }

    /**
     * 判据：本模组的地面雷达开关在这台<b>机载雷达</b>上不生效（100 tick 限频）。
     *
     * <p>机载雷达的开与关走火控学本体自己的入口，本模组既不写它的开关、也不让它影响 RWR。</p>
     */
    public static void skipAircraft(StabilizerControllerBlockEntity controller) {
        try {
            if (controller == null) {
                return;
            }
            Level level = controller.getLevel();
            if (level == null || level.isClientSide) {
                return;
            }
            long now = level.getGameTime();
            Long last = AIRCRAFT_SKIPPED_AT.get(controller);
            if (last != null && now - last < 200L) {
                return;
            }
            AIRCRAFT_SKIPPED_AT.put(controller, now);
            FireControlCompat.LOGGER.info(
                    "radar power: skip aircraft={} reason=aircraft-radar-uses-upstream-switch",
                    controller.getBlockPos().toShortString());
        } catch (Throwable ignored) {
            // 一行判据不值得打断
        }
    }

    /**
     * 这部计算机的 RWR 该不该因为"雷达关着"而整体静音。
     *
     * <p>关掉雷达的含义是这一整套雷达设备停止工作（EMCON）：屏幕暗了、也不再收告警。
     * {@code isRadarActive()} 对<b>机载雷达</b>故意答"真"（HUD 框架留着），所以告警这条链
     * 不能只在那个闸门上取答案 —— RWR 的威胁收集是绕开它直接读接触表的，这就是"雷达关了
     * 告警还在响"的来源。这里给威胁收集一个明确的短路点。</p>
     *
     * <p>只读服务器侧：{@link #isOff} 在客户端恒为假，所以这条短路永远不会让客户端自己把
     * 告警关掉。</p>
     *
     * @param receiver 正在收集 RWR 威胁的那台计算机
     * @return {@code true} 表示这一次收集应当直接返回空表
     */
    public static boolean silencesRwr(StabilizerControllerBlockEntity receiver) {
        if (receiver == null) {
            return false;
        }
        try {
            Level level = receiver.getLevel();
            if (level == null || level.isClientSide) {
                return false;
            }
            // 两条来源，互不混淆：
            //   ① 本模组关掉的地面雷达（isOff）；
            //   ② 机载雷达被<b>火控学本体</b>关掉（isRadarActive 为假）—— 不是我们拨的。
            boolean off;
            try {
                off = isOff(receiver)
                        || (isAircraftRadar(receiver) && !receiver.isRadarActive());
            } catch (Throwable ignored) {
                return false;
            }
            if (!off) {
                return false;
            }
            long now = level.getGameTime();
            Long last = RWR_GATED_AT.get(receiver);
            if (last == null || now - last >= RWR_LOG_TICKS) {
                RWR_GATED_AT.put(receiver, now);
                FireControlCompat.LOGGER.info("rwr: gated off radar={} reason=radar-off",
                        receiver.getBlockPos().toShortString());
            }
            return true;
        } catch (Throwable ignored) {
            // 读不出来就照常收集：宁可多一声告警，也不要无告警地飞。
            return false;
        }
    }

    /**
     * 写入开关，并留下那一行日志。
     *
     * @param by  是谁拨的，只进日志；为 {@code null} 时写 {@code -}
     * @param via 从哪条路拨的，只进日志：{@code wireline-normal} / {@code wireline-advanced} /
     *            {@code full-keyboard} / {@code wireless-redstone}，其它调用方写 {@code command}
     * @return 写进去的值；写失败时返回 {@code null}
     */
    public static Boolean apply(ServerPlayer by, StabilizerControllerBlockEntity controller, boolean on) {
        return apply(by, controller, on, "command");
    }

    /** 同 {@link #apply(ServerPlayer, StabilizerControllerBlockEntity, boolean)}，但写明来源。 */
    public static Boolean apply(
            ServerPlayer by, StabilizerControllerBlockEntity controller, boolean on, String via) {
        if (controller == null) {
            return null;
        }
        // 机载雷达不归本模组管：不写它身上那个键，也不再有任何"我们的开关 = 开关 RWR"的效果。
        if (isAircraftRadar(controller)) {
            skipAircraft(controller);
            return null;
        }
        try {
            controller.getPersistentData().putBoolean(KEY, on);
            controller.setChanged();
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("radar power: write failed: {}", failure.toString());
            return null;
        }
        FireControlCompat.LOGGER.info(
                "radar power: be={} on={} by={} via={}",
                controller.getBlockPos().toShortString(), on, nameOf(by), via == null ? "-" : via);
        // 判据：写完之后这台机器在两条判定上的真实读数（"没关成"时一眼看出卡在哪一条）。
        boolean nowOff;
        boolean active;
        try {
            nowOff = isOff(controller);
            active = controller.isRadarActive();
        } catch (Throwable ignored) {
            nowOff = false;
            active = true;
        }
        FireControlCompat.LOGGER.info(
                "radar power: state={} controller={} isOff={} isRadarActive={}",
                on ? "on" : "off", controller.getBlockPos().toShortString(), nowOff, active);
        if (by != null) {
            // 立刻回灌一次，HUD 不用等下一个同步周期。
            send(by, on);
            by.displayClientMessage(Component.translatable(
                    on ? "message.firecontrolcompat.radar_on" : "message.firecontrolcompat.radar_off"), true);
        } else {
            // 没有"按的人"（无线红石开关、无人席位上的遥控器）：把那行字给计算机跟前的人，
            // 验收要的 actionbar 不能因为"谁按的认不出来"就整条消失。
            announceNear(controller, on);
        }
        return on;
    }

    /** 没有操作手时，把开/关那一行字给计算机跟前的人（32 格内）。 */
    private static void announceNear(StabilizerControllerBlockEntity controller, boolean on) {        try {
            Level level = controller.getLevel();
            if (level == null) {
                return;
            }
            Vec3 at = Vec3.atCenterOf(controller.getBlockPos());
            Component message = Component.translatable(
                    on ? "message.firecontrolcompat.radar_on" : "message.firecontrolcompat.radar_off");
            for (net.minecraft.world.entity.player.Player player : level.players()) {
                if (player instanceof ServerPlayer serverPlayer && player.distanceToSqr(at) <= 1024.0D) {
                    serverPlayer.displayClientMessage(message, true);
                }
            }
        } catch (Throwable ignored) {
            // 一行提示不值得把开关本身弄失败。
        }
    }

    /** 把这部计算机的雷达拨到反面。 */
    public static Boolean toggle(ServerPlayer by, StabilizerControllerBlockEntity controller) {
        return toggle(by, controller, "command");
    }

    /** 把这部计算机的雷达拨到反面，并写明是哪条输入通道拨的。 */
    public static Boolean toggle(ServerPlayer by, StabilizerControllerBlockEntity controller, String via) {
        if (controller == null) {
            return null;
        }
        return apply(by, controller, !isOn(controller), via);
    }

    /**
     * 玩家坐在哪台计算机的操作席上（HUD 回显用）。
     *
     * <p>原来还有一个"按键时手边是哪台"的解析（坐席 → 遥控 → 最近 16 格）。独立键位删掉之后
     * 它没有调用者了：现在拨开关的只能是<b>绑到某一台计算机上的输入</b>
     * （{@link RadarPowerInputs}），不再存在"隔着一百格按到别人雷达"这条猜测路径。</p>
     */
    private static StabilizerControllerBlockEntity seated(ServerPlayer player, Level level) {
        try {
            Entity vehicle = player.getVehicle();
            if (vehicle == null) {
                return null;
            }
            return ControllerTracker.findForVehicle(level, vehicle);
        } catch (Throwable ignored) {
            return null;
        }
    }

    // ------------------------------------------------------------------ 发射源（RWR / ARM / ECM）

    /**
     * 这个绑定是不是属于一部<b>被关掉</b>的雷达。
     *
     * <p>{@code GroundRadarEmitters} 把它当"这部雷达正在照射"来用：RWR 的雷达威胁和反辐射
     * 导弹的目标都从这里出发。关掉的雷达在这里答"不是"，于是它既不进 RWR，也不进 ARM 的
     * 目标表 —— 而在天上飞的 ARM 只会丢掉这一部雷达，别的目标不受影响。</p>
     *
     * @param ref 火控学枚举到的发射源绑定；{@code null} 永远不算被关掉
     */
    public static boolean suppressed(Level level, BindingRef ref) {
        if (level == null || ref == null || level.isClientSide) {
            return false;
        }
        return offRefs(level).contains(ref);
    }

    /** 这一 tick 关掉的雷达占用的发射源绑定，{@code level} 变了或者 tick 变了就重建。 */
    private static Set<BindingRef> offRefs(Level level) {
        long now;
        try {
            now = level.getGameTime();
        } catch (Throwable ignored) {
            return Set.of();
        }
        if (offRefsValid && offRefsLevel == level && offRefsTick == now) {
            return offRefs;
        }
        Set<BindingRef> refs = new HashSet<>();
        try {
            for (StabilizerControllerBlockEntity controller : ControllerTracker.loadedControllers()) {
                // 只认本模组真的关掉的地面雷达：isOn 是裸 NBT 读，机载雷达身上可能还留着旧版写进去
                // 的那个键，用它判断会让"我们的开关"继续影响机载 —— 这里必须走 isOff（机载恒假）。
                if (controller == null || controller.isRemoved() || !isOff(controller)) {
                    // 开着的（以及所有机载）雷达一个绑定都不用记：这张表只回答"我们关掉的那些"。
                    continue;
                }
                addBinding(refs, controller, BindingSlot.RADAR_BEARING);
            }
        } catch (Throwable ignored) {
            // 表建不出来就当没有关掉的雷达：宁可多一部雷达在照射，也不要一部开着的雷达被误杀。
            return Set.of();
        }
        offRefsValid = true;
        offRefsLevel = level;
        offRefsTick = now;
        offRefs = refs;
        return refs;
    }

    private static void addBinding(Set<BindingRef> refs, StabilizerControllerBlockEntity controller, BindingSlot slot) {
        try {
            BindingRef ref = controller.getBinding(slot);
            if (ref != null) {
                refs.add(ref);
            }
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ 同步给 HUD

    /** 定期把操作手那台计算机的开/关状态回灌一次，值没变就不发。 */
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % SYNC_PERIOD != 0) {
            return;
        }
        try {
            if (SENT.size() > SENT_PRUNE) {
                SENT.clear();
            }
            StabilizerControllerBlockEntity controller = seated(player, player.level());
            boolean on = controller == null || isOn(controller);
            Boolean last = SENT.get(player.getUUID());
            if (last == null || last != on) {
                send(player, on);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void send(ServerPlayer player, boolean on) {
        try {
            SENT.put(player.getUUID(), on);
            PacketDistributor.sendToPlayer(player, new RadarPowerSyncPayload(on));
        } catch (Throwable ignored) {
        }
    }

    /** 忘记一个玩家的上次状态，下次从零开始同步。 */
    public static void forget(UUID player) {
        if (player != null) {
            SENT.remove(player);
        }
    }

    /** 服务器停掉时把判据的限频表清掉（下一局不要接着上一局的 tick 数判断）。 */
    @SubscribeEvent
    public static void onServerStopping(net.neoforged.neoforge.event.server.ServerStoppingEvent event) {
        SENT.clear();
        RWR_GATED_AT.clear();
        AIRCRAFT_SKIPPED_AT.clear();
        KIND_LOGGED_AT.clear();
        RadarPowerTrigger.clear();
        RwrGate.clear();
        RadarPowerInputs.clearBindOwners();
    }

    private static String nameOf(ServerPlayer player) {
        try {
            // 故意不用 getGameProfile().getName()：authlib 的 GameProfile 不在编译期的类路径上，
            // 而日志只要一个名字，玩家名这个 Component 就是同一个字符串。
            return player == null ? "-" : player.getName().getString();
        } catch (Throwable ignored) {
            return "-";
        }
    }
}

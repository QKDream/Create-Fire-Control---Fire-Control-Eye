package com.qkdream.firecontrolcompat.datalink;

import com.hooya.stabilizedturret.content.controller.ControllerTracker;
import com.hooya.stabilizedturret.content.controller.RemoteControlTracker;
import com.hooya.stabilizedturret.content.controller.RemoteControllerCompat;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity;
import com.qkdream.firecontrolcompat.FireControlCompat;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 数据链：同频段、<b>绑定到同一台计算机</b>的节点把雷达信息汇总起来。
 *
 * <h2>成员规则（第二版：绑定取代"最近节点"）</h2>
 *
 * <p>一台火控计算机的频段 = <b>绑定到它的那个节点</b>的频段（潜行右键节点绑定，见
 * {@link DatalinkBlock}）。没有绑定 ⇒ 不在任何频段上，什么都不共享。这条取代了第一版的
 * "256 格内最近的节点"：那版表达不了"两台雷达挨着但属于不同网"，绑定能。</p>
 *
 * <h2>共享</h2>
 *
 * <p>拉取式：消费者扫描时向这里要"同频段、其它雷达的接触"。</p>
 *
 * <ul>
 *   <li>来源：同维度、<b>绑定节点频段相同</b>、且 {@code isRadarActive()} 为真的其它计算机；</li>
 *   <li>去重：按 {@code RadarContact.subLevelId()}；单次上限 {@link #MAX_SHARED}；</li>
 *   <li>不跨频段、不跨维度；节点被 EMP 打掉期间既不贡献也不接收。</li>
 * </ul>
 *
 * <p>复杂度：每次扫描 O(计算机数 × 接触数)；节点表按 BE 计数（几十的量级）。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID)
public final class DatalinkNetwork {

    /** 一次共享最多并入多少条接触。 */
    public static final int MAX_SHARED = 64;

    /** 两行 {@code merge} 之间至少隔多少 tick（每台计算机）。 */
    private static final int MERGE_LOG_TICKS = 40;

    /** 状态/共享接触下发的周期，tick。 */
    private static final int SYNC_TICKS = 5;

    /** 绑定交互里"身边最近的计算机"的半径，格。 */
    private static final double NEARBY_CONTROLLER_RANGE = 16.0D;

    /** 已加载的数据链节点，由 BE 的 onLoad/setRemoved 维护。 */
    private static final Set<DatalinkBlockEntity> NODES = ConcurrentHashMap.newKeySet();

    /** 每台计算机最近一次被并入的共享接触 UUID（给客户端画虚线用）。 */
    private static final Map<BlockPos, Set<UUID>> SHARED_UUIDS = new ConcurrentHashMap<>();

    /** 每台计算机上一次打 {@code merge} 行的 tick。 */
    private static final Map<BlockPos, Long> MERGE_LOG_AT = new ConcurrentHashMap<>();

    /** 每台计算机上一次下发的签名，值变才发。 */
    private static final Map<BlockPos, String> SENT_STATE = new ConcurrentHashMap<>();

    private DatalinkNetwork() {
    }

    public static void register(DatalinkBlockEntity node) {
        if (node != null) {
            NODES.add(node);
        }
    }

    public static void unregister(DatalinkBlockEntity node) {
        if (node != null) {
            NODES.remove(node);
        }
    }

    /** 已加载的节点快照（绑定界面的候选表用，本轮）。 */
    public static java.util.List<DatalinkBlockEntity> loadedNodes() {
        return new ArrayList<>(NODES);
    }

    /** EMP 命中：把这个范围内的数据链节点打掉 {@link DatalinkBlockEntity#JAM_TICKS} tick。 */
    public static void jamAround(Level level, Vec3 centre) {
        if (level == null || centre == null) {
            return;
        }
        try {
            double reach = com.qkdream.firecontrolcompat.EmpEffect.RADIUS
                    * com.qkdream.firecontrolcompat.EmpEffect.RADIUS;
            for (DatalinkBlockEntity node : NODES) {
                if (node == null || node.isRemoved() || node.getLevel() != level) {
                    continue;
                }
                if (Vec3.atCenterOf(node.getBlockPos()).distanceToSqr(centre) <= reach) {
                    node.jam(level);
                }
            }
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("datalink: jam sweep failed: {}", failure.toString());
        }
    }

    // ------------------------------------------------------------------ 绑定 / 频段

    /**
     * 绑定到这台计算机的那种"第一个"节点；没有就是 null。
     *
     * <h2>三条读路径，顺序为什么是这样</h2>
     *
     * <p>1. <b>我们自己的表</b>（{@link DatalinkLinks}）—— 主路径。{@link DatalinkBinding} 用扳手
     * 把节点接到计算机上时写的就是这里，一台计算机可以有多条（多频段）。</p>
     *
     * <p>2. <b>节点自己记的 {@code boundPos}</b>（{@link DatalinkBlockEntity#resolvedBound}）——
     * 与主表一起写，蓝图复制之后靠相对偏移重新解析。没有进表的老存档也认。</p>
     *
     * <p>3. <b>上游绑定槽</b>（{@code slotBoundNode}）—— 只为兼容：上一版测试存档里如果已经有节点
     * 被写进了某个 {@code BindingRef}，这里读出来照旧能用，并顺手转记进主表。<b>新绑定不再写槽位</b>，
     * 因为借用 {@code FORWARD_INDICATOR} 会静默挤掉真正的指示器、界面标签也会错。</p>
     */
    public static DatalinkBlockEntity nodeFor(StabilizerControllerBlockEntity controller) {
        java.util.List<DatalinkBlockEntity> nodes = nodesFor(controller);
        return nodes.isEmpty() ? null : nodes.get(0);
    }

    /** 绑定槽里指向数据链节点的那个（兼容"没进过我们的表"的绑定）。 */
    private static DatalinkBlockEntity slotBoundNode(StabilizerControllerBlockEntity controller) {
        Level level = controller.getLevel();
        if (level == null) {
            return null;
        }
        try {
            for (com.hooya.stabilizedturret.content.controller.BindingSlot slot
                    : com.hooya.stabilizedturret.content.controller.BindingSlot.values()) {
                com.hooya.stabilizedturret.content.controller.BindingRef ref;
                try {
                    ref = controller.getBinding(slot);
                } catch (Throwable ignored) {
                    continue;
                }
                BlockPos refPos = ref == null ? null : ref.pos();
                if (refPos == null || !level.isLoaded(refPos)) {
                    continue;
                }
                if (level.getBlockEntity(refPos) instanceof DatalinkBlockEntity node && !node.isRemoved()) {
                    // 兼容读路径：**新绑定不再写上游槽位**（见 DatalinkBinding：扳手右键走我们自己的
                    // 账本，绝不借用 FORWARD_INDICATOR —— 那会挤掉真正的指示器、界面标签还会出错）。
                    // 这一段留下只为两件事：
                    //   ① 上一版测试存档里可能已经有节点被塞在那个槽里，读出来照旧能用；
                    //   ② 万一同一个方块被别的路径写进了绑定表，这里也能认出来并转记进我们自己的表，
                    //      从此走 DatalinkLinks 那条主路径（改绑那个槽也不再把数据链一起弄丢）。
                    recordUiLink(controller, node);
                    reportUiBind(controller, node, slot);
                    return node;
                }
            }
        } catch (Throwable ignored) {
            // 绑定表读不出来就当没有
        }
        return null;
    }

    /** {@code datalink: bind … via=controller-ui slot=…}，同一对只打一次。 */
    private static void reportUiBind(StabilizerControllerBlockEntity controller,
            DatalinkBlockEntity node, com.hooya.stabilizedturret.content.controller.BindingSlot slot) {
        try {
            String key = controller.getBlockPos().asLong() + ":" + node.getBlockPos().asLong();
            if (UI_BIND_LOGGED.putIfAbsent(key, Boolean.TRUE) != null) {
                return;
            }
            if (UI_BIND_LOGGED.size() > 512) {
                UI_BIND_LOGGED.clear();
            }
            FireControlCompat.LOGGER.info(
                    "datalink: bind node={} controller={} freq={} via=controller-ui slot={}",
                    node.getBlockPos().toShortString(), controller.getBlockPos().toShortString(),
                    node.frequency(), slot == null ? "-" : slot.name());
        } catch (Throwable ignored) {
            // 一行证据不值得打断扫描
        }
    }

    private static final Map<String, Boolean> UI_BIND_LOGGED = new ConcurrentHashMap<>();

    /** 绑定界面写进来的那条，同时落进 {@link DatalinkLinks}（只在真的新增时才写盘）。 */
    private static void recordUiLink(StabilizerControllerBlockEntity controller, DatalinkBlockEntity node) {
        try {
            if (controller == null || node == null) {
                return;
            }
            if (!(controller.getLevel() instanceof ServerLevel server)) {
                return;
            }
            DatalinkLinks links = DatalinkLinks.get(server);
            if (links.nodesOf(controller.getBlockPos()).contains(node.getBlockPos())) {
                return;
            }
            links.add(controller.getBlockPos(), node.getBlockPos());
        } catch (Throwable ignored) {
            // 记不进去还有"扫绑定槽"那条读路径，绑定本身不会因此失效
        }
    }

    /**
     * 这台计算机挂的所有节点（我们自己的 {@link DatalinkLinks} 优先，其次扫描绑定槽，
     * 最后是 1.80 之前节点自己记的 boundPos）。
     *
     * <p>一台计算机可以挂多个节点 —— 这正是 3b 要解决的"槽位不够"。</p>
     */
    public static java.util.List<DatalinkBlockEntity> nodesFor(StabilizerControllerBlockEntity controller) {
        java.util.List<DatalinkBlockEntity> result = new ArrayList<>();
        if (controller == null || controller.getLevel() == null) {
            return result;
        }
        Level level = controller.getLevel();
        // 1) 我们自己的表（可以多条）
        if (level instanceof ServerLevel server) {
            try {
                DatalinkLinks links = DatalinkLinks.get(server);
                java.util.List<BlockPos> positions = links.nodesOf(controller.getBlockPos());
                for (BlockPos pos : positions) {
                    if (pos == null || !level.isLoaded(pos)) {
                        continue;
                    }
                    if (level.getBlockEntity(pos) instanceof DatalinkBlockEntity node && !node.isRemoved()) {
                        if (!result.contains(node)) {
                            result.add(node);
                        }
                    }
                }
            } catch (Throwable ignored) {
                // 表读不出来就走后面的兼容路径
            }
        }
        // 2) 绑定槽（包体的绑定界面写的那一份，兼容"没有进过我们表"的绑定）
        DatalinkBlockEntity primary = slotBoundNode(controller);
        if (primary != null && !result.contains(primary)) {
            result.add(primary);
        }
        // 3) 老路径：节点自己记的 boundPos
        BlockPos target = controller.getBlockPos();
        for (DatalinkBlockEntity node : NODES) {
            if (node == null || node.isRemoved() || node.getLevel() != level || result.contains(node)) {
                continue;
            }
            if (target.equals(node.resolvedBound())) {
                result.add(node);
            }
        }
        return result;
    }

    /** 这台计算机所有**能收发**的频段（多节点时可能有多个）。 */
    // ---- 三向互联的窗口计数（每 100 tick 汇总一次并清零） ----
    private static int shareCalls;
    private static int shareDelivered;
    private static int displayShareCalls;
    private static int displayShareDelivered;

    /**
     * 一台连接显示器的收发频段（与 {@link #frequenciesOf(StabilizerControllerBlockEntity)} 同义）。
     *
     * <p>1.80：显示器也是数据链参与者，读取的是它自己账本里绑的节点；节点必须 `active()`。</p>
     */
    /** 一组频段里最小的那个正数（只用于日志）。 */
    private static int firstFrequency(Set<Integer> frequencies) {
        int best = 0;
        if (frequencies == null) {
            return best;
        }
        for (Integer candidate : frequencies) {
            if (candidate != null && candidate > 0 && (best == 0 || candidate < best)) {
                best = candidate;
            }
        }
        return best;
    }

    // 逐方向投递计数（每 100 tick 汇总并清零）
    private static int c2cDelivered;
    private static int c2dDelivered;
    private static int d2cDelivered;
    private static int d2dDelivered;
    private static int c2cCalls;
    private static int c2dCalls;

    // 真的在扫描的显示器（`loadedDisplays()` 在 1.0.5 的实测里返回 0 条，所以自己记一份）。
    private static final java.util.Set<ConnectedDisplayBlockEntity> SEEN_DISPLAYS =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    /** 每台显示器自己扫过之后登记一次，供 D→C / D→D 当来源。 */
    public static void rememberDisplay(ConnectedDisplayBlockEntity display) {
        if (display == null || display.isRemoved()) {
            return;
        }
        SEEN_DISPLAYS.add(display);
    }

    /** 可作为来源的显示器：登记过的 ∪ 上游自报的。 */
    private static java.util.List<ConnectedDisplayBlockEntity> displayPeers() {
        java.util.List<ConnectedDisplayBlockEntity> peers = new ArrayList<>();
        try {
            for (ConnectedDisplayBlockEntity display : SEEN_DISPLAYS) {
                if (display != null && !display.isRemoved() && !peers.contains(display)) {
                    peers.add(display);
                }
            }
        } catch (Throwable ignored) {
            // 集合被并发改动时就用上游列表
        }
        try {
            for (ConnectedDisplayBlockEntity display
                    : ConnectedDisplayBlockEntity.loadedDisplays()) {
                if (display != null && !display.isRemoved() && !peers.contains(display)) {
                    peers.add(display);
                }
            }
        } catch (Throwable ignored) {
            // 上游列表不可用就用自己登记的
        }
        return peers;
    }

    private static final java.util.Map<BlockPos, Long> DISPLAY_SOURCE_AT = new java.util.concurrent.ConcurrentHashMap<>();

    /** 显示器来源频段的诊断：每台 100 tick 一行，写明是自绑还是邻台复用。 */
    private static void reportDisplaySource(ConnectedDisplayBlockEntity display, java.util.Set<Integer> freq,
            String via) {
        try {
            if (via != null && via.startsWith("reuse")) {
                BlockPos key = display.getBlockPos();
                long now = display.getLevel() == null ? 0L : display.getLevel().getGameTime();
                Long last = DISPLAY_SOURCE_AT.get(key);
                if (last != null && now - last < 100L) {
                    return;
                }
                DISPLAY_SOURCE_AT.put(key, now);
            }
            if (com.qkdream.firecontrolcompat.FireControlCompatDebug.verbose()) {
                    FireControlCompat.LOGGER.info("datalink: display-source pos={} freq={} via={}",
                    display.getBlockPos().toShortString(), freq, via);
                }
        } catch (Throwable ignored) {
            // 一行诊断不值得打断共享
        }
    }

    public static Set<Integer> frequenciesOf(ConnectedDisplayBlockEntity display) {
        Set<Integer> frequencies = new HashSet<>();
        if (display == null || !(display.getLevel() instanceof ServerLevel level)) {
            return frequencies;
        }
        String via = "self";
        try {
            for (BlockPos pos : DatalinkLinks.get(level).nodesOfDisplay(display.getBlockPos())) {
                net.minecraft.world.level.block.entity.BlockEntity found =
                        com.qkdream.firecontrolcompat.SableLevels.blockEntity(level, pos);
                if (found instanceof DatalinkBlockEntity node && !node.isRemoved() && node.active()) {
                    frequencies.add(node.frequency());
                }
            }
            // 兜底（1.80）：玩家常把节点绑在<b>相邻</b>那台显示器上，靠 4 格 reuse 才能共享。
            // 自己账本为空时，用邻台的节点频段当"可达频段"，并把 via 打进日志。
            if (frequencies.isEmpty()) {
                BlockPos near = DatalinkLinks.get(level).nearestBoundDisplay(display.getBlockPos(), 4.0D);
                if (near != null) {
                    for (BlockPos pos : DatalinkLinks.get(level).nodesOfDisplay(near)) {
                        net.minecraft.world.level.block.entity.BlockEntity found =
                                com.qkdream.firecontrolcompat.SableLevels.blockEntity(level, pos);
                        if (found instanceof DatalinkBlockEntity node && !node.isRemoved()
                                && node.active()) {
                            frequencies.add(node.frequency());
                        }
                    }
                    if (!frequencies.isEmpty()) {
                        via = "reuse-" + near.toShortString();
                    }
                }
            }
        } catch (Throwable ignored) {
            // 读不到就是没有频段
        }
        reportDisplaySource(display, frequencies, via);
        return frequencies;
    }

    public static Set<Integer> frequenciesOf(StabilizerControllerBlockEntity controller) {
        Set<Integer> frequencies = new HashSet<>();
        for (DatalinkBlockEntity node : nodesFor(controller)) {
            if (node.active()) {
                frequencies.add(node.frequency());
            }
        }
        return frequencies;
    }

    /** 兼容旧调用：取第一个能收发的频段，没有就是 0。 */
    public static int frequencyOf(StabilizerControllerBlockEntity controller) {
        for (Integer frequency : frequenciesOf(controller)) {
            if (frequency != null && frequency > 0) {
                return frequency;
            }
        }
        return 0;
    }

    /** HUD 三个状态码之一：{@code off|freq|jammed}。 */
    /**
     * HUD 三个状态码之一：{@code off|freq|jammed}。
     *
     * <p>多节点时：只要<b>有一个</b>节点能收发就是 {@code freq}（HUD 显示它那个频段）；
     * 否则只要有一个被 EMP 打掉就是 {@code jammed}；全都没有就是 {@code off}。</p>
     */
    public static String stateOf(StabilizerControllerBlockEntity controller) {
        java.util.List<DatalinkBlockEntity> nodes = nodesFor(controller);
        if (nodes.isEmpty()) {
            return "off";
        }
        boolean jammed = false;
        for (DatalinkBlockEntity node : nodes) {
            if (node.active()) {
                return "freq";
            }
            if (node.jammed(node.getLevel())) {
                jammed = true;
            }
        }
        return jammed ? "jammed" : "off";
    }

    /** 绑定的频段（HUD 的 {@code FREQ <n>}）：优先能收发的那一个。 */
    public static int boundFrequency(StabilizerControllerBlockEntity controller) {
        int fallback = 0;
        for (DatalinkBlockEntity node : nodesFor(controller)) {
            if (node.active() && node.frequency() > 0) {
                return node.frequency();
            }
            if (fallback == 0 && node.frequency() > 0) {
                fallback = node.frequency();
            }
        }
        return fallback;
    }

    /**
     * 玩家"正在操作"的那台计算机：坐席 → 遥控（普通/高级/全键盘）→ 16 格内最近。
     *
     * <p>潜行右键绑定节点时用它决定绑给谁（与 {@code IrAtgm} 的电视射手解析同一套来源）。</p>
     */
    public static StabilizerControllerBlockEntity operatorController(ServerPlayer player) {
        if (player == null || !(player.level() instanceof ServerLevel level)) {
            return null;
        }
        try {
            StabilizerControllerBlockEntity seated =
                    ControllerTracker.findForVehicle(level, player.getVehicle());
            if (seated != null && !seated.isRemoved()) {
                reportOperator(player, seated, "seat");
                return seated;
            }
            for (StabilizerControllerBlockEntity controller : ControllerTracker.loadedControllers()) {
                if (controller == null || controller.isRemoved() || controller.getLevel() != level) {
                    continue;
                }
                for (RemoteControllerCompat.Type type : RemoteControllerCompat.Type.values()) {
                    if (RemoteControlTracker.findActivePlayer(controller, type) == player) {
                        reportOperator(player, controller, "remote");
                        return controller;
                    }
                }
            }
            // 没坐席时：优先"已经绑了吊舱的那台"，再退"最近的"。否则站在两台计算机中间时
            // 会随机挑到没绑吊舱的那台（实测 no-jammer 67 次就是这么来的）。
            StabilizerControllerBlockEntity nearest = null;
            StabilizerControllerBlockEntity nearestBound = null;
            double best = NEARBY_CONTROLLER_RANGE * NEARBY_CONTROLLER_RANGE;
            double bestBound = best;
            for (StabilizerControllerBlockEntity controller : ControllerTracker.loadedControllers()) {
                if (controller == null || controller.isRemoved() || controller.getLevel() != level) {
                    continue;
                }
                double distance = Vec3.atCenterOf(controller.getBlockPos())
                        .distanceToSqr(player.position());
                if (distance <= best) {
                    best = distance;
                    nearest = controller;
                }
                boolean bound;
                try {
                    bound = com.qkdream.firecontrolcompat.esm.EsmJammer.bound(controller);
                } catch (Throwable ignored) {
                    bound = false;
                }
                if (bound && distance <= bestBound) {
                    bestBound = distance;
                    nearestBound = controller;
                }
            }
            StabilizerControllerBlockEntity chosen = nearestBound != null ? nearestBound : nearest;
            reportOperator(player, chosen, nearestBound != null ? "nearby-bound" : "nearby");
            return chosen;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** {@code esm: operator controller=… via=… bound=…}，每台计算机 40 tick 一行。 */
    private static void reportOperator(ServerPlayer player, StabilizerControllerBlockEntity controller,
            String via) {
        try {
            if (player == null || controller == null) {
                return;
            }
            long now = player.level() == null ? 0L : player.level().getGameTime();
            BlockPos key = controller.getBlockPos();
            Long last = OPERATOR_LOG_AT.get(key);
            if (last != null && now - last < 40L) {
                return;
            }
            OPERATOR_LOG_AT.put(key, now);
            boolean bound;
            try {
                bound = com.qkdream.firecontrolcompat.esm.EsmJammer.bound(controller);
            } catch (Throwable ignored) {
                bound = false;
            }
            FireControlCompat.LOGGER.info("esm: operator controller={} via={} bound={}",
                    key.toShortString(), via, bound);
        } catch (Throwable ignored) {
            // 一行诊断不影响解析
        }
    }

    private static final Map<BlockPos, Long> OPERATOR_LOG_AT = new ConcurrentHashMap<>();

    // ------------------------------------------------------------------ 共享

    /** 这次扫描该并入的共享接触（按 UUID 去过重）。 */
    /**
     * C→C 的逐次诊断（每台消费者 100 tick 一行）。
     *
     * <p>{@code reach=false} 表示 {@code sharedFor} 根本没被调用（入口在控制器雷达扫描里）；
     * {@code selfFreq=[]} 表示这台消费者没绑节点；{@code peerFreq} 与本机无交集表示频段不匹配；
     * {@code contacts=0} 表示来源接触表读不到；{@code shared>0} 而玩家看不到才是写回问题。</p>
     */
    private static final Map<BlockPos, Long> C2C_LOG_AT = new ConcurrentHashMap<>();

    private static void reportC2c(StabilizerControllerBlockEntity consumer, Level level,
            java.util.Set<Integer> selfFreq, int peers, java.util.Set<Integer> peerFreq, int sources,
            int contacts, int shared, boolean reach, String early) {
        try {
            if (consumer == null || level == null) {
                return;
            }
            BlockPos key = consumer.getBlockPos();
            long now = level.getGameTime();
            Long last = C2C_LOG_AT.get(key);
            if (last != null && now - last < 100L) {
                return;
            }
            C2C_LOG_AT.put(key, now);
            FireControlCompat.LOGGER.info(
                    "datalink: c2c consumer={} reach={} selfFreq={} peers={} peerFreq={} sources={}"
                            + " contacts={} shared={} early={}",
                    key.toShortString(), reach, selfFreq, peers, peerFreq, sources,
                    contacts, shared, early == null ? "none" : early);
        } catch (Throwable ignored) {
            // 一行诊断不值得打断共享
        }
    }

    public static List<StabilizerControllerBlockEntity.RadarContact> sharedFor(
            StabilizerControllerBlockEntity consumer,
            List<? extends StabilizerControllerBlockEntity.RadarContact> own) {
        try {
            if (consumer == null || !(consumer.getLevel() instanceof ServerLevel level)) {
                return List.of();
            }
            // 多节点：一个消费者可能同时挂在几个频段上，与来源只要有交集就通。
            shareCalls++;
            c2cCalls++;
            int ownCount = own == null ? 0 : own.size();
            int peers = 0;
            Set<Integer> peerFreq = new HashSet<>();
            Set<Integer> mine = frequenciesOf(consumer);
            if (mine.isEmpty()) {
                reportC2c(consumer, level, mine, 0, peerFreq, 0, ownCount, 0, true, "no-freq");
                SHARED_UUIDS.remove(consumer.getBlockPos());
                return List.of();
            }
            int frequency = 0;
            for (Integer candidate : mine) {
                if (candidate != null && candidate > 0) {
                    frequency = candidate;
                    break;
                }
            }
            Set<UUID> seen = new HashSet<>();
            if (own != null) {
                for (StabilizerControllerBlockEntity.RadarContact contact : own) {
                    if (contact != null && contact.subLevelId() != null) {
                        seen.add(contact.subLevelId());
                    }
                }
            }
            List<StabilizerControllerBlockEntity.RadarContact> added = new ArrayList<>();
            int sources = 0;
            int dedup = 0;
            for (StabilizerControllerBlockEntity other : ControllerTracker.loadedControllers()) {
                if (other == null || other == consumer || other.isRemoved()
                        || !com.qkdream.firecontrolcompat.SableLevels.sameWorld(other.getLevel(), level)) {
                    continue;
                }
                if (!other.isRadarActive()) {
                    // 只有雷达真的开着的那台才是来源。
                    continue;
                }
                Set<Integer> theirs = frequenciesOf(other);
                peers++;
                peerFreq.addAll(theirs);
                if (theirs.isEmpty() || java.util.Collections.disjoint(theirs, mine)) {
                    continue;
                }
                List<StabilizerControllerBlockEntity.RadarContact> theirContacts = other.getRadarContacts();
                if (theirContacts == null || theirContacts.isEmpty()) {
                    continue;
                }
                sources++;
                for (StabilizerControllerBlockEntity.RadarContact contact : theirContacts) {
                    if (contact == null || added.size() >= MAX_SHARED) {
                        continue;
                    }
                    UUID id = contact.subLevelId();
                    if (id != null && !seen.add(id)) {
                        dedup++;
                        continue;
                    }
                    added.add(contact);
                }
            }
            // ---- D -> C（1.80 三向互联）：显示器也是参与者，它的接触同样广播到同频的计算机。
            for (ConnectedDisplayBlockEntity display : displayPeers()) {
                try {
                    if (display == null || display.isRemoved() || display.getLevel() == null) {
                        continue;
                    }
                    if (!com.qkdream.firecontrolcompat.SableLevels
                            .sameWorld(display.getLevel(), level)) {
                        continue;
                    }
                    Set<Integer> theirs = frequenciesOf(display);
                    if (theirs.isEmpty() || java.util.Collections.disjoint(theirs, mine)) {
                        continue;
                    }
                    java.util.List<ConnectedDisplayBlockEntity.Contact> theirContacts =
                            display.getContacts();
                    if (theirContacts == null || theirContacts.isEmpty()) {
                        continue;
                    }
                    sources++;
                    int fromCount = 0;
                    for (ConnectedDisplayBlockEntity.Contact contact : theirContacts) {
                        if (contact == null || added.size() >= MAX_SHARED) {
                            continue;
                        }
                        UUID id = contact.key() == null ? null : contact.key().id();
                        if (id != null && !seen.add(id)) {
                            dedup++;
                            continue;
                        }
                        added.add(new StabilizerControllerBlockEntity.RadarContact(
                                id, contact.center(), contact.velocity(), contact.bounds(),
                                contact.members() == null ? Set.of() : contact.members(),
                                contact.missile()));
                        fromCount++;
                    }
                    if (fromCount > 0) {
                        FireControlCompat.LOGGER.info(
                                "datalink: share from=D@{} to=C@{} freq={} contacts={} added={}",
                                display.getBlockPos().toShortString(),
                                consumer.getBlockPos().toShortString(), frequency,
                                theirContacts.size(), fromCount);
                        shareDelivered += fromCount;
                        d2cDelivered += fromCount;
                    }
                } catch (Throwable ignored) {
                    // 一台显示器出问题不影响其它来源
                }
            }
            if (added.isEmpty()) {
                SHARED_UUIDS.remove(consumer.getBlockPos());
            } else {
                Set<UUID> ids = new HashSet<>();
                for (StabilizerControllerBlockEntity.RadarContact contact : added) {
                    if (contact.subLevelId() != null) {
                        ids.add(contact.subLevelId());
                    }
                }
                SHARED_UUIDS.put(consumer.getBlockPos(), ids);
            }
            // 同一物理体只算一个目标（多子关卡/轴承的载具会被 Sable 拆成多个 subLevel）。
            java.util.List<StabilizerControllerBlockEntity.RadarContact> grouped = groupBodies(added);
            c2cDelivered += grouped.size();
            reportC2c(consumer, level, mine, peers, peerFreq, sources, ownCount, grouped.size(), true,
                    sources == 0 ? (peers == 0 ? "no-peer" : "no-overlap")
                            : grouped.isEmpty() ? "dedup" : "none");
            reportShare(frequency, countNodes(level, frequency), sources, grouped.size());
            if (!grouped.isEmpty()) {
                reportMerge(consumer, level, frequency, grouped.size(), dedup);
            }
            return grouped;
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("datalink: share failed: {}", failure.toString());
            return List.of();
        }
    }

    /**
     * 把"同一个物理体"的接触并成一个。
     *
     * <h2>为什么需要</h2>
     *
     * <p>一台载具在 Sable 里可以拆成多个子关卡（轴承、焊接、多个结构），每个子关卡在雷达里都是
     * 一个独立的 {@code RadarContact.subLevelId()}，于是数据链里同一辆车会显示成好几个目标。</p>
     *
     * <h2>判定依据</h2>
     *
     * <p>先试 Sable 的根关系，但 2.0.5 的 {@code SubLevel} / {@code SubLevelContainer} **只暴露
     * {@code getUniqueId()/getPlot()}，没有公开的 root/parent**（javap 核对过），所以按你允许的退化
     * 规则归并：<b>同一维度</b> + （两个接触的 {@code bounds()} 相交，或中心距 ≤ 8 格）视为同一物理体。
     * 这是保守的：宁可把两辆贴在一起的坦克并成一个，也不把一辆车拆成好几个（后者是现在的症状）。</p>
     *
     * <p>合并方式：子关卡 id 取组内第一个有效的，位置取包含所有 {@code bounds()} 的最小盒中心
     * （没有 bounds 就取各中心的平均），高度/速度/类型（{@code missile()}）取组内第一个有效的。</p>
     *
     * <p>只作用于<b>数据链并入的那些</b>接触：调用点在 {@code added} 上，本机雷达的接触表一个字都不动。</p>
     */
    private static java.util.List<StabilizerControllerBlockEntity.RadarContact> groupBodies(
            java.util.List<StabilizerControllerBlockEntity.RadarContact> added) {
        if (added == null || added.size() < 2) {
            return added == null ? List.of() : added;
        }
        int count = added.size();
        int[] parent = new int[count];
        for (int index = 0; index < count; index++) {
            parent[index] = index;
        }
        for (int left = 0; left < count; left++) {
            for (int right = left + 1; right < count; right++) {
                if (sameBody(added.get(left), added.get(right))) {
                    int rootLeft = find(parent, left);
                    int rootRight = find(parent, right);
                    if (rootLeft != rootRight) {
                        parent[rootRight] = rootLeft;
                    }
                }
            }
        }
        java.util.Map<Integer, java.util.List<StabilizerControllerBlockEntity.RadarContact>> groups =
                new java.util.LinkedHashMap<>();
        for (int index = 0; index < count; index++) {
            groups.computeIfAbsent(find(parent, index), key -> new ArrayList<>()).add(added.get(index));
        }
        java.util.List<StabilizerControllerBlockEntity.RadarContact> result = new ArrayList<>(groups.size());
        int logged = 0;
        for (java.util.List<StabilizerControllerBlockEntity.RadarContact> parts : groups.values()) {
            if (parts.size() == 1) {
                result.add(parts.get(0));
                continue;
            }
            StabilizerControllerBlockEntity.RadarContact merged = mergeGroup(parts);
            result.add(merged);
            if (logged < 10) {
                logged++;
                if (com.qkdream.firecontrolcompat.FireControlCompatDebug.verbose()) {
                    FireControlCompat.LOGGER.info("datalink: group body={} parts={} merged={}",
                        merged.subLevelId(), parts.size(), result.size());
                }
            }
        }
        return result;
    }

    private static int find(int[] parent, int index) {
        int root = index;
        while (parent[root] != root) {
            root = parent[root];
        }
        while (parent[index] != root) {
            int next = parent[index];
            parent[index] = root;
            index = next;
        }
        return root;
    }

    /** 同一物理体：同子关卡 id，或包围盒相交，或中心距 ≤ 8 格。 */
    private static boolean sameBody(StabilizerControllerBlockEntity.RadarContact left,
            StabilizerControllerBlockEntity.RadarContact right) {
        try {
            if (left.subLevelId() != null && left.subLevelId().equals(right.subLevelId())) {
                return true;
            }
            net.minecraft.world.phys.AABB leftBox = left.bounds();
            net.minecraft.world.phys.AABB rightBox = right.bounds();
            if (leftBox != null && rightBox != null && leftBox.inflate(0.5D).intersects(rightBox.inflate(0.5D))) {
                return true;
            }
            Vec3 leftCentre = left.center();
            Vec3 rightCentre = right.center();
            return leftCentre != null && rightCentre != null
                    && leftCentre.distanceToSqr(rightCentre) <= 64.0D;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 一组接触并成一个：最小包围盒中心 + 首个子关卡 id / 速度 / 类型。 */
    private static StabilizerControllerBlockEntity.RadarContact mergeGroup(
            java.util.List<StabilizerControllerBlockEntity.RadarContact> parts) {
        StabilizerControllerBlockEntity.RadarContact first = parts.get(0);
        net.minecraft.world.phys.AABB box = null;
        Vec3 sum = Vec3.ZERO;
        Set<UUID> members = new HashSet<>();
        int valid = 0;
        for (StabilizerControllerBlockEntity.RadarContact part : parts) {
            if (part == null) {
                continue;
            }
            if (box == null) {
                box = part.bounds();
            } else if (part.bounds() != null) {
                box = box.minmax(part.bounds());
            }
            if (part.center() != null) {
                sum = sum.add(part.center());
                valid++;
            }
            if (part.memberIds() != null) {
                members.addAll(part.memberIds());
            }
        }
        Vec3 centre = box != null ? box.getCenter() : (valid > 0 ? sum.scale(1.0D / valid) : first.center());
        try {
            return new StabilizerControllerBlockEntity.RadarContact(first.subLevelId(), centre,
                    first.velocity(), box, members, first.missile());
        } catch (Throwable ignored) {
            // 构造器形状变了就退回 5 参数那一版
        }
        try {
            return new StabilizerControllerBlockEntity.RadarContact(first.subLevelId(), centre,
                    first.velocity(), box, members);
        } catch (Throwable ignored) {
            // 连 5 参数都不认就整组保留第一个，至少不会多出重复目标
        }
        return first;
    }

    /** 上一轮被并入的共享接触 UUID（给客户端画框，也用来在重算前清掉旧共享）。 */
    public static Set<UUID> lastShared(BlockPos controller) {
        if (controller == null) {
            return Set.of();
        }
        return SHARED_UUIDS.getOrDefault(controller, Set.of());
    }

    /** 这个频段上开着几个节点（日志用）。 */
    private static int countNodes(Level level, int frequency) {
        int count = 0;
        for (DatalinkBlockEntity node : NODES) {
            if (node != null && !node.isRemoved() && node.getLevel() == level
                    && node.active() && node.frequency() == frequency) {
                count++;
            }
        }
        return count;
    }

    private static long lastShareLogAt = -1L;

    private static void reportShare(int frequency, int nodes, int sources, int contacts) {
        try {
            long now = System.currentTimeMillis() / 50L;
            if (lastShareLogAt >= 0L && now - lastShareLogAt < 20L) {
                return;
            }
            lastShareLogAt = now;
            if (com.qkdream.firecontrolcompat.FireControlCompatDebug.verbose()) {
                    FireControlCompat.LOGGER.info("datalink: share freq={} nodes={} sources={} contacts={}",
                    frequency, nodes, sources, contacts);
                }
        } catch (Throwable ignored) {
            // 一行日志不值得打断扫描
        }
    }

    private static void reportMerge(StabilizerControllerBlockEntity consumer, Level level,
            int frequency, int added, int dedup) {
        try {
            long now = level.getGameTime();
            BlockPos key = consumer.getBlockPos();
            Long last = MERGE_LOG_AT.get(key);
            if (last != null && now - last < MERGE_LOG_TICKS) {
                return;
            }
            if (MERGE_LOG_AT.size() > 256) {
                MERGE_LOG_AT.clear();
            }
            MERGE_LOG_AT.put(key, now);
            FireControlCompat.LOGGER.info(
                    "datalink: merge consumer={} from=freq{} added={} dedup={}",
                    key.toShortString(), frequency, added, dedup);
            // 差集核对：shared-only = 这台计算机本来没有、只由数据链带来的；local-overlap = 本机
            // 雷达也已经看到、因此被扣掉的。客户端只按 shared-only 画黄框。
            if (com.qkdream.firecontrolcompat.FireControlCompatDebug.verbose()) {
                    FireControlCompat.LOGGER.info("datalink: hud shared-only={} local-overlap={}", added, dedup);
                }
        } catch (Throwable ignored) {
            // 同上
        }
    }

    // ------------------------------------------------------------------ 共享 TTL（本轮）

    /** 每台显示器"由数据链提供过的 id → 最后一次提供的时间"。 */
    private static final Map<BlockPos, Map<UUID, Long>> SHARED_SEEN = new ConcurrentHashMap<>();

    /** TTL：这么多 tick 没再被共享 ⇒ 从接触表里剔除（40~60 之间）。 */
    public static final int SHARED_TTL_TICKS = 50;

    /** 记下这一轮由数据链提供的 id（刷新时间戳）。 */
    public static void noteSharedDisplay(BlockPos display, java.util.Collection<UUID> ids, long now) {
        try {
            if (display == null || ids == null || ids.isEmpty()) {
                return;
            }
            Map<UUID, Long> seen = SHARED_SEEN.computeIfAbsent(display.immutable(),
                    key -> new ConcurrentHashMap<>());
            for (UUID id : ids) {
                if (id != null) {
                    seen.put(id, now);
                }
            }
        } catch (Throwable ignored) {
            // 记账失败不影响扫描
        }
    }

    /**
     * 取出"过期"的共享 id：之前由数据链提供、这一轮没再提供，且已超过 {@link #SHARED_TTL_TICKS}。
     *
     * <p>只负责<b>报告</b>，不删任何东西：调用方把它从 {@code found} 里剔掉即可。这样"本机雷达
     * 自己也能看见的目标"不会被误删（那些 id 每轮都会被本机重新加进 found，剔掉后下一轮又回来 ——
     * 但为了避免这种闪烁，调用方还会用 {@code own} 再过滤一次）。</p>
     */
    public static java.util.List<UUID> staleShared(BlockPos display, long now,
            java.util.Set<UUID> ownIds, int ttlTicks) {
        java.util.List<UUID> stale = new ArrayList<>();
        try {
            Map<UUID, Long> seen = SHARED_SEEN.get(display);
            if (seen == null || seen.isEmpty()) {
                return stale;
            }
            for (Map.Entry<UUID, Long> entry : seen.entrySet()) {
                Long at = entry.getValue();
                if (at == null || now - at <= Math.max(1, ttlTicks)) {
                    continue;
                }
                if (ownIds != null && ownIds.contains(entry.getKey())) {
                    // 本机雷达也看得见：那是本机目标，不该按共享过期处理。
                    continue;
                }
                stale.add(entry.getKey());
            }
            for (UUID id : stale) {
                seen.remove(id);
            }
            if (seen.isEmpty()) {
                SHARED_SEEN.remove(display);
            }
        } catch (Throwable ignored) {
            // 报告失败不影响扫描
        }
        return stale;
    }

    /** 节点解绑/拆除：立刻把这台显示器的共享记账整本丢掉（下一轮就不会再补回去）。 */
    public static void purgeDisplayShared(BlockPos display) {
        try {
            if (display != null) {
                SHARED_SEEN.remove(display);
            }
        } catch (Throwable ignored) {
            // 清账失败不影响解绑
        }
    }

    /** 共享记账的规模，供判据行用。 */
    public static int sharedTracked(BlockPos display) {
        try {
            Map<UUID, Long> seen = SHARED_SEEN.get(display);
            return seen == null ? 0 : seen.size();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    // ------------------------------------------------------------------ 显示器侧共享（本轮）

    /** 显示器侧 merge 行的限频表。 */
    private static final Map<BlockPos, Long> DISPLAY_MERGE_AT = new ConcurrentHashMap<>();

    /** 这个关卡上有几个能收发的节点（日志 {@code nodes=}）。 */
    public static int activeNodeCount(Level level) {
        int count = 0;
        for (DatalinkBlockEntity node : NODES) {
            if (node != null && !node.isRemoved() && node.getLevel() == level && node.active()) {
                count++;
            }
        }
        return count;
    }

    /**
     * 连接显示器的数据链共享（本轮）。
     *
     * <h2>为什么不是 {@link #sharedFor}</h2>
     *
     * <p>那个方法的消费者是 {@code StabilizerControllerBlockEntity}（接触表是 {@code RadarContact}）。
     * 显示器的接触表是 {@code ConnectedDisplayBlockEntity$Contact}，两者不同型，所以这里做一次显式
     * 转换 —— 构造器签名是用自研 class 解析器（{@code _fcc_contact_probe.py}）从 jar 里读出来的，
     * <b>不是猜的</b>：</p>
     *
     * <pre>
     * TargetKey(UUID id, boolean living)
     * Contact(TargetKey key, Set members, Vec3 center, Vec3 velocity, AABB bounds,
     *         double distance, double closingRate, boolean missile)
     * </pre>
     *
     * <h2>频段来源</h2>
     *
     * <p>显示器的绑定表里没有"数据链节点"这一类（我们的绑定入口只接到火控计算机），所以这一版取
     * <b>网络并集</b>：同维度、雷达开着、且挂着能收发节点的计算机，其接触全部并进来。
     * 日志 {@code reason=network-union} 明说这一点；等显示器能自己绑节点时，把它换成
     * "按显示器频段过滤"即可（{@code frequencies} 已经收好了）。</p>
     */
    public static List<ConnectedDisplayBlockEntity.Contact> sharedForDisplay(
            ConnectedDisplayBlockEntity display,
            List<ConnectedDisplayBlockEntity.Contact> own) {
        int ownCount = own == null ? 0 : own.size();
        try {
            if (display == null || !(display.getLevel() instanceof ServerLevel level)) {
                return List.of();
            }
            // 频段来源（本轮）：这台显示器<b>自己绑的节点</b>（DatalinkLinks 的显示器账本）。
            // 没有绑定就不共享 —— 不再用 network-union 那种粗粒度并集。
            Set<Integer> boundFrequencies = new HashSet<>();
            displayShareCalls++;
            c2dCalls++;
            rememberDisplay(display);
            java.util.List<BlockPos> nodes = DatalinkLinks.get(level).nodesOfDisplay(display.getBlockPos());
            String source = "displayLinks";
            // 兜底（1.80）：一排显示器里，玩家往往把节点绑在<b>相邻</b>那台上，而扫描/开火的是这一台
            // （现场：write key=-1287,-47,-3217 / read key=-1289,-47,-3217）。4 格内若有"已绑好"的
            // 显示器，就用它的节点，并把复用对象打进日志 —— 不改绑定的语义，只是别让整排显示器各自孤岛。
            if (nodes.isEmpty()) {
                try {
                    BlockPos near = DatalinkLinks.get(level).nearestBoundDisplay(display.getBlockPos(), 4.0D);
                    if (near != null) {
                        nodes = DatalinkLinks.get(level).nodesOfDisplay(near);
                        source = "reuse-" + near.toShortString();
                    }
                } catch (Throwable ignored) {
                    // 复用失败就当没有节点
                }
            }
            FireControlCompat.LOGGER.info(
                    "datalink: ledger read key={} keyRaw=0x{} found={} source={} active={}"
                            + " levelRoot={}",
                    display.getBlockPos().toShortString(),
                    Long.toHexString(display.getBlockPos().asLong()), nodes.size(), source,
                    !nodes.isEmpty(),
                    com.qkdream.firecontrolcompat.SableLevels.describe(level));
            for (BlockPos nodePos : nodes) {
                net.minecraft.world.level.block.entity.BlockEntity found =
                        com.qkdream.firecontrolcompat.SableLevels.blockEntity(level, nodePos);
                boolean nodeActive = false;
                boolean nodeJammed = false;
                int nodeFrequency = -1;
                if (found instanceof DatalinkBlockEntity node && !node.isRemoved()) {
                    nodeActive = node.active();
                    nodeJammed = node.jammed(level);
                    nodeFrequency = node.frequency();
                    if (nodeActive) {
                        boundFrequencies.add(node.frequency());
                    }
                }
                FireControlCompat.LOGGER.info(
                        "datalink: node pos={} found={} active={} jammed={} freq={}",
                        nodePos.toShortString(), found != null, nodeActive, nodeJammed, nodeFrequency);
            }
            // Enable-chain judge (1.80): a successful bind only says the ledger has the node; this
            // line says whether the node is actually live and which frequencies the display now owns.
            FireControlCompat.LOGGER.info(
                    "datalink: enable display={} bound={} active={} freq={} source={}",
                    display.getBlockPos().toShortString(), nodes.size(),
                    !boundFrequencies.isEmpty(), boundFrequencies, source);
            if (boundFrequencies.isEmpty()) {
                // 诊断（本轮）：最常见的情况不是"没绑"，而是**绑到了旁边的另一台显示器**。
                // 这一行把"半径 8 格内真正有节点的那台"点出来，玩家照着它重绑一次即可。
                reportWrongDisplay(display, level, nodes.size());
                reportDisplayMerge(display, level, nodes.size(), 0, 0, 0, ownCount, 0, List.of(),
                        "no-node");
                return List.of();
            }
            Set<UUID> seen = new HashSet<>();
            if (own != null) {
                for (ConnectedDisplayBlockEntity.Contact contact : own) {
                    if (contact != null && contact.key() != null && contact.key().id() != null) {
                        seen.add(contact.key().id());
                    }
                }
            }
            Vec3 displayCentre = Vec3.atCenterOf(display.getBlockPos());
            List<ConnectedDisplayBlockEntity.Contact> added = new ArrayList<>();
            int sources = 0;
            int shared = 0;
            int dedup = 0;
            for (StabilizerControllerBlockEntity other : ControllerTracker.loadedControllers()) {
                // 1.80: this used to be `other.getLevel() != level` (identity). A display in the root
                // world and a source computer riding a Sable sub-level are never equal that way, so
                // sources stayed 0 and the share looked like "bound but never enabled".
                if (other == null || other.isRemoved()
                        || !com.qkdream.firecontrolcompat.SableLevels.sameWorld(other.getLevel(), level)
                        || !other.isRadarActive()) {
                    continue;
                }
                Set<Integer> theirs = frequenciesOf(other);
                if (theirs.isEmpty() || java.util.Collections.disjoint(theirs, boundFrequencies)) {
                    continue;
                }
                List<StabilizerControllerBlockEntity.RadarContact> contacts = other.getRadarContacts();
                if (contacts == null || contacts.isEmpty()) {
                    continue;
                }
                sources++;
                for (StabilizerControllerBlockEntity.RadarContact contact : contacts) {
                    if (contact == null || contact.center() == null) {
                        continue;
                    }
                    shared++;
                    UUID id = contact.subLevelId();
                    if (id != null && !seen.add(id)) {
                        dedup++;
                        continue;
                    }
                    if (added.size() >= MAX_SHARED) {
                        continue;
                    }
                    Vec3 centre = contact.center();
                    added.add(new ConnectedDisplayBlockEntity.Contact(
                            new ConnectedDisplayBlockEntity.TargetKey(id, false),
                            contact.memberIds() == null ? Set.of() : contact.memberIds(),
                            centre, contact.velocity(), contact.bounds(),
                            centre.distanceTo(displayCentre), 0.0D, contact.missile()));
                }
            }
            // ---- D -> D（1.80 三向互联）：同频的另一台显示器也是来源。
            for (ConnectedDisplayBlockEntity other : displayPeers()) {
                try {
                    if (other == null || other == display || other.isRemoved()
                            || other.getLevel() == null) {
                        continue;
                    }
                    if (!com.qkdream.firecontrolcompat.SableLevels
                            .sameWorld(other.getLevel(), level)) {
                        continue;
                    }
                    Set<Integer> theirs = frequenciesOf(other);
                    if (theirs.isEmpty()
                            || java.util.Collections.disjoint(theirs, boundFrequencies)) {
                        continue;
                    }
                    java.util.List<ConnectedDisplayBlockEntity.Contact> theirContacts =
                            other.getContacts();
                    if (theirContacts == null || theirContacts.isEmpty()) {
                        continue;
                    }
                    sources++;
                    int fromCount = 0;
                    for (ConnectedDisplayBlockEntity.Contact contact : theirContacts) {
                        if (contact == null || added.size() >= MAX_SHARED) {
                            continue;
                        }
                        UUID id = contact.key() == null ? null : contact.key().id();
                        if (id != null && !seen.add(id)) {
                            dedup++;
                            continue;
                        }
                        added.add(new ConnectedDisplayBlockEntity.Contact(
                                contact.key(),
                                contact.members() == null ? Set.of() : contact.members(),
                                contact.center(), contact.velocity(), contact.bounds(),
                                contact.distance(), contact.closingRate(), contact.missile()));
                        fromCount++;
                    }
                    if (fromCount > 0) {
                        FireControlCompat.LOGGER.info(
                                "datalink: share from=D@{} to=D@{} freq={} contacts={} added={}",
                                other.getBlockPos().toShortString(),
                                display.getBlockPos().toShortString(), firstFrequency(theirs),
                                theirContacts.size(), fromCount);
                        displayShareDelivered += fromCount;
                        d2dDelivered += fromCount;
                    }
                } catch (Throwable ignored) {
                    // 一台显示器出问题不影响其它来源
                }
            }
            int frequency = 0;
            for (Integer candidate : boundFrequencies) {
                if (candidate != null && candidate > 0) {
                    frequency = candidate;
                    break;
                }
            }
            String reason = sources == 0 ? "no-source"
                    : added.isEmpty() ? "all-duplicate" : "bound-freq";
            c2dDelivered += added.size();
            reportDisplayMerge(display, level, nodes.size(), frequency, sources, shared, ownCount,
                    dedup, added, reason);
            return added;
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("datalink: merge scope=display failed: {}",
                    failure.toString());
            return List.of();
        }
    }

    /**
     * {@code datalink: ledger miss …}：这台显示器自己没节点，但旁边有一台绑好了。
     *
     * <p>现场（2026-12）：玩家把节点绑在 {@code -1287,-47,-3217}，而开火与扫描的是
     * {@code -1289,-47,-3217} 与 {@code -1293,-48,-3217} —— 账本写得没错，读的那台是空的，
     * 于是 {@code reason=no-node} 刷了几千行而玩家以为"数据链坏了"。</p>
     *
     * <p>只报一次 / 200 tick / 每台显示器，不改任何行为；没有"旁边那台"时不打。</p>
     */
    private static final Map<BlockPos, Long> WRONG_DISPLAY_AT = new ConcurrentHashMap<>();

    private static void reportWrongDisplay(ConnectedDisplayBlockEntity display, Level level,
            int nodes) {
        try {
            BlockPos key = display.getBlockPos();
            long now = level.getGameTime();
            Long last = WRONG_DISPLAY_AT.get(key);
            if (last != null && now - last < 200L) {
                return;
            }
            if (nodes > 0) {
                // 账本里有条目、只是节点方块失效（被拆/未加载）：这是另一类原因，交给 no-node 那行。
                return;
            }
            BlockPos nearest = null;
            try {
                nearest = DatalinkLinks.get((ServerLevel) level).nearestBoundDisplay(key, 8.0D);
            } catch (Throwable ignored) {
                nearest = null;
            }
            if (nearest == null) {
                return;
            }
            if (WRONG_DISPLAY_AT.size() > 128) {
                WRONG_DISPLAY_AT.clear();
            }
            WRONG_DISPLAY_AT.put(key, now);
            FireControlCompat.LOGGER.info(
                    "datalink: ledger miss display={} nodes={} nearestBound={} reason=wrong-display",
                    key.toShortString(), nodes, nearest.toShortString());
        } catch (Throwable ignored) {
            // 一行诊断不值得打断扫描
        }
    }

    /**
     * {@code datalink: merge scope=display …}（40 tick 一行；有新增时再附一行前三个 id）。
     *
     * <p>三个计数把"没效果"的三种原因分开（判读写在这里，便于以后维护）：</p>
     * <ul>
     *   <li>{@code reason=no-node} —— 这台显示器还没绑数据链节点（扳手右键显示器 → 右键节点）；</li>
     *   <li>{@code reason=no-source} —— 绑了节点，但同维度没有"同频段且雷达开着"的计算机；</li>
     *   <li>{@code reason=all-duplicate} —— 源有接触，但 id 全被显示器自己的接触吞掉（{@code dedup=}）；</li>
     *   <li>{@code reason=bound-freq} —— 按绑定频段过滤后确有并入（正常）。</li>
     * </ul>
     */
    private static void reportDisplayMerge(ConnectedDisplayBlockEntity display, Level level,
            int nodes, int frequency, int sources, int shared, int own, int dedup,
            List<ConnectedDisplayBlockEntity.Contact> added, String reason) {
        try {
            BlockPos key = display.getBlockPos();
            long now = level.getGameTime();
            Long last = DISPLAY_MERGE_AT.get(key);
            if (last != null && now - last < MERGE_LOG_TICKS) {
                return;
            }
            if (DISPLAY_MERGE_AT.size() > 256) {
                DISPLAY_MERGE_AT.clear();
            }
            DISPLAY_MERGE_AT.put(key, now);
            FireControlCompat.LOGGER.info(
                    "datalink: merge scope=display display={} nodes={} freq={} shared={} own={}"
                            + " dedup={} added={} sources={} reason={}",
                    key.toShortString(), nodes, frequency, shared, own, dedup, added.size(),
                    sources, reason);
            if (!added.isEmpty()) {
                StringBuilder ids = new StringBuilder();
                for (int index = 0; index < Math.min(3, added.size()); index++) {
                    ConnectedDisplayBlockEntity.TargetKey id = added.get(index).key();
                    if (ids.length() > 0) {
                        ids.append(',');
                    }
                    ids.append(id == null || id.id() == null ? "-" : id.id());
                }
                if (com.qkdream.firecontrolcompat.FireControlCompatDebug.verbose()) {
                    FireControlCompat.LOGGER.info("datalink: merge scope=display display={} first={}",
                        key.toShortString(), ids);
                }
            }
        } catch (Throwable ignored) {
            // 一行日志不值得打断扫描
        }
    }

    // ------------------------------------------------------------------ 客户端同步

    /** 每 {@link #SYNC_TICKS} tick 给操作手发一次状态（签名变了才发）。 */
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        try {
            net.minecraft.server.MinecraftServer server = event.getServer();
            DatalinkLinks.rememberServer(server);
            if (server == null || server.getPlayerList() == null) {
                return;
            }
            // 心跳（报告 ⑤-A 的判据）：这个 tick 处理器到底在不在跑、看得见几个节点。
            // 每 100 tick 一行，与每 5 tick 的状态同步分开 —— 这样"没传递"到底是
            // "处理器没跑"还是"跑了但没有可共享的接触"在日志里分得开。
            if (server.getTickCount() % 100 == 0) {
                try {
                    DatalinkBinding.refreshHighlights(server);
                } catch (Throwable ignored) {
                    // 高亮刷新失败不影响心跳
                }
                int nodes = 0;
                for (DatalinkBlockEntity node : NODES) {
                    if (node != null && !node.isRemoved()) {
                        nodes++;
                    }
                }
                if (com.qkdream.firecontrolcompat.FireControlCompatDebug.verbose()) {
                    FireControlCompat.LOGGER.info("datalink: tick nodes={} controllers={}",
                        nodes, ControllerTracker.loadedControllers().size());
                }
                // 三向互联判据（1.80，每 100 tick 一行）：一眼看出"有没有对端 / 有没有频段 /
                // 有没有接触"，以及这 100 tick 里两条共享路径各送出去几条接触。
                try {
                    int peersC = 0;
                    int peersD = 0;
                    int boundC = 0;
                    int boundD = 0;
                    int radarOn = 0;
                    int withContacts = 0;
                    for (StabilizerControllerBlockEntity controller
                            : ControllerTracker.loadedControllers()) {
                        if (controller == null || controller.isRemoved()) {
                            continue;
                        }
                        peersC++;
                        if (!nodesFor(controller).isEmpty()) {
                            boundC++;
                        }
                        if (controller.isRadarActive()) {
                            radarOn++;
                            java.util.List<StabilizerControllerBlockEntity.RadarContact> contacts =
                                    controller.getRadarContacts();
                            if (contacts != null && !contacts.isEmpty()) {
                                withContacts++;
                            }
                        }
                    }
                    for (ConnectedDisplayBlockEntity display : displayPeers()) {
                        if (display == null || display.isRemoved()) {
                            continue;
                        }
                        peersD++;
                        if (!frequenciesOf(display).isEmpty()) {
                            boundD++;
                        }
                        java.util.List<ConnectedDisplayBlockEntity.Contact> contacts =
                                display.getContacts();
                        if (contacts != null && !contacts.isEmpty()) {
                            withContacts++;
                        }
                    }
                    String reason = peersC + peersD < 2 ? "no-peer"
                            : boundC + boundD < 2 ? "no-freq"
                            : withContacts == 0 ? "no-contacts" : "ok";
                    FireControlCompat.LOGGER.info(
                            "datalink: summary nodes={} peers=C:{}/D:{} bound=C:{}/D:{} radarOn={}"
                                    + " withContacts={} shared=c2c:{}/c2d:{}/d2c:{}/d2d:{}"
                                    + " calls=c2c:{}/c2d:{} reason={}",
                            nodes, peersC, peersD, boundC, boundD, radarOn, withContacts,
                            c2cDelivered, c2dDelivered, d2cDelivered, d2dDelivered,
                            c2cCalls, c2dCalls, reason);
                    c2cDelivered = 0;
                    c2dDelivered = 0;
                    d2cDelivered = 0;
                    d2dDelivered = 0;
                    c2cCalls = 0;
                    c2dCalls = 0;
                    shareDelivered = 0;
                    displayShareDelivered = 0;
                    shareCalls = 0;
                    displayShareCalls = 0;
                } catch (Throwable ignored) {
                    // 一行汇总不值得打断心跳
                }
            }
            if (server.getTickCount() % SYNC_TICKS != 0) {
                return;
            }
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (player == null || player.isRemoved()) {
                    continue;
                }
                StabilizerControllerBlockEntity controller = operatorController(player);
                if (controller == null) {
                    continue;
                }
                String state = stateOf(controller);
                int freq = boundFrequency(controller);
                Set<UUID> shared = SHARED_UUIDS.getOrDefault(controller.getBlockPos(), Set.of());
                String signature = state + ":" + freq + ":" + shared.size();
                if (signature.equals(SENT_STATE.get(controller.getBlockPos()))) {
                    continue;
                }
                SENT_STATE.put(controller.getBlockPos(), signature);
                if (com.qkdream.firecontrolcompat.FireControlCompatDebug.verbose()) {
                    FireControlCompat.LOGGER.info("datalink: hud state={} freq={} shared={} nodes={} controller={}",
                        state, freq, shared.size(), nodesFor(controller).size(),
                        controller.getBlockPos().toShortString());
                }
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                        new com.qkdream.firecontrolcompat.network.DatalinkSyncPayload(
                                state, freq, new ArrayList<>(shared)));
            }
        } catch (Throwable ignored) {
            // 一次同步失败不能把服务端 tick 带下去
        }
    }
}

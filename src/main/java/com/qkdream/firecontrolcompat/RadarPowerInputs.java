package com.qkdream.firecontrolcompat;

import com.hooya.stabilizedturret.content.controller.BindingRef;
import com.hooya.stabilizedturret.content.controller.ControllerTracker;
import com.hooya.stabilizedturret.content.controller.DriveByWireCompat;
import com.hooya.stabilizedturret.content.controller.RemoteControlTracker;
import com.hooya.stabilizedturret.content.controller.RemoteControllerCompat;
import com.hooya.stabilizedturret.content.controller.RemoteInputTracker;
import com.hooya.stabilizedturret.content.controller.RemoteTerminalDetector;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.sonar.SonarLock;
import com.qkdream.firecontrolcompat.sonar.SonarSelectWireless;
import com.simibubi.create.Create;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 用计算机自己那四条输入通道驱动<b>雷达开关</b>。
 *
 * <p>逐条照 {@code SonarSelectInputs}：同一张"这台计算机答应什么"的表
 * （{@link RadarPowerBind}）、同样的三条遥控通道读取方式、同样用 Create 的无线红石网络收
 * 频点脉冲，只在"按下去"那一下把动作从 {@code SonarLock.select} 换成
 * {@link RadarPower#toggle(ServerPlayer, StabilizerControllerBlockEntity, String)}。</p>
 *
 * <p>四条路各报各的 {@code via=}：{@code wireline-normal} / {@code wireline-advanced} /
 * {@code full-keyboard} / {@code wireless-redstone}。现场判据就是看这一行 —— 绑的是哪条路，
 * 日志里就该出现哪个值。</p>
 *
 * <p>什么都没绑的计算机每 tick 只看一眼就放过（{@link RadarPowerBind.Input#configured()}），
 * 所以一整个世界都不用这个功能时几乎没有开销。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID)
public final class RadarPowerInputs {

    /**
     * 两次察看之间隔多少 tick。1：计算机自己就是每 tick 读一次遥控键，控制器上的一次轻点可以
     * 只有一个 tick 宽，跳过 tick 会漏按（声呐那一份的注释里已经踩过这个坑）。
     *
     * <p>所以这里不减频，改的是<b>每次察看要做多少事</b>：绑定表按版本号缓存
     * （{@link #BINDING_CACHE_TICKS}）、只读真的绑了键的通道、一条都没绑的计算机连
     * {@code SESSIONS} 都不进。</p>
     */
    private static final int PERIOD = 1;

    /**
     * 绑定表最多缓存多少 tick 再重读一次。
     *
     * <p>{@code RadarPowerBind.of} 要走一次 {@code SavedData} 查找 + 计算机身份键，每 tick 每台
     * 计算机都做，在"一整个世界几十台"时就不是零成本。设置页写绑定时会推一次版本号
     * （{@link RadarPowerBind#version()}），所以正常情况下改完立刻生效，这个时间只是兜底。</p>
     */
    private static final int BINDING_CACHE_TICKS = 20;

    /** 日志里的来源名，正好是验收点名的那四个值。 */
    private static final String VIA_WIRELESS = "wireless-redstone";
    private static final String VIA_NORMAL = "wireline-normal";
    private static final String VIA_ADVANCED = "wireline-advanced";
    private static final String VIA_FULL_KEYBOARD = "full-keyboard";

    /**
     * (计算机, 动作) -> 会话。1.80.1 起每条动作各有自己的接收器与按压缓存，所以键是两级的：
     * 同一台计算机的"雷达开关"和"阻塞干扰"可以绑不同的频点、不同的键，互不干扰。
     */
    private static final Map<StabilizerControllerBlockEntity,
            Map<com.qkdream.firecontrolcompat.esm.BindAction, Session>> SESSIONS = new IdentityHashMap<>();

    /** 每个动作都按同一套流程走；4 个 ESM 动作 + 雷达开关。 */
    private static final com.qkdream.firecontrolcompat.esm.BindAction[] ACTIONS =
            com.qkdream.firecontrolcompat.esm.BindAction.values();

    /** 上一次遍历到的关卡（给 {@code EsmBarrage.sweep} 用，不额外遍历世界）。 */
    private static final java.util.List<Level> LEVELS_HINT = new java.util.ArrayList<>();

    /** 一台计算机答应什么：它的接收器，以及上一次看时三个键各自按下没有。 */
    private static final class Session {

        private final SonarSelectWireless wireless;
        private ItemStack first = ItemStack.EMPTY;
        private ItemStack second = ItemStack.EMPTY;
        private boolean normalPressed;
        private boolean advancedPressed;
        private boolean keyboardPressed;
        /** 上一次读到的绑定，以及它的版本号/时刻 —— 见 {@link #BINDING_CACHE_TICKS}。 */
        private RadarPowerBind.Input input = RadarPowerBind.plain();
        private long inputVersion = -1L;
        private long inputAt;

        private Session(SonarSelectWireless wireless) {
            this.wireless = wireless;
        }
    }

    private RadarPowerInputs() {
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server == null || server.getTickCount() % PERIOD != 0) {
            return;
        }
        try {
            tick();
        } catch (Throwable ignored) {
        }
    }

    private static void tick() {

        // 绑定归属（每 60 秒一次）：每个动作的绑定到底挂在哪些控制器上。
        try {
            logBindMap();
        } catch (Throwable ignored) {
            // 一行判据不影响求值
        }
        for (StabilizerControllerBlockEntity controller : ControllerTracker.loadedControllers()) {
            try {
                tick(controller);
            } catch (Throwable ignored) {
            }
        }
        for (Iterator<Map.Entry<StabilizerControllerBlockEntity,
                Map<com.qkdream.firecontrolcompat.esm.BindAction, Session>>> iterator =
                SESSIONS.entrySet().iterator(); iterator.hasNext(); ) {
            Map.Entry<StabilizerControllerBlockEntity,
                    Map<com.qkdream.firecontrolcompat.esm.BindAction, Session>> entry = iterator.next();
            if (!alive(entry.getKey())) {
                // 成对注销：每个动作的接收器都要从网络里摘掉。
                for (Session session : entry.getValue().values()) {
                    unregister(entry.getKey(), session);
                }
                iterator.remove();
            }
        }
    }

    private static void tick(StabilizerControllerBlockEntity controller) {
        if (controller == null || controller.isRemoved() || controller.getLevel() == null) {
            return;
        }
        Level level = controller.getLevel();
        if (level.isClientSide) {
            return;
        }
        // 判据（每台 100 tick 一行）：这台被判成哪一类、用的是上游哪个字段。
        com.qkdream.firecontrolcompat.RadarPower.logKind(controller);
        // 机载雷达：开关完全交给火控学本体，本模组一条输入都不读、一个字节都不写。
        // 这就是"绑定后变成开关 RWR"那一段的删除点。
        if (com.qkdream.firecontrolcompat.RadarPower.isAircraftRadar(controller)) {
            com.qkdream.firecontrolcompat.RadarPower.skipAircraft(controller);
            return;
        }
        long started = PerfProbe.RADAR_POWER_INPUTS.begin();
        try {
            long now = tickOf(level);
            long version = RadarPowerBind.version();
            Map<com.qkdream.firecontrolcompat.esm.BindAction, Session> sessions =
                    SESSIONS.computeIfAbsent(controller, key -> new IdentityHashMap<>());
            if (!LEVELS_HINT.contains(level)) {
                LEVELS_HINT.clear();
                LEVELS_HINT.add(level);
            }
            // 固定的 5 个动作，逐条走一遍；一条都没绑的动作在这里只花一次 configured() 判断。
            for (com.qkdream.firecontrolcompat.esm.BindAction action : ACTIONS) {
                try {
                    tickAction(controller, level, sessions, action, now, version);
                } catch (Throwable ignored) {
                    // 一条动作失败不该让其它动作停摆
                }
            }
        } finally {
            PerfProbe.RADAR_POWER_INPUTS.record(started);
        }
    }

    /**
     * 绑定归属判据（每 60 秒一次）：{@code esm: act bind-map action=<…> controllers=[<pos>,…]}。
     *
     * <p>它回答"这个动作的绑定到底挂在哪几台控制器上"—— 现场 `act channel` 打在一台没绑定的机器上
     * （-1298）就是因为缺这一行。绑定来源与 probe/channel 完全相同：都是
     * {@link RadarPowerBind#of(Level, StabilizerControllerBlockEntity, BindAction)}。</p>
     */
    private static final Map<com.qkdream.firecontrolcompat.esm.BindAction, String> BIND_MAP_SIG =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<com.qkdream.firecontrolcompat.esm.BindAction, Long> BIND_MAP_AT =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static void logBindMap() {
        long now = -1L;
        for (com.qkdream.firecontrolcompat.esm.BindAction action : ACTIONS) {
            try {
                StringBuilder list = new StringBuilder("[");
                int count = 0;
                for (StabilizerControllerBlockEntity controller
                        : ControllerTracker.loadedControllers()) {
                    if (controller == null || controller.isRemoved() || controller.getLevel() == null) {
                        continue;
                    }
                    RadarPowerBind.Input input = RadarPowerBind.of(controller.getLevel(), controller,
                            action);
                    if (!input.configured()) {
                        continue;
                    }
                    if (count > 0) {
                        list.append(", ");
                    }
                    list.append(controller.getBlockPos().toShortString());
                    count++;
                }
                if (count == 0) {
                    // 一个都没有也值得知道：这一条直接说明"这个动作没绑在任何控制器上"。
                    list.append("none");
                }
                String text = list.append(']').toString();
                long gameTick;
                try {
                    gameTick = ControllerTracker.loadedControllers().isEmpty() ? 0L
                            : ControllerTracker.loadedControllers().get(0).getLevel().getGameTime();
                } catch (Throwable ignored) {
                    gameTick = 0L;
                }
                Long last = BIND_MAP_AT.get(action);
                boolean same = text.equals(BIND_MAP_SIG.get(action));
                if (same && last != null && gameTick - last < 1200L) {
                    continue;
                }
                BIND_MAP_AT.put(action, gameTick);
                BIND_MAP_SIG.put(action, text);
                FireControlCompat.LOGGER.info("esm: act bind-map action={} controllers={}",
                        action.id(), text);
            } catch (Throwable ignored) {
                // 一个动作失败不影响其它动作
            }
        }
        if (now < 0L) {
            // now 仅用于占位，避免未使用变量警告
            now = 0L;
        }
    }

    /** 单台计算机的单个动作：绑定缓存 → 会话 → 频点 → 三通道。 */
    private static void tickAction(StabilizerControllerBlockEntity controller, Level level,
            Map<com.qkdream.firecontrolcompat.esm.BindAction, Session> sessions,
            com.qkdream.firecontrolcompat.esm.BindAction action, long now, long version) {
        Session session = sessions.get(action);
        RadarPowerBind.Input input;
        if (session != null && session.inputVersion == version
                && now - session.inputAt < BINDING_CACHE_TICKS) {
            // 绑定没变：一次 SavedData 查找都省掉。
            input = session.input;
        } else {
            input = RadarPowerBind.of(level, controller, action);
        }
        // 通道矩阵（每个动作 60 秒一行，或绑定变化立刻一行）：五个通道各自 ok/missing。
        // 放在"没绑就 return"之前 —— 一条都没绑时也要能看见"全 missing"。
        logChannelMatrix(controller, level, action, input, now);
        if (session == null) {
            if (!input.configured()) {
                return;
            }
            session = new Session(new SonarSelectWireless(controller,
                    () -> onWireless(controller, action)));
            sessions.put(action, session);
        }
        session.input = input;
        session.inputVersion = version;
        session.inputAt = now;
        holdFrequency(controller, session, input, action);
        watch(controller, session, input, action);
    }

    private static long tickOf(Level level) {
        try {
            return level == null ? 0L : level.getGameTime();
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    /**
     * 把接收器压到操作手绑的那对频点上，绑的东西一变就重挂。
     *
     * <p>接收器本身是 {@code SonarSelectWireless}：它就是一个 {@code IRedstoneLinkable}，
     * 频点对和上升沿语义与火控学自己的接收器完全一样，只是回调换成了"拨雷达开关"。
     * 两条动作各挂各的接收器，所以它们可以绑同一对频点也可以绑不同的，互不影响。</p>
     */
    private static void holdFrequency(StabilizerControllerBlockEntity controller, Session session,
            RadarPowerBind.Input input, com.qkdream.firecontrolcompat.esm.BindAction action) {
        ItemStack first = input.first();
        ItemStack second = input.second();
        if (ItemStack.matches(first, session.first) && ItemStack.matches(second, session.second)) {
            return;
        }
        Level level = controller.getLevel();
        unregister(level, session);
        session.wireless.setFrequency(true, first);
        session.wireless.setFrequency(false, second);
        session.first = first.copy();
        session.second = second.copy();
        register(level, session);
        FireControlCompat.LOGGER.info(
                "radar power bind: wireless freq={} listening={} be={}",
                RadarPowerBind.describe(first, second), session.wireless.hasFrequency(),
                controller.getBlockPos().toShortString());
    }

    /**
     * 三条遥控通道各看一遍，按下那一下拨开关。
     *
     * <p>只读<b>真的绑了键</b>的通道：一台只绑了无线红石的计算机不该每 tick 去问三个终端，
     * 而一个键都没绑时这里一次外部调用都不发。这是"每 tick 全量遍历"最便宜也最安全的收法 ——
     * 采样率不变（轻点不会漏），少掉的全是没用的查询。</p>
     */
    private static void watch(StabilizerControllerBlockEntity controller, Session session,
            RadarPowerBind.Input input, com.qkdream.firecontrolcompat.esm.BindAction action) {
        if (input.normalKey().isEmpty() && input.advancedKey().isEmpty()
                && input.wirelessKey().isEmpty()) {
            session.normalPressed = false;
            session.advancedPressed = false;
            session.keyboardPressed = false;
            return;
        }
        Level level = controller.getLevel();
        session.normalPressed = watch(controller, level, RemoteControllerCompat.Type.NORMAL,
                input.normalKey(), session.normalPressed, VIA_NORMAL, action);
        session.advancedPressed = watch(controller, level, RemoteControllerCompat.Type.ADVANCED,
                input.advancedKey(), session.advancedPressed, VIA_ADVANCED, action);
        session.keyboardPressed = watch(controller, level, RemoteControllerCompat.Type.WIRELESS,
                input.wirelessKey(), session.keyboardPressed, VIA_FULL_KEYBOARD, action);
    }

    /**
     * 那个键现在按着没有，读法和计算机自己的动作一样：这一类遥控器要有一个"立着的"终端，
     * 键要么由那个终端报上来，要么由开着它的客户端说按下。
     */
    private static boolean watch(
            StabilizerControllerBlockEntity controller,
            Level level,
            RemoteControllerCompat.Type type,
            String key,
            boolean wasPressed,
            String via,
            com.qkdream.firecontrolcompat.esm.BindAction action) {
        String matchVia = null;
        boolean pressed = false;
        if (level != null && key != null && !key.isEmpty()) {
            // ① 操作手真的按着这个键（客户端每 tick 报上来的两套名字）。不依赖遥控会话。
            try {
                matchVia = com.qkdream.firecontrolcompat.esm.EsmHoldState
                        .pressedViaOperator(controller, type, key);
            } catch (Throwable ignored) {
                matchVia = null;
            }
            pressed = matchVia != null;
            // ② 上游那两条老路：终端信号 / 遥控会话里的客户端按压。
            if (!pressed && DriveByWireCompat.isAvailable()) {
                try {
                    BindingRef hub = controller.getBinding(RemoteTerminalDetector.slotFor(type));
                    if (hub != null && RemoteTerminalDetector.hasTerminal(controller, level, type)) {
                        pressed = DriveByWireCompat.signal(DriveByWireCompat.signals(level, hub.pos()), key) > 0
                                || RemoteInputTracker.isPressed(controller, type, key);
                        if (pressed) {
                            matchVia = "signal";
                        }
                    }
                } catch (Throwable ignored) {
                    pressed = false;
                }
            }
            probe(controller, type, key, pressed, matchVia, action);
        }
        if (action != null && action.level()) {
            // 电平动作：按住即开、松手即关（不是上升沿）。
            if (pressed) {
                com.qkdream.firecontrolcompat.esm.EsmBarrage.hold(operatorOf(controller, type), via);
            } else if (wasPressed) {
                com.qkdream.firecontrolcompat.esm.EsmBarrage.release(operatorOf(controller, type));
            }
        } else if (pressed && !wasPressed) {
            trigger(controller, type, via, action, key, matchVia);
        }
        return pressed;
    }

    /**
     * 判据（20 tick 一行/每类）：{@code esm: act probe action=… type=… boundKey=… pressedKeys=[…] matched=…}。
     *
     * <p>把"槽里存的键名"与"客户端报上来的键名"摆在同一行 —— 全键盘那一槽存的是 {@code key_82}
     * 这种原始键码名，而线控普通存的是 {@code keyUp} 这种键位名，两者不可能相等，这一行一眼看出。</p>
     */
    private static final Map<Object, Long> PROBE_AT = new java.util.concurrent.ConcurrentHashMap<>();

    private static void probe(StabilizerControllerBlockEntity controller,
            RemoteControllerCompat.Type type, String key, boolean matched, String matchVia,
            com.qkdream.firecontrolcompat.esm.BindAction action) {
        try {
            if (controller == null || action == null) {
                return;
            }
            long now = controller.getLevel() == null ? 0L : controller.getLevel().getGameTime();
            Object id = controller.getBlockPos().asLong() + ":" + type + ":" + action.id();
            Long last = PROBE_AT.get(id);
            // 60 tick 一行/每类：探针只用于确认"两套键名是否相等"，别把它变成新的日志源。
            if (last != null && now - last < 60L) {
                return;
            }
            PROBE_AT.put(id, now);
            // 先回答"操作手是谁、三级各返回什么"（不需要按键）—— 这一行与 lookup 行必须能对上。
            com.qkdream.firecontrolcompat.esm.EsmHoldState.OwnerTrace trace =
                    com.qkdream.firecontrolcompat.esm.EsmHoldState.traceOwner(controller, type);
            FireControlCompat.LOGGER.info(
                    "esm: owner controller={} type={} session={} seat={} near={} chosen={}",
                    posOf(controller), type, trace.session(), trace.seat(), trace.near(),
                    trace.chosen());
            // 再看"操作手现在按着什么"与"谁真的按着这个键"（两者可能不是同一个人）。
            com.qkdream.firecontrolcompat.esm.EsmHoldState.Owner operator =
                    com.qkdream.firecontrolcompat.esm.EsmHoldState.owner(controller, type);
            com.qkdream.firecontrolcompat.esm.EsmHoldState.Snapshot snapshot =
                    operator.player() == null
                            ? com.qkdream.firecontrolcompat.esm.EsmHoldState.Snapshot.EMPTY
                            : com.qkdream.firecontrolcompat.esm.EsmHoldState
                                    .snapshot(operator.player());
            com.qkdream.firecontrolcompat.esm.EsmHoldState.Owner holder =
                    com.qkdream.firecontrolcompat.esm.EsmHoldState.ownerHolding(controller, type, key);
            java.util.Set<String> pressedKeys = new java.util.LinkedHashSet<>(snapshot.pressed());
            pressedKeys.addAll(snapshot.raw());
            FireControlCompat.LOGGER.info(
                    "esm: act probe action={} type={} boundKey={} holdPlayer={} holdVia={} "
                            + "holdAge={}ms holdPressed={} holdRaw={} pressedKeys={} holder={} "
                            + "matched={} via={}",
                    action.id(), type, key,
                    operator.player() == null ? "-"
                            : operator.player().getUUID().toString().substring(0, 8),
                    operator.via(), snapshot.ageMs(), snapshot.pressed(), snapshot.raw(),
                    pressedKeys,
                    holder.player() == null ? "-"
                            : holder.player().getUUID().toString().substring(0, 8),
                    matched, matchVia == null ? "none" : matchVia);
        } catch (Throwable ignored) {
            // 一行判据不影响触发
        }
    }

    /** 无线红石收到一个脉冲（频点绑定的是哪一个动作，就触发哪一个）。 */
    private static void onWireless(StabilizerControllerBlockEntity controller,
            com.qkdream.firecontrolcompat.esm.BindAction action) {
        // 上升沿判据：SonarSelectWireless 只在 0→>0 那一下回调，所以这里就是"通电沿"。
        probeRedstone(controller, action);
        if (action != null && action.level()) {
            com.qkdream.firecontrolcompat.esm.EsmBarrage.hold(operatorOf(controller, null), VIA_WIRELESS);
            return;
        }
        trigger(controller, null, VIA_WIRELESS, action, "", "redstone");
    }

    /**
     * 红石通道的探针：{@code esm: act probe action=… type=WIRELESS channel=redstone key=… signal=<0|1> edge=1}。
     *
     * <p>只在上升沿打一行（一次通电一行，不会刷屏）。{@code key} 是这对频点物品的名字，
     * {@code signal} 是接线端此刻收到的强度。</p>
     */
    private static void probeRedstone(StabilizerControllerBlockEntity controller,
            com.qkdream.firecontrolcompat.esm.BindAction action) {
        try {
            if (controller == null || action == null) {
                return;
            }
            Session session = SESSIONS.get(controller) == null ? null
                    : SESSIONS.get(controller).get(action);
            int signal = session == null ? 1 : session.wireless.receivedStrength();
            String key = "none";
            try {
                RadarPowerBind.Input input = RadarPowerBind.of(controller.getLevel(), controller, action);
                key = RadarPowerBind.describe(input.first(), input.second());
            } catch (Throwable ignored) {
                key = "?";
            }
            FireControlCompat.LOGGER.info(
                    "esm: act probe action={} type=WIRELESS channel=redstone key={} signal={} edge=1",
                    action.id(), key, signal > 0 ? 1 : 0);
        } catch (Throwable ignored) {
            // 一行判据不影响触发
        }
    }

    /**
     * 输入通道矩阵（每个动作每 60 秒一行，或绑定变化时立刻一行）：
     * {@code esm: act channel action=… channels=[keyNormal=…, keyAdvanced=…, keyWireless=…, redstoneA=…, redstoneB=…]}。
     *
     * <p>缺哪条通道一眼可见，不必逐个试。</p>
     */
    private static final java.util.Map<Object, Long> MATRIX_AT =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static void logChannelMatrix(StabilizerControllerBlockEntity controller, Level level,
            com.qkdream.firecontrolcompat.esm.BindAction action, RadarPowerBind.Input input,
            long now) {
        try {
            if (controller == null || action == null || input == null) {
                return;
            }
            // 这台控制器上这个动作一条通道都没绑 ⇒ 不打（否则会给"没绑定"的机器打一行全 missing，
            // 现场就是被 -1298 那台误导的）。真有绑定的会在 bind-map 里列出来。
            if (!input.configured()) {
                return;
            }
            Object id = controller.getBlockPos().asLong() + ":" + action.id();
            String signature = state(input.normalKey()) + state(input.advancedKey())
                    + state(input.wirelessKey()) + state(RadarPowerBind.describe(input.first()))
                    + state(RadarPowerBind.describe(input.second()));
            Long last = MATRIX_AT.get(id);
            String previous = MATRIX_SIG.get(id);
            boolean same = signature.equals(previous);
            if (same && last != null && now - last < 1200L) {
                return;
            }
            MATRIX_AT.put(id, now);
            MATRIX_SIG.put(id, signature);
            FireControlCompat.LOGGER.info(
                    "esm: act channel action={} controller={} channels=[keyNormal={} "
                            + "keyAdvanced={} keyWireless={} redstoneA={} redstoneB={}]",
                    action.id(), posOf(controller), state(input.normalKey()),
                    state(input.advancedKey()), state(input.wirelessKey()),
                    state(RadarPowerBind.describe(input.first())),
                    state(RadarPowerBind.describe(input.second())));
        } catch (Throwable ignored) {
            // 一行判据不影响触发
        }
    }

    private static final java.util.Map<Object, String> MATRIX_SIG =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** 通道是"有"还是"没有"（{@code -} 是空值约定）。 */
    private static String state(String value) {
        return value == null || value.isBlank() || "-".equals(value) ? "missing" : "ok";
    }

    /**
     * 一次边沿触发：先算人（驱动这台计算机的人，没就退回坐席上的人），再按动作分发。
     *
     * <p>{@code RADAR_POWER} 走的还是 {@link RadarPower#toggle}，所以雷达开关的行为与 1.80 一致；
     * 另外四条 ESM 动作分别落到 {@code EsmJamming} / {@code EsmBarrage}。</p>
     */
    private static void trigger(StabilizerControllerBlockEntity controller,
            RemoteControllerCompat.Type type, String via,
            com.qkdream.firecontrolcompat.esm.BindAction action, String key, String matchVia) {
        try {
            ServerPlayer operator = operatorOf(controller, type);
            com.qkdream.firecontrolcompat.esm.BindAction wanted = action == null
                    ? com.qkdream.firecontrolcompat.esm.BindAction.RADAR_POWER : action;
            // 方向倒过来：先在按键记录里认人（客户端报了 UUID，不必靠距离猜），再按这个人找他
            // 正在操作的那台控制器。只有红石通道（没有"谁按的"）才退回"控制器 → 找人"。
            if (matchVia != null && key != null && !key.isBlank()) {
                try {
                    java.util.List<ServerPlayer> pressers =
                            com.qkdream.firecontrolcompat.esm.EsmHoldState.pressersOf(controller, key);
                    if (!pressers.isEmpty()) {
                        operator = pressers.get(0);
                        for (ServerPlayer candidate : pressers) {
                            if (resolveOwner(candidate).controller() == controller) {
                                operator = candidate;
                                break;
                            }
                        }
                    }
                } catch (Throwable ignored) {
                    // 认不出来就用原来的操作手
                }
            }
            OwnerRef owner = resolveOwner(operator);
            FireControlCompat.LOGGER.info(
                    "esm: act operator action={} player={} viaOwner={} ownerController={} "
                            + "actionController={} match={}",
                    wanted.id(), operator == null ? "-"
                            : operator.getUUID().toString().substring(0, 8),
                    owner.via(), posOf(owner.controller()), posOf(controller),
                    owner.controller() == controller);
            FireControlCompat.LOGGER.info("bind: action={} via={}", wanted.id(), via);
            // 执行链逐步判据：match=true 之后每一步都留一行，异常不再被静默吞掉。
            exec(controller, wanted, "dispatch", true, matchVia == null ? "none" : matchVia);
            switch (wanted) {
                case RADAR_POWER -> {
                    // 精确单播：同一个键被多台共用时（shared-key>1）只拨其中唯一一台，
                    // 其余进 others。挑法见 RadarPowerTrigger（先看谁在操作，再按世界中心最近）。
                    RadarPowerTrigger.Decision decision =
                            RadarPowerTrigger.decide(controller, type, key);
                    boolean appliedHere = decision.isApplied() && controller != null
                            && controller.getBlockPos().equals(decision.applied());
                    boolean newOn = appliedHere ? !RadarPower.isOn(controller)
                            : RadarPower.isOn(controller);
                    FireControlCompat.LOGGER.info(
                            "radar-power: trigger key={} target={} on={} shared-key={} targets={} "
                                    + "applied={} others={}",
                            decision.key() == null || decision.key().isBlank() ? "-" : decision.key(),
                            controller == null ? "-" : controller.getBlockPos().toShortString(),
                            newOn ? "on" : "off", decision.sharedKey(), decision.targetsText(),
                            decision.appliedText(), decision.others());
                    if (appliedHere) {
                        RadarPower.toggle(operator, controller, via);
                    }
                    exec(controller, wanted, "apply", appliedHere,
                            "shared-key=" + decision.sharedKey());
                }
                case ESM_DECEIVE -> {
                    // 判据：为什么这次干扰能/不能起效，一眼看出原因（操作手/吊舱/雷达/键名来源）。
                    String reason = matchVia == null ? "no-key" : esmReason(controller, operator, true);
                    if (!"no-key".equals(reason) && owner.controller() != null
                            && owner.controller() != controller) {
                        reason = "wrong-controller";
                    }
                    exec(controller, wanted, "reason", "ok".equals(reason), reason);
                    boolean ok = "ok".equals(reason)
                            && com.qkdream.firecontrolcompat.esm.EsmJamming
                                    .deceive(operator, controller);
                    exec(controller, wanted, "apply", ok, ok ? "ok" : "denied-by-action");
                    FireControlCompat.LOGGER.info(
                            "esm: act action=deceive type={} key={} controller={} allowed={} "
                                    + "reason={} via={} channel={}",
                            type, key == null || key.isBlank() ? "-" : key, posOf(controller), ok,
                            ok ? "ok" : ("ok".equals(reason) ? "denied-by-action" : reason),
                            matchVia == null ? "none" : matchVia, via);
                }
                case ESM_BARRAGE -> {
                    String reason = matchVia == null ? "no-key" : esmReason(controller, operator, false);
                    if (!"no-key".equals(reason) && owner.controller() != null
                            && owner.controller() != controller) {
                        reason = "wrong-controller";
                    }
                    exec(controller, wanted, "reason", "ok".equals(reason), reason);
                    boolean ok = "ok".equals(reason)
                            && com.qkdream.firecontrolcompat.esm.EsmBarrage.toggle(operator, via);
                    exec(controller, wanted, "apply", ok, ok ? "ok" : "denied-by-action");
                    FireControlCompat.LOGGER.info(
                            "esm: act action=barrage type={} key={} controller={} allowed={} "
                                    + "reason={} via={} channel={}",
                            type, key == null || key.isBlank() ? "-" : key, posOf(controller), ok,
                            ok ? "ok" : ("ok".equals(reason) ? "denied-by-action" : reason),
                            matchVia == null ? "none" : matchVia, via);
                }
                default -> {
                }
            }
        } catch (Throwable failure) {
            // 执行链异常不再静默：留一行，带上动作、位置与异常类型。
            exec(controller, action == null
                    ? com.qkdream.firecontrolcompat.esm.BindAction.RADAR_POWER : action,
                    "exception", false, failure.getClass().getSimpleName());
        }
    }

    /**
     * 执行链逐步判据：{@code esm: act exec action=… controller=… step=<dispatch|reason|apply|exception> result=<bool> reason=<…>}。
     *
     * <p>"match=true 之后什么都没有"就是因为之前 switch 里的异常被 {@code catch (Throwable ignored)}
     * 吞掉了，而 {@code RADAR_POWER} 的成功行又打在 {@code radar-power: trigger} 上。现在每一步都有行。</p>
     */
    private static void exec(StabilizerControllerBlockEntity controller,
            com.qkdream.firecontrolcompat.esm.BindAction action, String step, boolean result,
            String reason) {
        try {
            FireControlCompat.LOGGER.info("esm: act exec action={} controller={} step={} result={} reason={}",
                    action == null ? "-" : action.id(), posOf(controller), step, result,
                    reason == null || reason.isBlank() ? "-" : reason);
        } catch (Throwable ignored) {
            // 一行判据不影响执行
        }
    }

    /**
     * 这一次干扰动作为什么能/不能生效（判据 {@code esm: act … reason=…} 就是它）。
     *
     * <p>顺序刻意这样排：没人操作 → 雷达关着 → 没吊舱 → 可以。三个原因互不重叠，玩家按一次
     * 就能对照日志知道缺哪一样。</p>
     *
     * @param needsJammer 这条动作要不要吊舱（欺骗要，全屏阻塞不要）
     */
    private static String esmReason(StabilizerControllerBlockEntity controller,
            ServerPlayer operator, boolean needsJammer) {
        if (operator == null) {
            return "no-operator";
        }
        try {
            if (com.qkdream.firecontrolcompat.RadarPower.isOff(controller)
                    || (com.qkdream.firecontrolcompat.RadarPower.isAircraftRadar(controller)
                            && !controller.isRadarActive())) {
                // 雷达关着：整条电子战静默（验收第 2 条）。
                return "radar-off";
            }
        } catch (Throwable ignored) {
            // 读不出来就按"雷达开着"继续判
        }
        if (needsJammer) {
            try {
                if (!com.qkdream.firecontrolcompat.esm.EsmJammer.bound(controller)) {
                    return "no-jammer";
                }
            } catch (Throwable ignored) {
                return "no-jammer";
            }
        }
        return "ok";
    }

    /** 日志用的位置串。 */
    private static String posOf(StabilizerControllerBlockEntity controller) {
        return controller == null ? "-" : controller.getBlockPos().toShortString();
    }

    /**
     * 玩家 → 他正在操作的那台控制器。
     *
     * <p>顺序照上游：遥控会话（{@link RemoteControlTracker#findInputController}）→ 座席
     * （{@code ControllerTracker.findForVehicle}，与 {@code SonarLock.operatorOf} 同一判据）→
     * 他跟前 16 格内最近的一台。</p>
     */
    private record OwnerRef(ServerPlayer player, String via, StabilizerControllerBlockEntity controller) {
        static final OwnerRef NONE = new OwnerRef(null, "none", null);
    }

    private static OwnerRef resolveOwner(ServerPlayer player) {
        if (player == null) {
            return OwnerRef.NONE;
        }
        try {
            StabilizerControllerBlockEntity session = RemoteControlTracker.findInputController(player);
            if (session != null) {
                return new OwnerRef(player, "session", session);
            }
        } catch (Throwable ignored) {
            // 试座席
        }
        try {
            if (player.getVehicle() != null && player.level() != null) {
                StabilizerControllerBlockEntity seat = com.hooya.stabilizedturret.content.controller
                        .ControllerTracker.findForVehicle(player.level(), player.getVehicle());
                if (seat != null) {
                    return new OwnerRef(player, "seat", seat);
                }
            }
        } catch (Throwable ignored) {
            // 试最近
        }
        StabilizerControllerBlockEntity near = nearestController(player, 16.0D);
        return near == null ? new OwnerRef(player, "none", null) : new OwnerRef(player, "near", near);
    }

    /** 玩家跟前 {@code radius} 格内最近的已加载控制器。 */
    private static StabilizerControllerBlockEntity nearestController(ServerPlayer player,
            double radius) {
        try {
            if (player == null || player.level() == null) {
                return null;
            }
            net.minecraft.world.phys.Vec3 at = player.position();
            double limit = radius * radius;
            StabilizerControllerBlockEntity best = null;
            double bestDistance = Double.MAX_VALUE;
            for (StabilizerControllerBlockEntity candidate : com.hooya.stabilizedturret.content
                    .controller.ControllerTracker.loadedControllers()) {
                if (candidate == null || candidate.isRemoved() || candidate.getLevel() == null) {
                    continue;
                }
                net.minecraft.world.phys.Vec3 centre = com.qkdream.firecontrolcompat.SubLevelPositions
                        .worldCenter(candidate.getLevel(), candidate.getBlockPos());
                double distance = centre.distanceToSqr(at);
                if (distance <= limit && distance < bestDistance) {
                    bestDistance = distance;
                    best = candidate;
                }
            }
            return best;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 计算机跟前 {@code radius} 格内最近的玩家（红石通道的操作手兜底）。 */
    private static ServerPlayer nearestPlayer(StabilizerControllerBlockEntity controller,
            double radius) {        try {
            Level level = controller == null ? null : controller.getLevel();
            if (level == null) {
                return null;
            }
            net.minecraft.world.phys.Vec3 at = com.qkdream.firecontrolcompat.SubLevelPositions
                    .worldCenter(level, controller.getBlockPos());
            double limit = radius * radius;
            ServerPlayer best = null;
            double bestDistance = Double.MAX_VALUE;
            for (net.minecraft.world.entity.player.Player player : level.players()) {
                if (!(player instanceof ServerPlayer serverPlayer)) {
                    continue;
                }
                double distance = player.distanceToSqr(at);
                if (distance <= limit && distance < bestDistance) {
                    bestDistance = distance;
                    best = serverPlayer;
                }
            }
            return best;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 按键的人先算：驱动那台计算机的人才是按下去的人；没有就退回坐在它操作席上的人。 */
    private static ServerPlayer operatorOf(StabilizerControllerBlockEntity controller,
            RemoteControllerCompat.Type type) {
        try {
            ServerPlayer operator = null;
            if (type != null) {
                operator = RemoteControlTracker.findActivePlayer(controller, type);
            }
            if (operator == null) {
                operator = SonarLock.operatorOf(controller);
            }
            if (operator == null && type == null) {
                // 红石通道没有"谁按的"：退到计算机跟前 16 格内最近的玩家，否则 ESM 动作会因为
                // 没有操作手而整条被拒（reason=no-operator）。地面雷达开关允许多这一个兜底。
                operator = nearestPlayer(controller, 16.0D);
            }
            return operator;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean alive(StabilizerControllerBlockEntity controller) {
        if (controller == null || controller.isRemoved() || controller.getLevel() == null) {
            return false;
        }
        for (com.qkdream.firecontrolcompat.esm.BindAction action : ACTIONS) {
            if (RadarPowerBind.of(controller.getLevel(), controller, action).configured()) {
                return true;
            }
        }
        return false;
    }

    private static void register(Level level, Session session) {
        if (level == null || level.isClientSide || !session.wireless.hasFrequency()) {
            return;
        }
        try {
            Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork(level, session.wireless);
        } catch (Throwable ignored) {
        }
    }

    private static void unregister(Level level, Session session) {
        if (level == null || level.isClientSide || session == null) {
            return;
        }
        try {
            Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(level, session.wireless);
        } catch (Throwable ignored) {
        }
    }

    private static void unregister(StabilizerControllerBlockEntity controller, Session session) {
        unregister(controller == null ? null : controller.getLevel(), session);
    }
}

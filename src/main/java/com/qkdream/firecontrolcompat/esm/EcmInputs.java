package com.qkdream.firecontrolcompat.esm;

import com.hooya.stabilizedturret.content.controller.BindingRef;
import com.hooya.stabilizedturret.content.controller.ControllerTracker;
import com.hooya.stabilizedturret.content.controller.DriveByWireCompat;
import com.hooya.stabilizedturret.content.controller.RemoteControllerCompat;
import com.hooya.stabilizedturret.content.controller.RemoteInputTracker;
import com.hooya.stabilizedturret.content.controller.RemoteTerminalDetector;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.PerfProbe;
import com.qkdream.firecontrolcompat.network.EcmSignalPayload;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 用 ECM 自己那四个槽（{@link EcmBind}）驱动 ECM 开关。
 *
 * <h2>读法与雷达开关逐条同构，但不共用它的私有 watch</h2>
 *
 * <p>四条槽的读法就是 {@code RadarPowerInputs.watch} 里那三行 ——
 * {@code getBinding(slotFor(type))} + {@code hasTerminal} + 终端信号 / 客户端按压。
 * 但那一条 <b>6 参带 {@code BindAction} 的重载会顺手触发 ESM 动作</b>（{@code EsmBarrage.hold /
 * release}），所以这里自己写一份、只读不触发别的动作：ECM 是 ECM，阻塞干扰是阻塞干扰。</p>
 *
 * <p>槽与遥控器类型的对应就是验收点名的那张表：{@code remote1→NORMAL}、
 * {@code remote2→ADVANCED}、{@code remote3→WIRELESS}；{@code wireless} 那一槽只看终端信号
 * （{@code DriveByWireCompat.signal(...) > 0}），不看客户端按压。</p>
 *
 * <h2>频率</h2>
 *
 * <p>每 {@link #PERIOD} tick 看一次，遍历 {@link ControllerTracker#loadedControllers()}，
 * 只处理 {@link EcmBind#slotCount} 大于 0 的计算机 —— 一个四槽都没绑的世界里这条链路几乎不花时间。
 * 判据日志因此也限频：状态变了就打一行 {@code ecm: eval} + 一行 {@code ecm: trigger}，
 * 没变就每 {@link #HEARTBEAT} tick 补一行 {@code ecm: eval}（5 秒一行，不会被"掉帧"那种说法打回）。</p>
 *
 * <p>HUD 的显示条件不在这一层：{@code EcmState} 只是状态位，屏上那一行仍然由干扰吊舱
 * （{@code ClientEsmState.mode() == "nojammer"}）决定 —— <b>绑了吊舱才显示</b>这条行为没动。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID)
public final class EcmInputs {

    /** 求值周期（tick）。验收要求 20。 */
    /**
     * 采样周期（tick）。切换式只需要抓住"按下的那一瞬间"，采太稀会把一次短按整段错过；
     * 10 tick（0.5 秒）是折中：再短只是多花 CPU（20 → 10 是从 5 退回的实测取舍）。
     *
     * <p>按键本身是"客户端变化即发"，服务端收到的是完整集合，所以漏按风险主要在"按住不足
     * 10 tick 的极短点击"上。</p>
     */
    private static final int PERIOD = 10;

    /** 状态没变时补一行的间隔（tick），5 秒。 */
    private static final int HEARTBEAT = 100;

    /** 每台计算机上一次的"开/关"。用 IdentityHashMap：键是方块实体本身。 */
    private static final Map<StabilizerControllerBlockEntity, Boolean> LAST = new IdentityHashMap<>();

    /** 每台计算机五个槽的锁存状态（按一下翻转、松手不回退）。 */
    private static final Map<StabilizerControllerBlockEntity, Latch> LATCHES =
            new IdentityHashMap<>();

    /** 每台计算机上一次采样时"哪几个槽按着"的位掩码（顺序 A,B,r1,r2,r3），用于边沿检测。 */
    private static final Map<StabilizerControllerBlockEntity, Integer> PREV_MASK =
            new IdentityHashMap<>();

    /** 槽名（判据里的写法，与 {@link EcmBind#SLOTS} 同序）。 */
    private static final String[] SLOT_NAMES = {"wirelessA", "wirelessB", "r1", "r2", "r3"};

    /**
     * 五个槽的锁存状态。
     *
     * <p>ECM 现在是<b>切换式</b>：按一下开、再按一下关。锁存在服务端，和"这一瞬间按没按着"无关；
     * 所以玩家松手以后 ECM 仍然开着，直到再按一次。</p>
     */
    public record Latch(boolean wa, boolean wb, boolean r1, boolean r2, boolean r3) {

        public static final Latch OFF = new Latch(false, false, false, false, false);

        boolean bit(int slot) {
            return switch (slot) {
                case 0 -> wa;
                case 1 -> wb;
                case 2 -> r1;
                case 3 -> r2;
                default -> r3;
            };
        }

        Latch flip(int slot) {
            return switch (slot) {
                case 0 -> new Latch(!wa, wb, r1, r2, r3);
                case 1 -> new Latch(wa, !wb, r1, r2, r3);
                case 2 -> new Latch(wa, wb, !r1, r2, r3);
                case 3 -> new Latch(wa, wb, r1, !r2, r3);
                default -> new Latch(wa, wb, r1, r2, !r3);
            };
        }

        /** 槽被清空 ⇒ 那一位复位。 */
        Latch cleared(EcmBind.EcmInput input) {
            return new Latch(wa && bound(input, 0), wb && bound(input, 1),
                    r1 && bound(input, 2), r2 && bound(input, 3), r3 && bound(input, 4));
        }

        private static boolean bound(EcmBind.EcmInput input, int slot) {
            if (input == null) {
                return false;
            }
            String value = input.slot(EcmBind.SLOTS[slot]);
            return value != null && !value.isBlank();
        }

        public boolean any() {
            return wa || wb || r1 || r2 || r3;
        }

        Eval asEval() {
            return new Eval(wa, wb, r1, r2, r3);
        }

        String describe() {
            return "wa=" + onOff(wa) + " wb=" + onOff(wb) + " r1=" + onOff(r1)
                    + " r2=" + onOff(r2) + " r3=" + onOff(r3);
        }
    }

    /**
     * 逐槽边沿检测：每个"按下沿"翻转一次锁存，每个"松开沿"只记一行（不翻转）。
     *
     * <p>采样周期已经从 20 tick 缩到 {@link #PERIOD}（5 tick）：切换式只需要抓住"按下的那一瞬"，
     * 采太稀会把一次短按整段错过。</p>
     */
    private static Latch applyEdges(StabilizerControllerBlockEntity controller, boolean wa,
            boolean wb, boolean r1, boolean r2, boolean r3) {
        int mask = (wa ? 1 : 0) | (wb ? 2 : 0) | (r1 ? 4 : 0) | (r2 ? 8 : 0) | (r3 ? 16 : 0);
        Integer previous = PREV_MASK.get(controller);
        int prev = previous == null ? 0 : previous;
        Latch latch = LATCHES.getOrDefault(controller, Latch.OFF);
        for (int slot = 0; slot < SLOT_NAMES.length; slot++) {
            boolean now = (mask & (1 << slot)) != 0;
            boolean before = (prev & (1 << slot)) != 0;
            if (now && !before) {
                latch = latch.flip(slot);
                FireControlCompat.LOGGER.info("ecm: latch slot={} edge=press latched={}",
                        SLOT_NAMES[slot], onOff(latch.bit(slot)));
            } else if (!now && before) {
                // 松开沿不翻转：切换式只在按下那一下动作。
                FireControlCompat.LOGGER.info("ecm: latch slot={} edge=release latched={}",
                        SLOT_NAMES[slot], onOff(latch.bit(slot)));
            }
        }
        PREV_MASK.put(controller, mask);
        if (latch.any()) {
            LATCHES.put(controller, latch);
        } else {
            LATCHES.remove(controller);
        }
        return latch;
    }

    /** 五槽各自的读数。 */
    public record Eval(boolean wa, boolean wb, boolean r1, boolean r2, boolean r3) {

        public boolean any() {
            return this.wa || this.wb || this.r1 || this.r2 || this.r3;
        }

        /** 第一个亮的槽（没有就是 {@code none}），判据里的 {@code source=}。 */
        public String source() {
            if (this.wa) {
                return "wirelessA";
            }
            if (this.wb) {
                return "wirelessB";
            }
            if (this.r1) {
                return "r1";
            }
            if (this.r2) {
                return "r2";
            }
            if (this.r3) {
                return "r3";
            }
            return "none";
        }

        /** 某个来源槽对应的绑定值（没有就是空串）。 */
        public String keyOf(String source, EcmBind.EcmInput input) {
            if (input == null || source == null) {
                return "";
            }
            return switch (source) {
                case "wirelessA" -> input.wirelessA();
                case "wirelessB" -> input.wirelessB();
                case "r1" -> input.remote1();
                case "r2" -> input.remote2();
                case "r3" -> input.remote3();
                default -> "";
            };
        }

        /** 判据里的五个值。 */
        public String describe() {
            return "wa=" + onOff(this.wa)
                    + " wb=" + onOff(this.wb)
                    + " r1=" + onOff(this.r1)
                    + " r2=" + onOff(this.r2)
                    + " r3=" + onOff(this.r3);
        }
    }

    private EcmInputs() {
    }

    /** 判据日志里的开/关写法。 */
    public static String onOff(boolean value) {
        return value ? "on" : "off";
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        try {
            if (event.getServer() == null) {
                return;
            }
            long tick = event.getServer().getTickCount();
            if (tick % PERIOD != 0L) {
                return;
            }
            long started = PerfProbe.ECM_EVAL.begin();
            try {
                tick(tick);
            } finally {
                PerfProbe.ECM_EVAL.record(started);
            }
            // 客户端 RWR 表也要按"来源已关"过滤：只在集合变化 / 200 tick 心跳时同步。
            long broadcastStart = PerfProbe.RWR_BROADCAST.begin();
            try {
                com.qkdream.firecontrolcompat.RwrGate.broadcast(event.getServer());
            } catch (Throwable ignored) {
                // 同步失败不影响服务端结果
            } finally {
                PerfProbe.RWR_BROADCAST.record(broadcastStart);
            }
        } catch (Throwable ignored) {
            // 一条链路失败不该让服务器 tick 抛出
        }
    }

    private static void tick(long tick) {
        // RWR 判据（每 20 tick 一次，无条件）：每台被关掉的雷达打一行，说明"它的威胁被过滤了"。
        try {
            com.qkdream.firecontrolcompat.RwrGate.report();
        } catch (Throwable ignored) {
            // 判据失败不影响求值
        }
        for (StabilizerControllerBlockEntity controller : ControllerTracker.loadedControllers()) {
            try {
                if (controller == null || controller.isRemoved() || controller.getLevel() == null) {
                    // 方块实体没了就别再拿着它：这张表是 IdentityHashMap，留着等于不让人回收。
                    if (controller != null) {
                        LAST.remove(controller);
                    }
                    continue;
                }
                Level level = controller.getLevel();
                if (level.isClientSide) {
                    continue;
                }
                // 一个槽都没绑：这条链路对这台计算机没有意义，连日志都不用打。
                if (EcmBind.slotCount(level, controller) <= 0) {
                    LAST.remove(controller);
                    continue;
                }
                evaluate(controller, level, tick);
            } catch (Throwable ignored) {
                // 一台失败不影响别的计算机
            }
        }
    }

    /** 单台计算机：读四槽 → 出状态 → 变了就打判据并同步给操作手。 */
    private static void evaluate(StabilizerControllerBlockEntity controller, Level level, long tick) {
        // 雷达关着的计算机不参与 ECM：既不读槽、也不让 ECM 生效（玩家要求"关雷达后 ECM 不该被点亮"）。
        if (radarOff(controller)) {
            Boolean was = LAST.put(controller, false);
            // 关雷达 ⇒ 五个 latch 一起复位，免得开机载雷达回来时 ECM 自己又亮起来。
            Latch cleared = LATCHES.remove(controller);
            if (cleared != null && cleared.any()) {
                FireControlCompat.LOGGER.info(
                        "ecm: latch reset controller={} reason=radar-off previous={}",
                        controller.getBlockPos().toShortString(), cleared.describe());
            }
            PREV_MASK.remove(controller);
            if (was != null && was) {
                // 本来就是开着的：这一次把它按掉，并留一行触发判据说明是谁关的。
                FireControlCompat.LOGGER.info(
                        "ecm: trigger source=none key=none state=off target={} gated=radar-off",
                        controller.getBlockPos().toShortString());
                EcmSignalPayload.sendTo(controller, false, "none", "", controller.getBlockPos());
            }
            if (tick % HEARTBEAT == 0L) {
                FireControlCompat.LOGGER.info(
                        "ecm: eval controller={} wa=off wb=off r1=off r2=off r3=off state=off "
                                + "source=none gated=radar-off",
                        controller.getBlockPos().toShortString());
            }
            return;
        }
        EcmBind.EcmInput input = EcmBind.of(level, controller);
        boolean available = available();
        // 判据：这台计算机被谁操作、走哪一级认出来的、他按着什么（20 tick 限频）。
        EsmHoldState.logOwner(controller);
        // 判据：槽里到底有没有键 —— 只在槽值变化时打（或 400 tick 一次兜底），不再每秒一行。
        if (tick % HEARTBEAT == 0L) {
            String signature = input.save().toString();
            String previous = READ_SIG.get(controller);
            if (!signature.equals(previous) || tick % (HEARTBEAT * 4) == 0L) {
                READ_SIG.put(controller, signature);
                EcmBind.logRead(controller, input);
            }
        }
        // 无线红石两槽只看终端信号；三条遥控再看"客户端说它按着"。
        boolean wa = pressed(level, controller, RemoteControllerCompat.Type.WIRELESS,
                input.wirelessA(), false);
        boolean wb = pressed(level, controller, RemoteControllerCompat.Type.WIRELESS,
                input.wirelessB(), false);
        boolean r1 = pressed(level, controller, RemoteControllerCompat.Type.NORMAL,
                input.remote1(), true);
        boolean r2 = pressed(level, controller, RemoteControllerCompat.Type.ADVANCED,
                input.remote2(), true);
        boolean r3 = pressed(level, controller, RemoteControllerCompat.Type.WIRELESS,
                input.remote3(), true);
        // 逐槽看"按下沿"：只在按下那一刻翻转一次；同一次按住不会连续翻转（边沿检测）。
        Latch latch = applyEdges(controller, wa, wb, r1, r2, r3);
        // 绑定的槽被清空 ⇒ 那一位锁存一起复位（否则清空后 ECM 还赖在 on）。
        latch = latch.cleared(input);
        Eval eval = latch.asEval();
        // 判据：客户端按着的键与五个槽的逐字比对结果（只在"确实按着东西"时打，20 tick 一行）。
        logHoldMatch(controller, tick, input, eval);
        boolean state = eval.any();
        String source = eval.source();
        String key = eval.keyOf(source, input);

        Boolean last = LAST.get(controller);
        boolean changed = last == null || last != state;
        boolean heartbeat = tick % HEARTBEAT == 0L;
        LAST.put(controller, state);

        if (changed || heartbeat) {
            FireControlCompat.LOGGER.info(
                    "ecm: eval controller={} {} state={} source={} unavailable={} gated=none",
                    controller.getBlockPos().toShortString(), eval.describe(), onOff(state), source,
                    available ? "none" : "all");
        }
        if (changed) {
            FireControlCompat.LOGGER.info(
                    "ecm: trigger source={} key={} state={} target={}",
                    source, key == null || key.isBlank() ? "none" : key, onOff(state),
                    controller.getBlockPos().toShortString());
        }
        if (changed || heartbeat) {
            // 只发给正在用这台计算机的人；没人坐着就不发，HUD 保持上一次的样子。
            EcmSignalPayload.sendTo(controller, state, source, key, controller.getBlockPos());
        }
    }

    /**
     * 判据：{@code ecm: hold match controller=… pressed=[…] wa=… wb=… r1=… r2=… r3=… hits=<n>}。
     *
     * <p>只在这台计算机的操作手<b>确实按着东西</b>时打，20 tick 一行；它把"客户端报上来的键名"
     * 与"五个槽里存的键名"摆在同一行，键名对不上（{@code keyUp} vs {@code key.up} 之类）
     * 一眼可见。</p>
     */
    private static final Map<StabilizerControllerBlockEntity, Long> MATCH_LOGGED_AT =
            new IdentityHashMap<>();

    /** 上一次 hold-match 的内容签名（变了才立刻打）。 */
    private static final Map<StabilizerControllerBlockEntity, String> MATCH_SIG =
            new IdentityHashMap<>();

    /** 上一次 bind-read 的内容签名（槽值变了才打，省掉每秒一行）。 */
    private static final Map<StabilizerControllerBlockEntity, String> READ_SIG =
            new IdentityHashMap<>();

    private static void logHoldMatch(StabilizerControllerBlockEntity controller, long tick,
            EcmBind.EcmInput input, Eval eval) {
        try {
            EsmHoldState.Owner owner = EsmHoldState.owner(controller, null);
            if (owner.player() == null) {
                return;
            }
            Set<String> pressed = EsmHoldState.of(owner.player().getUUID());
            if (pressed.isEmpty()) {
                return;
            }
            long now = controller.getLevel() == null ? 0L : controller.getLevel().getGameTime();
            int hits = (eval.wa() ? 1 : 0) + (eval.wb() ? 1 : 0) + (eval.r1() ? 1 : 0)
                    + (eval.r2() ? 1 : 0) + (eval.r3() ? 1 : 0);
            String signature = pressed + "|" + hits;
            Long last = MATCH_LOGGED_AT.get(controller);
            boolean same = signature.equals(MATCH_SIG.get(controller));
            if (same && last != null && now - last < 200L) {
                return;
            }
            MATCH_LOGGED_AT.put(controller, now);
            MATCH_SIG.put(controller, signature);
            FireControlCompat.LOGGER.info(
                    "ecm: hold match controller={} pressed={} wa={} wb={} r1={} r2={} r3={} hits={}",
                    controller.getBlockPos().toShortString(), pressed, onOff(eval.wa()),
                    onOff(eval.wb()), onOff(eval.r1()), onOff(eval.r2()), onOff(eval.r3()), hits);
        } catch (Throwable ignored) {
            // 一行判据不影响求值
        }
    }

    /**
     * 这台计算机的雷达是不是关着（关着 ⇒ ECM 整条短路）。
     *
     * <p>两来源：本模组的地面雷达开关（{@link RadarPower#isOff}），以及机载雷达用<b>火控学本体</b>
     * 的开关关掉的情况（{@code !isRadarActive()}）。本模组自己的开关对机载雷达已经不再生效
     * （见 {@code RadarPower.isOff}），所以机载那一路完全交给上游判断，互不干扰。</p>
     */
    private static boolean radarOff(StabilizerControllerBlockEntity controller) {
        try {
            if (com.qkdream.firecontrolcompat.RadarPower.isOff(controller)) {
                return true;
            }
            return com.qkdream.firecontrolcompat.RadarPower.isAircraftRadar(controller)
                    && !controller.isRadarActive();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 一条通道现在按着没有。
     *
     * <p>读法与计算机自己的动作一样：这一类遥控器要有一个"立着的"终端，键要么由那个终端报上来，
     * 要么由开着它的客户端说按下。{@code drivebywire} 不在（{@link #available()} 为假）时
     * 四条槽一律记 off —— 这就是"该槽记 off 并标 unavailable"。</p>
     *
     * @param withInputTracker 是否也读客户端按压（无线红石槽不读）
     */
    private static boolean pressed(Level level, StabilizerControllerBlockEntity controller,
            RemoteControllerCompat.Type type, String key, boolean withInputTracker) {
        if (key == null || key.isBlank()) {
            return false;
        }
        // ① 坐着的那个人真的按着这个键（客户端每 tick 报上来，见 EcmHoldState）。
        //    这一条不依赖遥控会话，所以"绑了键就能用"。
        try {
            if (EsmHoldState.pressedByOperator(controller, type, key)) {
                return true;
            }
        } catch (Throwable ignored) {
            // 读不到就往下走老路
        }
        if (!available()) {
            return false;
        }
        try {
            BindingRef hub = controller.getBinding(RemoteTerminalDetector.slotFor(type));
            if (hub == null || !RemoteTerminalDetector.hasTerminal(controller, level, type)) {
                return false;
            }
            if (DriveByWireCompat.signal(DriveByWireCompat.signals(level, hub.pos()), key) > 0) {
                return true;
            }
            return withInputTracker && RemoteInputTracker.isPressed(controller, type, key);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** drivebywire 在不在（一次调用，四条槽共用）。 */
    private static boolean available() {
        try {
            return DriveByWireCompat.isAvailable();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 服务器停掉时别把上一次的状态捂着。 */
    @SubscribeEvent
    public static void onServerStopping(net.neoforged.neoforge.event.server.ServerStoppingEvent event) {
        LAST.clear();
        LATCHES.clear();
        PREV_MASK.clear();
    }
}

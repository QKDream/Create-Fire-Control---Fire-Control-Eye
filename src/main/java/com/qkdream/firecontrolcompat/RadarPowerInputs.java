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
 * 鐢ㄨ绠楁満鑷繁閭ｅ洓鏉¤緭鍏ラ€氶亾椹卞姩<b>闆疯揪寮€鍏?/b>銆?
 *
 * <p>閫愭潯鐓?{@code SonarSelectInputs}锛氬悓涓€寮?杩欏彴璁＄畻鏈虹瓟搴斾粈涔?鐨勮〃
 * 锛坽@link RadarPowerBind}锛夈€佸悓鏍风殑涓夋潯閬ユ帶閫氶亾璇诲彇鏂瑰紡銆佸悓鏍风敤 Create 鐨勬棤绾跨孩鐭崇綉缁滄敹
 * 棰戠偣鑴夊啿锛屽彧鍦?鎸変笅鍘?閭ｄ竴涓嬫妸鍔ㄤ綔浠?{@code SonarLock.select} 鎹㈡垚
 * {@link RadarPower#toggle(ServerPlayer, StabilizerControllerBlockEntity, String)}銆?/p>
 *
 * <p>鍥涙潯璺悇鎶ュ悇鐨?{@code via=}锛歿@code wireline-normal} / {@code wireline-advanced} /
 * {@code full-keyboard} / {@code wireless-redstone}銆傜幇鍦哄垽鎹氨鏄湅杩欎竴琛?鈥斺€?缁戠殑鏄摢鏉¤矾锛?
 * 鏃ュ織閲屽氨璇ュ嚭鐜板摢涓€笺€?/p>
 *
 * <p>浠€涔堥兘娌＄粦鐨勮绠楁満姣?tick 鍙湅涓€鐪煎氨鏀捐繃锛坽@link RadarPowerBind.Input#configured()}锛夛紝
 * 鎵€浠ヤ竴鏁翠釜涓栫晫閮戒笉鐢ㄨ繖涓姛鑳芥椂鍑犱箮娌℃湁寮€閿€銆?/p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID)
public final class RadarPowerInputs {

    /**
     * 涓ゆ瀵熺湅涔嬮棿闅斿灏?tick銆?锛氳绠楁満鑷繁灏辨槸姣?tick 璇讳竴娆￠仴鎺ч敭锛屾帶鍒跺櫒涓婄殑涓€娆¤交鐐瑰彲浠?
     * 鍙湁涓€涓?tick 瀹斤紝璺宠繃 tick 浼氭紡鎸夛紙澹板憪閭ｄ竴浠界殑娉ㄩ噴閲屽凡缁忚俯杩囪繖涓潙锛夈€?
     *
     * <p>鎵€浠ヨ繖閲屼笉鍑忛锛屾敼鐨勬槸<b>姣忔瀵熺湅瑕佸仛澶氬皯浜?/b>锛氱粦瀹氳〃鎸夌増鏈彿缂撳瓨
     * 锛坽@link #BINDING_CACHE_TICKS}锛夈€佸彧璇荤湡鐨勭粦浜嗛敭鐨勯€氶亾銆佷竴鏉￠兘娌＄粦鐨勮绠楁満杩?
     * {@code SESSIONS} 閮戒笉杩涖€?/p>
     */
    private static final int PERIOD = 1;

    /**
     * 缁戝畾琛ㄦ渶澶氱紦瀛樺灏?tick 鍐嶉噸璇讳竴娆°€?
     *
     * <p>{@code RadarPowerBind.of} 瑕佽蛋涓€娆?{@code SavedData} 鏌ユ壘 + 璁＄畻鏈鸿韩浠介敭锛屾瘡 tick 姣忓彴
     * 璁＄畻鏈洪兘鍋氾紝鍦?涓€鏁翠釜涓栫晫鍑犲崄鍙?鏃跺氨涓嶆槸闆舵垚鏈€傝缃〉鍐欑粦瀹氭椂浼氭帹涓€娆＄増鏈彿
     * 锛坽@link RadarPowerBind#version()}锛夛紝鎵€浠ユ甯告儏鍐典笅鏀瑰畬绔嬪埢鐢熸晥锛岃繖涓椂闂村彧鏄厹搴曘€?/p>
     */
    private static final int BINDING_CACHE_TICKS = 20;

    /** 鏃ュ織閲岀殑鏉ユ簮鍚嶏紝姝ｅソ鏄獙鏀剁偣鍚嶇殑閭ｅ洓涓€笺€?*/
    private static final String VIA_WIRELESS = "wireless-redstone";
    private static final String VIA_NORMAL = "wireline-normal";
    private static final String VIA_ADVANCED = "wireline-advanced";
    private static final String VIA_FULL_KEYBOARD = "full-keyboard";

    /**
     * (璁＄畻鏈? 鍔ㄤ綔) -> 浼氳瘽銆?.80.1 璧锋瘡鏉″姩浣滃悇鏈夎嚜宸辩殑鎺ユ敹鍣ㄤ笌鎸夊帇缂撳瓨锛屾墍浠ラ敭鏄袱绾х殑锛?
     * 鍚屼竴鍙拌绠楁満鐨?闆疯揪寮€鍏?鍜?闃诲骞叉壈"鍙互缁戜笉鍚岀殑棰戠偣銆佷笉鍚岀殑閿紝浜掍笉骞叉壈銆?
     */
    private static final Map<StabilizerControllerBlockEntity,
            Map<com.qkdream.firecontrolcompat.esm.BindAction, Session>> SESSIONS = new IdentityHashMap<>();

    /** 姣忎釜鍔ㄤ綔閮芥寜鍚屼竴濂楁祦绋嬭蛋锛? 涓?ESM 鍔ㄤ綔 + 闆疯揪寮€鍏炽€?*/
    private static final com.qkdream.firecontrolcompat.esm.BindAction[] ACTIONS =
            com.qkdream.firecontrolcompat.esm.BindAction.values();

    /** 涓婁竴娆￠亶鍘嗗埌鐨勫叧鍗★紙缁?{@code EsmBarrage.sweep} 鐢紝涓嶉澶栭亶鍘嗕笘鐣岋級銆?*/
    private static final java.util.List<Level> LEVELS_HINT = new java.util.ArrayList<>();

    /** 涓€鍙拌绠楁満绛斿簲浠€涔堬細瀹冪殑鎺ユ敹鍣紝浠ュ強涓婁竴娆＄湅鏃朵笁涓敭鍚勮嚜鎸変笅娌℃湁銆?*/
    private static final class Session {

        private final SonarSelectWireless wireless;
        private ItemStack first = ItemStack.EMPTY;
        private ItemStack second = ItemStack.EMPTY;
        private boolean normalPressed;
        private boolean advancedPressed;
        private boolean keyboardPressed;
        /** 涓婁竴娆¤鍒扮殑缁戝畾锛屼互鍙婂畠鐨勭増鏈彿/鏃跺埢 鈥斺€?瑙?{@link #BINDING_CACHE_TICKS}銆?*/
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

        // 缁戝畾褰掑睘锛堟瘡 60 绉掍竴娆★級锛氭瘡涓姩浣滅殑缁戝畾鍒板簳鎸傚湪鍝簺鎺у埗鍣ㄤ笂銆?
        try {
            logBindMap();
            dumpRawBindings();
        } catch (Throwable ignored) {
            // 涓€琛屽垽鎹笉褰卞搷姹傚€?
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
                // 鎴愬娉ㄩ攢锛氭瘡涓姩浣滅殑鎺ユ敹鍣ㄩ兘瑕佷粠缃戠粶閲屾憳鎺夈€?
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
        // 鍒ゆ嵁锛堟瘡鍙?100 tick 涓€琛岋級锛氳繖鍙拌鍒ゆ垚鍝竴绫汇€佺敤鐨勬槸涓婃父鍝釜瀛楁銆?
        com.qkdream.firecontrolcompat.RadarPower.logKind(controller);
        // 鏈鸿浇闆疯揪锛氬紑鍏冲畬鍏ㄤ氦缁欑伀鎺у鏈綋锛屾湰妯＄粍涓€鏉¤緭鍏ラ兘涓嶈銆佷竴涓瓧鑺傞兘涓嶅啓銆?
        // 杩欏氨鏄?缁戝畾鍚庡彉鎴愬紑鍏?RWR"閭ｄ竴娈电殑鍒犻櫎鐐广€?
        // 机载雷达：只把【雷达开关】让给上游（不读键、不写开关），但两种电子干扰仍要在这里求值 ——
        // 否则子层/机载那台控制器上的 deceive/barrage 永远读不到（现场 read 里根本没有 20481030）。
        boolean aircraft = com.qkdream.firecontrolcompat.RadarPower.isAircraftRadar(controller);
        if (aircraft) {
            com.qkdream.firecontrolcompat.RadarPower.skipAircraft(controller);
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
            // 鍥哄畾鐨?5 涓姩浣滐紝閫愭潯璧颁竴閬嶏紱涓€鏉￠兘娌＄粦鐨勫姩浣滃湪杩欓噷鍙姳涓€娆?configured() 鍒ゆ柇銆?
            for (com.qkdream.firecontrolcompat.esm.BindAction action : ACTIONS) {
                if (aircraft && action == com.qkdream.firecontrolcompat.esm.BindAction.RADAR_POWER) {
                    // 机载雷达开关归上游：只跳过这一条动作，干扰动作继续。
                    continue;
                }
                try {
                    tickAction(controller, level, sessions, action, now, version);
                } catch (Throwable ignored) {
                    // 涓€鏉″姩浣滃け璐ヤ笉璇ヨ鍏跺畠鍔ㄤ綔鍋滄憜
                }
            }
        } finally {
            PerfProbe.RADAR_POWER_INPUTS.record(started);
        }
    }

    /**
     * 缁戝畾褰掑睘鍒ゆ嵁锛堟瘡 60 绉掍竴娆★級锛歿@code esm: act bind-map action=<鈥? controllers=[<pos>,鈥}銆?
     *
     * <p><b>涓嶅啀鑷繁璇昏〃</b>锛氬唴瀹圭敱 {@link #tickAction} 鐢?b>瑙﹀彂鐢ㄧ殑鍚屼竴浠?{@code input}</b> 璁颁笅鏉?
     * 锛坄RadarPowerBind.of(level, controller, action)`锛屼笌 `act channel`銆佽Е鍙戣鍙栧畬鍏ㄥ悓涓€寮犺〃銆佸悓涓€涓?
     * key 鐢熸垚鍑芥暟锛夈€備笂涓€鐗堣繖閲岃嚜宸卞啀璇讳竴娆★紝鍑虹幇杩?bind-map 璇?none銆乧hannel 璇?ok"鐨勫垎鍙夈€?/p>
     */
    private static final Map<com.qkdream.firecontrolcompat.esm.BindAction,
            java.util.Set<String>> BIND_OWNERS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<com.qkdream.firecontrolcompat.esm.BindAction, String> BIND_MAP_SIG =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<com.qkdream.firecontrolcompat.esm.BindAction, Long> BIND_MAP_AT =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** 鐢?{@code tickAction} 璋冪敤锛氳繖鍙版帶鍒跺櫒涓婅繖涓姩浣滅殑 input 宸查厤缃?鈬?璁拌繘褰掑睘琛ㄣ€?*/
    private static void recordBinding(StabilizerControllerBlockEntity controller,
            com.qkdream.firecontrolcompat.esm.BindAction action, RadarPowerBind.Input input) {
        try {
            if (controller == null || action == null || input == null || !input.configured()) {
                return;
            }
            String owner = RadarPowerBind.identityOf(controller.getLevel(), controller);
            BIND_OWNERS.computeIfAbsent(action,
                    key -> java.util.concurrent.ConcurrentHashMap.newKeySet())
                    .add(owner + "@" + controller.getBlockPos().toShortString());
        } catch (Throwable ignored) {
            // 褰掑睘琛ㄥ彧鏄垽鎹?
        }
    }

    private static final java.util.Map<Object, Long> READ_AT =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static final java.util.Map<Object, Long> DUMP_AT =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** {@code esm: act dump owner=… action=… configured=… normal=… }（每 60 秒一次，最多 60 行）。 */
    private static void dumpRawBindings() {
        try {
            java.util.List<StabilizerControllerBlockEntity> loaded =
                    ControllerTracker.loadedControllers();
            if (loaded.isEmpty()) {
                return;
            }
            Level level = loaded.get(0).getLevel();
            if (level == null) {
                return;
            }
            long now = level.getGameTime();
            Long last = DUMP_AT.get("dump");
            if (last != null && now - last < 1200L) {
                return;
            }
            DUMP_AT.put("dump", now);
            RadarPowerBind.dump(level,
                    line -> FireControlCompat.LOGGER.info("esm: act dump {}", line));
            // 反向索引：每个键被哪个动作的哪个槽占用（抓键冲突判据）。
            java.util.Map<String, String> keymap = new java.util.TreeMap<>();
            for (com.qkdream.firecontrolcompat.esm.BindAction action
                    : com.qkdream.firecontrolcompat.esm.BindAction.values()) {
                for (StabilizerControllerBlockEntity controller
                        : ControllerTracker.loadedControllers()) {
                    RadarPowerBind.Input input = RadarPowerBind.mirrored(controller, action);
                    if (input == null) {
                        continue;
                    }
                    if (!input.normalKey().isEmpty()) {
                        keymap.put(input.normalKey(), action.id() + ":normal");
                    }
                    if (!input.advancedKey().isEmpty()) {
                        keymap.put(input.advancedKey(), action.id() + ":advanced");
                    }
                    if (!input.wirelessKey().isEmpty()) {
                        keymap.put(input.wirelessKey(), action.id() + ":wireless");
                    }
                }
            }
            if (!keymap.isEmpty()) {
                FireControlCompat.LOGGER.info("esm: keymap dump {}", keymap);
            }
        } catch (Throwable ignored) {
            // 转储失败不影响求值
        }
    }

    private static void logBindMap() {
        for (com.qkdream.firecontrolcompat.esm.BindAction action : ACTIONS) {
            try {
                java.util.Set<String> owners = BIND_OWNERS.get(action);
                String text = owners == null || owners.isEmpty()
                        ? "[none]" : "[" + String.join(", ", new java.util.TreeSet<>(owners)) + "]";
                long gameTick = 1L;
                try {
                    java.util.List<StabilizerControllerBlockEntity> loaded =
                            ControllerTracker.loadedControllers();
                    if (!loaded.isEmpty() && loaded.get(0).getLevel() != null) {
                        gameTick = loaded.get(0).getLevel().getGameTime();
                    }
                } catch (Throwable ignored) {
                    gameTick = 1L;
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
                // 涓€涓姩浣滃け璐ヤ笉褰卞搷鍏跺畠鍔ㄤ綔
            }
        }
    }

    /** 娓呯┖褰掑睘琛紙鏈嶅姟鍣ㄥ仠姝㈡椂锛夈€?*/
    static void clearBindOwners() {
        BIND_OWNERS.clear();
        BIND_MAP_SIG.clear();
        BIND_MAP_AT.clear();
    }

    /** 鍗曞彴璁＄畻鏈虹殑鍗曚釜鍔ㄤ綔锛氱粦瀹氱紦瀛?鈫?浼氳瘽 鈫?棰戠偣 鈫?涓夐€氶亾銆?*/
    private static void tickAction(StabilizerControllerBlockEntity controller, Level level,
            Map<com.qkdream.firecontrolcompat.esm.BindAction, Session> sessions,
            com.qkdream.firecontrolcompat.esm.BindAction action, long now, long version) {
        Session session = sessions.get(action);
        RadarPowerBind.Input input;
        if (session != null && session.inputVersion == version
                && now - session.inputAt < BINDING_CACHE_TICKS) {
            // 缁戝畾娌″彉锛氫竴娆?SavedData 鏌ユ壘閮界渷鎺夈€?
            input = session.input;
        } else {
            input = RadarPowerBind.of(level, controller, action);
        }
        // 閫氶亾鐭╅樀锛堟瘡涓姩浣?60 绉掍竴琛岋紝鎴栫粦瀹氬彉鍖栫珛鍒讳竴琛岋級锛氫簲涓€氶亾鍚勮嚜 ok/missing銆?
        // 鏀惧湪"娌＄粦灏?return"涔嬪墠 鈥斺€?涓€鏉￠兘娌＄粦鏃朵篃瑕佽兘鐪嬭"鍏?missing"銆?
        logChannelMatrix(controller, level, action, input, now);
        // 读侧 action id 对照（每台每动作 60 秒一行）：读的是哪个枚举、配没配上。
        try {
            Object readKey = "read:" + controller.getBlockPos().asLong() + ":" + action.id();
            Long lastRead = READ_AT.get(readKey);
            if (lastRead == null || now - lastRead >= 1200L) {
                READ_AT.put(readKey, now);
                FireControlCompat.LOGGER.info(
                        "esm: act read controller={} action={} name={} configured={}",
                        posOf(controller), action.id(), action.name(), input.configured());
            }
        } catch (Throwable ignored) {
            // 一行判据不影响求值
        }
        // 褰掑睘琛ㄤ笌涓婇潰鍚屼竴浠?input锛堣Е鍙戠敤鐨勫氨鏄畠锛夛紝bind-map 鍙槸鎶婅繖浠戒簨瀹炴眹鎬绘墦鍗般€?
        recordBinding(controller, action, input);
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
     * 鎶婃帴鏀跺櫒鍘嬪埌鎿嶄綔鎵嬬粦鐨勯偅瀵归鐐逛笂锛岀粦鐨勪笢瑗夸竴鍙樺氨閲嶆寕銆?
     *
     * <p>鎺ユ敹鍣ㄦ湰韬槸 {@code SonarSelectWireless}锛氬畠灏辨槸涓€涓?{@code IRedstoneLinkable}锛?
     * 棰戠偣瀵瑰拰涓婂崌娌胯涔変笌鐏帶瀛﹁嚜宸辩殑鎺ユ敹鍣ㄥ畬鍏ㄤ竴鏍凤紝鍙槸鍥炶皟鎹㈡垚浜?鎷ㄩ浄杈惧紑鍏?銆?
     * 涓ゆ潯鍔ㄤ綔鍚勬寕鍚勭殑鎺ユ敹鍣紝鎵€浠ュ畠浠彲浠ョ粦鍚屼竴瀵归鐐逛篃鍙互缁戜笉鍚岀殑锛屼簰涓嶅奖鍝嶃€?/p>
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
     * 涓夋潯閬ユ帶閫氶亾鍚勭湅涓€閬嶏紝鎸変笅閭ｄ竴涓嬫嫧寮€鍏炽€?
     *
     * <p>鍙<b>鐪熺殑缁戜簡閿?/b>鐨勯€氶亾锛氫竴鍙板彧缁戜簡鏃犵嚎绾㈢煶鐨勮绠楁満涓嶈姣?tick 鍘婚棶涓変釜缁堢锛?
     * 鑰屼竴涓敭閮芥病缁戞椂杩欓噷涓€娆″閮ㄨ皟鐢ㄩ兘涓嶅彂銆傝繖鏄?姣?tick 鍏ㄩ噺閬嶅巻"鏈€渚垮疁涔熸渶瀹夊叏鐨勬敹娉?鈥斺€?
     * 閲囨牱鐜囦笉鍙橈紙杞荤偣涓嶄細婕忥級锛屽皯鎺夌殑鍏ㄦ槸娌＄敤鐨勬煡璇€?/p>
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
     * 閭ｄ釜閿幇鍦ㄦ寜鐫€娌℃湁锛岃娉曞拰璁＄畻鏈鸿嚜宸辩殑鍔ㄤ綔涓€鏍凤細杩欎竴绫婚仴鎺у櫒瑕佹湁涓€涓?绔嬬潃鐨?缁堢锛?
     * 閿涔堢敱閭ｄ釜缁堢鎶ヤ笂鏉ワ紝瑕佷箞鐢卞紑鐫€瀹冪殑瀹㈡埛绔鎸変笅銆?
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
            // 鈶?鎿嶄綔鎵嬬湡鐨勬寜鐫€杩欎釜閿紙瀹㈡埛绔瘡 tick 鎶ヤ笂鏉ョ殑涓ゅ鍚嶅瓧锛夈€備笉渚濊禆閬ユ帶浼氳瘽銆?
            try {
                matchVia = com.qkdream.firecontrolcompat.esm.EsmHoldState
                        .pressedViaOperator(controller, type, key);
            } catch (Throwable ignored) {
                matchVia = null;
            }
            pressed = matchVia != null;
            // 鈶?涓婃父閭ｄ袱鏉¤€佽矾锛氱粓绔俊鍙?/ 閬ユ帶浼氳瘽閲岀殑瀹㈡埛绔寜鍘嬨€?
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
            // 鐢靛钩鍔ㄤ綔锛氭寜浣忓嵆寮€銆佹澗鎵嬪嵆鍏筹紙涓嶆槸涓婂崌娌匡級銆?
            if (pressed) {
                com.qkdream.firecontrolcompat.esm.EsmBarrage.hold(operatorOf(controller, type), via);
            } else if (wasPressed) {
                com.qkdream.firecontrolcompat.esm.EsmBarrage.release(operatorOf(controller, type));
            }
        } else if (pressed && !wasPressed) {
            LAST_MATCH.put(controller.getBlockPos().asLong() + ":" + action.id(),
                    "key=" + key + " via=" + matchVia + " pressed=" + pressed);
            trigger(controller, type, via, action, key, matchVia);
        }
        return pressed;
    }

    /**
     * 鍒ゆ嵁锛?0 tick 涓€琛?姣忕被锛夛細{@code esm: act probe action=鈥?type=鈥?boundKey=鈥?pressedKeys=[鈥 matched=鈥銆?
     *
     * <p>鎶?妲介噷瀛樼殑閿悕"涓?瀹㈡埛绔姤涓婃潵鐨勯敭鍚?鎽嗗湪鍚屼竴琛?鈥斺€?鍏ㄩ敭鐩橀偅涓€妲藉瓨鐨勬槸 {@code key_82}
     * 杩欑鍘熷閿爜鍚嶏紝鑰岀嚎鎺ф櫘閫氬瓨鐨勬槸 {@code keyUp} 杩欑閿綅鍚嶏紝涓よ€呬笉鍙兘鐩哥瓑锛岃繖涓€琛屼竴鐪肩湅鍑恒€?/p>
     */
    private static final Map<Object, Long> PROBE_AT = new java.util.concurrent.ConcurrentHashMap<>();

    /** 触发那一刻真正用的键/通道（probe 与 dispatch 同源的证据）。 */
    private static final java.util.Map<String, String> LAST_MATCH =
            new java.util.concurrent.ConcurrentHashMap<>();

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
            // 60 tick 涓€琛?姣忕被锛氭帰閽堝彧鐢ㄤ簬纭"涓ゅ閿悕鏄惁鐩哥瓑"锛屽埆鎶婂畠鍙樻垚鏂扮殑鏃ュ織婧愩€?
            if (last != null && now - last < 60L) {
                return;
            }
            PROBE_AT.put(id, now);
            // 鍏堝洖绛?鎿嶄綔鎵嬫槸璋併€佷笁绾у悇杩斿洖浠€涔?锛堜笉闇€瑕佹寜閿級鈥斺€?杩欎竴琛屼笌 lookup 琛屽繀椤昏兘瀵逛笂銆?
            com.qkdream.firecontrolcompat.esm.EsmHoldState.OwnerTrace trace =
                    com.qkdream.firecontrolcompat.esm.EsmHoldState.traceOwner(controller, type);
            FireControlCompat.LOGGER.info(
                    "esm: owner controller={} type={} session={} seat={} near={} chosen={}",
                    posOf(controller), type, trace.session(), trace.seat(), trace.near(),
                    trace.chosen());
            // 鍐嶇湅"鎿嶄綔鎵嬬幇鍦ㄦ寜鐫€浠€涔?涓?璋佺湡鐨勬寜鐫€杩欎釜閿?锛堜袱鑰呭彲鑳戒笉鏄悓涓€涓汉锛夈€?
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
            // 与 dispatch 同源：触发那一刻真正用的键/通道（由 trigger 调用点写入）。
            String trigger = LAST_MATCH.get(controller.getBlockPos().asLong() + ":" + action.id());
            // 与 dispatch 同源：按"控制器 + 键"反向查谁按着（触发用的就是这条数据）。
            try {
                for (net.minecraft.server.level.ServerPlayer presser
                        : com.qkdream.firecontrolcompat.esm.EsmHoldState.pressersOf(controller, key)) {
                    com.qkdream.firecontrolcompat.esm.EsmHoldState.Snapshot mine =
                            com.qkdream.firecontrolcompat.esm.EsmHoldState.snapshot(presser);
                    pressedKeys.addAll(mine.pressed());
                    pressedKeys.addAll(mine.raw());
                }
            } catch (Throwable ignored) {
                // 反向查失败就只显示快照
            }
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
            if (trigger != null) {
                FireControlCompat.LOGGER.info("esm: act probe-trigger action={} {}", action.id(),
                        trigger);
            }
        } catch (Throwable ignored) {
            // 涓€琛屽垽鎹笉褰卞搷瑙﹀彂
        }
    }

    /** 鏃犵嚎绾㈢煶鏀跺埌涓€涓剦鍐诧紙棰戠偣缁戝畾鐨勬槸鍝竴涓姩浣滐紝灏辫Е鍙戝摢涓€涓級銆?*/
    private static void onWireless(StabilizerControllerBlockEntity controller,
            com.qkdream.firecontrolcompat.esm.BindAction action) {
        // 涓婂崌娌垮垽鎹細SonarSelectWireless 鍙湪 0鈫?0 閭ｄ竴涓嬪洖璋冿紝鎵€浠ヨ繖閲屽氨鏄?閫氱數娌?銆?
        probeRedstone(controller, action);
        if (action != null && action.level()) {
            com.qkdream.firecontrolcompat.esm.EsmBarrage.hold(operatorOf(controller, null), VIA_WIRELESS);
            return;
        }
        trigger(controller, null, VIA_WIRELESS, action, "", "redstone");
    }

    /**
     * 绾㈢煶閫氶亾鐨勬帰閽堬細{@code esm: act probe action=鈥?type=WIRELESS channel=redstone key=鈥?signal=<0|1> edge=1}銆?
     *
     * <p>鍙湪涓婂崌娌挎墦涓€琛岋紙涓€娆￠€氱數涓€琛岋紝涓嶄細鍒峰睆锛夈€倇@code key} 鏄繖瀵归鐐圭墿鍝佺殑鍚嶅瓧锛?
     * {@code signal} 鏄帴绾跨姝ゅ埢鏀跺埌鐨勫己搴︺€?/p>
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
            // 涓€琛屽垽鎹笉褰卞搷瑙﹀彂
        }
    }

    /**
     * 杈撳叆閫氶亾鐭╅樀锛堟瘡涓姩浣滄瘡 60 绉掍竴琛岋紝鎴栫粦瀹氬彉鍖栨椂绔嬪埢涓€琛岋級锛?
     * {@code esm: act channel action=鈥?channels=[keyNormal=鈥? keyAdvanced=鈥? keyWireless=鈥? redstoneA=鈥? redstoneB=鈥}銆?
     *
     * <p>缂哄摢鏉￠€氶亾涓€鐪煎彲瑙侊紝涓嶅繀閫愪釜璇曘€?/p>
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
            // 杩欏彴鎺у埗鍣ㄤ笂杩欎釜鍔ㄤ綔涓€鏉￠€氶亾閮芥病缁?鈬?涓嶆墦锛堝惁鍒欎細缁?娌＄粦瀹?鐨勬満鍣ㄦ墦涓€琛屽叏 missing锛?
            // 鐜板満灏辨槸琚?-1298 閭ｅ彴璇鐨勶級銆傜湡鏈夌粦瀹氱殑浼氬湪 bind-map 閲屽垪鍑烘潵銆?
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
            // 涓€琛屽垽鎹笉褰卞搷瑙﹀彂
        }
    }

    private static final java.util.Map<Object, String> MATRIX_SIG =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** 閫氶亾鏄?鏈?杩樻槸"娌℃湁"锛坽@code -} 鏄┖鍊肩害瀹氾級銆?*/
    private static String state(String value) {
        return value == null || value.isBlank() || "-".equals(value) ? "missing" : "ok";
    }

    /**
     * 涓€娆¤竟娌胯Е鍙戯細鍏堢畻浜猴紙椹卞姩杩欏彴璁＄畻鏈虹殑浜猴紝娌″氨閫€鍥炲潗甯笂鐨勪汉锛夛紝鍐嶆寜鍔ㄤ綔鍒嗗彂銆?
     *
     * <p>{@code RADAR_POWER} 璧扮殑杩樻槸 {@link RadarPower#toggle}锛屾墍浠ラ浄杈惧紑鍏崇殑琛屼负涓?1.80 涓€鑷达紱
     * 鍙﹀鍥涙潯 ESM 鍔ㄤ綔鍒嗗埆钀藉埌 {@code EsmJamming} / {@code EsmBarrage}銆?/p>
     */
    private static void trigger(StabilizerControllerBlockEntity controller,
            RemoteControllerCompat.Type type, String via,
            com.qkdream.firecontrolcompat.esm.BindAction action, String key, String matchVia) {
        try {
            ServerPlayer operator = operatorOf(controller, type);
            com.qkdream.firecontrolcompat.esm.BindAction wanted = action == null
                    ? com.qkdream.firecontrolcompat.esm.BindAction.RADAR_POWER : action;
            // 鏂瑰悜鍊掕繃鏉ワ細鍏堝湪鎸夐敭璁板綍閲岃浜猴紙瀹㈡埛绔姤浜?UUID锛屼笉蹇呴潬璺濈鐚滐級锛屽啀鎸夎繖涓汉鎵句粬
            // 姝ｅ湪鎿嶄綔鐨勯偅鍙版帶鍒跺櫒銆傚彧鏈夌孩鐭抽€氶亾锛堟病鏈?璋佹寜鐨?锛夋墠閫€鍥?鎺у埗鍣?鈫?鎵句汉"銆?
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
                    // 璁や笉鍑烘潵灏辩敤鍘熸潵鐨勬搷浣滄墜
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
            // 鎵ц閾鹃€愭鍒ゆ嵁锛歮atch=true 涔嬪悗姣忎竴姝ラ兘鐣欎竴琛岋紝寮傚父涓嶅啀琚潤榛樺悶鎺夈€?
            exec(controller, wanted, "dispatch", true, matchVia == null ? "none" : matchVia);
            switch (wanted) {
                case RADAR_POWER -> {
                    // 绮剧‘鍗曟挱锛氬悓涓€涓敭琚鍙板叡鐢ㄦ椂锛坰hared-key>1锛夊彧鎷ㄥ叾涓敮涓€涓€鍙帮紝
                    // 鍏朵綑杩?others銆傛寫娉曡 RadarPowerTrigger锛堝厛鐪嬭皝鍦ㄦ搷浣滐紝鍐嶆寜涓栫晫涓績鏈€杩戯級銆?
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
                    // 鍒ゆ嵁锛氫负浠€涔堣繖娆″共鎵拌兘/涓嶈兘璧锋晥锛屼竴鐪肩湅鍑哄師鍥狅紙鎿嶄綔鎵?鍚婅埍/闆疯揪/閿悕鏉ユ簮锛夈€?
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
                            && com.qkdream.firecontrolcompat.esm.EsmBarrage
                                    .toggle(operator, via, controller == null ? null : controller.getBlockPos());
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
            // 鎵ц閾惧紓甯镐笉鍐嶉潤榛橈細鐣欎竴琛岋紝甯︿笂鍔ㄤ綔銆佷綅缃笌寮傚父绫诲瀷銆?
            exec(controller, action == null
                    ? com.qkdream.firecontrolcompat.esm.BindAction.RADAR_POWER : action,
                    "exception", false, failure.getClass().getSimpleName());
        }
    }

    /**
     * 鎵ц閾鹃€愭鍒ゆ嵁锛歿@code esm: act exec action=鈥?controller=鈥?step=<dispatch|reason|apply|exception> result=<bool> reason=<鈥?}銆?
     *
     * <p>"match=true 涔嬪悗浠€涔堥兘娌℃湁"灏辨槸鍥犱负涔嬪墠 switch 閲岀殑寮傚父琚?{@code catch (Throwable ignored)}
     * 鍚炴帀浜嗭紝鑰?{@code RADAR_POWER} 鐨勬垚鍔熻鍙堟墦鍦?{@code radar-power: trigger} 涓娿€傜幇鍦ㄦ瘡涓€姝ラ兘鏈夎銆?/p>
     */
    private static void exec(StabilizerControllerBlockEntity controller,
            com.qkdream.firecontrolcompat.esm.BindAction action, String step, boolean result,
            String reason) {
        try {
            FireControlCompat.LOGGER.info("esm: act exec action={} controller={} step={} result={} reason={}",
                    action == null ? "-" : action.id(), posOf(controller), step, result,
                    reason == null || reason.isBlank() ? "-" : reason);
        } catch (Throwable ignored) {
            // 涓€琛屽垽鎹笉褰卞搷鎵ц
        }
    }

    /**
     * 杩欎竴娆″共鎵板姩浣滀负浠€涔堣兘/涓嶈兘鐢熸晥锛堝垽鎹?{@code esm: act 鈥?reason=鈥 灏辨槸瀹冿級銆?
     *
     * <p>椤哄簭鍒绘剰杩欐牱鎺掞細娌′汉鎿嶄綔 鈫?闆疯揪鍏崇潃 鈫?娌″悐鑸?鈫?鍙互銆備笁涓師鍥犱簰涓嶉噸鍙狅紝鐜╁鎸変竴娆?
     * 灏辫兘瀵圭収鏃ュ織鐭ラ亾缂哄摢涓€鏍枫€?/p>
     *
     * @param needsJammer 杩欐潯鍔ㄤ綔瑕佷笉瑕佸悐鑸憋紙娆洪獥瑕侊紝鍏ㄥ睆闃诲涓嶈锛?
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
                // 闆疯揪鍏崇潃锛氭暣鏉＄數瀛愭垬闈欓粯锛堥獙鏀剁 2 鏉★級銆?
                return "radar-off";
            }
        } catch (Throwable ignored) {
            // 璇讳笉鍑烘潵灏辨寜"闆疯揪寮€鐫€"缁х画鍒?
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

    /** 鏃ュ織鐢ㄧ殑浣嶇疆涓层€?*/
    private static String posOf(StabilizerControllerBlockEntity controller) {
        return controller == null ? "-" : controller.getBlockPos().toShortString();
    }

    /**
     * 鐜╁ 鈫?浠栨鍦ㄦ搷浣滅殑閭ｅ彴鎺у埗鍣ㄣ€?
     *
     * <p>椤哄簭鐓т笂娓革細閬ユ帶浼氳瘽锛坽@link RemoteControlTracker#findInputController}锛夆啋 搴у腑
     * 锛坽@code ControllerTracker.findForVehicle}锛屼笌 {@code SonarLock.operatorOf} 鍚屼竴鍒ゆ嵁锛夆啋
     * 浠栬窡鍓?16 鏍煎唴鏈€杩戠殑涓€鍙般€?/p>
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
            // 璇曞骇甯?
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
            // 璇曟渶杩?
        }
        StabilizerControllerBlockEntity near = nearestController(player, 16.0D);
        return near == null ? new OwnerRef(player, "none", null) : new OwnerRef(player, "near", near);
    }

    /** 鐜╁璺熷墠 {@code radius} 鏍煎唴鏈€杩戠殑宸插姞杞芥帶鍒跺櫒銆?*/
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

    /** 璁＄畻鏈鸿窡鍓?{@code radius} 鏍煎唴鏈€杩戠殑鐜╁锛堢孩鐭抽€氶亾鐨勬搷浣滄墜鍏滃簳锛夈€?*/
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

    /** 鎸夐敭鐨勪汉鍏堢畻锛氶┍鍔ㄩ偅鍙拌绠楁満鐨勪汉鎵嶆槸鎸変笅鍘荤殑浜猴紱娌℃湁灏遍€€鍥炲潗鍦ㄥ畠鎿嶄綔甯笂鐨勪汉銆?*/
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
                // 绾㈢煶閫氶亾娌℃湁"璋佹寜鐨?锛氶€€鍒拌绠楁満璺熷墠 16 鏍煎唴鏈€杩戠殑鐜╁锛屽惁鍒?ESM 鍔ㄤ綔浼氬洜涓?
                // 娌℃湁鎿嶄綔鎵嬭€屾暣鏉¤鎷掞紙reason=no-operator锛夈€傚湴闈㈤浄杈惧紑鍏冲厑璁稿杩欎竴涓厹搴曘€?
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

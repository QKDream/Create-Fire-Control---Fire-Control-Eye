package com.qkdream.firecontrolcompat;



import com.qkdream.firecontrolcompat.compat.cbcbigcannon.CbcBigCannonCompat;

import com.qkdream.firecontrolcompat.compat.cbcmodernwarfare.CbcModernWarfareCompat;

import com.qkdream.firecontrolcompat.compat.yuushya.YuushyaBigCannonCompat;

import com.qkdream.firecontrolcompat.crate.AmmoCrateRegistry;

import com.qkdream.firecontrolcompat.deco.DecoRegistry;

import com.qkdream.firecontrolcompat.sonar.SonarBlocks;

import com.qkdream.firecontrolcompat.underwater.AcousticTorpedoes;
import com.qkdream.firecontrolcompat.underwater.TorpedoDecoy;
import com.qkdream.firecontrolcompat.underwater.WireGuidedTorpedoes;

import com.qkdream.firecontrolcompat.network.TorpedoSettingsPayload;

import com.qkdream.firecontrolcompat.network.ContactTypePayload;
import com.qkdream.firecontrolcompat.network.StrikePointPayload;
import com.qkdream.firecontrolcompat.network.OpticalBlockLockPayload;

import com.qkdream.firecontrolcompat.network.GunBallisticsPayload;

import com.qkdream.firecontrolcompat.network.LeadSettingsPayload;

import com.qkdream.firecontrolcompat.network.LeadSettingsSyncPayload;

import com.qkdream.firecontrolcompat.network.ControllerLeadPayload;

import com.qkdream.firecontrolcompat.network.ControllerLeadSyncPayload;

import com.qkdream.firecontrolcompat.network.LaserCodePayload;
import com.qkdream.firecontrolcompat.network.RadarNamePayload;

import com.qkdream.firecontrolcompat.network.RadarNameSyncPayload;

import com.qkdream.firecontrolcompat.network.SonarSessionPayload;

import com.qkdream.firecontrolcompat.network.SonarSelectBindPayload;

import com.qkdream.firecontrolcompat.network.SonarSettingsPayload;

import com.qkdream.firecontrolcompat.network.SonarSettingsSyncPayload;

import com.qkdream.firecontrolcompat.network.SpyglassMarkClientPayload;

import com.qkdream.firecontrolcompat.network.YuushyaCannonTypePayload;

import com.qkdream.firecontrolcompat.network.SpyglassMarkPayload;

import com.qkdream.firecontrolcompat.network.RadarThreatLabelPayload;

import com.qkdream.firecontrolcompat.network.MissileTrackPayload;

import com.qkdream.firecontrolcompat.network.SeekerHudPayload;

import org.slf4j.LoggerFactory;

import net.neoforged.bus.api.IEventBus;

import net.neoforged.fml.ModContainer;

import net.neoforged.fml.ModList;

import net.neoforged.fml.common.Mod;

import net.neoforged.fml.event.config.ModConfigEvent;

import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

import net.neoforged.fml.loading.FMLEnvironment;

import net.neoforged.neoforge.common.ModConfigSpec;

import org.slf4j.Logger;



@Mod("firecontrolcompat")

public final class FireControlCompat {

    /**
     * Starts the start-up cost probe as early as this mod can observe anything.

     * The static initialiser runs before FML constructs this class, so
     * {@code StartupProbe}'s {@code nanoTime} reference is taken at the first moment the mod
     * is touched - what every later phase is measured against.
     */
    static {

        StartupProbe.begin();

    }



    public static final String MOD_ID = "firecontrolcompat";

    public static final Logger LOGGER = LoggerFactory.getLogger("firecontrolcompat");

    /** 调试日志总开关：{@code -Dfirecontrolcompat.debugLogs=true} 打开。 */
    public static final boolean DEBUG_LOGS = Boolean.getBoolean("firecontrolcompat.debugLogs");

    /** 调试日志出口：开关关掉时静默（结果性日志不要走这里）。 */
    public static void debugLog(String format, Object... args) {
        if (DEBUG_LOGS) {
            LOGGER.info(format, args);
        }
    }




    public FireControlCompat(IEventBus modEventBus, ModContainer container) {

        // Startup probe: the whole constructor is timed, and the missile registry call inside it
        // is timed again on its own so the two numbers can be read apart.
        long probeConstructor = StartupProbe.tick();
        // The blueprint exporter is CLIENT ONLY and is no longer constructed here.
        //
        // It was moved to `client/BlueprintClientSetup` and `client/BlueprintClientEvents` - two
        // @EventBusSubscriber(value = Dist.CLIENT) classes - because this constructor runs on a
        // dedicated server too, and the exporter's own constant pool names the client's Screen
        // (through BlueprintExportScreen) and Minecraft. Linking it there produced, in a player's
        // own dedicated-server test:
        //   Attempted to load class net/minecraft/client/gui/screens/Screen for invalid dist
        //   DEDICATED_SERVER
        // FML checks the annotated dist against the scanned mod-file data before it ever loads
        // those two classes, so the server path does not name them at all.
        //
        // Verified statically: `javap -p -c com.qkdream.firecontrolcompat.FireControlCompat`
        // contains no `net/minecraft/client/` and no `blueprint/` reference.


        ShaolibBridge.resolve();

        if (isModLoaded("shaolib") && isModLoaded("taov_weapons")) {

            CbcAutocannonPayloads.markerType();

        }

        FireControlLeadSettings.register(container);

        long probeRegistry = StartupProbe.tick();

        BeamMissileRegistry.register(modEventBus);

        StartupProbe.stage("registry", probeRegistry);

        NevaLauncher.register(modEventBus);

        CbcBigCannonCompat.register(modEventBus);

        if (isModLoaded("cbcmodernwarfare")) {

            CbcModernWarfareCompat.register(modEventBus);

        }

        AmmoCrateRegistry.register(modEventBus);
        StrikeTerminalRegistry.register(modEventBus);
        SonicPulse.register(modEventBus);

        SonarBlocks.register(modEventBus);

        // 数据链：吊舱 + 天线（方块 / BE / 物品，进本模组自己的创造栏）。
        com.qkdream.firecontrolcompat.datalink.DatalinkBlocks.register(modEventBus);

        // 数据链状态与共享接触（S2C：HUD 的 DATALINK 行与共享接触虚线框）。
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.DatalinkSyncPayload::register);

        // 数据链频段界面（C2S：界面里选 1..8）。
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.DatalinkFreqPayload::register);

        // 数据链频段界面（S2C：请客户端打开界面）。
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.DatalinkOpenPayload::register);

        // ESM 状态（S2C：HUD 那一行）。
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.EsmStatusPayload::register);
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.EsmBindRefreshPayload::register);

        // 动作维度的绑定写入（设置页「电子战」区与 /firecontrolcompat bind 共用）。
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.EsmBindPayload::register);

        // 动作维度的绑定回显（设置页「电子战」区照它画）。
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.EsmBindSyncPayload::register);

        // ECM 自己的四槽绑定页：C2S 提交/索要回显 + S2C 打开页面并带回候选表。
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.EcmBindSetPayload::register);
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.EcmBindSyncPayload::register);

        // ECM 触发源的服务端求值结果（S2C：只发给那台计算机的操作者，驱动 HUD 状态位）。
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.EcmSignalPayload::register);

        // 客户端每 tick 报一次"我现在按着哪些信号键"（C2S）：坐着按键也能触发 ECM / 干扰。
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.EcmHoldPayload::register);

        // 已关辐射源坐标（S2C）：客户端 RWR 表按来源再过滤一次（HUD 与告警音共用同一份）。
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.RwrFilterPayload::register);

        // 电子干扰吊舱那一行（C2S 循环/清空 + S2C 回显）。
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.PodSlotPayload::register);
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.PodSlotRequestPayload::register);
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.PodBindListPayload::register);
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.PodBindActionPayload::register);

        // 右上角「数据链节点」候选列表（S2C，只含我们的节点；面板开着也画）。
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.DatalinkCandidatePayload::register);



        AcousticTorpedoes.register(modEventBus);
        WireGuidedTorpedoes.register(modEventBus);

        TorpedoDecoy.register(modEventBus);

        DecoRegistry.register(modEventBus);

        YuushyaBigCannonCompat.register(modEventBus);

        SilencerSupport.register(modEventBus);

        modEventBus.addListener(this::commonSetup);

        modEventBus.addListener((ModConfigEvent.Loading event) -> this.configRead(event));

        modEventBus.addListener((ModConfigEvent.Reloading event) -> this.configRead(event));

        modEventBus.addListener(ContactTypePayload::register);
        modEventBus.addListener(StrikePointPayload::register);

        modEventBus.addListener(LeadSettingsPayload::register);

        modEventBus.addListener(LeadSettingsSyncPayload::register);

        modEventBus.addListener(GunBallisticsPayload::register);

        modEventBus.addListener(MissileTrackPayload::register);

        modEventBus.addListener(OpticalBlockLockPayload::register);

        modEventBus.addListener(SeekerHudPayload::register);

        modEventBus.addListener(RadarNamePayload::register);
        modEventBus.addListener(LaserCodePayload::register);

        modEventBus.addListener(RadarNameSyncPayload::register);

        modEventBus.addListener(ControllerLeadPayload::register);

        modEventBus.addListener(ControllerLeadSyncPayload::register);

        // Beam riding launch mode: horizontal (along the rail) or vertical (kick
        // the round out of the tube and turn it over). Kept per computer, so the
        // client asks for it when the screen opens and writes it back on save.
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.BeamLaunchModePayload::register);

        modEventBus.addListener(com.qkdream.firecontrolcompat.network.BeamLaunchModeSyncPayload::register);

        modEventBus.addListener(RadarThreatLabelPayload::register);

        modEventBus.addListener(SpyglassMarkPayload::register);

        modEventBus.addListener(SpyglassMarkClientPayload::register);

        modEventBus.addListener(SonarSettingsPayload::register);

        modEventBus.addListener(SonarSettingsSyncPayload::register);

        modEventBus.addListener(SonarSessionPayload::register);

        modEventBus.addListener(SonarSelectBindPayload::register);

        modEventBus.addListener(TorpedoSettingsPayload::register);

        modEventBus.addListener(YuushyaCannonTypePayload::register);

        // 雷达开关：绑定（C2S，设置页里按计算机绑四条输入通道）与回显（S2C，给设置页和 HUD）。
        // 注册写在这里而不是各自主类上的 @EventBusSubscriber，跟上面三十来个包的写法保持一致，
        // 一个包里只有一条注册路径，不会重复注册同一个 TYPE。
        modEventBus.addListener(com.qkdream.firecontrolcompat.network.RadarPowerBindPayload::register);

        modEventBus.addListener(com.qkdream.firecontrolcompat.network.RadarPowerBindSyncPayload::register);

        modEventBus.addListener(com.qkdream.firecontrolcompat.network.RadarPowerSyncPayload::register);

        StartupProbe.stage("constructor", probeConstructor);

    }



    /**

     * Restores the lead settings the fire control computer stored last time, so

     * a launch mode or a proximity range picked there survives a restart.

     */

    private void configRead(ModConfigEvent event) {

        if (event.getConfig().getSpec() instanceof ModConfigSpec spec

                && FireControlLeadSettings.owns(spec)) {

            FireControlLeadSettings.loadFromConfig();

        }

    }



    private void commonSetup(FMLCommonSetupEvent event) {

        long probeSetup = StartupProbe.tick();

        // Startup probe: load (never initialise) the utility classes whose static initialisers
        // are timed, so the JVM side of class info is on the same log as the rest.
        StartupProbe.classInfo();

        // Which terrain engine the radar screen would use, decided once here. The switch is off by
        // default and a screen that is off never reaches an engine, so without this line a report
        // cannot tell "upstream is absent, the ray fallback is in use" from "nothing ran at all".
        OcclusionSwitch.reportEngine();

        if (isModLoaded("taov_core")) {

            MianbaoWeaponHud.registerSources();

            CbcAmmoRackHud.registerSources();

        }

        if (isModLoaded("cbcmodernwarfare")) {

            CbcModernWarfareCompat.registerProjectileHandlers();

        }

        CbcBigCannonCompat.registerProjectileHandlers();

        CbcBigCannonCompat.initialize();

        AcousticTorpedoes.registerProjectileHandlers();

        AcousticTorpedoes.initialize();

        WireGuidedTorpedoes.registerProjectileHandlers();

        WireGuidedTorpedoes.initialize();

        // Taken out together with the rest of the pod chain when the config says so:

        // this path writes aim origins and view points on a gunner's behalf.

        PodLinkSwitch.reportSeatViewPort();
        if (PodLinkSwitch.seatViewPortEnabled()) {

            SynaxisSeatViewPortCompat.register();

        }

        if (isModLoaded(YuushyaBigCannonCompat.YUUSHYA)) {

            YuushyaBigCannonCompat.initialize();

        }

        // The blueprint tool is an optional neighbour, and the sonar set only borrows one hook from
        // it: the reference that lets a copied set find its computer again. Without the tool the set
        // still rebuilds its binding from the offset it saves, so this is never required - and a
        // tool whose API moved must not stop the mod from starting.
        if (isModLoaded("sable_schematic_api")) {

            try {

                com.qkdream.firecontrolcompat.sonar.SonarBlueprintCompat.register();

            } catch (Throwable failure) {

                LOGGER.warn("sonar binding: the blueprint mapper could not be registered: {}",
                        failure.toString());

            }

        }

        StartupProbe.stage("setup", probeSetup);

        // Which tracking range each of our entity types really got, read off the registry once:
        // the "invisible beyond visual range" report has twice been about these numbers, and a
        // build cannot show them. One line per type, on both sides.
        try {
            BeamMissileRegistry.logTracking();
        } catch (Throwable ignored) {
            // a diagnostic line is never worth a failed start-up
        }
        // 火箭炮绑定这一族功能的总开关状态：一行、两端各一次，日志里直接可确认。
        try {
            RocketMounts.logFeature();
        } catch (Throwable ignored) {
            // 同上
        }
        // silo 可发射弹药的注册表：重弹是第一条注册项。后续新增弹种以后在这里再加一行
        // （或在自己初始化里调同一个 SiloVehicles.register(...)）。
        // 必须在这里注册而不是静态块：DeferredHolder#get() 要等注册表冻结之后才合法。
        try {
            SiloVehicles.register(new HeavyMissileVehicle(
                    BeamMissileRegistry.HEAVY_AIR_DEFENSE_MISSILE.get()));
            // 后续新增弹种：第二条注册项（顺序 = 注册顺序；两个 present() 读不同的键，互不遮蔽）。
            SiloVehicles.logRegistered();
        } catch (Throwable failure) {
            LOGGER.info("silo vehicles: registration failed {}", String.valueOf(failure));
        }

        // On a client the probe's end is client set-up (that is where the renderer and item icon
        // registrations have all happened); a dedicated server has no such stage, so the summary
        // goes out here instead. Only the first call reports.
        if (!FMLEnvironment.dist.isClient()) {

            StartupProbe.finish();

        }

    }



    /** True when the given mod is present. Safe to call during mod construction. */

    public static boolean isModLoaded(String modId) {

        try {

            return ModList.get().isLoaded(modId);

        } catch (Throwable ignored) {

            return false;

        }

    }

}





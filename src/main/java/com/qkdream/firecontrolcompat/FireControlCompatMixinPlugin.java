package com.qkdream.firecontrolcompat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforgespi.language.IModFileInfo;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Applies the optional-mod mixins only while their mod is installed.
 *
 * <p>Mixin resolves every member reference of a handler while it is attached,
 * so a handler that calls into another mod (for example
 * {@code GunBlockEntity#setPlantFireActive}) aborts mod loading when that mod
 * is missing. Gating those mixins here keeps the game loading with TAOV
 * weapons, CBCMS or vestalihy absent.</p>
 */
public final class FireControlCompatMixinPlugin implements IMixinConfigPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("firecontrolcompat");

    /**
     * Set {@code mixins=off} in {@code config/firecontrolcompat-pod.txt} to load
     * this mod with none of its mixins applied at all.
     *
     * <p>It exists to place a fault that only shows with this mod present: with
     * the mixins gone the mod still loads and its own items stay, but every hook
     * it puts into fire control, 面包学 or a client renderer is missing, so one
     * restart says whether the fault lives in that layer at all.</p>
     */
    private static final boolean MIXINS_ENABLED = readMixinsEnabled();

    /**
     * Mixins switched off by name, from {@code mixinsOff=Name,Name} in the config.
     *
     * <p>Narrower than the master switch and steadier than quartering: when one
     * hook is suspected, it can be taken out on its own and put back in a restart,
     * without touching the other hundred.</p>
     */
    private static final java.util.Set<String> MIXINS_OFF = readMixinsOff();

    private static java.util.Set<String> readMixinsOff() {
        java.util.Set<String> off = new java.util.HashSet<>();
        try {
            java.nio.file.Path path = java.nio.file.Path.of("config/firecontrolcompat-pod.txt");
            if (!java.nio.file.Files.isRegularFile(path)) {
                return off;
            }
            for (String line : java.nio.file.Files.readAllLines(path, java.nio.charset.StandardCharsets.UTF_8)) {
                String text = line.trim().replace(" ", "");
                if (!text.toLowerCase().startsWith("mixinsoff")) {
                    continue;
                }
                int equals = text.indexOf('=');
                if (equals < 0) {
                    continue;
                }
                for (String part : text.substring(equals + 1).split(",")) {
                    String name = part.trim();
                    int dot = name.lastIndexOf('.');
                    if (dot >= 0) {
                        name = name.substring(dot + 1);
                    }
                    if (!name.isEmpty()) {
                        off.add(name);
                    }
                }
                LOGGER.info("[firecontrolcompat] mixins switched off by name: {}", off);
            }
            return off;
        } catch (Exception failure) {
            LOGGER.info("[firecontrolcompat] mixinsOff unreadable: {}", failure.toString());
            return off;
        }
    }



    /**
     * Which quarters of this mod's mixins may be applied, as a list, so the mixin
     * layer can be halved repeatedly without a rebuild.
     *
     * <p>{@code mixinQuarters=1,2} applies only the mixins whose name falls in the
     * first two quarters, {@code mixinQuarters=3,4} the other two, and so on down
     * to a single name. Absent or empty means every mixin is applied as usual.</p>
     */
    private static final java.util.Set<Integer> MIXIN_QUARTERS = readQuarters();

    private static java.util.Set<Integer> readQuarters() {
        java.util.Set<Integer> quarters = new java.util.HashSet<>();
        try {
            java.nio.file.Path path = java.nio.file.Path.of("config/firecontrolcompat-pod.txt");
            if (!java.nio.file.Files.isRegularFile(path)) {
                return quarters;
            }
            for (String line : java.nio.file.Files.readAllLines(path, java.nio.charset.StandardCharsets.UTF_8)) {
                String text = line.trim().toLowerCase().replace(" ", "");
                if (!text.startsWith("mixinquarters")) {
                    continue;
                }
                int equals = text.indexOf('=');
                if (equals < 0) {
                    continue;
                }
                for (String part : text.substring(equals + 1).split(",")) {
                    try {
                        int value = Integer.parseInt(part.trim());
                        if (value >= 1 && value <= 4) {
                            quarters.add(value);
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
                LOGGER.info("[firecontrolcompat] mixin quarters in use: {}", quarters);
            }
            return quarters;
        } catch (Exception failure) {
            LOGGER.info("[firecontrolcompat] mixin quarters unreadable, using all: {}", failure.toString());
            return quarters;
        }
    }

    /** The quarter a mixin belongs to: 1..4, steady for a given name. */
    private static int quarterOf(String mixinClassName) {
        String name = mixinClassName == null ? "" : mixinClassName;
        int dot = name.lastIndexOf('.');
        if (dot >= 0) {
            name = name.substring(dot + 1);
        }
        return Math.floorMod(name.hashCode(), 4) + 1;
    }

    private static boolean readMixinsEnabled() {
        try {
            java.nio.file.Path path = java.nio.file.Path.of("config/firecontrolcompat-pod.txt");
            if (!java.nio.file.Files.isRegularFile(path)) {
                return true;
            }
            for (String line : java.nio.file.Files.readAllLines(path, java.nio.charset.StandardCharsets.UTF_8)) {
                String text = line.trim().toLowerCase().replace(" ", "");
                if (text.startsWith("mixins")) {
                    boolean off = text.endsWith("off") || text.endsWith("false") || text.endsWith("=0");
                    LOGGER.info("[firecontrolcompat] mixin master switch: {}", off ? "OFF" : "on");
                    return !off;
                }
            }
            return true;
        } catch (Exception failure) {
            LOGGER.info("[firecontrolcompat] mixin master switch unreadable, leaving it on: {}", failure.toString());
            return true;
        }
    }


    private static final String TAOV_WEAPONS = "taov_weapons";
    private static final String TAOV_CORE = "taov_core";
    private static final String CBCMORESHELLS = "cbcmoreshells";
    private static final String VESTALIHY = "vestalihy";
    private static final String MIANBAO = "mianbaos_modernwarfare";
    private static final String TERMINAL_BALLISTICS = "cbc_terminal_ballistics";
    private static final String YUUSHYA = "yuushya_modelling";

    private static final String TAOV_WEAPONS_PROBE = "com.verr1.taov.weapons.content.gun.GunBlockEntity";
    private static final String TAOV_CORE_PROBE = "com.verr1.taov.core.weaponhud.WeaponHudBinding";
    private static final String CBCMORESHELLS_PROBE = "com.cainiao1053.cbcmoreshells.blocks.ammo_rack.AmmoRackBlock";
    private static final String VESTALIHY_PROBE = "com.vestalihy.entity.TubusEntity";
    private static final String MIANBAO_PROBE = "net.mcreator.myfirstmod.block.CaissonBlock";
    private static final String TERMINAL_BALLISTICS_PROBE = "com.cbc_terminal_ballistics.CBCTerminalBallistics";
    private static final String YUUSHYA_PROBE = "com.yuushya.modelling.blockentity.showblock.ShowBlockEntity";

    private static final Set<String> TAOV_WEAPONS_MIXINS = Set.of(
            "TaovCbcAmmoMappingMixin",
            "TaovGunInventoryValidationMixin",
            "TaovGunBindingMixin",
            "TaovGunCannonMountMixin",
            "TaovGunBallisticsMixin",
            "HellfireBindingMixin",
            "HellfireAirDefenseCompatMixin");

    private static final Set<String> TAOV_CORE_MIXINS = Set.of(
            "WeaponHudBindingPersistMixin");

    private static final Set<String> CBCMORESHELLS_MIXINS = Set.of(
            "CbcAmmoRackLinkerUseMixin",
            "CbcmsTorpedoSonicMixin",
            "CbcmsTorpedoTubeFireMixin");

    private static final Set<String> VESTALIHY_MIXINS = Set.of(
            "VestalihyLauncherMixin",
            "VestalihyMalytkaLauncherMixin",
            "VestalihyMalytkaRoundMixin",
            "VestalihyMissileCompatMixin",
            "VestalihyGuidanceMixin",
            "VestalihyMissileSonicMixin",
            "PhotoreceiverBindMixin",
            "InvarMComputerGuidanceMixin");

    /**
     * A vanilla client class is not on a dedicated server at all, so these may
     * only be attached where there is a frame being drawn.
     */
    private static final Set<String> CLIENT_ONLY_MIXINS = Set.of(
            "GuidedMunitionRenderMixin",
            // EntityRenderDispatcher does not exist on a dedicated server, so the capture's
            // per-entity scope may only be attached where there is a frame being drawn.
            "CaptureScopeEntityMixin",
            // Same reason, plus the capture's second door: BlockEntityRenderDispatcher and
            // MultiBufferSource are client classes. Both are gated here rather than moved between
            // the config's lists, so a dedicated server skips them instead of failing to resolve a
            // class that does not exist there.
            "CaptureBlockEntityMixin",
            "CaptureBufferSourceMixin",
            "RwrCallsignHudMixin",
            "RwrCallsignMixin");

    /** The modelling blocks only exist with the modelling mod. */
    private static final Set<String> YUUSHYA_MIXINS = Set.of(
            "BlockEntityTypeCreateMixin",
            "YuushyaShowBlockScreenMixin",
            "MountedBigCannonMuzzleMixin");

    /** The spall hooks only make sense while the terminal ballistics mod is installed. */
    private static final Set<String> TERMINAL_BALLISTICS_MIXINS = Set.of(
            "CtbSpallClassifierMixin",
            "CtbSpallFragmentCapMixin");

    /** These only have a target while 面包学 is installed. */
    private static final Set<String> MIANBAO_MIXINS = Set.of(
            "CaissonAmmoMixin",
            "MianbaoGrenadeDecoyLoadMixin",
            "MianbaoGrenadeDecoyFireMixin",
            "MianbaoMissileSonicMixin",
            "MianbaoVisualTorpedoTubeLoadMixin",
            "MianbaoVisualTorpedoGuidanceMixin",
            "AirdroppedTorpedoRackLoadMixin",
            "AirdroppedTorpedoRackFireMixin",
            "MianbaoCruiseRackAircraftCompatMixin",
            "MianbaoCruiseRackSpeedMixin",
            "MianbaoBombRackAircraftCompatMixin",
            // 中型火箭炮的装填入口（MediumrocketpodreloadProcedure）是面包学的类，absent 就没有目标
            "MediumRocketDepthChargeLoadMixin",
            // 中型火箭炮的**开火**入口。交接点名的是 Medium_rockets_launcher_fireProcedure，
            // 但整包常量池扫描证明那个 procedure 在 2.7.0 里没有任何调用方（死代码）；活着的是
            // MediumrocketpodgoProcedure（MediumrocketslauncherBlock#neighborChanged 调它），
            // 它的物品闸只认面包学自己的两种 rockets，这条分支让槽 0 的深弹打出去。
            "MediumRocketDepthChargeFireMixin",
            // The aircraft-side anti-tank release: 面包学's air-release anti-tank rack (the two
            // "反坦克导弹发射器" blocks 火控学 does not know as ground launchers) is made bindable
            // as an aircraft rack here, and the release itself is the pack's own go procedure.
            "MianbaoAtgmRackAircraftCompatMixin",
            "AtgmAirRackFireMixin",
            // The anti-radiation round is retired: 火控学 ships its own in the next version, so
            // nothing of this mod loads, names or releases that rail any more. The three hooks that
            // did it (AntiRadiationMissileMixin, AntiRadiationRackLoadMixin,
            // AntiRadiationRackAircraftCompatMixin) and the airborne infrared round's loader
            // (AircraftIrFreeFireMixin) are gone from the source tree as well as from this list.
            "GuidedMunitionTrackingMixin");

    /**
     * The EMP blackout hooks one generated procedure class per active protection
     * family.
     *
     * <p>This one is gated on the mod alone, never on the target class: a class
     * probe here cannot see the mod's classes - {@code Class.forName} runs on
     * the mixin plugin's own loader, which does not hold them - so probing
     * answered "absent" for every target and quietly switched the whole
     * blackout off. A procedure that a later 面包学 update renames now only
     * drops its own target with the usual "target was not found" warning.</p>
     */
    private static final String APS_BLACKOUT_MIXIN = "MianbaoApsWorkMixin";

    /**
     * The vibration hooks follow whatever mod owns the machine they listen to.
     *
     * <p>They gate on the <em>mod id</em>, never on the target class. A class
     * probe loads the class together with every supertype it has, and all five
     * of these machines are block entities, so probing one of them loads
     * {@code net.minecraft.world.level.block.entity.BlockEntity}; any mixin
     * prepared after that point whose target is a block entity - here
     * {@code WeaponHudBindingPersistMixin} - then aborts the whole game with
     * {@code MixinTargetAlreadyLoadedException}. Reading the mod list loads
     * nothing.</p>
     */
    private static final Map<String, String> SONIC_MIXIN_MODS = Map.of(
            "CbcCannonFireSonicMixin", "createbigcannons",
            "ShaolibProjectileSpawnSonicMixin", "shaolib",
            "DieselEngineSonicMixin", "createdieselgenerators",
            "GearworkRunningGearMixin", "gearwork",
            "SteamEngineSonicMixin", "create",
            "TracksRunningGearMixin", "tracks");

    private static final String FIRE_CONTROL = "create_fire_control";

    /**
     * Hooks that only have a target (and only resolvable types) while fire control is installed.
     *
     * <p>{@code RocketHeadAimProbeMixin} imports {@code StabilizerControllerBlockEntity} and
     * {@code BindingSlot} directly, so without fire control it cannot be loaded at all — the gate is
     * what keeps the rest of the mod loading.</p>
     */
    private static final Set<String> FIRE_CONTROL_CONTROLLER_MIXINS = Set.of(
            "RocketHeadAimProbeMixin",
            "RocketHeadAimFallbackMixin",
            // 客户端窄分支：目标类 ClientAimState 也是火控学的类，缺席就没有目标
            "ClientHeadAimFallbackMixin",
            // 火控学的"虚拟开火信号"与"火箭巢开火"两个入口
            "CannonMountVirtualFireDepthChargeMixin",
            "RocketPodFireDepthChargeMixin",
            "RocketHeDepthChargeMixin",
            // silo 延迟发射：两个 class 都是面包学的，absent 就没有目标
            "SiloHatchAmmoMixin",
            // 数据链节点的扳手绑定入口（报告 ⑤）。它 import 了 StabilizerBindingHandler，
            // 火控学缺席时混入层解析不了 ⇒ 跟着火控学的存在一起开关。
            // 注意：这条**不**占用上游任何 BindingSlot（不用 FORWARD_INDICATOR），
            // 只是在 HEAD 处把"右键数据链节点"这一下接过来，见 DatalinkBinding。
            "DatalinkBindingHandlerMixin",
            // 连接显示器的发导弹入口探针（只读）：显示器最终调到
            // MianbaoAirDefenseCompat.fireOne(Level, BindingRef)，而我们已经挂钩了那个两参重载，
            // 所以"打不出去"只可能是显示器在调用之前自己返回。这条探针把前置条件打出来。
            "DisplayMissileFireProbeMixin");

    /** 0.8 asks {@code WeaponType#displayName}; 0.7 had a private helper. */
    private static final Set<String> WEAPON_NAME_MODERN_MIXINS = Set.of(
            "AircraftWeaponNameDisplayMixin",
            "AircraftWeaponHudNameMixin");

    private static final Set<String> WEAPON_NAME_LEGACY_MIXINS = Set.of(
            "AircraftWeaponNameMixin");

    private Boolean taovWeaponsPresent;
    private Boolean taovCorePresent;
    private Boolean cbcmoreshellsPresent;
    private Boolean vestalihyPresent;
    private Boolean mianbaoPresent;
    private Boolean terminalBallisticsPresent;
    private Boolean yuushyaPresent;
    private Boolean fireControlEnumNames;

    @Override
    public void onLoad(String mixinPackage) {
        taovWeaponsPresent = modPresent(TAOV_WEAPONS, TAOV_WEAPONS_PROBE);
        taovCorePresent = modPresent(TAOV_CORE, TAOV_CORE_PROBE);
        cbcmoreshellsPresent = modPresent(CBCMORESHELLS, CBCMORESHELLS_PROBE);
        vestalihyPresent = modPresent(VESTALIHY, VESTALIHY_PROBE);
        mianbaoPresent = modPresent(MIANBAO, MIANBAO_PROBE);
        terminalBallisticsPresent = modPresent(TERMINAL_BALLISTICS, TERMINAL_BALLISTICS_PROBE);
        yuushyaPresent = modPresent(YUUSHYA, YUUSHYA_PROBE);
        LOGGER.info("[firecontrolcompat] mixin gate: taov_weapons={} taov_core={} cbcmoreshells={} vestalihy={} mianbao={} terminal_ballistics={} yuushya={} fire_control_enum_weapon_name={}",
                taovWeaponsPresent, taovCorePresent, cbcmoreshellsPresent, vestalihyPresent, mianbaoPresent, terminalBallisticsPresent, yuushyaPresent,
                fireControlNamesWeaponOnEnum());
    }

    /**
     * 上游成员存在性保护表：mixin 简单名 → {@code 类全名|kind:成员名}。
     *
     * <p>Mixin 解析 {@code @Invoker/@Accessor/@Shadow/@Redirect} 时找不到成员会抛
     * {@code InvalidAccessorException} 直接让游戏起不来（1.0.6 的 {@code aimTurretGroups} 就是这样）。
     * 这里在应用之前按名字检查一遍：缺了就跳过该 mixin，并打一行
     * {@code compat: upstream-missing api=<成员> version=<上游版本> disabled=<mixin>}。</p>
     */
    private static final Map<String, String[]> UPSTREAM_MEMBERS = buildUpstreamMembers();

    private static final Set<String> UPSTREAM_MISSING_WARNED =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static Map<String, String[]> buildUpstreamMembers() {
        String cdn = "com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity";
        String ctrl = "com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity";
        Map<String, String[]> map = new java.util.HashMap<>();
        map.put("ConnectedDisplayManualAimMixin", new String[] {
                cdn + "|field:manualAimPoint",
                cdn + "|method:returnBearingsToNeutral#0"});
        map.put("ConnectedDisplayScanMixin", new String[] {
                cdn + "|field:radarRange",
                cdn + "|field:radarVelocity",
                cdn + "|method:radarOrigin#0",
                cdn + "|method:updateTrackedContacts#4"});
        map.put("AutoDefenseGuidanceMixin", new String[] {
                "com.hooya.stabilizedturret.content.display.AutoDefenseMissileGuidance|method:findEntity#2"});
        map.put("FireControlTrailPathMixin", new String[] {
                "com.hooya.stabilizedturret.client.MissileLongRangeEffects|method:particle#1"});
        map.put("MaidFireControlAccessMixin", new String[] {
                ctrl + "|field:radarLockedSubLevelId",
                ctrl + "|method:applyAimDirection#0"});
        map.put("OpticalLockCompatMixin", new String[] {
                ctrl + "|field:lockedEntityId", ctrl + "|field:lockedSubLevelId",
                ctrl + "|field:lastAimSubLevelId", ctrl + "|field:lockAimOffset",
                ctrl + "|field:opticalLockAcquiredAt", ctrl + "|field:opticalSearchUntil",
                ctrl + "|field:hasAimTarget", ctrl + "|field:hasAimRay",
                ctrl + "|field:desiredWorldTarget", ctrl + "|field:lastAimRayOrigin",
                ctrl + "|field:lastAimRayDirection", ctrl + "|field:opticalSearchHalfTanX",
                ctrl + "|field:opticalSearchHalfTanY",
                ctrl + "|method:findLivingTargetOnAimRay#1", ctrl + "|method:getAimOrigin#0",
                ctrl + "|method:ownControlledSubLevelIds#0",
                ctrl + "|method:isTargetAtLeastPartlyVisible#5",
                ctrl + "|method:resetOpticalOcclusion#0", ctrl + "|method:hasInputConfigured#1",
                ctrl + "|method:findSeatedGunner#0"});
        map.put("RwrCallsignMixin", new String[] {
                "com.hooya.stabilizedturret.client.RadarHudRenderer|method:drawScaledCenteredString#7"});
        map.put("RwrCallsignHudMixin", new String[] {
                "com.hooya.stabilizedturret.client.RwrHud|method:drawContacts#4",
                "com.hooya.stabilizedturret.client.RwrHud|method:label#4",
                "com.hooya.stabilizedturret.client.ClientRadarState|method:getThreats#0"});
        return map;
    }

    private static boolean upstreamMembersPresent(String mixinName) {
        String[] required = UPSTREAM_MEMBERS.get(mixinName);
        if (required == null || required.length == 0) {
            return true;
        }
        for (String item : required) {
            int bar = item.indexOf('|');
            if (bar <= 0) {
                continue;
            }
            String className = item.substring(0, bar);
            String spec = item.substring(bar + 1);
            int colon = spec.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String kind = spec.substring(0, colon);
            String member = spec.substring(colon + 1);
            int arity = -1;
            int hash = member.indexOf('#');
            if (hash > 0) {
                try {
                    arity = Integer.parseInt(member.substring(hash + 1));
                } catch (NumberFormatException ignored) {
                    arity = -1;
                }
                member = member.substring(0, hash);
            }
            if (upstreamMemberExists(className, kind, member, arity)) {
                continue;
            }
            if (UPSTREAM_MISSING_WARNED.add(mixinName + ":" + member)) {
                String version = fireControlVersion();
                LOGGER.warn("compat: upstream-missing api={} version={} disabled={}",
                        member, version == null ? "unknown" : version, mixinName);
            }
            return false;
        }
        return true;
    }

    /**
     * 读 class 字节检查成员，<b>绝不加载目标类</b>。
     *
     * <p>Mixin 准备阶段（shouldApplyMixin）一旦用 {@code Class.forName} / {@code loadClass}
     * 触碰目标类，Mixin 会抛 {@code MixinTargetAlreadyLoadedException}（目标被提前加载）。所以这里
     * 只通过 ClassLoader 的 {@code getResourceAsStream} 读 {@code .class}，用 ASM 解析方法/字段名，
     * 递归父类/接口同样按资源字节读。</p>
     */
    private static boolean upstreamMemberExists(String className, String kind, String member,
            int arity) {
        try {
            ClassLoader loader = FireControlCompatMixinPlugin.class.getClassLoader();
            java.util.ArrayDeque<String> queue = new java.util.ArrayDeque<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            queue.add(className.replace('.', '/'));
            while (!queue.isEmpty()) {
                String internal = queue.poll();
                if (internal == null || !seen.add(internal)) {
                    continue;
                }
                ClassNode node = readClassNode(loader, internal);
                if (node == null) {
                    continue;
                }
                if ("field".equals(kind)) {
                    for (org.objectweb.asm.tree.FieldNode field : node.fields) {
                        if (field.name.equals(member)) {
                            return true;
                        }
                    }
                } else {
                    for (org.objectweb.asm.tree.MethodNode method : node.methods) {
                        if (!method.name.equals(member)) {
                            continue;
                        }
                        if (arity < 0 || org.objectweb.asm.Type.getArgumentTypes(method.desc).length == arity) {
                            return true;
                        }
                    }
                }
                if (node.superName != null) {
                    queue.add(node.superName);
                }
                if (node.interfaces != null) {
                    queue.addAll(node.interfaces);
                }
            }
        } catch (Throwable ignored) {
            // 读不到字节：按缺失处理
        }
        return false;
    }

    /** 只读资源字节（不触发类加载）。 */
    private static ClassNode readClassNode(ClassLoader loader, String internalName) {
        try (java.io.InputStream in = loader.getResourceAsStream(internalName + ".class")) {
            if (in == null) {
                return null;
            }
            ClassNode node = new ClassNode();
            new org.objectweb.asm.ClassReader(in).accept(node,
                    org.objectweb.asm.ClassReader.SKIP_CODE
                            | org.objectweb.asm.ClassReader.SKIP_DEBUG
                            | org.objectweb.asm.ClassReader.SKIP_FRAMES);
            return node;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (!MIXINS_ENABLED) {
            // Master switch: the mod loads, but not one of its mixins is applied.
            return false;
        }
        if (!MIXINS_OFF.isEmpty()) {
            String simple = mixinClassName == null ? "" : mixinClassName;
            int dot = simple.lastIndexOf('.');
            if (dot >= 0) {
                simple = simple.substring(dot + 1);
            }
            if (MIXINS_OFF.contains(simple)) {
                return false;
            }
        }
        if (!MIXIN_QUARTERS.isEmpty() && !MIXIN_QUARTERS.contains(quarterOf(mixinClassName))) {
            return false;
        }
        String name = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
        // 上游成员存在性保护：@Invoker/@Accessor/@Shadow 缺一个就跳过整个 mixin（不崩，只打一行 warn）。
        if (!upstreamMembersPresent(name)) {
            return false;
        }
        if (CLIENT_ONLY_MIXINS.contains(name)) {
            return clientSide();
        }
        if (TAOV_WEAPONS_MIXINS.contains(name)) {
            return taovWeapons();
        }
        if (TAOV_CORE_MIXINS.contains(name)) {
            return taovCore();
        }
        if (CBCMORESHELLS_MIXINS.contains(name)) {
            return cbcmoreshells();
        }
        if (VESTALIHY_MIXINS.contains(name)) {
            return vestalihy();
        }
        if (MIANBAO_MIXINS.contains(name)) {
            return mianbao();
        }
        if (FIRE_CONTROL_CONTROLLER_MIXINS.contains(name)) {
            return modLoaded(FIRE_CONTROL);
        }
        if (APS_BLACKOUT_MIXIN.equals(name)) {
            return mianbao();
        }
        String sonicMod = SONIC_MIXIN_MODS.get(name);
        if (sonicMod != null) {
            return modLoaded(sonicMod);
        }
        if (TERMINAL_BALLISTICS_MIXINS.contains(name)) {
            return terminalBallistics();
        }
        if (YUUSHYA_MIXINS.contains(name)) {
            return yuushya();
        }
        if (WEAPON_NAME_MODERN_MIXINS.contains(name)) {
            return modLoaded(FIRE_CONTROL) && fireControlNamesWeaponOnEnum();
        }
        if (WEAPON_NAME_LEGACY_MIXINS.contains(name)) {
            return modLoaded(FIRE_CONTROL) && !fireControlNamesWeaponOnEnum();
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        String name = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
        if (APS_BLACKOUT_MIXIN.equals(name)) {
            LOGGER.info("[firecontrolcompat] EMP blackout hooked into {}", targetClassName);
        } else if (SONIC_MIXIN_MODS.containsKey(name)) {
            LOGGER.info("[firecontrolcompat] vibration hook heard by {}", targetClassName);
        } else if (CAPTURE_MIXINS.contains(name)) {
            // Hard evidence that the capture's hook is inside the class, printed at class-load: this
            // is the line that was missing when a capture window recorded nothing and every guess
            // ("the hook is not applied" vs "nothing was drawn through it") fitted the same log.
            LOGGER.info("[firecontrolcompat] capture-hook: mixin applied mixin={} target={} methods={}",
                    name, targetClassName, targetClass.methods.size());
        }
    }

    /**
     * The three hooks that make the frame capture possible.
     *
     * <p>Their application is reported through {@code capture-hook: mixin applied} at class-load and
     * re-checked at arm time by {@code CaptureHooks} (reflection over the injected handler names), so
     * "the hook is not there" is a statement about the loaded classes and not about the config.</p>
     */
    private static final Set<String> CAPTURE_MIXINS = Set.of(
            "CaptureBufferSourceMixin",
            "CaptureScopeEntityMixin",
            "CaptureBlockEntityMixin");

    private static Boolean clientSide;

    /** Whether this is the client half of the game, where the frame is drawn. */
    private static boolean clientSide() {
        if (clientSide == null) {
            try {
                clientSide = FMLLoader.getDist().isClient();
            } catch (Throwable ignored) {
                clientSide = false;
            }
        }
        return clientSide;
    }

    private boolean taovWeapons() {
        if (taovWeaponsPresent == null) {
            taovWeaponsPresent = modPresent(TAOV_WEAPONS, TAOV_WEAPONS_PROBE);
        }
        return taovWeaponsPresent;
    }

    private boolean taovCore() {
        if (taovCorePresent == null) {
            taovCorePresent = modPresent(TAOV_CORE, TAOV_CORE_PROBE);
        }
        return taovCorePresent;
    }

    private boolean cbcmoreshells() {
        if (cbcmoreshellsPresent == null) {
            cbcmoreshellsPresent = modPresent(CBCMORESHELLS, CBCMORESHELLS_PROBE);
        }
        return cbcmoreshellsPresent;
    }

    private boolean vestalihy() {
        if (vestalihyPresent == null) {
            vestalihyPresent = modPresent(VESTALIHY, VESTALIHY_PROBE);
        }
        return vestalihyPresent;
    }

    private boolean terminalBallistics() {
        if (terminalBallisticsPresent == null) {
            terminalBallisticsPresent = modPresent(TERMINAL_BALLISTICS, TERMINAL_BALLISTICS_PROBE);
        }
        return terminalBallisticsPresent;
    }

    private boolean yuushya() {
        if (yuushyaPresent == null) {
            yuushyaPresent = modPresent(YUUSHYA, YUUSHYA_PROBE);
        }
        return yuushyaPresent;
    }

    private boolean mianbao() {
        if (mianbaoPresent == null) {
            mianbaoPresent = modPresent(MIANBAO, MIANBAO_PROBE);
        }
        return mianbaoPresent;
    }

    /**
     * Whether the installed fire control names an aircraft weapon through
     * {@code MianbaoAircraftCompat.WeaponType#displayName} instead of the
     * private {@code aircraftWeaponName} helper it used to carry.
     *
     * <p>0.8 moved the name onto the weapon type enum. The two rename hooks
     * inject into different members, and a redirect whose target is missing
     * aborts mod loading, so exactly one of them may be applied. An unreadable
     * version falls back to the newer shape, which is what this build is
     * compiled against.</p>
     */
    private boolean fireControlNamesWeaponOnEnum() {
        if (fireControlEnumNames == null) {
            String version = fireControlVersion();
            Matcher matcher = version == null ? null : Pattern.compile("(\\d+)\\.(\\d+)").matcher(version);
            if (matcher == null || !matcher.find()) {
                fireControlEnumNames = true;
            } else {
                fireControlEnumNames = Integer.parseInt(matcher.group(1)) > 0
                        || Integer.parseInt(matcher.group(2)) >= 8;
            }
        }
        return fireControlEnumNames;
    }

    /** The fire control version string, or null while it cannot be read. */
    private static String fireControlVersion() {
        try {
            LoadingModList loading = FMLLoader.getLoadingModList();
            if (loading != null) {
                IModFileInfo info = loading.getModFileById(FIRE_CONTROL);
                if (info != null) {
                    return info.versionString();
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * True while the named mod is in the loading list. Unlike a class probe
     * this loads nothing, so it can never pull a mixin target in early.
     */
    private static boolean modLoaded(String modId) {
        try {
            LoadingModList loading = FMLLoader.getLoadingModList();
            if (loading != null) {
                return loading.getModFileById(modId) != null;
            }
        } catch (Throwable ignored) {
        }
        try {
            return ModList.get().isLoaded(modId);
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** True while the named class is on the game's class path. Reads the resource only — loads nothing. */
    private static boolean classPresent(String className) {
        try {
            return FireControlCompatMixinPlugin.class.getClassLoader()
                    .getResource(className.replace('.', '/') + ".class") != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean modPresent(String modId, String probeClass) {
        try {
            LoadingModList loading = FMLLoader.getLoadingModList();
            if (loading != null) {
                return loading.getModFileById(modId) != null;
            }
        } catch (Throwable ignored) {
        }
        try {
            return ModList.get().isLoaded(modId);
        } catch (Throwable ignored) {
        }
        try {
            return FireControlCompatMixinPlugin.class.getClassLoader()
                    .getResource(probeClass.replace('.', '/') + ".class") != null;
        } catch (Throwable ignored) {
            return false;
        }
    }
}

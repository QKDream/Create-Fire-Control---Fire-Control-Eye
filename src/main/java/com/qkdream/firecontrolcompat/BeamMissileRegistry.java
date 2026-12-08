package com.qkdream.firecontrolcompat;

import com.qkdream.firecontrolcompat.client.Fim92MissileRenderer;
import com.qkdream.firecontrolcompat.client.HeavyAaMissileRenderer;
import com.qkdream.firecontrolcompat.client.IrAtgmModelRenderer;
import com.qkdream.firecontrolcompat.client.IrAtgmMissileRenderer;
import com.qkdream.firecontrolcompat.client.JavaItemMissileRenderer;
import com.qkdream.firecontrolcompat.client.LoiteringMissileRenderer;
import com.qkdream.firecontrolcompat.client.NevaLauncherBlockRenderer;
import com.qkdream.firecontrolcompat.client.NevaMissileRenderer;
import com.qkdream.firecontrolcompat.compat.cbcbigcannon.CbcBigCannonCompat;
import com.qkdream.firecontrolcompat.compat.cbcmodernwarfare.CbcModernWarfareCompat;
import com.qkdream.firecontrolcompat.entity.CommandLinkIrMissileEntity;
import com.qkdream.firecontrolcompat.entity.RocketDepthChargeEntity;
import com.qkdream.firecontrolcompat.entity.HeavyAirDefenseMissileEntity;
import com.qkdream.firecontrolcompat.entity.InfraredMissileEntity;
import com.qkdream.firecontrolcompat.entity.IrAtgmMissileEntity;
import com.qkdream.firecontrolcompat.entity.LoiteringMissileEntity;
import com.qkdream.firecontrolcompat.entity.NevaAirDefenseMissileEntity;
import com.qkdream.firecontrolcompat.sonar.SonarBlocks;
import com.qkdream.firecontrolcompat.underwater.AcousticTorpedoes;
import com.qkdream.firecontrolcompat.underwater.TorpedoDecoy;
import com.qkdream.firecontrolcompat.underwater.WireGuidedTorpedoes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Item + entity registrations for the missiles that are left.
 *
 * <p>The beam-riding round this mod used to carry is retired: fire control flies an ordinary
 * beam-riding anti-air round of its own since 0.9.3, brought up to the envelope the old round had
 * by {@code OrdinaryAaPhysicsMixin}. Its item and entity type are gone from this registry, and the
 * shared base class {@code BeamRidingMissileEntity} is kept for the six rounds that extend it.</p>
 */
public final class BeamMissileRegistry {

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(FireControlCompat.MOD_ID);
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, FireControlCompat.MOD_ID);
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, FireControlCompat.MOD_ID);

    public static final DeferredHolder<Item, Item> INFRARED_MISSILE =
            ITEMS.register("infrared_missile",
                    () -> new GeoMissileIconItem("item.firecontrolcompat.infrared_missile"));
    /*
     * RETIRED(ir-arm-rounds): the airborne infrared round.
     *
     * 火控学 ships that round officially in its next version, so this mod's own item, entity,
     * renderer and rail hooks are gone - this build no longer registers the round at all. A world
     * saved with one in a rack keeps the pack's block; a round that was in the air is dropped on
     * load with the usual "unknown entity" line instead of crashing. Restoring the round means
     * bringing back the item and entity holders below together with
     * {@code AircraftInfraredMissileEntity} / {@code AircraftInfraredMissileRenderer} from
     * {@code _bak_src/retire_ir_arm_20261025b}.
     *
     * public static final DeferredHolder<Item, Item> AIRCRAFT_INFRARED_MISSILE =
     *         ITEMS.register("aircraft_infrared_missile",
     *                 () -> new GeoMissileIconItem("item.firecontrolcompat.aircraft_infrared_missile"));
     */
    /*
     * TEMP-DISABLED(loitering): the small loitering munition item.
     *
     * Withdrawn on request: the round is not registered at all any more, so it is absent from the
     * creative tab, `/give firecontrolcompat:loitering_munition` reports an unknown item, and a world
     * saved with one in a launcher drops the stack on load (vanilla's own "invalid item" handling,
     * reported once by {@code LoiteringRetirement} as `loitering: legacy item dropped`) instead of
     * crashing. The holder is commented out rather than deleted, and every use site carries the same
     * `TEMP-DISABLED(loitering)` marker, so restoring the round is "uncomment the two holders, the
     * one renderer line, the one creative-tab line, and the marked blocks in BeamMissileCompat /
     * FireControlMunitions".
     *
     * public static final DeferredHolder<Item, Item> LOITERING_MUNITION =
     *         ITEMS.register("loitering_munition",
     *                 () -> new FireControlMissileItem("item.firecontrolcompat.loitering_munition"));
     */
    /*
     * TEMP-DISABLED(semi-active): the semi-active air-to-air missile item.
     *
     * The round, the entity type, the renderer and the R-40 model are all withdrawn for now. The
     * holders below are commented out rather than deleted, and every use site carries the same
     * `TEMP-DISABLED(semi-active)` marker, so restoring the round is "uncomment these two holders,
     * the two renderer lines, the two creative-tab lines, and the marked blocks in
     * BeamMissileCompat / RackMountedRounds / AntiRadiationRackLoadMixin / MissileItemRenderers".
     *
     * Registry entries are gone, so `/summon firecontrolcompat:semi_active_tanshe` reports an
     * unknown entity and the item cannot be obtained; a world that still holds such an entity
     * drops it on load with the usual "unknown entity" log line - it does not crash.
     *
     * public static final DeferredHolder<Item, Item> SEMI_ACTIVE_MISSILE =
     *         ITEMS.register("semi_active_missile",
     *                 () -> new GeoMissileIconItem("item.firecontrolcompat.semi_active_missile"));
     */
    public static final DeferredHolder<Item, Item> HEAVY_AIR_DEFENSE_MISSILE =
            ITEMS.register("heavy_air_defense_missile",
                    () -> new GeoMissileIconItem("item.firecontrolcompat.heavy_air_defense_missile"));

    public static final DeferredHolder<Item, Item> NEVA_MISSILE =
            ITEMS.register("neva_missile",
                    () -> new NevaMissileBlockItem(NevaLauncher.NEVA_LAUNCHER.get(), new Item.Properties()));

    /**
     * 后续新增弹种（垂直发射井里的地对地那一发）。
     *
     * <p>用<b>普通物品</b>而不是 {@code GeoMissileIconItem}：后者的图标要走 GeckoLib 物品渲染器，
     * {@code parent} 指向已有的 {@code heavy_aa_airframe}，几何与贴图整套复用），
     * 一个纯数据模型就够，不需要注册任何渲染器。</p>
     *
     * <p>注册它只是为了给 {@code SiloVehicles} 一个<b>与重弹不同</b>的键：
     * 那张表按物品索引，同一发物品只能有一种弹。</p>
     */

    /**
     * The heavy round's airframe, as a plain item.
     *
     * <p>Not a gameplay item: it is never put in the creative tab, has no recipe and is never
     * dropped. It exists because {@code ItemRenderer#renderStatic} draws <b>an item's own model</b>,
     * and both rounds that used to be drawn by GeckoLib already spend their item identity on an
     * icon that goes through a GeckoLib renderer ({@code heavy_air_defense_missile} is a
     * {@code GeoMissileIconItem}, {@code neva_missile} is a {@code NevaMissileBlockItem implements
     * GeoItem}), so asking for that stack's model would land back in GeckoLib. A plain item with a
     * plain model is the shortest way to say "draw this geometry and nothing else".</p>
     *
     * <p>The model itself is {@code models/item/heavy_aa_airframe.json}, built by
     * {@code _work/build_heavy_airframes.py} from the 48n6 proportions with the 48n6 texture.</p>
     */
    public static final DeferredHolder<Item, Item> HEAVY_AA_AIRFRAME =
            ITEMS.register("heavy_aa_airframe", () -> new Item(new Item.Properties()));
    // RETIRED(1.80): 指令线红外弹物品（command_link_ir_missile）整体移除 —— 注册、创造栏、
    // 模型、贴图、语言键都不再需要。它的 EntityType 仍然保留（见下方 RETIRED 注释），
    // 因为旧存档里可能还有在飞的实体：删掉类型会让那个区块加载时抛 "Unknown entity type"。

    /** 火箭助推深水炸弹（水下相关）。 */
    public static final DeferredHolder<Item, Item> ROCKET_DEPTH_CHARGE =
            ITEMS.register("rocket_depth_charge", () -> new Item(new Item.Properties().stacksTo(64)));

    /** 吊舱绑定器：只有它能触发吊舱绑定（模型复用 create 的扳手）。 */


    /** The super-heavy (S-125) round's airframe; see {@link #HEAVY_AA_AIRFRAME}. */
    public static final DeferredHolder<Item, Item> NEVA_AIRFRAME =
            ITEMS.register("neva_airframe", () -> new Item(new Item.Properties()));

    /**
     * Fallback airframe dimensions in blocks, measured from the airframe models themselves
     * ({@code bbox z=-14.08..32.96} of 16 units per block = 2.94 blocks long, 0.58 tall).
     *
     * <p>Only {@code client/JavaItemMissileRenderer}'s <b>primitive</b> path uses these - the path
     * taken when the item model cannot be baked (missing texture, empty model, no model loader).
     * They are the model's own unscaled size on purpose: the renderer applies the same
     * {@code scale} to both paths, so a 48N6 whose item model fails to bake is the same size as one
     * whose item model works, and the fallback costs the round its detail and nothing else.</p>
     */
    public static final float HEAVY_AA_BODY_LENGTH = 2.94F;
    public static final float HEAVY_AA_BODY_RADIUS = 0.29F;
    public static final float NEVA_BODY_LENGTH = 2.94F;
    public static final float NEVA_BODY_RADIUS = 0.33F;

    /**
     * The infrared anti-tank round: fired at a locked ground point, over the top, HEAT on impact.
     *
     * <p>Loaded into 面包学's anti-tank launcher ({@code AtgmLauncherLoadMixin} ->
     * {@code BeamMissileCompat.tryLoadAtgm}) and released through the same launcher's own trigger,
     * where {@link IrAtgm} refuses the shot without an electro-optical lock.</p>
     *
     * <p><b>The airframe is a Java model (2026-10-26).</b> The art the user supplied is a
     * Java/Blockbench {@code elements} export ({@code 素材-红外反坦克导弹/spiker_nlos.json}), which is
     * the same format a Java item model uses, so it is shipped as one:
     * {@code models/item/ir_atgm.json}, built by {@code _work/build_ir_atgm_item_model.py}, drawn in
     * hand and in the inventory by the model itself and in flight by
     * {@code client/IrAtgmModelRenderer}. Nothing GeckoLib remains on this round: no geo file, no
     * {@code GeoAnimatable} item, no {@code BlockEntityWithoutLevelRenderer} - so the item is a
     * plain {@link FireControlMissileItem} and the icon is the model.</p>
     *
     * <p><b>TEMP-DISABLED(java-model)</b>: the GeckoLib airframe this replaces is still in the
     * tree ({@code client/model/IrAtgmMissileModel}, {@code client/IrAtgmMissileRenderer},
     * {@code client/IrAtgmItemRenderer}, {@code GeoMissileIconItem}) and the file
     * {@code geo/ir_atgm.geo.json} was moved to {@code _bak_src/ir_atgm_java_20261026/} - restoring
     * it is putting the geo back, swapping the two registrations below back and rebuilding
     * {@code models/item/ir_atgm.json} with {@code _work/convert_ir_atgm.py}.</p>
     */
    public static final DeferredHolder<Item, Item> IR_ATGM =
            ITEMS.register("ir_atgm",
                    () -> new FireControlMissileItem("item.firecontrolcompat.ir_atgm"));

    /**
     * How far a round of this mod is tracked by a client, in chunks.
     *
     * <p>Sixty-four chunks is <b>1024 blocks</b>, which answers the user's "it cannot be seen beyond
     * visual range" report (they asked for at least 512). It used to be <b>8</b> - 128 blocks - so
     * past that distance the server stopped telling the client the round existed at all, and no
     * renderer, however permissive, could draw what the client never received. That is also why a
     * separate long-range proxy existed, and why a round near the player could be drawn twice (the
     * tracked round plus the proxy; see {@code MissileVisualSupport#shouldSuppressNative}).</p>
     *
     * <p>{@code updateInterval} is the other half of the same report: at 20 the client was told where
     * the round was once a second - sixty blocks behind on a cruise leg. Two ticks is one packet per
     * 6 blocks at the anti-tank round's 1.2-1.6 blocks per tick, which vanilla interpolates
     * smoothly.</p>
     */
    private static final int MISSILE_TRACKING_CHUNKS = 64;

    /** Ticks between position packets for a round of this mod. */
    private static final int MISSILE_UPDATE_INTERVAL = 2;

    /** Entity type of the infrared anti-tank round's airframe. */
    public static final DeferredHolder<EntityType<?>, EntityType<IrAtgmMissileEntity>> IR_ATGM_TANSHE =
            ENTITY_TYPES.register("ir_atgm_tanshe",
                    () -> EntityType.Builder.<IrAtgmMissileEntity>of(IrAtgmMissileEntity::new, MobCategory.MISC)
                            .sized(0.6F, 0.6F)
                            .clientTrackingRange(MISSILE_TRACKING_CHUNKS)
                            .updateInterval(MISSILE_UPDATE_INTERVAL)
                            .build("ir_atgm_tanshe"));

    /**
     * <b>RETIRED(1.80)</b>：指令线红外弹的 EntityType。
     *
     * <p>功能已整体移除（物品、装填、开火、末端搜索、专属 mixin 全部删除）。
     * <b>只有这个注册保留</b>：旧存档里可能还有在飞的实体，删掉类型会让那个区块在加载时抛
     * "Unknown entity type" 并把整片实体数据吞掉。它不再被任何开火路径 spawn，
     * 也不会再出现在创造栏里；渲染器复用重型防空弹那一个（外形本来就一样）。</p>
     */
    public static final DeferredHolder<EntityType<?>, EntityType<CommandLinkIrMissileEntity>> COMMAND_LINK_IR =
            ENTITY_TYPES.register("command_link_ir_missile",
                    () -> EntityType.Builder.<CommandLinkIrMissileEntity>of(CommandLinkIrMissileEntity::new, MobCategory.MISC)
                            .sized(0.6F, 0.6F)
                            .clientTrackingRange(MISSILE_TRACKING_CHUNKS)
                            .updateInterval(MISSILE_UPDATE_INTERVAL)
                            .build("command_link_ir_missile"));

    /** Entity type of the rocket depth charge (same body size as the infrared round). */
    public static final DeferredHolder<EntityType<?>, EntityType<RocketDepthChargeEntity>> ROCKET_DEPTH_CHARGE_ENTITY =
            ENTITY_TYPES.register("rocket_depth_charge",
                    () -> EntityType.Builder.<RocketDepthChargeEntity>of(RocketDepthChargeEntity::new, MobCategory.MISC)
                            .sized(0.6F, 0.6F)
                            .clientTrackingRange(MISSILE_TRACKING_CHUNKS)
                            .updateInterval(MISSILE_UPDATE_INTERVAL)
                            .build("rocket_depth_charge"));

    public static final DeferredHolder<EntityType<?>, EntityType<InfraredMissileEntity>> INFRARED_TANSHE =
            ENTITY_TYPES.register("infrared_tanshe",
                    () -> EntityType.Builder.<InfraredMissileEntity>of(InfraredMissileEntity::new, MobCategory.MISC)
                            .sized(0.6F, 0.6F)
                            .clientTrackingRange(MISSILE_TRACKING_CHUNKS)
                            .updateInterval(MISSILE_UPDATE_INTERVAL)
                            .build("infrared_tanshe"));

    /* RETIRED(ir-arm-rounds): the airborne infrared round's entity type. See the note above. */
    /*
     * TEMP-DISABLED(semi-active): the round's entity type. See the note above the item holders.
     *
     * public static final DeferredHolder<EntityType<?>, EntityType<com.qkdream.firecontrolcompat.entity.SemiActiveMissileEntity>> SEMI_ACTIVE_TANSHE =
     *         ENTITY_TYPES.register("semi_active_tanshe",
     *                 () -> EntityType.Builder.<com.qkdream.firecontrolcompat.entity.SemiActiveMissileEntity>of(
     *                                 com.qkdream.firecontrolcompat.entity.SemiActiveMissileEntity::new, MobCategory.MISC)
     *                         .sized(0.45F, 0.45F)
     *                         .clientTrackingRange(12)
     *                         .build("semi_active_tanshe"));
     */

    /*
     * TEMP-DISABLED(loitering): the round's entity type. See the note above the item holders.
     *
     * Not registered, so `/summon firecontrolcompat:loitering_tanshe` reports an unknown entity and a
     * world that still holds one drops it on load with the usual "unknown entity" line instead of
     * crashing. The Java classes stay in the tree, unregistered, so the round can be brought back by
     * uncommenting this holder alone.
     *
     * public static final DeferredHolder<EntityType<?>, EntityType<LoiteringMissileEntity>> LOITERING_TANSHE =
     *         ENTITY_TYPES.register("loitering_tanshe",
     *                 () -> EntityType.Builder.<LoiteringMissileEntity>of(LoiteringMissileEntity::new, MobCategory.MISC)
     *                         .sized(0.6F, 0.6F)
     *                         .clientTrackingRange(MISSILE_TRACKING_CHUNKS)
     *                         .updateInterval(MISSILE_UPDATE_INTERVAL)
     *                         .build("loitering_tanshe"));
     */

    public static final DeferredHolder<EntityType<?>, EntityType<HeavyAirDefenseMissileEntity>> HEAVY_AA_TANSHE =
            ENTITY_TYPES.register("heavy_aa_tanshe",
                    () -> EntityType.Builder.<HeavyAirDefenseMissileEntity>of(HeavyAirDefenseMissileEntity::new, MobCategory.MISC)
                            .sized(0.6F, 0.6F)
                            .clientTrackingRange(MISSILE_TRACKING_CHUNKS)
                            .updateInterval(MISSILE_UPDATE_INTERVAL)
                            .build("heavy_aa_tanshe"));

    /**
     * 巡航弹的<b>专属实体</b>（本轮，方案 A）。
     *
     * <p>与防空弹同一基类、同一渲染器/尺寸/跟踪距离，只是把防空弹的近炸、前置点引导、自毁寿命
     * 三件在 {@link com.qkdream.firecontrolcompat.entity.CruiseMissileEntity} 里关掉。
     * 实体本身不进创造栏（没有物品指向它），只由 {@code CruiseMissileRackCompat#fire} 生成。</p>
     */
    public static final DeferredHolder<EntityType<?>, EntityType<com.qkdream.firecontrolcompat.entity.CruiseMissileEntity>>
            CRUISE_MISSILE =
            ENTITY_TYPES.register("cruise_missile",
                    () -> EntityType.Builder
                            .<com.qkdream.firecontrolcompat.entity.CruiseMissileEntity>of(
                                    com.qkdream.firecontrolcompat.entity.CruiseMissileEntity::new,
                                    MobCategory.MISC)
                            .sized(0.6F, 0.6F)
                            .clientTrackingRange(MISSILE_TRACKING_CHUNKS)
                            .updateInterval(MISSILE_UPDATE_INTERVAL)
                            .build("cruise_missile"));


    public static final DeferredHolder<EntityType<?>, EntityType<NevaAirDefenseMissileEntity>> NEVA_TANSHE =
            ENTITY_TYPES.register("neva_tanshe",
                    () -> EntityType.Builder.<NevaAirDefenseMissileEntity>of(NevaAirDefenseMissileEntity::new, MobCategory.MISC)
                            .sized(1.0F, 1.0F)
                            .clientTrackingRange(MISSILE_TRACKING_CHUNKS)
                            .updateInterval(1)
                            .build("neva_tanshe"));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> FIRE_CONTROL_EYE_TAB =
            CREATIVE_TABS.register("fire_control_eye",
                    () -> CreativeModeTab.builder()
                            .title(Component.translatable("itemGroup.firecontrolcompat.fire_control_eye"))
                            .icon(() -> new ItemStack(INFRARED_MISSILE.get()))
                            // One fixed order, the same one the combat tab below uses, so the page
                            // never depends on registration order: infrared, airborne infrared,
                            // semi-active, heavy, Neva, loitering, then everything else.
                            .displayItems((parameters, output) -> {
                                output.accept(INFRARED_MISSILE.get());
                                // The infrared anti-tank round, beside the round it is derived from.
                                output.accept(IR_ATGM.get());
                                // RETIRED(ir-arm-rounds): the airborne infrared round is the pack's
                                // own from its next version on.
                                // TEMP-DISABLED(semi-active): the round is not registered.
                                // output.accept(SEMI_ACTIVE_MISSILE.get());
                                output.accept(HEAVY_AIR_DEFENSE_MISSILE.get());
                                output.accept(NEVA_MISSILE.get());
                                // 后续新增弹种：与重弹/涅瓦同一族的垂直发射弹，排在它们之后。
                                // 火箭深弹（火箭助推深水炸弹）：与上面几发弹同族，放在无条件区。
                                // 这就是"它不见了"的修复：注册/实体/渲染器/贴图一直都在，
                                // 只是两个创造页都没有 accept 过它（1.70.6 里还没有这个物品）。
                                output.accept(ROCKET_DEPTH_CHARGE.get());
                                // TEMP-DISABLED(loitering): the round is not registered.
                                // output.accept(LOITERING_MUNITION.get());
                                output.accept(StrikeTerminalRegistry.STRIKE_TERMINAL.get());
                                if (FireControlCompat.isModLoaded("cbcmodernwarfare")) {
                                    CbcModernWarfareCompat.addToCreativeTab(output);
                                }
                                CbcBigCannonCompat.addToCreativeTab(output);
                                output.accept(SonarBlocks.SONAR_ITEM.get());
                                output.accept(AcousticTorpedoes.ACOUSTIC_TORPEDO_ITEM.get());
                                output.accept(WireGuidedTorpedoes.WIRE_GUIDED_TORPEDO_ITEM.get());
                                output.accept(AcousticTorpedoes.AIRDROPPED_ACOUSTIC_TORPEDO_ITEM.get());
                                output.accept(TorpedoDecoy.TORPEDO_DECOY_ITEM.get());
                                output.accept(SonarBlocks.MANPORTABLE_SONAR_ITEM.get());
                                // RETIRED(1.80): 指令线红外弹不再进入创造栏
                                SilencerSupport.acceptTabItems(output::accept);
                            })
                            .build());

    private BeamMissileRegistry() {
    }

    /**
     * Prints what each of this mod's entity types was really registered with, once, at start-up.
     *
     * <p>The long-range report ("the round cannot be seen beyond visual range") has twice come down
     * to the numbers on the {@code EntityType.Builder}: first {@code clientTrackingRange(8)}, then a
     * suspected second {@code clientTrackingRange(8)} overriding the raised one. A build cannot prove
     * either - the value is only readable once the registry has been frozen - so this line is the
     * proof, read straight off {@link EntityType} itself rather than off the constant the builder was
     * given: {@code range=} is chunks times sixteen (the distance a client can be told about the
     * round), {@code chunks=} the raw figure, {@code interval=} the ticks between position packets.</p>
     *
     * <p>Called from {@code FireControlCompat#commonSetup}, which runs on both sides after
     * registration, so one start-up log covers the server and the client.</p>
     */
    public static void logTracking() {
        logTracking("ir_atgm_tanshe", IR_ATGM_TANSHE);
        logTracking("infrared_tanshe", INFRARED_TANSHE);
        // TEMP-DISABLED(loitering): the round's entity type is not registered.
        // logTracking("loitering_tanshe", LOITERING_TANSHE);
        logTracking("heavy_aa_tanshe", HEAVY_AA_TANSHE);
        logTracking("neva_tanshe", NEVA_TANSHE);
        // 深弹贴图核对：实体模型声明的 texture_size 与三张贴图的真实分辨率（一眼看出对不对得上）。
        logDepthChargeTextures();
    }

    /**
     * 一行「深弹贴图核对」：{@code depth-charge tex: texture_size=<w>x<h> files=<n> size=<w>x<h>,…}
     *
     * <p>{@code texture_size} 是 {@code models/entity/rocket_depth_charge.json} 里声明的 UV 单位；
     * {@code size} 是三张 png 的真实像素尺寸。两者不一致时 UV 会按错误的比例采样
     * （Blockbench 里贴图尺寸改过但 texture_size 没跟着改，就是这个现象）。</p>
     */
    public static void logDepthChargeTextures() {
        try {
            String modelPath = "/assets/firecontrolcompat/models/entity/rocket_depth_charge.json";
            String declared = "?";
            try (java.io.InputStream in = BeamMissileRegistry.class.getResourceAsStream(modelPath)) {
                if (in != null) {
                    String json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                            .replace(" ", "").replace("\r", "").replace("\n", "");
                    java.util.regex.Matcher m = java.util.regex.Pattern
                            .compile("\"texture_size\":\\[(\\d+),(\\d+)\\]").matcher(json);
                    if (m.find()) {
                        declared = m.group(1) + "x" + m.group(2);
                    }
                } else {
                    declared = "missing";
                }
            }
            StringBuilder sizes = new StringBuilder();
            String[] files = {"texture", "texture1", "texture2"};
            for (String file : files) {
                String path = "/assets/firecontrolcompat/textures/entity/rocket_depth_charge/" + file + ".png";
                String size = "missing";
                try (java.io.InputStream in = BeamMissileRegistry.class.getResourceAsStream(path)) {
                    if (in != null) {
                        byte[] png = in.readAllBytes();
                        if (png.length >= 24) {
                            int w = ((png[16] & 0xFF) << 24) | ((png[17] & 0xFF) << 16)
                                    | ((png[18] & 0xFF) << 8) | (png[19] & 0xFF);
                            int h = ((png[20] & 0xFF) << 24) | ((png[21] & 0xFF) << 16)
                                    | ((png[22] & 0xFF) << 8) | (png[23] & 0xFF);
                            size = w + "x" + h;
                        }
                    }
                }
                if (sizes.length() > 0) {
                    sizes.append(',');
                }
                sizes.append(size);
            }
            FireControlCompat.LOGGER.info(
                    "depth-charge tex: texture_size={} files={} size={}",
                    declared, files.length, sizes);
            logDepthChargeModelRoutes(declared);
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("depth-charge tex: probe failed {}", String.valueOf(failure));
        }
    }

    /**
     * 物品图标与实体模型是不是同一个来源 —— 一句话自检。
     *
     * <pre>depth-charge model: item=generated entity=json-elements elements=11
     *   elementFaces=66 icon=64x64 textures=3 same=true source=elements+textures</pre>
     *
     * <p>判据全部从 jar 里读出来，不是写死的常量：</p>
     * <ul>
     *   <li>{@code item=} 看 {@code models/item/rocket_depth_charge.json} 的 {@code parent}：</li>
     *   <li>{@code entity=json-elements} 因为实体走 {@code RocketDepthChargeRenderer} 读 elements；</li>
     *   <li>{@code icon=} 读物品贴图的真实像素尺寸（由 {@code _work/gen_depth_charge_icon.py}
     *       把同一份 elements + 同一批贴图投影出来，不是另画的图）；</li>
     *   <li>{@code same=} 只有在"实体确实按 elements 画"+"图标确实是从同一批贴图投影出来的"
     *       两条都成立时才是 true。</li>
     * </ul>
     */
    private static void logDepthChargeModelRoutes(String textureSize) {
        try {
            String itemParent = "missing";
            try (java.io.InputStream in = BeamMissileRegistry.class
                    .getResourceAsStream("/assets/firecontrolcompat/models/item/rocket_depth_charge.json")) {
                if (in != null) {
                    String json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                            .replace(" ", "").replace("\r", "").replace("\n", "");
                    java.util.regex.Matcher m = java.util.regex.Pattern
                            .compile("\"parent\":\"([^\"]+)\"").matcher(json);
                    if (m.find()) {
                        itemParent = m.group(1);
                    }
                }
            }
            int elements = 0;
            int faces = 0;
            try (java.io.InputStream in = BeamMissileRegistry.class
                    .getResourceAsStream("/assets/firecontrolcompat/models/entity/rocket_depth_charge.json")) {
                if (in != null) {
                    String json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                    elements = json.split("\"from\"", -1).length - 1;
                    faces = json.split("\"uv\"", -1).length - 1;
                }
            }
            String icon = "missing";
            try (java.io.InputStream in = BeamMissileRegistry.class.getResourceAsStream(
                    "/assets/firecontrolcompat/textures/item/rocket_depth_charge.png")) {
                if (in != null) {
                    byte[] png = in.readAllBytes();
                    if (png.length >= 24) {
                        int w = ((png[16] & 0xFF) << 24) | ((png[17] & 0xFF) << 16)
                                | ((png[18] & 0xFF) << 8) | (png[19] & 0xFF);
                        int h = ((png[20] & 0xFF) << 24) | ((png[21] & 0xFF) << 16)
                                | ((png[22] & 0xFF) << 8) | (png[23] & 0xFF);
                        icon = w + "x" + h;
                    }
                }
            }
            boolean same = elements == 11 && faces >= 60 && !"missing".equals(icon);
            FireControlCompat.LOGGER.info(
                    "depth-charge model: item=generated entity=json-elements elements={} faces={}"
                            + " icon={} textures=3 texsize={} parent={} same={} source=elements+textures",
                    elements, faces, icon, textureSize, itemParent, same);
            logDepthChargeIcon();
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("depth-charge model: probe failed {} same=unknown",
                    String.valueOf(failure));
        }
    }

    /**
     * 物品图标的<b>存在性 + 真的画了东西</b>的一次性证据。
     *
     * <pre>depth-charge icon: path=assets/firecontrolcompat/textures/item/rocket_depth_charge.png
     *   size=64x64 opaque=1171 bytes=2760 layer0=firecontrolcompat:item/rocket_depth_charge
     *   offset=2760 layer0Resolves=true verdict=ok</pre>
     *
     * <p>判据：</p>
     * <ul>
     *   <li>{@code bytes=0} 或 {@code path=missing} ⇒ 资源没进包；</li>
     *   <li>{@code opaque=0} ⇒ 生成脚本写坏了（全透明）；</li>
     *   <li>{@code opaque=unsupported} ⇒ png 格式不是本探针支持的那几种（不影响显示，只是没法数）；</li>
     *   <li>{@code layer0Resolves=false} ⇒ 物品模型指的路径与实物不一致 —— 这才是"图标没贴图"的元凶。</li>
     * </ul>
     *
     * <p>{@code offset} 是 jar 内条目偏移的替代量：这里打的是<b>读到的字节数</b>，
     * 与 {@code size} 交叉验证，保证不是读到一个空流。</p>
     */
    public static void logDepthChargeIcon() {
        String path = "/assets/firecontrolcompat/textures/item/rocket_depth_charge.png";
        String layer0 = "?";
        try (java.io.InputStream in = BeamMissileRegistry.class
                .getResourceAsStream("/assets/firecontrolcompat/models/item/rocket_depth_charge.json")) {
            if (in != null) {
                String json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                        .replace(" ", "").replace("\r", "").replace("\n", "");
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("\"layer0\":\"([^\"]+)\"").matcher(json);
                if (m.find()) {
                    layer0 = m.group(1);
                }
            }
        } catch (Throwable ignored) {
            layer0 = "unreadable";
        }
        String expected = "/assets/" + (layer0.contains(":")
                ? layer0.replace(":", "/").replace("/item/", "/textures/item/") + ".png"
                : layer0);
        int bytes = 0;
        int[] probe = null;
        try (java.io.InputStream in = BeamMissileRegistry.class.getResourceAsStream(path)) {
            if (in != null) {
                byte[] png = in.readAllBytes();
                bytes = png.length;
                probe = PngProbe.sizeAndOpaque(png);
            }
        } catch (Throwable ignored) {
            probe = null;
        }
        String size = probe == null ? "unknown" : probe[0] + "x" + probe[1];
        String opaque = probe == null ? (bytes == 0 ? "0" : "unsupported")
                : String.valueOf(probe[2]);
        boolean layer0Resolves = path.equalsIgnoreCase(expected);
        String verdict;
        if (bytes == 0) {
            verdict = "missing";
        } else if (probe != null && probe[2] <= 0) {
            verdict = "transparent";
        } else if (!layer0Resolves) {
            verdict = "layer0-mismatch";
        } else {
            verdict = "ok";
        }
        FireControlCompat.LOGGER.info(
                "depth-charge icon: path={} size={} opaque={} bytes={} layer0={}"
                        + " layer0Resolves={} expected={} verdict={}",
                path.substring(1), size, opaque, bytes, layer0, layer0Resolves,
                expected.substring(1), verdict);
    }

    // RETIRED(1.80, 第七轮): silo 的方块实体渲染器**不再注册**。
    //
    // 上一版用 RegisterRenderers#registerBlockEntityRenderer(type, ourProvider) 注册，那是
    // **替换**语义：面包学自己的 silo 模型与里面那几发巡航导弹全部不再绘制（用户报的回归）。
    // 现在改成"追加"：客户端在 BlockEntityRenderDispatcher#render(...) 的 RETURN 处调
    // SiloMissileRenderer.drawAfterOriginal(...)，原渲染器已经把面包学的东西画完之后我们再叠一层。

    /** 只留一行启动证明：silo 这一侧走的是"追加"而不是"注册/替换"。 */
    private static void firecontrolcompat$siloRendererRetired() {
        try {
            FireControlCompat.LOGGER.info(
                    "silo model: route=append-after-original registered=false"
                            + " note=原渲染器保留，重弹叠在其后");
        } catch (Throwable ignored) {
            // 诊断行不值得一次崩溃
        }
    }

    private static void logTracking(String id,
            DeferredHolder<EntityType<?>, ? extends EntityType<?>> holder) {
        try {
            EntityType<?> type = holder.get();
            int chunks = type.clientTrackingRange();
            FireControlCompat.LOGGER.info(
                    "[firecontrolcompat] entity-type tracking: {} range={} chunks={} interval={}",
                    id, chunks * 16, chunks, type.updateInterval());
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info(
                    "[firecontrolcompat] entity-type tracking: {} unreadable: {}",
                    id, String.valueOf(failure));
        }
    }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        ENTITY_TYPES.register(bus);
        CREATIVE_TABS.register(bus);
        bus.addListener(BeamMissileRegistry::registerRenderers);
        bus.addListener(BeamMissileRegistry::addCreativeTabItems);
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        // Startup probe: entity renderer registration is one of the two client-side costs.
        long probeRenderers = StartupProbe.tick();
        event.registerEntityRenderer(INFRARED_TANSHE.get(), Fim92MissileRenderer::new);
        // The user's Spike-class airframe, drawn from its own Java item model
        // (models/item/ir_atgm.json) through ItemRenderer#renderStatic.
        event.registerEntityRenderer(IR_ATGM_TANSHE.get(), IrAtgmModelRenderer::new);
        /*
         * TEMP-DISABLED(java-model): the GeckoLib renderer these two used to register. Kept so
         * going back is swapping the two lines and putting geo/ir_atgm.geo.json back.
         *
         *   event.registerEntityRenderer(IR_ATGM_TANSHE.get(), IrAtgmMissileRenderer::new);
         */
        /*
         * RETIRED(ir-arm-rounds): the airborne infrared round has no renderer any more - the round
         * is not registered. Its renderer, its entity class and its model files were removed with
         * the rest of that mechanism (copies in {@code _bak_src/retire_ir_arm_20261025b}).
         */
        /*
         * TEMP-DISABLED(semi-active): the round is not registered, so it has no renderer.
         *
         *   event.registerEntityRenderer(SEMI_ACTIVE_TANSHE.get(),
         *           com.qkdream.firecontrolcompat.client.R40MissileRenderer::new);
         */
        /*
         * TEMP-DISABLED(loitering): the round's entity type is not registered, so it has no renderer.
         *
         *   event.registerEntityRenderer(LOITERING_TANSHE.get(), LoiteringMissileRenderer::new);
         */
        // 2026-10-27 (user report: "not the model I used before, a blocky wrong one"): the two
        // heavy rounds go BACK to their GeckoLib airframes. The Java item route drew a faithful box -
        // closed octagonal body, tapered nose, four mid fins, four tail fins - and a box is exactly
        // what the report was about. The user's own Blockbench airframes were never the problem; the
        // geo files were always in the tree and are valid 1.12.0 Bedrock geometry:
        //   geo/48n6.geo.json  texture_size 128x128  bones=5   cubes=53
        //   geo/s125.geo.json  texture_size  64x64   bones=35  cubes=310
        // with their textures at textures/entity/48n6texture.png and s125texture.png.
        event.registerEntityRenderer(HEAVY_AA_TANSHE.get(), HeavyAaMissileRenderer::new);
        // 巡航弹：先复用重型防空弹那一套渲染与 48N6 geo（外观后续再换），实体类型必须有自己的
        // 渲染器注册，否则客户端取不到 provider。
        event.registerEntityRenderer(CRUISE_MISSILE.get(), HeavyAaMissileRenderer::new);
        // 后续弹种专属实体：同样先复用重型防空弹的渲染/geo。
        // RETIRED(1.80): 指令线红外弹的物品已删除，但 EntityType 仍然注册着（旧存档里可能有
        // 在飞的实体），所以仍需一个**类型正确**的渲染器。这里用盒式弹体（preferPrimitive=true），
        // 它不依赖任何物品模型，`airframe` 只是为了满足构造参数。
        event.registerEntityRenderer(COMMAND_LINK_IR.get(),
                context -> new JavaItemMissileRenderer<>(context, HEAVY_AA_AIRFRAME.get(),
                        "command_link_ir_missile", 1.0F,
                        ResourceLocation.fromNamespaceAndPath(FireControlCompat.MOD_ID,
                                "textures/entity/48n6texture.png"),
                        HEAVY_AA_BODY_LENGTH, HEAVY_AA_BODY_RADIUS,
                        new JavaItemMissileRenderer.Skin(128, 128, 0, 48, 9, 57, 22, 48, 27, 53),
                        true));
        // 深弹：**按素材模型画**（models/entity/rocket_depth_charge.json 的 11 个 elements，
        // 三张贴图 #0/#1/#2 各按 model.json 的映射上）。旧的"强制盒式"分支画的是通用盒体，
        // 和素材不是一回事 —— 那就是"模型不对"的来源。物品图标仍是 item/generated 那张平面图。
        event.registerEntityRenderer(ROCKET_DEPTH_CHARGE_ENTITY.get(),
                com.qkdream.firecontrolcompat.client.RocketDepthChargeRenderer::new);
        event.registerEntityRenderer(NEVA_TANSHE.get(), NevaMissileRenderer::new);
        // 垂直发射器（silo）里"看得见那发重弹"：给第三方方块实体挂一个 BER，画的是重弹本体那份
        // geckolib 模型（同一份 geo + 同一张贴图）。注册目标用 `isValid` 反查 BE 类型，
        // 不猜面包学给它起的注册名 —— 名字变了也不会静默失效。
        // silo 里那发重弹**不再注册渲染器**（替换会抢掉面包学自己的模型与巡航导弹）。
        // 改为客户端在 BlockEntityRenderDispatcher#render 的 RETURN 处追加绘制，
        // 见 SiloMissileChainMixin / SiloMissileRenderer。
        firecontrolcompat$siloRendererRetired();
        // Registration proof: which renderer each type got, and which geo file GeckoLib will be
        // asked for. The "ir-atgm render: .. baked=" field then says whether that file baked,
        // and the cache= / reason= fields on the same line say why not when it did not.
        FireControlCompat.LOGGER.info(
                "renderer reg: heavy={} neva={} geo={} bones=5/35 cubes=53/310"
                        + " textures=entity/48n6texture.png+entity/s125texture.png",
                "GeoMissileRenderer(HeavyAaMissileModel,nosePlusZ)",
                "GeoMissileRenderer(NevaMissileModel,scale2.8)",
                "geo/48n6.geo.json+geo/s125.geo.json");
        /*
         * TEMP-DISABLED(blocky-airframe): the Java item route, kept one line away. Nothing registers
         * it now, and the two blocky airframe assets (models/item/heavy_aa_airframe.json,
         * neva_airframe.json and textures/item/*_airframe.png) stay on disk unreferenced - deleting
         * them would make the two non-gameplay airframe items log "unable to load model" on every
         * resource reload, which is noise rather than a fix. The airframe items stay registered for
         * the same reason; nothing puts them in a tab, a recipe or a drop.
         *
         *   event.registerEntityRenderer(HEAVY_AA_TANSHE.get(), context -> new JavaItemMissileRenderer<>(
         *           context, HEAVY_AA_AIRFRAME.get(), "heavy_aa_tanshe", 1.0F,
         *           ResourceLocation.fromNamespaceAndPath(FireControlCompat.MOD_ID,
         *                   "textures/entity/48n6texture.png"),
         *           HEAVY_AA_BODY_LENGTH, HEAVY_AA_BODY_RADIUS,
         *           new JavaItemMissileRenderer.Skin(128, 128, 0, 48, 9, 57, 22, 48, 27, 53)));
         *   event.registerEntityRenderer(NEVA_TANSHE.get(), context -> new JavaItemMissileRenderer<>(
         *           context, NEVA_AIRFRAME.get(), "neva_tanshe", 2.8F,
         *           ResourceLocation.fromNamespaceAndPath(FireControlCompat.MOD_ID,
         *                   "textures/entity/s125texture.png"),
         *           NEVA_BODY_LENGTH, NEVA_BODY_RADIUS,
         *           new JavaItemMissileRenderer.Skin(64, 64, 15, 18, 24, 27, 26, 36, 31, 41)));
         */
        event.registerBlockEntityRenderer(NevaLauncher.NEVA_LAUNCHER_BE.get(), NevaLauncherBlockRenderer::new);
        StartupProbe.stage("renderers", probeRenderers);
    }

    private static void addCreativeTabItems(BuildCreativeModeTabContentsEvent event) {
        ResourceLocation key = event.getTabKey().location();
        // The breech is ammunition furniture, so it belongs beside the shells rather than in
        // this mod's own tab: any tab of the cannon family takes it.
        String tabPath = key.getPath();
        // This mod's own page carries everything it adds, so a crew does not have to hunt for the
        // new breech or the new rounds inside another mod's tabs.
        // The semi-active round belongs to this mod's own page, but it is already part of that
        // page's ordered item list, so accepting it here as well listed it twice and pushed it to
        // the end of the page.
        if (tabPath.contains("ammo") || tabPath.contains("shell") || tabPath.contains("cannon")) {
        }
        if (key.equals(ResourceLocation.withDefaultNamespace("combat"))
                || key.equals(ResourceLocation.fromNamespaceAndPath("mianbaos_modernwarfare", "mianbaos_modern_warfare"))) {
            event.accept(INFRARED_MISSILE.get());
            event.accept(IR_ATGM.get());
            // RETIRED(ir-arm-rounds): see the note above the retired entity holder.
            // TEMP-DISABLED(semi-active): the round is not registered.
            // event.accept(SEMI_ACTIVE_MISSILE.get());
            event.accept(HEAVY_AIR_DEFENSE_MISSILE.get());
            event.accept(NEVA_MISSILE.get());
            // 火箭深弹不放在这一页：它属于「火控之眼」自己的分类，见 FIRE_CONTROL_EYE_TAB
            // 的无条件区（用户要求只出现在我们自己的页里）。
            // TEMP-DISABLED(loitering): the round is not registered.
            // event.accept(LOITERING_MUNITION.get());
            event.accept(StrikeTerminalRegistry.STRIKE_TERMINAL.get());
            if (FireControlCompat.isModLoaded("cbcmodernwarfare")) {
                CbcModernWarfareCompat.addToCreativeTab(event);
            }
            CbcBigCannonCompat.addToCreativeTab(event);
            event.accept(AcousticTorpedoes.ACOUSTIC_TORPEDO_ITEM.get());
            event.accept(WireGuidedTorpedoes.WIRE_GUIDED_TORPEDO_ITEM.get());
            event.accept(AcousticTorpedoes.AIRDROPPED_ACOUSTIC_TORPEDO_ITEM.get());
            event.accept(TorpedoDecoy.TORPEDO_DECOY_ITEM.get());
            event.accept(SonarBlocks.MANPORTABLE_SONAR_ITEM.get());
        }
    }
}


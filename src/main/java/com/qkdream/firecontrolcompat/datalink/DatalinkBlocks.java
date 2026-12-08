package com.qkdream.firecontrolcompat.datalink;

import com.qkdream.firecontrolcompat.BeamMissileRegistry;
import com.qkdream.firecontrolcompat.FireControlCompat;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 数据链的两个方块：{@code datalink_pod}（数据链吊舱）与 {@code datalink_antenna}（数据链天线）。
 *
 * <h2>模型来自哪里</h2>
 *
 * <p>不自造几何：blockstate 直接指向<b>面包学已有的方块模型</b> ——</p>
 *
 * <ul>
 *   <li>{@code datalink_pod} → {@code mianbaos_modernwarfare:block/electronic_jaming_pod}
 *       （电子干扰吊舱的模型）；</li>
 *   <li>{@code datalink_antenna} → {@code mianbaos_modernwarfare:block/portableantimissileradar}
 *       （反导雷达的模型）。</li>
 * </ul>
 *
 * <p>物品模型同样 {@code parent} 到这两个方块模型（见 {@code assets/firecontrolcompat/models/item/}）。</p>
 */
public final class DatalinkBlocks {

    public static final DeferredRegister.Blocks BLOCKS =
            DeferredRegister.createBlocks(FireControlCompat.MOD_ID);
    public static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(FireControlCompat.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, FireControlCompat.MOD_ID);

    private static BlockBehaviour.Properties props() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL)
                .strength(2.5F)
                .sound(SoundType.METAL)
                .noOcclusion();
    }

    public static final DeferredBlock<DatalinkPodBlock> DATALINK_POD =
            BLOCKS.register("datalink_pod", () -> new DatalinkPodBlock(props()));

    public static final DeferredBlock<DatalinkAntennaBlock> DATALINK_ANTENNA =
            BLOCKS.register("datalink_antenna", () -> new DatalinkAntennaBlock(props()));

    public static final DeferredItem<BlockItem> DATALINK_POD_ITEM =
            ITEMS.registerSimpleBlockItem("datalink_pod", DATALINK_POD);

    public static final DeferredItem<BlockItem> DATALINK_ANTENNA_ITEM =
            ITEMS.registerSimpleBlockItem("datalink_antenna", DATALINK_ANTENNA);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DatalinkBlockEntity>>
            DATALINK_BE = BLOCK_ENTITIES.register("datalink",
                    () -> BlockEntityType.Builder
                            .of(DatalinkBlockEntity::new, DATALINK_POD.get(), DATALINK_ANTENNA.get())
                            .build(null));

    private DatalinkBlocks() {
    }

    /**
     * 本模组往 {@code fire_control_eye} 页尾追加了几格（2 或 3：天线、吊舱，可选的电子战吊舱）。
     *
     * <p>分节切片要用它：第四节「数据链/电子战」只吃掉"真正属于数据链的那几格"，而不是页尾的全部
     * 剩余 —— 否则 copycats 的<b>半伪装片消音瓦</b>会被算进数据链节（现场就是它跑到数据链节第一格、
     * 而「水下系统」少一格）。</p>
     */
    private static volatile int tabItemCount;

    /** 数据链节实际有几格（运行时统计，不写死）。 */
    public static int tabItemCount() {
        return tabItemCount;
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);

        // 进本模组自己的创造栏（与 IFF / 声呐同一组）。
        //
        // 顺序（本轮，判据）：这是本模组**唯一**往 fire_control_eye 页尾追加物品的监听，
        // 而 DecoRegistry.WEAPON_SECTIONS 的第四节「数据链/电子战」按这 3 格切片，所以
        // accept 顺序必须是 天线 → 吊舱 → 电子战吊舱，一格都不能错位。
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            try {
                if (event.getTabKey().equals(BeamMissileRegistry.FIRE_CONTROL_EYE_TAB.getKey())) {
                    int added = 0;
                    event.accept(DATALINK_ANTENNA_ITEM.get());
                    added++;
                    event.accept(DATALINK_POD_ITEM.get());
                    added++;
                    // 电子战吊舱是面包学的方块（electronic_jaming_pod）：按注册表查，缺了就不加，
                    // 绝不硬引用它的类，少装那个包也不会崩。
                    net.minecraft.world.item.Item jamming = net.minecraft.core.registries.BuiltInRegistries.ITEM
                            .get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                                    "mianbaos_modernwarfare", "electronic_jaming_pod"));
                    if (jamming != null && jamming != net.minecraft.world.item.Items.AIR) {
                        event.accept(new net.minecraft.world.item.ItemStack(jamming));
                        added++;
                    }
                    tabItemCount = added;
                }
            } catch (Throwable ignored) {
                // 一个创造栏条目不值得让启动失败
            }
        });
    }
}

package com.qkdream.firecontrolcompat.mixin;

import com.qkdream.firecontrolcompat.deco.DecoRegistry;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lays the Fire Control Eye tabs out in sections with a reserved banner row in
 * front of each one.
 *
 * <p>{@link CreativeModeTab.ItemDisplayBuilder} rejects empty stacks and stores
 * the contents in a set, so a tab cannot reserve a blank row through the public
 * builder API. This injection only touches our own tabs and rewrites their
 * content list afterwards, leaving every other tab (and the search tab list)
 * alone. {@code require = 0} keeps the game starting even if the vanilla method
 * ever changes shape - the tab then simply has no banner rows.</p>
 */
@Mixin(CreativeModeTab.class)
public abstract class CreativeModeTabBannerGapMixin {

    @Shadow
    private Collection<ItemStack> displayItems;

    /** 分割结果只报一次，避免每次重建 tab 都刷一行。 */
    private static boolean firecontrolcompat$logged;

    @Inject(method = "buildContents", at = @At("TAIL"), require = 0)
    private void firecontrolcompat$reserveBannerRows(CreativeModeTab.ItemDisplayParameters parameters,
                                                     CallbackInfo callback) {
        DecoRegistry.Sections sections = DecoRegistry.sectionsFor((CreativeModeTab) (Object) this);
        if (sections == null) {
            return;
        }
        List<ItemStack> source = new ArrayList<>(this.displayItems);
        List<ItemStack> items = new ArrayList<>(source.size() + sections.count() * DecoRegistry.GRID_COLUMNS);
        int cursor = 0;
        int[] taken2 = new int[sections.count()];
        int tailCount = 0;
        for (int section = 0; section < sections.count(); section++) {
            for (int column = 0; column < DecoRegistry.GRID_COLUMNS; column++) {
                items.add(ItemStack.EMPTY);
            }
            int taken = 0;
            // 尾部两节的切法（1.80 修：半伪装片消音瓦跑到数据链节）：
            //   · 最后一节（数据链/电子战）= 运行时统计的"数据链追加格数"（2 或 3）；
            //   · 倒数第二节（水下系统）= 剩下全部（消音瓦数量随 copycats 是否安装而变）。
            // 之前最后一节吃掉"页尾全部剩余"，而水下系统写死 9 行、实际 10 个 ⇒ 一片消音瓦被挤进
            // 数据链节，成了它的第一格。
            int tail = tailCount = Math.max(0, Math.min(com.qkdream.firecontrolcompat.datalink.DatalinkBlocks.tabItemCount(),
                    source.size() - cursor));
            int wanted;
            if (section == sections.count() - 1) {
                wanted = tail;
            } else if (section == sections.count() - 2) {
                wanted = Math.max(0, source.size() - cursor - tail);
            } else {
                wanted = Math.min(sections.itemCount(section), source.size() - cursor);
            }
            for (; taken < wanted; taken++) {
                items.add(source.get(cursor++));
            }
            taken2[section] = taken;
            while (taken % DecoRegistry.GRID_COLUMNS != 0) {
                items.add(ItemStack.EMPTY);
                taken++;
            }
        }
        while (cursor < source.size()) {
            items.add(source.get(cursor++));
        }
        this.displayItems = items;
        if (!firecontrolcompat$logged) {
            firecontrolcompat$logged = true;
            StringBuilder report = new StringBuilder();
            for (int section = 0; section < sections.count(); section++) {
                if (report.length() > 0) {
                    report.append(',');
                }
                report.append(taken2[section]);
            }
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "deco: sections={} counts=[{}] banners=[{}] rows={} total={} tail={}",
                    sections.count(), report, sections.count(), sections.bannerRow(sections.count() - 1),
                    source.size(), tailCount);
            // 每节实际物品名单（判据）：一眼看出"半伪装片消音瓦"这类方块落在哪一节。
            int at = 0;
            for (int section = 0; section < sections.count(); section++) {
                StringBuilder names = new StringBuilder();
                for (int index = 0; index < taken2[section] && at < source.size(); index++, at++) {
                    ItemStack stack = source.get(at);
                    if (names.length() > 0) {
                        names.append(',');
                    }
                    names.append(stack == null || stack.isEmpty() ? "-"
                            : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()));
                }
                at += 0;
                com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                        "deco: section={} title={} count={} items=[{}]",
                        section, sections.titleKey(section), taken2[section], names);
            }
        }
    }
}

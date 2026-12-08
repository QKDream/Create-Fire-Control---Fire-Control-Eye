package com.qkdream.firecontrolcompat.compat.jade;

import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.SiloLaunch;
import com.qkdream.firecontrolcompat.SiloLaunchable;
import com.qkdream.firecontrolcompat.SiloVehicles;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

/**
 * Jade 里为面包学的 silo head <b>追加</b>一行我方弹药的数量。
 *
 * <h2>为什么需要它（不能指望 Jade 自己显示）</h2>
 *
 * <p>Jade 内置的容器 provider 只读方块实体的 {@code Container} 槽位。面包学的 silo 把重弹记在
 * persistent data 的 {@code fcheavy}(double) 上，<b>槽里通常是空的</b> —— 所以装了重弹之后 Jade
 * 什么也不显示；而装它自带的巡航导弹时（走槽位）却有显示。这一行就是补这个缺口。</p>
 *
 * <h2>三条纪律</h2>
 *
 * <ol>
 *   <li><b>只追加、不覆盖</b>：用 {@link ITooltip#add(Component)} 追加到末尾，绝不
 *       {@code clear()}/{@code replace()} 面包学或 Jade 原有的行；</li>
 *   <li><b>没内容就不出一行</b>：{@link SiloLaunchable#present} 认不到就跳过；</li>
 *   <li><b>按注册表遍历</b>：以后注册后续新增弹种等新弹种，这里<b>一行都不用改</b>。</li>
 * </ol>
 */
public final class SiloAmmoTooltipProvider implements IBlockComponentProvider {

    /** Jade 的 provider 唯一 id（同时也是它设置面板里的条目名）。 */
    static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "silo_ammo");

    /** 每个坐标的<b>首次</b>追加一定打日志（一进游戏就能验收）。 */
    private static final Set<Long> FIRST_PER_POS = ConcurrentHashMap.newKeySet();

    /** 其余时候每 20 tick 最多一行 —— Jade 每帧都会收集 tooltip，不节流会刷屏。 */
    private static long lastLogTick = Long.MIN_VALUE;

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    /**
     * 追加形如 {@code 重型防空导弹 ×2} 的行。
     *
     * <p>数量优先取 persistent data 的 {@code fcheavy}（面包学的记法），取不到再数槽位里我方物品
     * 的堆叠数 —— 与 {@link SiloLaunchable#present} 认弹的两条路径一致。</p>
     */
    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        try {
            BlockEntity blockEntity = accessor.getBlockEntity();
            if (blockEntity == null) {
                return;
            }
            double tagged = SiloLaunch.ammoTag(blockEntity);
            int appended = 0;
            StringBuilder text = new StringBuilder();
            for (SiloLaunchable vehicle : SiloVehicles.all()) {
                if (!vehicle.present(blockEntity)) {
                    continue;
                }
                int count = count(blockEntity, vehicle.item(), tagged);
                if (count <= 0) {
                    continue;
                }
                Component line = new ItemStack(vehicle.item()).getHoverName().copy()
                        .append(Component.literal(" ×" + count).withStyle(ChatFormatting.GRAY));
                // 只追加到末尾；前面面包学 / Jade 的行原样保留
                tooltip.add(line);
                appended++;
                if (text.length() > 0) {
                    text.append(" + ");
                }
                text.append(line.getString());
            }
            if (appended > 0) {
                firecontrolcompat$logOnce(accessor, text.toString(), appended);
            }
        } catch (Throwable ignored) {
            // 提示行画不出来，绝不能影响 Jade 自己的面板
        }
    }

    /** 判据日志：每个坐标的第一次 + 之后每 20 tick 最多一行。 */
    private static void firecontrolcompat$logOnce(BlockAccessor accessor, String line,
            int appended) {
        long now = 0L;
        try {
            if (accessor.getLevel() != null) {
                now = accessor.getLevel().getGameTime();
            }
        } catch (Throwable ignored) {
            // 读不到时间就只按"首次"打
        }
        boolean firstForPos = FIRST_PER_POS.add(accessor.getPosition().asLong());
        if (!firstForPos && now - lastLogTick < 20L) {
            return;
        }
        lastLogTick = now;
        FireControlCompat.LOGGER.info("jade: append line={} lines={} pos={}",
                line, appended, accessor.getPosition());
    }

    /**
     * 这个方块实体的我方弹药数量。
     *
     * @param tagged {@code fcheavy} 的值（读不到会是负数，这里夹到 0）
     */
    private static int count(BlockEntity blockEntity, Item item, double tagged) {
        int fromTag = (int) Math.round(Math.max(0.0D, tagged));
        int fromSlots = 0;
        try {
            if (blockEntity instanceof Container container) {
                for (int slot = 0; slot < container.getContainerSize(); slot++) {
                    ItemStack stack = container.getItem(slot);
                    if (stack != null && !stack.isEmpty() && stack.getItem() == item) {
                        fromSlots += stack.getCount();
                    }
                }
            }
        } catch (Throwable ignored) {
            // 读不到槽就以 tag 为准
        }
        return Math.max(fromTag, fromSlots);
    }
}

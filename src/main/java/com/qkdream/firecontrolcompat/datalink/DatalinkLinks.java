package com.qkdream.firecontrolcompat.datalink;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 我们自己的一张"计算机 → 数据链节点"表（服务端持久化）。
 *
 * <h2>为什么需要它</h2>
 *
 * <p>火控学的 {@code BindingSlot} 是固定枚举、加不进新槽。<b>借用</b>其中任何一个槽（例如
 * {@code FORWARD_INDICATOR}）都被判定为有害：一台计算机那个槽只能绑一个东西，写进去就把真正的
 * 前进方向指示器<b>静默</b>挤掉了；绑定界面还会按槽位名显示成"前进方向指示器"，玩家看不懂。</p>
 *
 * <p>所以数据链的绑定<b>完全不进上游绑定表</b>，走我们自己的两条账本：</p>
 *
 * <ul>
 *   <li>{@link DatalinkBlockEntity#bind} —— 节点自己记 {@code bound_pos} + 相对偏移（蓝图复制可带走）；</li>
 *   <li>本表 —— 一台计算机可以挂多个节点（不同频段都能用），落盘后重进世界仍有效。</li>
 * </ul>
 *
 * <p>写入入口只有一个：{@link DatalinkBinding}（扳手右键计算机 → 扳手右键节点，事件在
 * {@code StabilizerBindingHandler#onRightClickBlock} 的 HEAD 被我们接过来并取消，上游的
 * {@code detectBindingSlot} 一次都不会跑）。带 {@code slot=…} 的那条读路径只为兼容上一版测试
 * 存档里可能已经写进槽位的绑定，读到就顺手转记进本表，从此走主路径。</p>
 *
 * <p>落盘：主世界 {@code data/firecontrolcompat_datalink_links.dat}，格式
 * {@code links: [{c:<long>, n:[<long>...]}, ...]}。</p>
 */
public class DatalinkLinks extends SavedData {

    private static final String FILE_NAME = "firecontrolcompat_datalink_links";
    private static final String TAG_LINKS = "links";
    private static final String TAG_CONTROLLER = "c";
    private static final String TAG_NODES = "n";
    /** 显示器账本（本轮）：显示器坐标 → 节点坐标列表。 */
    private static final String TAG_DISPLAY_LINKS = "display_links";
    private static final String TAG_DISPLAY = "d";

    /** 计算机方块坐标（long）→ 节点方块坐标（long）列表，插入顺序保留。 */
    private final Map<Long, List<Long>> links = new LinkedHashMap<>();

    /** 连接显示器坐标（long）→ 节点方块坐标（long）列表（与计算机那本同形）。 */
    private final Map<Long, List<Long>> displayLinks = new LinkedHashMap<>();

    /**
     * 记一条"显示器 → 节点"的绑定（同一对不重复）。
     *
     * <p>显示器的绑定不走火控学的绑定表（它的绑定槽里没有"数据链节点"这一类），所以和计算机
     * 一样用我们自己的账本：节点自己记 {@code bound_pos}，这里记"这台显示器挂了哪些节点"，
     * 扫描时按这些节点的频段过滤共享接触。</p>
     */
    public void addDisplay(BlockPos display, BlockPos node) {
        if (display == null || node == null) {
            return;
        }
        List<Long> nodes = this.displayLinks.computeIfAbsent(display.asLong(), key -> new ArrayList<>());
        long packed = node.asLong();
        if (!nodes.contains(packed)) {
            nodes.add(packed);
            this.setDirty();
        }
    }

    /** 解绑一条"显示器 → 节点"。 */
    public void removeDisplay(BlockPos display, BlockPos node) {
        if (display == null || node == null) {
            return;
        }
        List<Long> nodes = this.displayLinks.get(display.asLong());
        if (nodes != null && nodes.remove(Long.valueOf(node.asLong()))) {
            if (nodes.isEmpty()) {
                this.displayLinks.remove(display.asLong());
            }
            this.setDirty();
        }
    }

    /**
     * 从两本账里删掉这个节点（破坏方块时调用），返回"被清掉的条数"。
     *
     * <p>只清这个节点自己，不动别的绑定；显示器账本里那条也会被删掉（它的共享记账由调用方
     * 另外通过 {@code purgeDisplayShared} 清）。</p>
     */
    public int removeNode(BlockPos node) {
        if (node == null) {
            return 0;
        }
        long packed = node.asLong();
        int removed = 0;
        for (List<Long> nodes : this.links.values()) {
            if (nodes != null && nodes.remove(Long.valueOf(packed))) {
                removed++;
            }
        }
        for (List<Long> nodes : this.displayLinks.values()) {
            if (nodes != null && nodes.remove(Long.valueOf(packed))) {
                removed++;
            }
        }
        if (removed > 0) {
            this.links.values().removeIf(List::isEmpty);
            this.displayLinks.values().removeIf(List::isEmpty);
            this.setDirty();
        }
        return removed;
    }

    /**
     * 反查：哪些<b>显示器</b>绑了这个节点（本轮）。
     *
     * <p>账本是"显示器 → 节点"，所以拆除/解绑时要把整本遍历一遍，才能知道该给哪几台显示器清共享账。</p>
     */
    public List<BlockPos> displaysLinkedTo(BlockPos node) {
        List<BlockPos> result = new ArrayList<>();
        if (node == null) {
            return result;
        }
        long packed = node.asLong();
        for (Map.Entry<Long, List<Long>> entry : this.displayLinks.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                continue;
            }
            if (entry.getValue().contains(Long.valueOf(packed))) {
                result.add(BlockPos.of(entry.getKey()));
            }
        }
        return result;
    }

    /** 这台显示器挂的节点坐标（副本）。 */
    public List<BlockPos> nodesOfDisplay(BlockPos display) {
        if (display == null) {
            return List.of();
        }
        List<Long> nodes = this.displayLinks.get(display.asLong());
        if (nodes == null || nodes.isEmpty()) {
            return List.of();
        }
        List<BlockPos> result = new ArrayList<>(nodes.size());
        for (Long packed : nodes) {
            if (packed != null) {
                result.add(BlockPos.of(packed));
            }
        }
        return result;
    }

    /**
     * 有绑定节点的显示器里，离 {@code display} 最近的那一台（诊断用）。
     *
     * <p>现场最常见的失效不是"没绑"，而是<b>绑到了旁边的另一台显示器</b>：一排显示器每台一个
     * BlockPos，玩家扳手点的那台与面板/开火的那台差几格，于是账本写得没错、读的那台却是空的。
     * 这个查询只用于把那台"真正有节点的显示器"打进日志，不改任何行为。</p>
     *
     * @param display   当前正在读账本的显示器
     * @param maxBlocks 只看这个半径内的（格）
     * @return 最近的"有节点"的显示器坐标，没有则 null
     */
    public BlockPos nearestBoundDisplay(BlockPos display, double maxBlocks) {
        if (display == null || !(maxBlocks > 0.0D)) {
            return null;
        }
        double limit = maxBlocks * maxBlocks;
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Map.Entry<Long, List<Long>> entry : this.displayLinks.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue().isEmpty()) {
                continue;
            }
            BlockPos candidate = BlockPos.of(entry.getKey());
            if (candidate.equals(display)) {
                continue;
            }
            double distance = candidate.distSqr(display);
            if (distance <= limit && distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    /** 由 ServerTickEvent 缓存的服务端实例：Sable 子层的 {@code getServer()} 可能是 null。 */
    private static volatile net.minecraft.server.MinecraftServer SERVER;

    /** 当前服务端实例（没缓存时为 null）。 */
    public static net.minecraft.server.MinecraftServer server() {
        return SERVER;
    }

    public static void rememberServer(net.minecraft.server.MinecraftServer server) {
        if (server != null) {
            SERVER = server;
        }
    }

    /**
     * 取账本。
     *
     * <p>关键（本轮修）：显示器扫描跑在 <b>Sable 子层</b>上，那个 Level 的 {@code getServer()}
     * 可能是 {@code null} —— 老代码在这种情况下直接 {@code new DatalinkLinks()}（一本<em>空账</em>），
     * 于是同一个键"写入 1、读取 0"。现在回落到 ServerTickEvent 缓存的服务器实例。</p>
     */
    public static DatalinkLinks get(ServerLevel level) {
        net.minecraft.server.MinecraftServer server = level == null ? null : level.getServer();
        if (server == null) {
            server = SERVER;
        }
        if (server == null) {
            return new DatalinkLinks();
        }
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(DatalinkLinks::new, DatalinkLinks::load), FILE_NAME);
    }

    /** 记一条绑定（同一对不重复）。 */
    public void add(BlockPos controller, BlockPos node) {
        if (controller == null || node == null) {
            return;
        }
        List<Long> nodes = this.links.computeIfAbsent(controller.asLong(), key -> new ArrayList<>());
        long packed = node.asLong();
        if (!nodes.contains(packed)) {
            nodes.add(packed);
            this.setDirty();
        }
    }

    /** 解绑一条。 */
    public void remove(BlockPos controller, BlockPos node) {
        if (controller == null || node == null) {
            return;
        }
        List<Long> nodes = this.links.get(controller.asLong());
        if (nodes != null && nodes.remove(Long.valueOf(node.asLong()))) {
            if (nodes.isEmpty()) {
                this.links.remove(controller.asLong());
            }
            this.setDirty();
        }
    }

    /** 这台计算机挂的节点坐标（副本）。 */
    public List<BlockPos> nodesOf(BlockPos controller) {
        if (controller == null) {
            return List.of();
        }
        List<Long> nodes = this.links.get(controller.asLong());
        if (nodes == null || nodes.isEmpty()) {
            return List.of();
        }
        List<BlockPos> result = new ArrayList<>(nodes.size());
        for (Long packed : nodes) {
            if (packed != null) {
                result.add(BlockPos.of(packed));
            }
        }
        return result;
    }

    /** 丢掉已经不存在的节点（方块被拆掉时）。 */
    public void prune(BlockPos controller, java.util.function.Predicate<BlockPos> alive) {
        if (controller == null || alive == null) {
            return;
        }
        List<Long> nodes = this.links.get(controller.asLong());
        if (nodes == null) {
            return;
        }
        if (nodes.removeIf(packed -> packed == null || !alive.test(BlockPos.of(packed)))) {
            if (nodes.isEmpty()) {
                this.links.remove(controller.asLong());
            }
            this.setDirty();
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Map.Entry<Long, List<Long>> entry : this.links.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue().isEmpty()) {
                continue;
            }
            CompoundTag row = new CompoundTag();
            row.putLong(TAG_CONTROLLER, entry.getKey());
            ListTag nodeList = new ListTag();
            for (Long node : entry.getValue()) {
                if (node != null) {
                    nodeList.add(LongTag.valueOf(node));
                }
            }
            row.put(TAG_NODES, nodeList);
            list.add(row);
        }
        tag.put(TAG_LINKS, list);
        // 显示器那本
        ListTag displayList = new ListTag();
        for (Map.Entry<Long, List<Long>> entry : this.displayLinks.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue().isEmpty()) {
                continue;
            }
            CompoundTag row = new CompoundTag();
            row.putLong(TAG_DISPLAY, entry.getKey());
            ListTag nodeList = new ListTag();
            for (Long node : entry.getValue()) {
                if (node != null) {
                    nodeList.add(LongTag.valueOf(node));
                }
            }
            row.put(TAG_NODES, nodeList);
            displayList.add(row);
        }
        tag.put(TAG_DISPLAY_LINKS, displayList);
        return tag;
    }

    public static DatalinkLinks load(CompoundTag tag, HolderLookup.Provider registries) {
        DatalinkLinks data = new DatalinkLinks();
        try {
            ListTag list = tag.getList(TAG_LINKS, Tag.TAG_COMPOUND);
            for (int index = 0; index < list.size(); index++) {
                CompoundTag row = list.getCompound(index);
                long controller = row.getLong(TAG_CONTROLLER);
                ListTag nodeList = row.getList(TAG_NODES, Tag.TAG_LONG);
                List<Long> nodes = new ArrayList<>(nodeList.size());
                for (int node = 0; node < nodeList.size(); node++) {
                    nodes.add(((LongTag) nodeList.get(node)).getAsLong());
                }
                if (!nodes.isEmpty()) {
                    data.links.put(controller, nodes);
                }
            }
        } catch (Throwable ignored) {
            // 坏掉的一行不影响其它行
        }
        try {
            ListTag displays = tag.getList(TAG_DISPLAY_LINKS, Tag.TAG_COMPOUND);
            for (int index = 0; index < displays.size(); index++) {
                CompoundTag row = displays.getCompound(index);
                long display = row.getLong(TAG_DISPLAY);
                ListTag nodeList = row.getList(TAG_NODES, Tag.TAG_LONG);
                List<Long> nodes = new ArrayList<>(nodeList.size());
                for (int node = 0; node < nodeList.size(); node++) {
                    nodes.add(((LongTag) nodeList.get(node)).getAsLong());
                }
                if (!nodes.isEmpty()) {
                    data.displayLinks.put(display, nodes);
                }
            }
        } catch (Throwable ignored) {
            // 显示器那本坏掉不影响计算机那本
        }
        return data;
    }
}

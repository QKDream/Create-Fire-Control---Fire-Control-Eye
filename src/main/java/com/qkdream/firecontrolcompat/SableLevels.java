package com.qkdream.firecontrolcompat;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * Sable 子层与主世界的 Level 比较（本轮统一入口）。
 *
 * <h2>为什么需要它</h2>
 *
 * <p>现场三条日志指向同一个根因：显示器的扫描、以及挂在它上面的数据链节点，**Level 实例不是同一个**。</p>
 *
 * <ul>
 *   <li>{@code datalink: candidates merge native=14 ours=0} —— 我们按 {@code node.getLevel() != level}
 *       过滤，节点在子层 ⇒ 全被跳过；</li>
 *   <li>{@code ledger read key=… found=0 /* active=false} —— 用显示器的 {@code level} 去
 *       {@code getBlockEntity(nodePos)}，节点在子层 ⇒ 读不到 ⇒ 当成 inactive；</li>
 *   <li>{@code heavy-flight: arm … matched=none} —— 找"锁定 id 匹配"的计算机时同样按 Level 相等比较，
 *       子层里的计算机因此被漏掉。</li>
 * </ul>
 *
 * <p>Sable 子层的 {@code Level} 常常 {@code getServer() == null}（它就是一层独立的绘图/物理空间），
 * 所以"两个 Level 是不是同一个世界"不能用 {@code ==}，要用<b>同一个服务端实例</b>来判。</p>
 */
public final class SableLevels {

    private SableLevels() {
    }

    /**
     * 这个 Level 所属的根服务端世界（子层 → 主世界）。
     *
     * <p>子层的 {@code getServer()} 为 {@code null} 时回落到 {@link DatalinkFallback#server()}；
     * 两者都没有就原样返回（宁可退化，也不抛异常）。</p>
     */
    public static Level rootLevel(Level level) {
        if (level == null) {
            return null;
        }
        if (level.getServer() != null) {
            return level;
        }
        net.minecraft.server.MinecraftServer server = com.qkdream.firecontrolcompat.datalink.DatalinkLinks.server();
        if (server == null) {
            return level;
        }
        // 子层没有独立维度时，主世界就是它的"根"。
        return server.overworld();
    }

    /** 两个 Level 是否属于同一个世界（子层与它的主世界算同一个）。 */
    public static boolean sameWorld(Level a, Level b) {
        if (a == b) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        Level rootA = rootLevel(a);
        Level rootB = rootLevel(b);
        if (rootA == rootB) {
            return true;
        }
        // 一个是子层、一个是主世界：比服务端实例与维度键。
        net.minecraft.server.MinecraftServer serverA = a.getServer() != null ? a.getServer() : com.qkdream.firecontrolcompat.datalink.DatalinkLinks.server();
        net.minecraft.server.MinecraftServer serverB = b.getServer() != null ? b.getServer() : com.qkdream.firecontrolcompat.datalink.DatalinkLinks.server();
        if (serverA != null && serverA == serverB) {
            return true;
        }
        return a.dimension().equals(b.dimension());
    }

    /** 取方块实体：先在原 Level 找，找不到再换到根世界找（子层上的方块在主世界查不到，反之亦然）。 */
    public static net.minecraft.world.level.block.entity.BlockEntity blockEntity(Level level,
            net.minecraft.core.BlockPos pos) {
        if (level == null || pos == null) {
            return null;
        }
        try {
            net.minecraft.world.level.block.entity.BlockEntity direct = level.getBlockEntity(pos);
            if (direct != null) {
                return direct;
            }
        } catch (Throwable ignored) {
            // 子层查询失败就继续尝试根世界
        }
        try {
            Level root = rootLevel(level);
            if (root != null && root != level) {
                return root.getBlockEntity(pos);
            }
        } catch (Throwable ignored) {
            // 读不到就是读不到
        }
        return null;
    }

    /** ServerLevel 形式的根世界（调用需要 ServerLevel 的 API 时用），拿不到返回 null。 */
    public static ServerLevel rootServerLevel(Level level) {
        Level root = rootLevel(level);
        return root instanceof ServerLevel server ? server : null;
    }

    /** 给日志用的短名：能看出是"子层"还是"主世界"级别的对象。 */
    public static String describe(Level level) {
        if (level == null) {
            return "null";
        }
        return level.getClass().getSimpleName() + "@" + Integer.toHexString(System.identityHashCode(level))
                + (level.getServer() == null ? " (no-server/sublevel)" : " (server)");
    }
}

package com.qkdream.firecontrolcompat.esm;

import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.SubLevelPositions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;

/**
 * 火箭炮底座（面包学远火）的识别。
 *
 * <p>上游的 {@code detectBindingSlot} 对 {@code CANNON_MOUNT} 是<b>硬编码 instanceof</b>（只认
 * Create/模拟团队的轴承类），所以远火方块永远不会被它认成炮座。这里给出我们自己的判定，
 * 供绑定流程使用：</p>
 *
 * <ul>
 *   <li>注册名必须是 {@code mianbaos_modernwarfare:farrocketslauncherhead} 或
 *       {@code …:farrocketslaunchertail}（发射架本体，两段结构）；</li>
 *   <li>并且该位置<b>必须有 BlockEntity</b>（纯 Block 的弹架不接受，因为没有状态可存）。</li>
 * </ul>
 */
public final class RocketMounts {

    /** 发射架本体（有 BE）。 */
    private static final String HEAD = "mianbaos_modernwarfare:farrocketslauncherhead";
    private static final String TAIL = "mianbaos_modernwarfare:farrocketslaunchertail";

    /** 弹架（多半是纯 Block）：识别出来只为给出更好的拒绝原因。 */
    private static final String[] RACKS = {
            "mianbaos_modernwarfare:farrocketfirerack",
            "mianbaos_modernwarfare:farrocketclusterrack",
            "mianbaos_modernwarfare:farrocketherack",
            "mianbaos_modernwarfare:farrocketlaserguidedrack",
            "mianbaos_modernwarfare:farrocketwprack",
    };

    private RocketMounts() {
    }

    /** 该位置的方块注册名（取不到返回 ""）。 */
    private static String idOf(Level level, BlockPos pos) {
        try {
            if (level == null || pos == null) {
                return "";
            }
            return BuiltInRegistries.BLOCK.getKey(
                    SubLevelPositions.blockState(level, pos).getBlock()).toString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    /** 是不是"有 BE 的远火发射架"（可以绑）。 */
    public static boolean isRocketMount(Level level, BlockPos pos) {
        try {
            String id = idOf(level, pos);
            // 只接受发射架 head（tail 是结构件，不绑定）。
            if (!HEAD.equals(id)) {
                return false;
            }
            return SubLevelPositions.blockEntity(level, pos) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 是不是"远火弹架但没 BE"（用来给 no-be 的拒绝原因）。 */
    public static boolean isBareRack(Level level, BlockPos pos) {
        try {
            String id = idOf(level, pos);
            for (String rack : RACKS) {
                if (rack.equals(id)) {
                    return true;
                }
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 把"已绑定数量"发给该玩家（界面一行读它）。 */
    private static void firecontrolcompat$sendCount(Level level,
            net.minecraft.server.level.ServerPlayer player) {
        try {
            if (player == null || level == null) {
                return;
            }
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                    new com.qkdream.firecontrolcompat.network.RocketMountCountPayload(
                            RocketMountBindings.count(level)));
        } catch (Throwable ignored) {
            // 同步失败不影响绑定
        }
    }

    /**
     * 绑定流程的入口：命中远火就处理并返回 {@code true}（调用方直接 return，不再走上游校验）。
     *
     * <p>结果级日志：</p>
     * <pre>
     * rocket-mount: bind pod=&lt;pos&gt; kind=rocket-mount ok=true
     * rocket-mount: reject reason=no-be
     * </pre>
     */
    public static boolean handle(Level level, BlockPos candidate,
            net.minecraft.server.level.ServerPlayer player) {
        try {
            if (level == null || candidate == null) {
                return false;
            }
            String id = idOf(level, candidate);
            Object be = SubLevelPositions.blockEntity(level, candidate);
            FireControlCompat.LOGGER.info("rocket-mount: probe pos={} block={} be={}",
                    candidate.toShortString(), id,
                    be == null ? "none" : be.getClass().getSimpleName());
            if (isRocketMount(level, candidate)) {
                RocketMountBindings.bind(level, candidate, RocketMountBindings.Kind.ROCKET_MOUNT);
                FireControlCompat.LOGGER.info(
                        "rocket-mount: bind pod={} kind=rocket-mount ok=true",
                        candidate.toShortString());
                FireControlCompat.LOGGER.info(
                        "rocket-mount: persist pod={} kind=rocket-mount ok={}",
                        candidate.toShortString(),
                        RocketMountBindings.isRocketMount(level, candidate));
                firecontrolcompat$sendCount(level, player);
                return true;
            }
            if (isBareRack(level, candidate)) {
                FireControlCompat.LOGGER.info("rocket-mount: reject reason=no-be");
                firecontrolcompat$sendCount(level, player);      // 让界面回到真实值，不留旧数
                return true;
            }
            FireControlCompat.LOGGER.info("rocket-mount: reject reason=not-whitelist");
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }
}

package com.qkdream.firecontrolcompat.esm;

import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * "先用扳手右键计算机、再右键吊舱"这条两段式绑定里的<b>选中状态</b>。
 *
 * <p>只记服务端（玩家 UUID → 计算机坐标 + 过期 tick）：不需要客户端同步也能完成绑定，
 * 客户端那个选中框读的是同一个坐标（由 {@code PodSelectionPayload} 下发，见后续）。</p>
 *
 * <p>过期 600 tick（30 秒）；绑定成功、超时、右键别处都会清掉。</p>
 */
public final class PodSelection {

    /** 选中有效期，tick（30 秒）。 */
    public static final int TTL_TICKS = 600;

    private record Entry(BlockPos pos, UUID sub, long expires) {
    }

    private static final Map<UUID, Entry> SELECTED = new ConcurrentHashMap<>();

    private PodSelection() {
    }

    /** 选中一台计算机。 */
    public static void select(ServerPlayer player, StabilizerControllerBlockEntity controller,
            long now) {
        try {
            if (player == null || controller == null) {
                return;
            }
            UUID sub = null;
            try {
                sub = com.hooya.stabilizedturret.content.controller.ControllerTracker
                        .controllerSubLevelId(controller);
            } catch (Throwable ignored) {
                sub = null;
            }
            BlockPos pos = controller.getBlockPos().immutable();
            SELECTED.put(player.getUUID(), new Entry(pos, sub, now + TTL_TICKS));
            try {
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                        new com.qkdream.firecontrolcompat.network.PodSelectionPayload(
                                pos, sub, now + TTL_TICKS));
            } catch (Throwable ignored) {
                // 下发失败不影响服务端选中
            }
        } catch (Throwable ignored) {
            // 记不住选中不影响其它逻辑
        }
    }

    /** 当前选中的计算机（已过期/已消失都返回 {@code null}）。 */
    public static StabilizerControllerBlockEntity selected(ServerPlayer player, long now) {
        try {
            if (player == null || !(player.level() instanceof ServerLevel level)) {
                return null;
            }
            Entry entry = SELECTED.get(player.getUUID());
            if (entry == null) {
                return null;
            }
            if (entry.expires() <= now) {
                clear(player, level, "timeout");
                return null;
            }
            if (level.getBlockEntity(entry.pos()) instanceof StabilizerControllerBlockEntity found) {
                return found;
            }
            clear(player, level, "gone");
            return null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 清掉选中（带日志）。 */
    public static void clear(ServerPlayer player, Level level, String reason) {
        try {
            if (player == null) {
                return;
            }
            if (SELECTED.remove(player.getUUID()) != null) {
                com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                        "pod-bind: selection-clear reason={} by={}", reason, player.getUUID());
                try {
                    net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                            new com.qkdream.firecontrolcompat.network.PodSelectionPayload(
                                    BlockPos.ZERO, null, 0L));
                } catch (Throwable ignored) {
                    // 清空下发失败不影响服务端
                }
            }
        } catch (Throwable ignored) {
            // 清理失败不影响流程
        }
    }

    /** 这个位置是不是我们的/面包学的吊舱（按注册名，零跨模块依赖）。 */
    public static boolean isPod(Level level, BlockPos pos) {
        try {
            if (level == null || pos == null) {
                return false;
            }
            String id = String.valueOf(
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK
                            .getKey(level.getBlockState(pos).getBlock()));
            return "firecontrolcompat:datalink_pod".equals(id)
                    || "firecontrolcompat:datalink_antenna".equals(id)
                    || "mianbaos_modernwarfare:electronic_jaming_pod".equals(id);
        } catch (Throwable ignored) {
            return false;
        }
    }
}

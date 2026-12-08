package com.qkdream.firecontrolcompat.client;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 客户端缓存的数据链状态：HUD 那行字 + 哪些接触是"数据链共享来的"。
 *
 * <p>只有服务端说了才更新（{@code DatalinkSyncPayload}），所以这里的任何一项都不会自己变。</p>
 */
public final class ClientDatalinkState {

    /** {@code off|freq|jammed}。 */
    private static volatile String state = "off";

    /** 绑定频段（0 = 没绑）。 */
    private static volatile int frequency;

    /** 共享接触的 UUID；画虚线框时查它。 */
    private static volatile Set<UUID> shared = Set.of();

    private ClientDatalinkState() {
    }

    /** 服务端下发的一次状态。 */
    public static void accept(String newState, int newFrequency, List<UUID> newShared) {
        state = newState == null || newState.isEmpty() ? "off" : newState;
        frequency = newFrequency;
        if (newShared == null || newShared.isEmpty()) {
            shared = Set.of();
        } else {
            shared = new HashSet<>(newShared);
        }
    }

    /** {@code off|freq|jammed}。 */
    public static String state() {
        return state;
    }

    public static int frequency() {
        return frequency;
    }

    /** 这个接触是不是数据链共享来的。 */
    public static boolean isShared(UUID id) {
        return id != null && shared.contains(id);
    }

    public static int sharedCount() {
        return shared.size();
    }

    /**
     * 这次同步里服务端下发的共享 id 数（本轮新增，与 {@link #sharedCount()} 同值但语义明确）。
     *
     * <p>日志里 {@code shared=<n> of=<本机雷达表条数> payload=<n>} 三个数放在一起，
     * 才能读出"{@code shared=4 of=0}"这种组合的真实含义：服务端确实共享了 4 条，
     * 但本机这一帧的雷达表是空的（雷达没开/没收到）。</p>
     */
    public static int payloadCount() {
        return shared.size();
    }

    /** 换世界/退服时清掉，免得把上一台计算机的状态贴到下一台上。 */
    public static void forget() {
        state = "off";
        frequency = 0;
        shared = Set.of();
    }
}

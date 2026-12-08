package com.qkdream.firecontrolcompat.client;

/**
 * 客户端缓存的"已绑定远火底座数量"（由服务端 {@code RocketMountCountPayload} 下发）。
 *
 * <p>服务端用 {@code RocketMountBindings.count(level)} 统计；客户端读不到 SavedData，
 * 所以只信这一份缓存。</p>
 */
public final class ClientRocketMounts {

    /** 最近一次同步到的数量。 */
    public static int count;

    private ClientRocketMounts() {
    }
}

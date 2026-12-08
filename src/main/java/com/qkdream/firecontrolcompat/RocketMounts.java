package com.qkdream.firecontrolcompat;

/**
 * 火箭炮"绑定成火炮底座"这一整族功能的<b>总开关</b>。
 *
 * <h2>怎么用</h2>
 *
 * <p>把 {@link #ROCKET_MOUNT_ENABLED} 改成 {@code true} 就恢复整族功能；改回 {@code false} 就整体关掉。
 * <b>代码一行都不删</b>，所有受影响的注入点都是"开关关着就立刻按上游原值返回"，
 * 所以关掉之后的行为等价于本模组从没碰过那条路径。</p>
 *
 * <h2>这个开关管什么（受它门控的点）</h2>
 *
 * <ul>
 *   <li>{@code StabilizerBindingHandlerMixin#firecontrolcompat$rocketAsCannonMount}
 *       —— 远火/中型火箭炮被认成 {@code CANNON_MOUNT}；</li>
 *   <li>{@code CannonMountRocketMixin#isCannonMount / #hasAssembledCannon}
 *       —— 火控学眼里"这门底座算不算火炮、有没有装炮"；</li>
 *   <li>{@code CannonBallisticsRocketMixin} + {@link RocketArtilleryTable#ballisticsFor}
 *       —— 给火箭炮造的那份弹道档案（提前量/测距用）；</li>
 *   <li>{@code RocketHeadAimFallbackMixin}（服务端 ready / 量方向）、
 *       {@code ClientHeadAimFallbackMixin}、{@code HeadAimClientTick}、
 *       {@code HeadAimClientState}（客户端自算与伪造 {@code headAim}）；</li>
 *   <li>{@code RocketHeadAimProbeMixin}（探针，只在开着时有意义）。</li>
 * </ul>
 *
 * <h2>它<b>不管</b>什么</h2>
 *
 * <p>{@link HeadAimLaunchDirection}（深弹的出膛方向取射手视线）与
 * {@link RocketDepthChargeFire}（深弹的装填/开火）<b>不受此开关影响</b> —— 它们和"火箭炮被绑成
 * 火炮底座"是两件事：深弹走的是槽 0 + 独立入口，指令弹走的是防空导弹通道。</p>
 */
public final class RocketMounts {

    /**
     * 总开关。<b>当前关闭</b>：火箭炮不再被绑成火炮底座，没有头瞄、没有火箭弹道档案。
     *
     * <p>改成 {@code true} 即一键恢复整族功能。</p>
     */
    public static final boolean ROCKET_MOUNT_ENABLED = false;

    private RocketMounts() {
    }

    /** 这一族功能开着没有。所有门控点都问这一个方法。 */
    public static boolean enabled() {
        return ROCKET_MOUNT_ENABLED;
    }

    /**
     * 启动时打一行 {@code rocket-mount: feature=<enabled|disabled>}，让日志里能直接确认当前状态。
     *
     * <p>由 {@code FireControlCompat#commonSetup} 调用，两端各打一次。</p>
     */
    public static void logFeature() {
        try {
            FireControlCompat.LOGGER.info(
                    "rocket-mount: feature={} switch=RocketMounts.ROCKET_MOUNT_ENABLED"
                            + " gated=binding+ballistics+headaim+probe"
                            + " ungated=depth-charge+command-ir",
                    ROCKET_MOUNT_ENABLED ? "enabled" : "disabled");
        } catch (Throwable ignored) {
            // 诊断行不值得一次崩溃
        }
    }
}

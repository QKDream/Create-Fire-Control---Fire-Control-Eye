package com.qkdream.firecontrolcompat;

/**
 * 客户端记住"我这台计算机的雷达是开还是关"，只为了 HUD 上那一行字。
 *
 * <p>它<b>不</b>参与任何判定：开关本身是服务器侧挂在控制器方块实体上的 NBT
 * （{@link RadarPower}），雷达亮不亮、有没有接触、RWR 响不响，全部由服务器那份状态决定。
 * 这里只是一份回显，所以它过期或者丢了，最坏的结果就是 HUD 少写一行字。</p>
 */
public final class RadarPowerState {

    /** 服务器说过的最新状态；{@code known} 为假时按"开"处理。 */
    private static volatile boolean on = true;

    /** 服务器到底说没说过。没说过就不写"关闭"，免得上市连 HUD 都是错的。 */
    private static volatile boolean known;

    private RadarPowerState() {
    }

    /** 服务器回灌的一次状态。 */
    public static void accept(boolean value) {
        on = value;
        known = true;
    }

    /** 现在是不是处于"雷达关闭"，且这是服务器说的。 */
    public static boolean isOff() {
        return known && !on;
    }

    /** 玩家换座位/换世界时清一次，免得把上一台计算机的状态贴到下一台上。 */
    public static void forget() {
        on = true;
        known = false;
    }
}

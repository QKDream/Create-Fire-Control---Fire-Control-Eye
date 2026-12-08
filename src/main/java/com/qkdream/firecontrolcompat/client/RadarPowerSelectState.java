package com.qkdream.firecontrolcompat.client;

/**
 * 屏幕上这台计算机的<b>雷达开关</b>答应什么，服务器最后一次报过来的样子。
 *
 * <p>和 {@code SonarSelectInputState} 一模一样：这里只放设置页要画的字 —— 两个频点物品的名字
 * 和三条遥控通道的键名。开关本身在服务器上读计算机自己的文件，页面写一次、服务器报一次，
 * 被拒掉的绑定永远不会显示在这里。</p>
 */
public final class RadarPowerSelectState {

    private static String first = "";
    private static String second = "";
    private static String normalKey = "";
    private static String advancedKey = "";
    private static String keyboardKey = "";

    private RadarPowerSelectState() {
    }

    /** 收下服务器报的绑定。 */
    public static void accept(String first, String second, String normalKey, String advancedKey,
            String wirelessKey) {
        RadarPowerSelectState.first = clean(first);
        RadarPowerSelectState.second = clean(second);
        RadarPowerSelectState.normalKey = clean(normalKey);
        RadarPowerSelectState.advancedKey = clean(advancedKey);
        RadarPowerSelectState.keyboardKey = clean(wirelessKey);
    }

    /** 无线红石 A 那一半的物品名，没绑就是空串。 */
    public static String first() {
        return first;
    }

    /** 无线红石 B 那一半的物品名。 */
    public static String second() {
        return second;
    }

    /** 线控普通通道的键。 */
    public static String normalKey() {
        return normalKey;
    }

    /** 线控高级通道的键。 */
    public static String advancedKey() {
        return advancedKey;
    }

    /** 全键盘遥控器通道的键。 */
    public static String keyboardKey() {
        return keyboardKey;
    }

    private static String clean(String value) {
        return value == null ? "" : value;
    }
}

package com.qkdream.firecontrolcompat;

/**
 * 重型 / 超重型防空导弹的速度与过载表（按弹种查，不在发射逻辑里写死）。
 *
 * <h2>单位换算（三行，别混单位）</h2>
 *
 * <pre>
 * 1 格 = 1 m；20 tick/s；马赫按海平面 340 m/s
 *
 * 速度：马赫 → m/s → 格/tick
 *   重型 5 马赫 = 5 × 340 = 1700 m/s ÷ 20 = 85   格/tick
 *   超重 3 马赫 = 3 × 340 = 1020 m/s ÷ 20 = 51   格/tick
 *
 * 过载：ω = a / v，a = G × 9.8 m/s²（m/s² 与 格/s² 同值）
 *   重型  80G： 80 × 9.8 / 1700 = 0.46118 rad/s ÷ 20 = 0.023061 rad/tick
 *   超重  70G： 70 × 9.8 / 1020 = 0.67255 rad/s ÷ 20 = 0.033628 rad/tick
 *
 * 注：两者角速度相近是物理上正确的（同样"过载上限"、不同速度 ⇒ 角速度接近，
 *     但转弯半径 r = v²/a 反而超重型更小）。此处严格按给定数值实现，不做"手感"调整。
 * </pre>
 */
public final class AaMissileProfiles {

    /** 海平面声速，m/s。 */
    public static final double MACH_MPS = 340.0D;

    /** 一个弹种在"最大速度 / 最大转向"上的两个上限（后者已换算成弧度/tick）。 */
    public record Profile(double blocksPerTick, double radPerTick) {
    }

    /** 重型（48N6 类）：5 马赫、80 G（80×9.8/1700 = 0.46118 rad/s ÷ 20 = 0.023061 rad/tick ≈ 1.32°/tick）。 */
    public static final Profile HEAVY = new Profile(85.0D, 0.023061D);

    /** 超重型（S-125 类）：3 马赫、70 G。 */
    public static final Profile NEVA = new Profile(51.0D, 0.03363D);

    /**
     * 后续新增弹种：3 马赫、50 G。
     *
     * <pre>
     * 速度 3 马赫 = 3 × 340 = 1020 m/s ÷ 20 = 51 格/tick（与超重型同速）
     * 过载 50G：50 × 9.8 / 1020 = 0.4804 rad/s ÷ 20 = 0.02402 rad/tick
     * </pre>
     *
     * <p>与 {@link #NEVA} 分开一档而不是复用，是因为"多少 G"是弹种自己的属性：
     * 后续弹种掠海段要的是<b>平缓的转向</b>（50G 比 70G 更钝），复用会让它贴地时抖。</p>
     */

    private AaMissileProfiles() {
    }

    /**
     * 按弹种取表；{@code HIGH_SPEED} / {@code INFRARED} / {@code NORMAL} 返回 {@code null}
     * —— 调用方拿到 {@code null} 时保持现有行为不变。
     */
    public static Profile of(AaWeaponSlots.Kind kind) {
        if (kind == AaWeaponSlots.Kind.HEAVY) {
            return HEAVY;
        }
        if (kind == AaWeaponSlots.Kind.NEVA) {
            return NEVA;
        }
        return null;
    }
}

package com.qkdream.firecontrolcompat.esm;

import java.util.Locale;

/**
 * 可绑定的动作（绑定的"维度"）。
 *
 * <h2>为什么要有它</h2>
 *
 * <p>1.80 之前 {@code RadarPowerBind} 是"每台计算机一条 {@code Input}"，也就是说整套四通道绑定
 * （无线红石频率A/B、线控普通、线控高级、全键盘）只服务<b>一个</b>动作：雷达开关。ESM 的四条动作
 * 要复用同一套绑定，就必须把"一条 Input"扩成"动作 → Input"，这个枚举就是那张表的键。</p>
 *
 * <h2>两种触发语义（实现时必须照着做）</h2>
 *
 * <ul>
 *   <li>{@link #ESM_BARRAGE} —— <b>电平</b>：按住即开、松手即关，每 tick 读<b>当前</b>电平
 *       （无线红石读当前电平、线控/全键盘读当前按键），直接调
 *       {@code EsmBarrage.hold(player, via)} / {@code EsmBarrage.release(player)}；</li>
 *   <li>{@link #RADAR_POWER}、{@link #ESM_DECEIVE}、{@link #ESM_SUPPRESS}、{@link #ESM_TARGET_SELECT}
 *       —— <b>上升沿</b>：按下那一下触发一次（与现有雷达开关完全相同的语义）。</li>
 * </ul>
 *
 * <p>绑定存储的键用 {@link #id()}（小写下划线），日志里也用它：
 * {@code bind: action=ESM_BARRAGE via=wireline-normal state=on}。</p>
 *
 * <p><b>本文件的现状</b>：枚举与语义先落定（{@code RadarPowerBind} 改成
 * {@code Map<BindAction, Input>} 的那次改动会以它为键）。在那次原子改动完成之前，
 * 这里不参与运行时代码路径。</p>
 */
public enum BindAction {

    /** 雷达开关：上升沿。 */
    RADAR_POWER("radar_power", Semantics.EDGE),

    /** 欺骗性雷达干扰：上升沿，触发一次 40 s 的欺骗。 */
    ESM_DECEIVE("esm_deceive", Semantics.EDGE),

    /** 压制性雷达干扰：上升沿，触发一次 60 s 的压制。 */

    /** ECM 目标选择：上升沿，在威胁表里循环切换下一个目标。 */

    /** 全屏带阻塞干扰：<b>上升沿翻转</b>（一次开、再一次关；不再"按住即开"）。 */
    ESM_BARRAGE("esm_barrage", Semantics.EDGE);

    /** 触发语义。 */
    public enum Semantics {
        /** 上升沿触发一次。 */
        EDGE,
        /** 电平保持。 */
        LEVEL
    }

    private final String id;
    private final Semantics semantics;

    BindAction(String id, Semantics semantics) {
        this.id = id;
        this.semantics = semantics;
    }

    /** 持久化/日志用的稳定 id（小写下划线）。 */
    public String id() {
        return this.id;
    }

    public Semantics semantics() {
        return this.semantics;
    }

    /** 是不是"按住即开"的电平动作。 */
    public boolean level() {
        return this.semantics == Semantics.LEVEL;
    }

    /** 设置页「电子战」区那一行的标题键。 */
    public String labelKey() {
        return "gui.firecontrolcompat.bind." + this.id;
    }

    /** 从 id 或枚举名解析；不认识就是 {@code null}。 */
    public static BindAction of(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String wanted = text.trim().toLowerCase(Locale.ROOT);
        for (BindAction action : values()) {
            if (action.id.equals(wanted) || action.name().toLowerCase(Locale.ROOT).equals(wanted)) {
                return action;
            }
        }
        return null;
    }
}

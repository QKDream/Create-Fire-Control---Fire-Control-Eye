package com.hooya.stabilizedturret.content.controller;

import java.util.Locale;
import net.minecraft.network.chat.Component;

/**
 * 火控学 {@code BindingSlot} 的<b>替换版</b>（第 1 步：25 个常量，与上游逐一对应、顺序不变）。
 *
 * <p>这个文件<b>不</b>参与主编译，只在构建脚本里单独 javac，产物被复制成
 * {@code resources/compat/BindingSlot.replacement.class}，再由 {@code SlotReplacePlugin}
 * 在类加载期交给 ModLauncher。这样：不需要运行时拼字节码，编译期就能查错。</p>
 *
 * <p>中英文标签取自 {@code _slotdata/bindslot.json}（从未经控制台代码页的 UTF-8 常量池提取）。</p>
 */
public enum BindingSlot {
    BEARING("unassigned physical bearing", "未分配物理轴承"),
    YAW("direction bearing", "方向机"),
    PITCH("elevation bearing", "高低机"),
    SEAT("operator seat", "操作座椅"),
    CANNON_MOUNT("cannon mount", "火炮底座"),
    MISSILE_LAUNCHER("anti-tank missile launcher", "反坦克导弹发射器"),
    LASER_DESIGNATOR("retired laser designator", "已移除的激光制导器"),
    RADAR_BEARING("radar bearing", "雷达轴承"),
    AA_MISSILE_LAUNCHER("air-defense missile launcher", "防空导弹发射器"),
    CRUISE_MISSILE_LAUNCHER("cruise missile / vertical launcher", "巡航导弹 / 垂直发射器"),
    AIRCRAFT_MISSILE_RACK("aircraft weapon rack", "机载武器挂架"),
    AIRCRAFT_RADAR("aircraft radar", "机载雷达"),
    POD("electro-optical pod", "光电吊舱"),
    POD_YAW("pod direction bearing", "吊舱方向机"),
    POD_PITCH("pod elevation bearing", "吊舱高低机"),
    REMOTE_CONTROLLER_HUB("remote controller terminal", "普通遥控器终端"),
    TWEAKED_CONTROLLER_HUB("advanced controller terminal", "高级遥控器终端"),
    AIRCRAFT_ROCKET_POD("aircraft rocket pod", "机载火箭巢"),
    CANNON_TURRET_POD("aircraft cannon pod", "机炮吊舱"),
    COUNTERMEASURE_LAUNCHER("countermeasure launcher", "热诱弹发射器"),
    REMOTE_WEAPON_STATION("remote weapon station", "遥控武器站"),
    BALLISTIC_MISSILE_LAUNCHER("ballistic missile launcher", "弹道导弹发射架"),
    IFF_TRANSPONDER("IFF transponder", "敌我识别应答机"),
    FORWARD_INDICATOR("forward indicator", "前进方向指示器"),
    WIRELESS_CONTROLLER_HUB("wireless controller processor", "无线控制器信号处理器");

    private final String englishName;
    private final String chineseName;

    BindingSlot(String englishName, String chineseName) {
        this.englishName = englishName;
        this.chineseName = chineseName;
    }

    public String englishName() {
        return this.englishName;
    }

    public String chineseName() {
        return this.chineseName;
    }

    /**
     * 下一个槽位，<b>末尾回绕</b>。
     *
     * <p>与上游字节码逐条一致：{@code values()[(ordinal() + 1) % values().length]} —— 见
     * {@code javap -p -c}：{@code invokestatic values} → {@code ordinal} → {@code iadd 1}
     * → {@code values().length} → {@code irem} → {@code aaload}。所以最后一个之后回到第一个。</p>
     */
    public BindingSlot next() {
        BindingSlot[] all = values();
        return all[(this.ordinal() + 1) % all.length];
    }

    /** 与上游逐字一致：{@code name()} 小写后拼到固定前缀上。 */
    public Component displayName() {
        return Component.translatable(
                "screen.create_fire_control.device_type." + name().toLowerCase(Locale.ROOT));
    }
}

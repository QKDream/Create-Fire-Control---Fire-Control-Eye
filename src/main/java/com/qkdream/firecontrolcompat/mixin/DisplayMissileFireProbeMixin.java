package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity;
import com.qkdream.firecontrolcompat.FireControlCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 连接显示器的"发导弹"入口探针（<b>只读，不改变任何行为</b>）。
 *
 * <h2>为什么要这一行</h2>
 *
 * <p>现场：silo 里装了我们的重型防空导弹，玩家在<b>连接显示器</b>面板上按发射，结果
 * {@code silo launch: 0 / requestLaunch: 0 / aa-fireone: 0} —— 三个入口一次都没被调用，
 * 而 {@code silo model: hit} 有 198 条（silo 存在、渲染正常）。</p>
 *
 * <p>常量池实证（自研 class 解析器读 {@code ConnectedDisplayBlockEntity.class}）：显示器发导弹
 * 最终调用的是</p>
 *
 * <pre>MianbaoAirDefenseCompat.fireOne(Level, BindingRef)Z</pre>
 *
 * <p>—— 而<b>我们已经挂钩了这个两参重载</b>
 * （{@code MianbaoAirDefenseCompatMixin#firecontrolcompat$siloFireTwoArg}，HEAD/cancellable，
 * 委派给内部的 silo 发射）。所以"打不出去"不可能是"没有挂钩"，只可能是显示器在调用
 * {@code fireOne} <b>之前</b>就自己返回了。显示器那一段的前置条件只有三个（javap 实测的成员）：
 * {@code selectedWeapon}、{@code hasBoundMissileLauncher()}、以及每发之间的
 * {@code MISSILE_DEFENSE_FIRE_INTERVAL_TICKS} 冷却。</p>
 *
 * <p>这条探针把三个前置条件在<b>进入方法的第一行</b>打出来，于是下一场日志能直接指出是哪一个
 * 把这次按键挡掉的，不需要再猜。</p>
 */
@Mixin(ConnectedDisplayBlockEntity.class)
public abstract class DisplayMissileFireProbeMixin {

    /** 探针限频（毫秒）。 */
    @Unique
    private static long firecontrolcompat$lastMissileProbeLog;

    @Inject(method = "requestMissileFire", at = @At("HEAD"), require = 0)
    private void firecontrolcompat$probeMissileFire(CallbackInfoReturnable<Boolean> cir) {
        try {
            long now = System.currentTimeMillis();
            if (now - firecontrolcompat$lastMissileProbeLog < 250L) {
                return;
            }
            firecontrolcompat$lastMissileProbeLog = now;
            ConnectedDisplayBlockEntity self = (ConnectedDisplayBlockEntity) (Object) this;
            boolean hasLauncher = false;
            Object weapon = null;
            try {
                hasLauncher = self.hasBoundMissileLauncher();
            } catch (Throwable ignored) {
                hasLauncher = false;
            }
            try {
                weapon = self.getSelectedWeapon();
            } catch (Throwable ignored) {
                weapon = null;
            }
            FireControlCompat.LOGGER.info(
                    "display fire: entry=missile pos={} weapon={} hasLauncher={}",
                    self.getBlockPos().toShortString(), weapon, hasLauncher);
            java.util.List<ConnectedDisplayBlockEntity.Contact> contacts = null;
            try {
                contacts = self.getContacts();
            } catch (Throwable ignored) {
                contacts = null;
            }
            if (contacts == null) {
                return;
            }
            for (ConnectedDisplayBlockEntity.Contact contact : contacts) {
                if (contact == null || contact.key() == null || contact.key().id() == null) {
                    continue;
                }
                boolean selected;
                try {
                    selected = self.isSelected(contact);
                } catch (Throwable ignored) {
                    selected = false;
                }
                if (!selected) {
                    continue;
                }
                firecontrolcompat$injectTarget(self, contact);
                return;
            }
        } catch (Throwable ignored) {
            // 探针/注入失败都不影响上游发火
        }
    }

    /** 挑一台真实计算机（优先携带这个接触的），用上游同一套 arm 注入目标。 */
    @Unique
    private static void firecontrolcompat$injectTarget(ConnectedDisplayBlockEntity self,
            ConnectedDisplayBlockEntity.Contact contact) {
        net.minecraft.core.BlockPos hostPos = null;
        java.util.UUID lockedBefore = null;
        String matched = "none";
        try {
            for (var candidate : com.hooya.stabilizedturret.content.controller.ControllerTracker
                    .loadedControllers()) {
                if (candidate == null || candidate.isRemoved() || !candidate.isRadarActive()) {
                    continue;
                }
                if (!com.qkdream.firecontrolcompat.SableLevels.sameWorld(
                        candidate.getLevel(), self.getLevel())) {
                    continue;
                }
                // 优先级①：这台计算机的雷达表里**就有**这个接触。这是唯一能保证
                // leadPoint 后半段（getRadarContact）也成立的判据 —— 只按"锁定 id"挑
                // 会出现"计算机找到了、接触却不在它表里"，aim 依旧是 none。
                if (candidate.getRadarContact(contact.key().id()) != null) {
                    hostPos = candidate.getBlockPos();
                    lockedBefore = candidate.getRadarLockedSubLevelId();
                    matched = "contact";
                    break;
                }
                java.util.UUID locked = candidate.getRadarLockedSubLevelId();
                if (locked != null && locked.equals(contact.key().id())) {
                    hostPos = candidate.getBlockPos();
                    lockedBefore = locked;
                    matched = "lock";
                    break;
                }
                if (locked != null && "none".equals(matched)) {
                    // 优先级②：有锁定的任意一台（哪怕锁的不是这个目标）
                    hostPos = candidate.getBlockPos();
                    lockedBefore = locked;
                    matched = "any-locked";
                } else if (locked == null && "none".equals(matched)) {
                    // 优先级③：完全没有锁定的，只能当兜底，并明确标记粒度不足
                    hostPos = candidate.getBlockPos();
                    lockedBefore = null;
                    matched = "any-nolock";
                }
            }
        } catch (Throwable ignored) {
            hostPos = null;
        }
        boolean armed = false;
        net.minecraft.core.BlockPos hostWorld = null;
        if (hostPos != null) {
            // 只做诊断：把选中的计算器投影到世界打出来，和子层坐标对照。
            try {
                net.minecraft.world.level.Level hostLevel = null;
                for (var candidate : com.hooya.stabilizedturret.content.controller.ControllerTracker
                        .loadedControllers()) {
                    if (candidate != null && !candidate.isRemoved()
                            && candidate.getBlockPos().equals(hostPos)) {
                        hostLevel = candidate.getLevel();
                        break;
                    }
                }
                if (hostLevel != null) {
                    hostWorld = com.qkdream.firecontrolcompat.BeamLeadMark
                            .worldBlockOf(hostLevel, hostPos);
                }
            } catch (Throwable ignored) {
                hostWorld = null;
            }
            // 1.80（照抄涅瓦河）：**不再** arm 我们自己的 BeamLeadMark。重弹飞向哪个点，由
            // 面包学 AutoDefenseMissileGuidance 接管时写进弹里的那个联系决定（涅瓦河同一条链），
            // 接管窗口由 DisplayAaHandoff 在出弹前用面包学自己的 armNext 刷新。
            armed = false;
        }
        FireControlCompat.LOGGER.info(
                "display-inject: contact={} host={} hostWorld={} matched={} lockedBefore={}"
                        + " armed={} centre={}",
                contact.key().id(), hostPos == null ? "none" : hostPos.toShortString(),
                hostWorld == null ? "none" : hostWorld.toShortString(),
                matched, lockedBefore, armed, contact.center());
    }
}

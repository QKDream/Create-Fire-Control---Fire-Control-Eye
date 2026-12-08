package com.qkdream.firecontrolcompat.missile;

import com.hooya.stabilizedturret.content.controller.BindingRef;
import com.hooya.stabilizedturret.content.display.AutoDefenseMissileGuidance;
import com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.SableLevels;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 把"连接显示器已经决定要打的那一发"接到重弹的<b>出弹那一刻</b>。
 *
 * <h2>为什么需要它（照抄涅瓦河的唯一差别就在这里）</h2>
 *
 * <p>涅瓦河能正常飞行，不是因为它有自己的制导，而是因为面包学的
 * {@code AutoDefenseMissileGuidance} 把它接管了。接管发生在
 * {@code onEntityJoin} 里，判据是 {@code matchesPendingLaunch(missile)}：</p>
 *
 * <pre>
 * now - pending.armedAt &lt;= 2  ticks          （AutoDefenseMissileGuidance 字节码：ldc 2L、lsub、lcmp）
 * MianbaoAirDefenseCompat.getLauncherSpawnDistanceSqr(level, launcher, missile) &lt;= 144
 * </pre>
 *
 * <p>{@code armedAt} 是 {@code armNext(display, launcher, contact)} 被调用的那一刻，
 * 而显示器在 {@code requestMissileFire} 里调完 {@code armNext} 就立刻 {@code fireOne}——
 * 涅瓦河是方块本体，{@code tryLaunch} 当 tick 就 spawn，所以窗口成立。</p>
 *
 * <p>重弹走的是<b>垂直发射井</b>：{@code GroundMissileLauncherFireMixin} 要等
 * {@code HATCH_ANIMATION_TICKS}（20 tick）开盖才调 {@code tryLaunchSilo}，于是出弹时
 * {@code now - armedAt ≈ 20~30}，两 tick 的窗口早就过期 —— 接管不发生，弹身上就没有
 * {@code CreateFireControlDisplayGuided} / {@code CreateFireControlDisplayContact}，
 * 也就没有<b>区块票</b>，只剩数学飞行按 "没有目标" 直着走。</p>
 *
 * <p>所以这里做的事只有一件：记住显示器 {@code armNext} 的那份
 * {@code (display, launcher, contact)}，在重弹真正 spawn 之前用<b>面包学自己的
 * {@code armNext}</b> 再挂一次（{@code armedAt} 刷新成当前 tick）。之后接管、
 * 目标、区块票、13°/tick 的转向全部走涅瓦河同一条代码，我们没有一行自己的制导。</p>
 */
public final class DisplayAaHandoff {

    /**
     * 一份挂起到出弹为止的显示器发射。
     *
     * @param level     显示器所在的世界（用于判"同一个世界"）
     * @param armedAt   面包学的 {@code armNext} 被调用的时间（gameTime）
     * @param expiresAt 过了这个 tick 就丢掉，避免很久以后的一次发射被旧记录顶替
     */
    private record Pending(ConnectedDisplayBlockEntity display, BindingRef launcher,
            ConnectedDisplayBlockEntity.Contact contact, Level level, long armedAt, long expiresAt) {
    }

    /** 面包学同一时刻只会挂一份（{@code pending} 是单个 static），这里也只留最后一次。 */
    private static volatile Pending pending;

    /** 记录有效期：开盖 20 tick 之外再留一倍余量。 */
    private static final long LIFETIME_TICKS = 100L;

    /** 判"同一个发射器"的半径（格）。井口与绑定方块本来就差一两格。 */
    private static final double SAME_LAUNCHER_BLOCKS = 8.0D;

    private DisplayAaHandoff() {
    }

    /** 面包学 {@code armNext} 的 HEAD：记下这一次发射。 */
    public static void armed(ConnectedDisplayBlockEntity display, BindingRef launcher,
            ConnectedDisplayBlockEntity.Contact contact) {
        if (display == null || launcher == null || contact == null) {
            return;
        }
        Level level = display.getLevel();
        long now = level == null ? 0L : level.getGameTime();
        pending = new Pending(display, launcher, contact, level, now, now + LIFETIME_TICKS);
    }

    /** 面包学 {@code cancelNext} 的 HEAD：显示器自己撤掉了这一次发射。 */
    public static void cancelled(ConnectedDisplayBlockEntity display) {
        Pending current = pending;
        if (current != null && current.display() == display) {
            pending = null;
        }
    }

    /**
     * 出弹前把窗口刷新一次，让面包学的接管判据成立。
     *
     * @param level       导弹要被加进去的世界
     * @param launcherPos 这一发是从哪个方块打出去的（井头）
     * @return 是否真的重新挂了一次（判据用）
     */
    public static boolean rearmFor(Level level, BlockPos launcherPos) {
        Pending current = pending;
        if (current == null || level == null || launcherPos == null) {
            return false;
        }
        if (current.expiresAt() < level.getGameTime()) {
            pending = null;
            return false;
        }
        Level displayLevel = current.display().getLevel();
        if (current.display().isRemoved() || displayLevel == null
                || !SableLevels.sameWorld(displayLevel, level)) {
            return false;
        }
        BlockPos bound = current.launcher().pos();
        if (bound != null) {
            Vec3 from = Vec3.atCenterOf(bound);
            if (from.distanceTo(Vec3.atCenterOf(launcherPos)) > SAME_LAUNCHER_BLOCKS) {
                return false;
            }
        }
        try {
            // 面包学自己的入口：armedAt = 当前 tick，于是 matchesPendingLaunch 在 addFreshEntity
            // 触发的 EntityJoinLevelEvent 里成立，接管与区块票都由它完成。
            AutoDefenseMissileGuidance.armNext(current.display(), current.launcher(),
                    current.contact());
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("heavy-flight: rearm failed {}", String.valueOf(failure));
            return false;
        }
        FireControlCompat.LOGGER.info(
                "heavy-flight: rearm display={} launcher={} contact={} armedAt={} age={} ticks",
                current.display().getBlockPos().toShortString(),
                bound == null ? "none" : bound.toShortString(),
                current.contact().key() == null ? "none" : current.contact().key().id(),
                level.getGameTime(), level.getGameTime() - current.armedAt());
        return true;
    }
}

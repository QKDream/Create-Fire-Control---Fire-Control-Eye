package com.qkdream.firecontrolcompat.client;

import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.RocketArtilleryTable;
import java.lang.reflect.Field;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 头瞄的<b>客户端自算</b>状态：不问 payload 要任何开关，自己判断"玩家坐在座椅上 + 这个控制器绑的是
 * 火箭炮"，然后把头瞄当作开着处理。
 *
 * <h2>为什么不能只改 {@code isHeadAimEnabled()}</h2>
 *
 * <p>javap 数过：{@code ClientAimState} 的私有静态字段 {@code headAim} 在<b>13 处</b>被
 * {@code getstatic} 直接读，其中就包括相机链路
 * {@code shouldUseHeadAimThirdPersonFollow()}（它先 {@code getstatic headAim}，之后才问
 * {@code isGroundRadarCameraTracking()}）。只改方法返回值，相机那条路一点都看不到。
 * 所以两手都做：{@link #forceHeadAim()} 给方法 RETURN 分支用，{@link #forceField()} 反射把字段
 * 本身置 true。</p>
 *
 * <h2>为什么放在 {@code client} 包</h2>
 *
 * <p>这里引用了 {@code Minecraft}/{@code LocalPlayer}，专用服务端没有这些类。放在通用包里会让
 * 只跑服务端的机器在加载时炸掉，所以与 {@code HeadAimSelfCheck}（纯服务端判决）分开。</p>
 */
public final class HeadAimClientState {

    /** 上一次 payload 说 headAim 开着（只记录，不参与判定）。 */
    private static volatile boolean payloadHeadAim;

    /** 上一次 payload 说炮口瞄准点可用（只记录，不参与判定）。 */
    private static volatile boolean cannonAimAvailable;

    /** 上一次 payload 给的炮位坐标。 */
    private static volatile BlockPos payloadMount;

    /** 上一次 payload 说"坐在已绑定控制器上"。 */
    private static volatile boolean seatedAtBoundController;

    /** 上一次 payload 是否 active。 */
    private static volatile boolean active;

    /** 我们自己的判断：这个炮位是火箭炮底座。 */
    private static volatile boolean rocketMount;

    /** 炮位来源：{@code payload} / {@code scan} / {@code none}。 */
    private static volatile String mountFrom = "none";

    /** 自己扫到并缓存下来的炮位。 */
    private static volatile BlockPos scannedMount;

    private static long lastScan;

    private static long lastLog;

    private static boolean lastReady;

    private static Field headAimField;

    private static boolean fieldLooked;

    private static boolean fieldMissingLogged;

    /** {@code headaim: applied=…} 那一行打过没有。 */
    private static final java.util.concurrent.atomic.AtomicBoolean appliedLogged =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    private HeadAimClientState() {
    }

    /** 客户端 {@code ClientAimState#accept} 里调用，只记录 payload。 */
    public static void observe(boolean isActive, boolean headAim, boolean aimAvailable,
            BlockPos mountPos, boolean seated) {
        active = isActive;
        payloadHeadAim = headAim;
        cannonAimAvailable = aimAvailable;
        payloadMount = mountPos;
        seatedAtBoundController = seated;
    }

    /** 我们自己认定的炮位：先信 payload 的坐标（它无条件下发），再退回自己扫。 */
    public static BlockPos mount() {
        if (payloadMount != null) {
            mountFrom = "payload";
            return payloadMount;
        }
        Level level = level();
        if (level == null) {
            return null;
        }
        long now = level.getGameTime();
        if (lastScan == 0L || now - lastScan >= 20L) {
            lastScan = now;
            scannedMount = scan(level);
        }
        if (scannedMount != null) {
            mountFrom = "scan";
            return scannedMount;
        }
        mountFrom = "none";
        return null;
    }

    /** 8 格内找一个火箭炮方块（我们自己的判定，不看 payload 的开关）。 */
    private static BlockPos scan(Level level) {
        LocalPlayer player = player();
        if (player == null) {
            return null;
        }
        try {
            Vec3 centre = player.isPassenger() && player.getVehicle() != null
                    ? player.getVehicle().position() : player.position();
            BlockPos origin = BlockPos.containing(centre);
            for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-8, -6, -8),
                    origin.offset(8, 6, 8))) {
                if (RocketArtilleryTable.forMount(level, pos) != null) {
                    return pos.immutable();
                }
            }
        } catch (Throwable ignored) {
            // 扫不到就当没有
        }
        return null;
    }

    /** 玩家坐在座椅/载具上。 */
    public static boolean seated() {
        if (seatedAtBoundController) {
            return true;
        }
        LocalPlayer player = player();
        return player != null && player.isPassenger();
    }

    /**
     * 我们的条件：会话在、玩家坐着、炮位是火箭炮底座。
     *
     * <p><b>故意不看</b> {@code payloadHeadAim}，也<b>故意不看</b> {@code cannonAimAvailable} ——
     * 这两个正是上游在火箭炮上给不出来的东西。</p>
     */
    public static boolean ready() {
        // 总开关关着 ⇒ 客户端不认任何火箭炮头瞄（也不伪造 headAim）
        if (!com.qkdream.firecontrolcompat.RocketMounts.enabled()) {
            return false;
        }
        if (!active || !seated()) {
            return false;
        }
        BlockPos mount = mount();
        if (mount == null) {
            return false;
        }
        rocketMount = isRocketMount(level(), mount);
        return rocketMount;
    }

    /** {@code isHeadAimEnabled()} 的 RETURN 分支用。 */
    public static boolean forceHeadAim() {
        return ready();
    }

    /**
     * 反射把 {@code ClientAimState.headAim} 置 true，覆盖那 13 个直接读字段的地方。
     *
     * <p>第三方类，按要求不用 {@code @Shadow}；拿不到字段就退化为"只改方法返回值"并提示一次。</p>
     *
     * @return 字段真的被写成 true
     */
    public static boolean forceField() {
        // 总开关关着 ⇒ 一个字段都不改
        if (!com.qkdream.firecontrolcompat.RocketMounts.enabled()) {
            return false;
        }
        Field field = field();
        if (field == null) {
            return false;
        }
        try {
            field.setBoolean(null, true);
            if (appliedLogged.compareAndSet(false, true)) {
                FireControlCompat.LOGGER.info(
                        "headaim: applied=field-reflect ok=true field=ClientAimState.headAim"
                                + " mount={} dir={}", mount(), viewDirection());
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Field field() {
        if (!fieldLooked) {
            fieldLooked = true;
            try {
                Field found = Class.forName("com.hooya.stabilizedturret.client.ClientAimState")
                        .getDeclaredField("headAim");
                found.setAccessible(true);
                headAimField = found;
            } catch (Throwable ignored) {
                headAimField = null;
            }
        }
        return headAimField;
    }

    /** 客户端自算的方向：玩家视线。上游给不出方向时用它。 */
    public static Vec3 viewDirection() {
        LocalPlayer player = player();
        if (player == null) {
            return null;
        }
        try {
            Vec3 view = player.getViewVector(1.0F);
            return view == null || view.lengthSqr() < 1.0E-8D ? null : view.normalize();
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 客户端自算的瞄准原点：炮位的世界中心。 */
    public static Vec3 mountOrigin() {
        BlockPos mount = mount();
        if (mount == null) {
            return null;
        }
        return new Vec3(mount.getX() + 0.5D, mount.getY() + 0.5D, mount.getZ() + 0.5D);
    }

    /**
     * 一句话客户端判决（限频 1 秒；ready 变化立刻打）。
     *
     * <pre>headaim: client verdict=&lt;ready|blocked&gt; mount=&lt;pos|none&gt; seat=&lt;bool&gt;
     *   dir=&lt;x,y,z|none&gt; bypass=payload from=&lt;payload|scan|none&gt; …</pre>
     */
    public static void logClient() {
        Level level = level();
        long now = level == null ? 0L : level.getGameTime();
        boolean isReady = ready();
        if (lastLog != 0L && now - lastLog < 20L && isReady == lastReady) {
            return;
        }
        lastLog = now;
        lastReady = isReady;
        BlockPos mount = mount();
        Vec3 dir = viewDirection();
        try {
            FireControlCompat.LOGGER.info(
                    "headaim: client verdict={} mount={} seat={} dir={} bypass=payload from={}"
                            + " payloadHeadAim={} cannonAimAvailable={} active={} field={}",
                    isReady ? "ready" : "blocked",
                    mount == null ? "none" : String.valueOf(mount),
                    seated(),
                    dir == null ? "none"
                            : String.format(Locale.ROOT, "%.3f,%.3f,%.3f", dir.x, dir.y, dir.z),
                    mountFrom, payloadHeadAim, cannonAimAvailable, active,
                    field() != null ? "ok" : "missing");
        } catch (Throwable ignored) {
            // 诊断行不值得一次崩溃
        }
        if (field() == null && !fieldMissingLogged) {
            fieldMissingLogged = true;
            try {
                FireControlCompat.LOGGER.info(
                        "headaim: client warning=field-headAim-unavailable"
                                + " note=相机链路直接读字段，可能仍不生效");
            } catch (Throwable ignored) {
                // 同上
            }
        }
    }

    /** 这个坐标是不是火箭炮底座（客户端 level 也能查）。 */
    public static boolean isRocketMount(Level level, BlockPos pos) {
        try {
            return level != null && pos != null && RocketArtilleryTable.forMount(level, pos) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Level level() {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            return minecraft == null ? null : minecraft.level;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static LocalPlayer player() {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            return minecraft == null ? null : minecraft.player;
        } catch (Throwable ignored) {
            return null;
        }
    }
}

package com.qkdream.firecontrolcompat.mixin;

import com.qkdream.firecontrolcompat.EmpEffect;
import net.mcreator.myfirstmod.procedures.APS1sandworkProcedure;
import net.mcreator.myfirstmod.procedures.APS1workProcedure;
import net.mcreator.myfirstmod.procedures.APS2sandworkProcedure;
import net.mcreator.myfirstmod.procedures.APS2workProcedure;
import net.mcreator.myfirstmod.procedures.APS3sandworkProcedure;
import net.mcreator.myfirstmod.procedures.APS3workProcedure;
import net.mcreator.myfirstmod.procedures.ApsfiresmokeProcedure;
import net.mcreator.myfirstmod.procedures.Apsworks1roundsProcedure;
import net.mcreator.myfirstmod.procedures.Apsworks1roundsshaseProcedure;
import net.mcreator.myfirstmod.procedures.Apsworks2roundsshaseProcedure;
import net.mcreator.myfirstmod.procedures.Apsworks_2roundsProcedure;
import net.mcreator.myfirstmod.procedures.LegacyPre27APS1workProcedure;
import net.mcreator.myfirstmod.procedures.LegacyPre27ApsfiresmokeProcedure;
import net.mcreator.myfirstmod.procedures.PortableantiairsystemworkProcedure;
import net.mcreator.myfirstmod.procedures.Portableantimissileradarwork2Procedure;
import net.mcreator.myfirstmod.procedures.PortableantimissileradarworkProcedure;
import net.mcreator.myfirstmod.procedures.PortableantimissilesystemgoProcedure;
import net.mcreator.myfirstmod.procedures.Portableantimissilesystemwork2Procedure;
import net.mcreator.myfirstmod.procedures.PortableantimissilesystemworkProcedure;
import net.mcreator.myfirstmod.procedures.PortableapsworkProcedure;
import net.mcreator.myfirstmod.procedures.Secondaps1workProcedure;
import net.mcreator.myfirstmod.procedures.Secondaps1workshaseProcedure;
import net.mcreator.myfirstmod.procedures.Secondaps2workProcedure;
import net.mcreator.myfirstmod.procedures.Secondaps2workshaseProcedure;
import net.mcreator.myfirstmod.procedures.Secondaps3workProcedure;
import net.mcreator.myfirstmod.procedures.Secondaps3workshaseProcedure;
import net.mcreator.myfirstmod.procedures.Secondaps4workProcedure;
import net.mcreator.myfirstmod.procedures.Secondaps4workshaseProcedure;
import net.mcreator.myfirstmod.procedures.ThirdAPS1roundsonworkProcedure;
import net.mcreator.myfirstmod.procedures.ThirdAPS1roundsonshaseworkProcedure;
import net.mcreator.myfirstmod.procedures.ThirdAPS2roundsonworkProcedure;
import net.mcreator.myfirstmod.procedures.ThirdAPS2roundsonshaseworkProcedure;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * EMP blackout for 面包学's active protection.
 *
 * <p>Every launcher runs the same shape of block tick: one generated "work"
 * procedure scans the air around the mount for incoming ordnance and swats
 * whatever it finds, and the portable mounts feed their interception missiles
 * from the same kind of procedure. They all take the launcher's level and block
 * coordinates, so head injectors on this family blind the whole network at
 * once - the basic, sand and three- and four-round launchers, the larger second
 * and third generation mounts, the portable launcher, the portable anti-air and
 * anti-missile systems with their radar, and the smoke burst they all fire
 * through - and cancelling the call leaves the mounts loaded, armed and simply
 * blind until the burst fades.</p>
 */
@Mixin({
        APS1workProcedure.class,
        APS1sandworkProcedure.class,
        APS2workProcedure.class,
        APS2sandworkProcedure.class,
        APS3workProcedure.class,
        APS3sandworkProcedure.class,
        Apsworks1roundsProcedure.class,
        Apsworks1roundsshaseProcedure.class,
        Apsworks2roundsshaseProcedure.class,
        Apsworks_2roundsProcedure.class,
        Secondaps1workProcedure.class,
        Secondaps1workshaseProcedure.class,
        Secondaps2workProcedure.class,
        Secondaps2workshaseProcedure.class,
        Secondaps3workProcedure.class,
        Secondaps3workshaseProcedure.class,
        Secondaps4workProcedure.class,
        Secondaps4workshaseProcedure.class,
        ThirdAPS1roundsonworkProcedure.class,
        ThirdAPS1roundsonshaseworkProcedure.class,
        ThirdAPS2roundsonworkProcedure.class,
        ThirdAPS2roundsonshaseworkProcedure.class,
        PortableapsworkProcedure.class,
        PortableantiairsystemworkProcedure.class,
        PortableantimissilesystemworkProcedure.class,
        Portableantimissilesystemwork2Procedure.class,
        PortableantimissilesystemgoProcedure.class,
        PortableantimissileradarworkProcedure.class,
        Portableantimissileradarwork2Procedure.class,
        ApsfiresmokeProcedure.class,
        LegacyPre27APS1workProcedure.class,
        LegacyPre27ApsfiresmokeProcedure.class
})
public abstract class MianbaoApsWorkMixin {

    /**
     * 正在 tick 的那个近防炮方块的坐标。
     *
     * <p>{@code execute(LevelAccessor, double, double, double)} 的三个 double 就是这座炮自己的方块
     * 坐标，而玩家要的球心正是它 —— 但 {@code @Redirect} 只拿得到 {@code (world, type, box,
     * filter)}，拿不到那三个 double。所以三个 HEAD 注入顺手把它们记下来：单线程、且 redirect 就在
     * 这次 execute 的同步调用里，记下来的必然是这一座炮自己的坐标。</p>
     */
    private static double mountX;
    private static double mountY;
    private static double mountZ;
    private static boolean mountKnown;

    private static void firecontrolcompat$rememberMount(double x, double y, double z) {
        mountX = x;
        mountY = y;
        mountZ = z;
        mountKnown = true;
    }

    @Inject(
            method = "execute(Lnet/minecraft/world/level/LevelAccessor;DDD)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void firecontrolcompat$empBlackout(
            LevelAccessor world,
            double x,
            double y,
            double z,
            CallbackInfo ci
    ) {
        firecontrolcompat$rememberMount(x, y, z);
        if (EmpEffect.isDown(world, BlockPos.containing(x, y, z))) {
            ci.cancel();
        }
    }

    @Inject(
            method = "execute(Lnet/minecraft/world/level/LevelAccessor;DDDLnet/minecraft/world/entity/Entity;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void firecontrolcompat$empBlackoutFire(
            LevelAccessor world,
            double x,
            double y,
            double z,
            Entity target,
            CallbackInfo ci
    ) {
        firecontrolcompat$rememberMount(x, y, z);
        if (EmpEffect.isDown(world, BlockPos.containing(x, y, z))) {
            ci.cancel();
        }
    }

    @Inject(
            method = "execute(Lnet/minecraft/world/level/LevelAccessor;DDDLnet/minecraft/world/level/block/state/BlockState;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void firecontrolcompat$empBlackoutRadar(
            LevelAccessor world,
            double x,
            double y,
            double z,
            BlockState state,
            CallbackInfo ci
    ) {
        firecontrolcompat$rememberMount(x, y, z);
        if (EmpEffect.isDown(world, BlockPos.containing(x, y, z))) {
            ci.cancel();
        }
    }

    /**
     * Makes the mathematical rounds visible to the mount's own target scan.
     *
     * <h2>The bug this closes</h2>
     *
     * <p>Every one of these procedures enumerates what it may shoot at with exactly one call:</p>
     *
     * <pre>world.getEntitiesOfClass(Entity.class, new AABB(aim, aim).inflate(range), predicate)</pre>
     *
     * <p>A round flown in mathematical mode is <b>not in the level</b> - fire control's
     * {@code MathematicalMissileManager.capture} takes it on the way in, keeps its position and
     * velocity in its own table and cancels the join - so that call can never return one. The mount
     * therefore had a 数学弹 fly past its muzzle and never moved: the report "主动防御系统无法拦截数学弹"
     * is exactly this, and it is on the enumeration side, not on the interception side (the sweep in
     * {@code MathIntercept} already brings these rounds down when a shell passes within a fuse
     * radius).</p>
     *
     * <h2>Why a redirect on the call itself</h2>
     *
     * <p>The box handed to this method is the mount's own search box: its range, its aim point in
     * front of the launcher, and - because the call only happens inside the "powered" branch - its
     * own power gate. Hooking the call therefore needs no constant of ours and no re-implementation
     * of the procedure: whatever the mount would have looked at, this sees the same box at the same
     * moment. The EMP blackout above still wins, because a cancelled call never reaches here.</p>
     *
     * <h2>Why the descriptor is spelled out (the 1.80 defect)</h2>
     *
     * <p>1.80 hooked this with {@code method = "execute"} and nothing else, and that is why the
     * mount still did not fire. The pack's procedures are <b>overloaded</b>: every one of them has
     * a {@code execute(LevelAccessor, double, double, double)} - the shape the block's own
     * {@code tick} calls - and several also carry a
     * {@code execute(LevelAccessor, double, double, double, BlockState)} or a
     * {@code execute(LevelAccessor, double, double, double, Entity)}. A name without a descriptor
     * is not a target, it is a guess, and with {@code require = 0} the guess failing is silent. The
     * two hooks below name the two shapes that actually contain the scan, so each one either lands
     * or says so in the log.</p>
     *
     * <h2>Why the legacy procedures are in the list as well</h2>
     *
     * <p>2.6.9 keeps the pre-2.7 blocks callable: {@code APS1roundsonBlock},
     * {@code APS2roundsonBlock} and all four {@code SecondAPS*roundsonBlock} classes call
     * {@code APS1workProcedure.execute(LevelAccessor, D, D, D)}, and <b>that</b> method is a
     * one-line delegate to {@code LegacyPre27APS1workProcedure.execute(LevelAccessor, D, D, D)} -
     * which is where the {@code getEntitiesOfClass} call actually lives for those mounts. The 1.80
     * hook was attached to the delegate, so for the commonest APS block in the game the scan was
     * never seen at all, whatever the descriptor said. Both classes are in the list now.</p>
     *
     * <p>{@code require = 0} on purpose: this handler is attached to thirty-odd generated classes and
     * several of them (the radar and the smoke procedures) contain no such call at all. A build of
     * the pack that moves or renames it must lose the interception and nothing else.</p>
     *
     * <p>The {@code aps-redirect:} line printed by {@link #firecontrolcompat$scan} is the evidence
     * that decides the whole question: if it never appears the hook is not attached, and if it
     * appears with {@code math=0} the hook is attached and the lookup is what is wrong.</p>
     */
    @Redirect(
            method = "execute(Lnet/minecraft/world/level/LevelAccessor;DDD)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/LevelAccessor;getEntitiesOfClass(Ljava/lang/Class;"
                            + "Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"
            ),
            require = 0
    )
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static java.util.List firecontrolcompat$mathTargetsTriple(
            LevelAccessor world,
            Class type,
            net.minecraft.world.phys.AABB box,
            java.util.function.Predicate filter
    ) {
        return firecontrolcompat$scan(world, type, box, filter);
    }

    /**
     * The same hook for the procedures that take the mount's {@code BlockState} as a fifth argument
     * ({@code ApsType1/2/3GreenBlock} call this shape).
     */
    @Redirect(
            method = "execute(Lnet/minecraft/world/level/LevelAccessor;DDD"
                    + "Lnet/minecraft/world/level/block/state/BlockState;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/LevelAccessor;getEntitiesOfClass(Ljava/lang/Class;"
                            + "Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"
            ),
            require = 0
    )
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static java.util.List firecontrolcompat$mathTargetsState(
            LevelAccessor world,
            Class type,
            net.minecraft.world.phys.AABB box,
            java.util.function.Predicate filter
    ) {
        return firecontrolcompat$scan(world, type, box, filter);
    }

    /**
     * The mount's own scan, plus the mathematical rounds it could never see.
     *
     * <p>The level's answer is taken first and handed back <b>unchanged</b>: the mount's own loop
     * keeps working exactly as it did for the entities that really are in the level, and this hook
     * can only ever add a kill, never remove a target.</p>
     *
     * <p>This is also the one place that answers "did the injection land", so the report is printed
     * before any of the interception's own guards can return early.</p>
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static java.util.List firecontrolcompat$scan(
            LevelAccessor world,
            Class type,
            net.minecraft.world.phys.AABB box,
            java.util.function.Predicate filter
    ) {
        java.util.List found = world.getEntitiesOfClass(type, box, filter);
        long perfAt = com.qkdream.firecontrolcompat.PerfProbe.APS_HOOK.begin();
        try {
            // Unconditional on the first hits and every hundredth after that: the whole point of
            // this line is to be present whether or not anything is intercepted.
            com.qkdream.firecontrolcompat.missile.MathIntercept.reportApsRedirect(world, box,
                    found == null ? 0 : found.size());
        } catch (Throwable ignored) {
            // evidence must never take the mount's scan down
        }
        try {
            // 前置粗筛：这个 tick 天上没有数学弹时立刻返回。判据是这一 tick 的弹表（快照），不是
            // 包体自己的计数器，所以既不会漏掉"表里有弹、计数器却是 0"的那种情况，也不必每方块空转。
            if (com.qkdream.firecontrolcompat.missile.MathIntercept.hasMathRounds(world)) {
                // 玩家点名的判定：以这座 APS 方块为球心、半径取它自己的工作范围，数学弹的
                // 本 tick 线段与球相交就拦下来，并扣一发拦截弹。
                net.minecraft.world.phys.Vec3 centre = sphereCentre(box);
                double radius = sphereRadius(box);
                net.minecraft.core.BlockPos mountPos = BlockPos.containing(centre);
                firecontrolcompat$reportScan(world, mountPos, radius);
                com.qkdream.firecontrolcompat.missile.MathIntercept.interceptMathInSphere(
                        world, centre, radius, mountPos, null);
            }
        } catch (Throwable ignored) {
            // An interception is a bonus: the mount's own scan must never be lost to it.
        } finally {
            com.qkdream.firecontrolcompat.PerfProbe.APS_HOOK.record(perfAt);
        }
        return found;
    }

    /** 球心：优先用这次 tick 的那座炮自己的方块坐标，记不到才退回搜索盒中心。 */
    private static net.minecraft.world.phys.Vec3 sphereCentre(net.minecraft.world.phys.AABB box) {
        if (mountKnown) {
            return new net.minecraft.world.phys.Vec3(mountX + 0.5D, mountY + 0.5D, mountZ + 0.5D);
        }
        return box == null ? null : box.getCenter();
    }

    /** 每台炮上一次打 {@code aps-math: scan} 的时刻，20 tick 一行。 */
    private static final java.util.Map<BlockPos, Long> APS_SCAN_AT = new java.util.HashMap<>();

    /**
     * {@code aps-math: scan be=<pos> r=<r> math=<n> ammo=<n>} —— 证明"球在扫、弹药读到了"。
     *
     * <p>排查"拦不住"的第一条证据：{@code math=0} 说明数学弹表是空的（不是球的问题）；
     * {@code ammo=-1} 说明那个方块实体根本不是容器（弹药存在别处）；{@code ammo=0} 说明是空的。</p>
     */
    private static void firecontrolcompat$reportScan(
            LevelAccessor world, BlockPos mountPos, double radius) {
        try {
            if (!(world instanceof net.minecraft.server.level.ServerLevel level)) {
                return;
            }
            long now = level.getGameTime();
            Long last = APS_SCAN_AT.get(mountPos);
            if (last != null && now - last < 20L) {
                return;
            }
            if (APS_SCAN_AT.size() > 512) {
                APS_SCAN_AT.clear();
            }
            APS_SCAN_AT.put(mountPos, now);
            int math = com.qkdream.firecontrolcompat.missile.MathIntercept.mathRoundCount(world);
            int ammo = com.qkdream.firecontrolcompat.missile.MathIntercept.ammoAt(world, mountPos);
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "aps-math: scan be={} r={} math={} ammo={}",
                    mountPos.toShortString(), String.format(java.util.Locale.ROOT, "%.1f", radius),
                    math, ammo);
            firecontrolcompat$reportHook(mountPos);
        } catch (Throwable ignored) {
            // 一行证据不值得打断拦截
        }
    }

    /** 已经报过 {@code aps-work: hook applied} 的程序类名。 */
    private static final java.util.Set<String> APS_HOOK_REPORTED = new java.util.HashSet<>();

    /**
     * {@code aps-work: hook applied class=<…Procedure> mount=<pos>} —— 每个被注入的类首次一行。
     *
     * <p>"mixin 到底挂上没有"这个答案应该来自运行时，而不是来自 json：这一行只在
     * {@code getEntitiesOfClass} 的 redirect 真的被某个 procedure 调到时才出现，并带上那个
     * procedure 的类名，所以"哪一个近防炮型号挂上了"一目了然。类名从栈上读（redirect 内联在
     * procedure 的 {@code execute} 里，上一帧就是它）。</p>
     */
    private static void firecontrolcompat$reportHook(BlockPos mountPos) {
        try {
            String name = "?";
            for (StackTraceElement frame : Thread.currentThread().getStackTrace()) {
                String cls = frame.getClassName();
                if (cls != null && cls.endsWith("Procedure") && !cls.contains("MianbaoApsWorkMixin")) {
                    name = cls.substring(cls.lastIndexOf('.') + 1);
                    break;
                }
            }
            if (!APS_HOOK_REPORTED.add(name)) {
                return;
            }
            if (APS_HOOK_REPORTED.size() > 64) {
                APS_HOOK_REPORTED.clear();
            }
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "aps-work: hook applied class={} mount={}", name, mountPos.toShortString());
        } catch (Throwable ignored) {
            // 同上
        }
    }

    /** 半径：这座炮自己的搜索盒（也就是它 procedure 里的 range），读不到就用常量 24。 */
    private static double sphereRadius(net.minecraft.world.phys.AABB box) {
        double fallback = APS_MATH_SPHERE_RADIUS;
        if (box == null) {
            return fallback;
        }
        double radius = Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) / 2.0D;
        if (!Double.isFinite(radius) || radius < 1.0D) {
            return fallback;
        }
        // 夹在 [4, 96]：一个朝天的搜索盒可能被拉得很长，杀伤半径不该跟着变成几百格。
        return Math.max(4.0D, Math.min(96.0D, radius));
    }

    /** 读不到 procedure 的 range 时用的杀伤半径，格（玩家可据此调）。 */
    private static final double APS_MATH_SPHERE_RADIUS = 24.0D;
}

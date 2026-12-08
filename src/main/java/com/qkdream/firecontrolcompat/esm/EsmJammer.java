package com.qkdream.firecontrolcompat.esm;

import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.datalink.DatalinkLinks;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * ESM 的硬件前提：这台火控计算机必须<b>绑定了面包学的电子干扰吊舱</b>。
 *
 * <h2>那个方块到底是什么（实测结论）</h2>
 *
 * <ul>
 *   <li>注册名：<b>{@code mianbaos_modernwarfare:electronic_jaming_pod}</b>
 *       （证据：包内 {@code assets/mianbaos_modernwarfare/blockstates/electronic_jaming_pod.json}
 *       与两个语言文件里的 {@code block.mianbaos_modernwarfare.electronic_jaming_pod}）；</li>
 *   <li>类：{@code net.mcreator.myfirstmod.block.ElectronicJamingPodBlock extends Block}，
 *       带 {@code FACING} 朝向、有形状/透光覆写；</li>
 *   <li><b>没有 BlockEntity</b>（包里没有 {@code entity/ElectronicJamingPod*}），是纯装饰方块。</li>
 * </ul>
 *
 * <p>所以绑定只能按<b>方块坐标</b>记（我们自己的 {@link DatalinkLinks} 本来就是"计算机 → 坐标"，
 * 正好够用），而它出现在火控学绑定界面里靠的是 {@code DatalinkBindableMixin} 在
 * {@code detectBindingSlot} 里按注册名认领 —— 没有 BE 也不影响，那一步只需要坐标。</p>
 *
 * <p>门控：{@link EsmJamming#deceive}、{@link EsmJamming#suppress}、{@link EsmBarrage#hold} 在没有
 * 吊舱时返回 {@code esm: block reason=no-jammer}，其它行为一概不动。</p>
 */
public final class EsmJammer {

    /** 面包学电子干扰吊舱的注册名。 */
    public static final ResourceLocation POD_ID =
            ResourceLocation.fromNamespaceAndPath("mianbaos_modernwarfare", "electronic_jaming_pod");

    /** 每台计算机上一次打过日志的绑定状态，避免每 tick 一行。 */
    private static final Map<BlockPos, Boolean> LOGGED = new ConcurrentHashMap<>();
    private static final Map<BlockPos, Long> LEDGER_AT = new ConcurrentHashMap<>();

    private EsmJammer() {
    }

    /** 这个坐标上是面包学那块电子干扰吊舱吗（按注册名判断，它没有方块实体）。 */
    public static boolean isPod(Level level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return false;
        }
        try {
            return POD_ID.equals(BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 绑到这台计算机上的吊舱坐标；没有就是 {@code null}。
     *
     * <p>读的是 {@link PodSlot}（声呐那套"SavedData + 镜像 + 设置页一行"），不再读
     * {@code DatalinkLinks} 的列表；旧数据由 {@code PodSlot} 在首次读取时从 links 迁移。</p>
     */
    /**
     * 扳手绑定：把某个干扰吊舱坐标记到这台计算机名下（写 {@link PodSlot}，也就是 `bound()` 读的同一本账）。
     *
     * <p>吊舱是面包学的方块（`mianbaos_modernwarfare:electronic_jaming_pod`，无 BlockEntity），
     * 所以关系只能存在我们自己的坐标表里 —— 与数据链同一套思路：按坐标记、可解绑。</p>
     */
    public static boolean bind(Level level, StabilizerControllerBlockEntity controller, BlockPos pod) {
        if (level == null || controller == null || pod == null) {
            return false;
        }
        boolean isPod = isPod(level, pod);
        FireControlCompat.LOGGER.info("pod-slot: set-start controller={} pod={} is-pod={}",
                controller.getBlockPos().toShortString(), pod.toShortString(), isPod);
        boolean ok = isPod && PodSlot.set(level, controller, pod);
        LOGGED.remove(controller.getBlockPos());
        double dist = Math.sqrt(controller.getBlockPos().distSqr(pod));
        FireControlCompat.LOGGER.info("esm: bind controller={} pod={} ok={} dist={} pod-id={}",
                controller.getBlockPos().toShortString(), pod.toShortString(), ok,
                String.format(java.util.Locale.ROOT, "%.1f", dist), POD_ID);
        return ok;
    }

    /** 解除这台计算机的吊舱绑定（潜行右键）。 */
    public static boolean unbind(Level level, StabilizerControllerBlockEntity controller) {
        if (level == null || controller == null) {
            return false;
        }
        BlockPos previous = podFor(controller);
        boolean ok = PodSlot.set(level, controller, null);
        LOGGED.remove(controller.getBlockPos());
        FireControlCompat.LOGGER.info("esm: unbind controller={} pod={} ok={}",
                controller.getBlockPos().toShortString(),
                previous == null ? "-" : previous.toShortString(), ok);
        return ok;
    }

    public static BlockPos podFor(StabilizerControllerBlockEntity controller) {
        if (controller == null || controller.getLevel() == null) {
            return null;
        }
        try {
            BlockPos pod = PodSlot.of(controller.getLevel(), controller);
            reportSlotRead(controller, pod);
            return pod;
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("esm: slot-read controller={} level={} found=none err={}",
                    controller.getBlockPos().toShortString(),
                    com.qkdream.firecontrolcompat.SableLevels.describe(controller.getLevel()),
                    failure.getClass().getSimpleName());
            return null;
        }
    }

    private static final Map<BlockPos, Long> SLOT_READ_AT = new ConcurrentHashMap<>();

    /** 读账判据（每台 100 tick 一行）：哪本账、哪个 Level、读到什么。 */
    private static void reportSlotRead(StabilizerControllerBlockEntity controller, BlockPos pod) {
        try {
            long now = controller.getLevel().getGameTime();
            BlockPos key = controller.getBlockPos();
            Long last = SLOT_READ_AT.get(key);
            if (last != null && now - last < 100L) {
                return;
            }
            SLOT_READ_AT.put(key, now);
            FireControlCompat.LOGGER.info("esm: slot-read controller={} level={} found={} raw={}",
                    key.toShortString(),
                    com.qkdream.firecontrolcompat.SableLevels.describe(controller.getLevel()),
                    pod == null ? "none" : pod.toShortString(),
                    PodSlot.keyOfPos(controller.getLevel(), key));
        } catch (Throwable ignored) {
            // 一行诊断不值得打断
        }
    }

    /** 这台计算机有没有吊舱（并借此打一行证据）。 */
    public static boolean bound(StabilizerControllerBlockEntity controller) {
        BlockPos pod = podFor(controller);
        boolean bound = pod != null;
        if (controller != null) {
            BlockPos key = controller.getBlockPos();
            Long last = LEDGER_AT.get(key);
            long now = controller.getLevel() == null ? 0L : controller.getLevel().getGameTime();
            if (last == null || now - last >= 200L) {
                LEDGER_AT.put(key, now);
                FireControlCompat.LOGGER.info("esm: bindings controller={} pod={}",
                        key.toShortString(), pod == null ? "none" : pod.toShortString());
            }
        }
        if (controller != null) {
            BlockPos key = controller.getBlockPos();
            Boolean previous = LOGGED.get(key);
            if (previous == null || previous != bound) {
                LOGGED.put(key, bound);
                FireControlCompat.LOGGER.info(
                        "ecm: jammer={} ok={} controller={}",
                        bound ? POD_ID + "@" + pod.toShortString() : "-", bound,
                        key.toShortString());
                FireControlCompat.LOGGER.info("esm: jammer controller={} pod={} bound={}",
                        key.toShortString(),
                        bound ? POD_ID + "@" + pod.toShortString() : "-", bound);
            }
        }
        return bound;
    }

    /** 一次性忘掉日志状态（换世界时）。 */
    public static void forget() {
        LOGGED.clear();
    }
}

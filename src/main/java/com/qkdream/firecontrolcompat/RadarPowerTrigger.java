package com.qkdream.firecontrolcompat;

import com.hooya.stabilizedturret.content.controller.BindingRef;
import com.hooya.stabilizedturret.content.controller.RemoteControlTracker;
import com.hooya.stabilizedturret.content.controller.RemoteControllerCompat;
import com.hooya.stabilizedturret.content.controller.RemoteTerminalDetector;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 雷达开关"这一下到底该拨哪一台"：判据行 {@code radar-power: trigger …} 与精确单播都在这里。
 *
 * <h2>为什么要挑</h2>
 *
 * <p>同一个遥控键可以被<b>好几台</b>计算机同时绑上（{@link RadarPowerBind#shareCount} 就是那个数，
 * 判据里的 {@code shared-key}）。只按一次键，如果每台看见信号就各自拨一下，结果是一按拨掉一排雷达 ——
 * 玩家要的是"我操作的那一台"。所以 {@code shared-key > 1} 时改<b>精确单播</b>：
 * 只让其中唯一一台生效，其余记 {@code others}，一行日志写清谁被应用了。</p>
 *
 * <h2>怎么认定"那一台"</h2>
 *
 * <ol>
 *   <li>先看<b>谁在操作</b>：{@link RemoteControlTracker#findActivePlayer} 只对玩家真正握着的那一台
 *       返回人，所以它天然是唯一一台；</li>
 *   <li>没有人在操作（例如无线红石那边的脉冲）时，退回<b>离终端最近</b>的那一台。比较的是
 *       {@link SubLevelPositions#worldCenter} 投影出来的世界坐标，不是方块坐标 —— 子层上的计算机
 *       方块坐标和世界里看到的位置不是一回事，直接比 {@link BlockPos} 会挑错台。</li>
 * </ol>
 *
 * <p>绑定本身的身份就是"坐标 + 子层 id"（{@link RadarNameStore#keyOf}：有子层写
 * {@code s:<uuid>}，没有写 {@code p:<dimension>:<long>}），所以哪一台是"目标"在存档里本来就是
 * 明确的，这里只是把那个身份拿来比较。</p>
 */
public final class RadarPowerTrigger {

    /** 判据行限频：内容不变时每台至少隔这么多 tick 才允许再打一行。 */
    private static final int THROTTLE_TICKS = 20;

    /** 内容不变时的兜底心跳（tick）。 */
    private static final int HEARTBEAT_TICKS = 200;

    /** 每台计算机上一次打判据的 tick（{@link #observe} 用）。 */
    private static final Map<StabilizerControllerBlockEntity, Long> LAST_OBSERVED =
            new IdentityHashMap<>();

    /** 上一次判据的内容签名（变了立刻打）。 */
    private static final Map<StabilizerControllerBlockEntity, String> LAST_SIG =
            new IdentityHashMap<>();

    /** 一次判定的结果：谁被应用、一共几台共用这个键、其余几台被跳过。 */
    public record Decision(String key, int sharedKey, List<BlockPos> targets, BlockPos applied,
            int others) {

        public boolean isApplied() {
            return this.applied != null;
        }

        /** {@code targets=[x, y, z]} 那一段。 */
        public String targetsText() {
            StringBuilder text = new StringBuilder("[");
            for (int index = 0; index < this.targets.size(); index++) {
                if (index > 0) {
                    text.append(", ");
                }
                text.append(shortOf(this.targets.get(index)));
            }
            return text.append(']').toString();
        }

        /** {@code applied=x, y, z} 那一段；没应用写 {@code -}。 */
        public String appliedText() {
            return this.applied == null ? "-" : shortOf(this.applied);
        }

        private static String shortOf(BlockPos pos) {
            return pos == null ? "-" : pos.toShortString();
        }
    }

    private RadarPowerTrigger() {
    }

    /**
     * 判据行（限频 20 tick）：这台计算机的雷达开关现在绑在哪个键上、是开是关、这个键几台共用。
     *
     * <p>从 {@code RadarPowerControllerMixin} 那处 {@code RadarPower.isOff(controller)} 的调用点进来。
     * 那个方法每 tick 会被问很多次（扫描、RWR、ARM 都要问），所以这里必须限频 —— 不限频就是把
     * 一行日志打成掉帧源。</p>
     */
    public static void observe(StabilizerControllerBlockEntity controller) {
        long started = PerfProbe.RADAR_TRIGGER.begin();
        try {
            if (controller == null || controller.isRemoved()) {
                return;
            }
            Level level = controller.getLevel();
            if (level == null || level.isClientSide) {
                return;
            }
            RadarPowerBind.Bound bound = RadarPowerBind.activeBinding(level, controller);
            if (!bound.configured()) {
                // 雷达开关一个键都没绑：这条判据对这台计算机没有意义。
                return;
            }
            if (RadarPower.isAircraftRadar(controller)) {
                // 机载雷达不归本模组的开关管：不报 trigger 判据，免得看起来像"我们的键在管它"。
                return;
            }
            long now = level.getGameTime();
            Long last = LAST_OBSERVED.get(controller);
            if (last != null && now - last < THROTTLE_TICKS) {
                return;
            }
            int shared = RadarPowerBind.shareCount(level,
                    com.qkdream.firecontrolcompat.esm.BindAction.RADAR_POWER, bound.type(),
                    bound.key());
            boolean on = RadarPower.isOn(controller);
            String signature = bound.key() + "|" + Math.max(1, shared) + "|" + on;
            boolean same = signature.equals(LAST_SIG.get(controller));
            if (same && last != null && now - last < HEARTBEAT_TICKS) {
                return;
            }
            LAST_OBSERVED.put(controller, now);
            LAST_SIG.put(controller, signature);
            FireControlCompat.LOGGER.info(
                    "radar-power: trigger key={} target={} on={} shared-key={}",
                    bound.key(), controller.getBlockPos().toShortString(),
                    on ? "on" : "off", Math.max(1, shared));
        } catch (Throwable ignored) {
            // 一行判据不值得把一个每 tick 被问很多次的方法弄抛。
        } finally {
            PerfProbe.RADAR_TRIGGER.record(started);
        }
    }

    /**
     * 这一次按下该不该由 {@code controller} 来拨；以及判据要报的那几个值。
     *
     * <p>{@code type} 为 {@code null} 表示这条不是遥控通道（无线红石频点对），没有"共用同一个键"
     * 的概念，直接算这一台。</p>
     */
    public static Decision decide(StabilizerControllerBlockEntity controller,
            RemoteControllerCompat.Type type, String key) {
        BlockPos self = controller == null ? BlockPos.ZERO
                : controller.getBlockPos().immutable();
        try {
            Level level = controller == null ? null : controller.getLevel();
            if (level == null || type == null || key == null || key.isBlank()) {
                return new Decision(key, 1, List.of(self), controller == null ? null : self, 0);
            }
            int shared = RadarPowerBind.shareCount(level,
                    com.qkdream.firecontrolcompat.esm.BindAction.RADAR_POWER, type, key);
            if (shared <= 1) {
                return new Decision(key, Math.max(1, shared), List.of(self), self, 0);
            }
            List<StabilizerControllerBlockEntity> sharers = RadarPowerBind.sharers(level,
                    com.qkdream.firecontrolcompat.esm.BindAction.RADAR_POWER, type, key);
            if (sharers.isEmpty()) {
                return new Decision(key, shared, List.of(self), self, 0);
            }
            StabilizerControllerBlockEntity target = operated(sharers, type);
            if (target == null) {
                target = nearest(level, sharers, controller, type);
            }
            if (target == null) {
                target = controller;
            }
            List<BlockPos> targets = new ArrayList<>();
            targets.add(target.getBlockPos().immutable());
            int others = Math.max(0, sharers.size() - 1);
            return new Decision(key, shared, targets, target.getBlockPos().immutable(), others);
        } catch (Throwable ignored) {
            return new Decision(key, 1, List.of(self), self, 0);
        }
    }

    /** 有没有一台正被人握着（那就是目标）。 */
    private static StabilizerControllerBlockEntity operated(
            List<StabilizerControllerBlockEntity> sharers, RemoteControllerCompat.Type type) {
        try {
            for (StabilizerControllerBlockEntity candidate : sharers) {
                if (RemoteControlTracker.findActivePlayer(candidate, type) != null) {
                    return candidate;
                }
            }
        } catch (Throwable ignored) {
            // 读不到会话就当没人操作，退回"最近的一台"
        }
        return null;
    }

    /**
     * 没人在操作时挑最近的一台：锚点是那台终端的世界中心，距离按
     * {@link SubLevelPositions#worldCenter} 投影后的世界坐标算。
     */
    private static StabilizerControllerBlockEntity nearest(Level level,
            List<StabilizerControllerBlockEntity> sharers, StabilizerControllerBlockEntity from,
            RemoteControllerCompat.Type type) {
        Vec3 anchor = anchorOf(level, from, type);
        StabilizerControllerBlockEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (StabilizerControllerBlockEntity candidate : sharers) {
            try {
                Vec3 center = SubLevelPositions.worldCenter(level, candidate.getBlockPos());
                double distance = center.distanceToSqr(anchor);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = candidate;
                }
            } catch (Throwable ignored) {
                // 这一台投影不出来就跳过
            }
        }
        return best;
    }

    /** 锚点：终端在世界里的中心；没有终端就用这台计算机自己的中心。 */
    private static Vec3 anchorOf(Level level, StabilizerControllerBlockEntity from,
            RemoteControllerCompat.Type type) {
        try {
            BindingRef hub = from.getBinding(RemoteTerminalDetector.slotFor(type));
            if (hub != null) {
                return SubLevelPositions.worldCenter(level, hub.pos());
            }
        } catch (Throwable ignored) {
            // 退到计算机自己的中心
        }
        return SubLevelPositions.worldCenter(level, from.getBlockPos());
    }

    /** 服务器停掉时把限频表清掉。 */
    public static void clear() {
        LAST_OBSERVED.clear();
        LAST_SIG.clear();
    }
}

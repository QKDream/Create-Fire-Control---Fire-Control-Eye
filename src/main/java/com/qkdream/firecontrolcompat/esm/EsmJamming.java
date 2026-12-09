package com.qkdream.firecontrolcompat.esm;

import com.hooya.stabilizedturret.content.controller.ControllerTracker;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.FireControlCompat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * ESM 干扰（第一版：<b>欺骗性</b>）。
 *
 * <h2>语义</h2>
 *
 * <p>本机被敌方雷达照射时（火控学的 RWR 威胁表里有一条指向我们的照射源），开启欺骗干扰会让
 * <b>对方那台雷达</b>上多出 {@link #FAKE_COUNT} 个假目标：位置在本机周围 ±{@link #SPREAD} 格内、
 * 速度与本机一致、持续 {@link #DECEIVE_TICKS}（40 s），结束后冷却 {@link #COOLDOWN_TICKS}（60 s）。</p>
 *
 * <h2>注入点</h2>
 *
 * <p>与数据链共用同一个注入点：{@code ControllerRadarScanMixin} 的尾巴（在接触表写回之前）。
 * 假目标的 UUID 由 {@code seed + index} 稳定生成，所以 40 s 内每 2 tick 重算一次也是同一批位置
 * （不抖），结束即整批消失 —— 不需要单独的清理任务。</p>
 *
 * <h2>本版范围</h2>
 *
 * <p>已实现：欺骗性（3.1）、互斥与冷却（3.3）、日志与状态机（3.5 的服务端部分）。</p>
 * <p>{@code TODO(esm)}：压制性（3.2，假弹药 + ARM 优先）、全屏带阻塞（3.4）、四种绑定通道
 * （无线红石/线控普通/线控高级/全键盘）与 HUD 倒计时。目前用命令
 * {@code /firecontrolcompat esm deceive} 触发，绑定框架接入时命令保留作调试入口。</p>
 */
public final class EsmJamming {

    /** 一次欺骗生成几个假目标。 */
    public static final int FAKE_COUNT = 4;

    /** 假目标在本机周围的最大偏移，格。 */
    public static final double SPREAD = 23.0D;   // 假目标离本体约 15~23 格（用户要求拉开）

    /** 欺骗持续 tick（40 s）。 */
    public static final int DECEIVE_TICKS = 800;

    /** 冷却 tick（60 s）。 */
    public static final int COOLDOWN_TICKS = 1200;

    /** 每个状态的记录：谁、对哪台雷达、什么时候结束。 */
    private record Deception(UUID owner, BlockPos victim, long until, long cooldownUntil,
            Vec3 centre, Vec3 velocity, long seed) {
    }

    /** 按受害者（被打扰的雷达）索引的进行中欺骗。 */
    private static final Map<BlockPos, Deception> ACTIVE = new ConcurrentHashMap<>();

    /** 每个 ESM 使用者的冷却到什么时候（key = 玩家 UUID）。 */
    private static final Map<UUID, Long> COOLDOWN = new ConcurrentHashMap<>();

    private EsmJamming() {
    }

    /** 压制性干扰：被锁定的那台雷达 + 结束时间。 */
    private record Suppress(UUID owner, BlockPos victim, long until, long seed) {
    }

    /** 按受害者索引的进行中压制。 */
    private static final Map<BlockPos, Suppress> SUPPRESSING = new ConcurrentHashMap<>();

    /** 假弹药：接触 + 出生 tick + 寿命。 */
    private record FakeMissile(StabilizerControllerBlockEntity.RadarContact contact, long born,
            long lifetime) {
    }

    /** 每台雷达当前在场的假弹药。 */
    private static final Map<BlockPos, List<FakeMissile>> MISSILES = new ConcurrentHashMap<>();

    /** 压制持续 tick（60 s），无冷却。 */
    public static final int SUPPRESS_TICKS = 1200;

    /** 假弹药上限。 */
    public static final int MAX_FAKE_MISSILES = 24;

    /** 每 20 tick 生成 1~2 条。 */
    private static final int SPAWN_INTERVAL = 20;

    /** 当前干扰模式，给 HUD 与日志用：{@code idle|deceive|suppress|barrage}。 */
    public static String mode(Level level) {
        long now = level == null ? 0L : level.getGameTime();
        for (Suppress suppress : SUPPRESSING.values()) {
            if (suppress.until() > now) {
                return "suppress";
            }
        }
        for (Deception deception : ACTIVE.values()) {
            if (deception.until() > now) {
                return "deceive";
            }
        }
        return "idle";
    }

    /** 当前模式还剩多少 tick（没有进行中的就是 0）。 */
    public static int remainingTicks(Level level) {
        if (level == null) {
            return 0;
        }
        long now = level.getGameTime();
        long best = 0L;
        for (Suppress suppress : SUPPRESSING.values()) {
            best = Math.max(best, suppress.until() - now);
        }
        for (Deception deception : ACTIVE.values()) {
            best = Math.max(best, deception.until() - now);
        }
        return (int) Math.max(0L, best);
    }

    /** 压制模式下被锁定的雷达位置，没有就是 null。 */
    public static BlockPos suppressTarget(Level level) {
        if (level == null) {
            return null;
        }
        long now = level.getGameTime();
        for (Suppress suppress : SUPPRESSING.values()) {
            if (suppress.until() > now) {
                return suppress.victim();
            }
        }
        return null;
    }

    /** 这个是"被压制锁定"的雷达吗（ARM 优先用它）。 */
    public static boolean isSuppressed(Level level, BlockPos radar) {
        if (level == null || radar == null) {
            return false;
        }
        Suppress suppress = SUPPRESSING.get(radar);
        return suppress != null && suppress.until() > level.getGameTime();
    }

    /** 冷却剩余秒数（向上取整）。 */
    public static int cooldownSeconds(Level level) {
        if (level == null) {
            return 0;
        }
        long now = level.getGameTime();
        int seconds = 0;
        for (Long until : COOLDOWN.values()) {
            if (until != null && until > now) {
                seconds = Math.max(seconds, (int) Math.ceil((until - now) / 20.0D));
            }
        }
        return seconds;
    }

    /**
     * 开启一次欺骗干扰。
     *
     * @return {@code true} 表示真的开启了；否则原因已写在日志里
     */
    public static boolean deceive(ServerPlayer player) {
        return deceive(player, null);
    }

    /**
     * 同 {@link #deceive(ServerPlayer)}，但<b>由谁触发就查哪台计算机</b>。
     *
     * <p>老签名只能从玩家反查控制器（{@code DatalinkNetwork.operatorController}），玩家坐在一台
     * 没有被数据链认领的计算机上时永远反查不到 → 一路 {@code reason=no-jammer}。触发链手上本来
     * 就有那台控制器，直接传进来即可。</p>
     *
     * @param from 触发这台动作的计算机；{@code null} 时退回老的反查路径
     */
    public static boolean deceive(ServerPlayer player,
            com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity from) {
        if (player == null || !(player.level() instanceof ServerLevel level)) {
            return false;
        }
        long now = level.getGameTime();
        UUID owner = player.getUUID();
        // 硬件前提：这台计算机必须绑定了面包学的电子干扰吊舱。
        com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity operator =
                from != null ? from
                        : com.qkdream.firecontrolcompat.datalink.DatalinkNetwork
                                .operatorController(player);
        FireControlCompat.LOGGER.info(
                "esm-debug: deceive enter player={} controller={} bound={} threats={} cooldown={}",
                owner, operator == null ? "-" : operator.getBlockPos().toShortString(),
                operator != null && EsmJammer.bound(operator),
                operator == null ? 0 : operator.getRadarContacts() == null ? 0 : operator.getRadarContacts().size(),
                COOLDOWN.getOrDefault(owner, 0L));
        if (operator == null || !EsmJammer.bound(operator)) {
            FireControlCompat.LOGGER.info("esm: block reason=no-jammer player={}", owner);
            return false;
        }
        purge(level, now);
        Long until = COOLDOWN.get(owner);
        if (until != null && until > now) {
            FireControlCompat.LOGGER.info("esm: block reason=cooldown until={} left={}t",
                    until, until - now);
            return false;
        }
        for (Deception deception : ACTIVE.values()) {
            if (deception.until() > now) {
                FireControlCompat.LOGGER.info("esm: block reason=busy mode=deceive victim={}",
                        deception.victim().toShortString());
                return false;
            }
        }
        // 被照射：RWR 威胁表里要有指向本机、且能对上某一台雷达计算机的照射源。
        // 欺骗应当作用在**所有**正在照到我的雷达上（只挑一台的话，玩家坐在自己计算机前永远看不到）。
        java.util.List<StabilizerControllerBlockEntity> victims = illuminatedRadars(level, player);
        if (victims.isEmpty()) {
            FireControlCompat.LOGGER.info("esm: block reason=no-threat player={} pos={}",
                    owner, player.blockPosition().toShortString());
            return false;
        }
        Vec3 centre = player.position();
        Vec3 velocity = player.getDeltaMovement();
        long seed = (long) player.getX() * 341873128712L + (long) player.getZ() * 132897987541L;
        StabilizerControllerBlockEntity operatorController = operator;
        int count = 0;
        for (StabilizerControllerBlockEntity victim : victims) {
            Deception deception = new Deception(owner, victim.getBlockPos().immutable(),
                    now + DECEIVE_TICKS, now + DECEIVE_TICKS + COOLDOWN_TICKS,
                    centre, velocity, seed);
            ACTIVE.put(deception.victim(), deception);
            count++;
            FireControlCompat.LOGGER.info(
                    "esm: deceive on until={} cd-until={} fakes={} victim={} visible={}",
                    deception.until(), deception.cooldownUntil(), FAKE_COUNT,
                    deception.victim().toShortString(),
                    operatorController != null && operatorController.getBlockPos()
                            .equals(deception.victim()));
        }
        if (count == 0) {
            FireControlCompat.LOGGER.info("esm: block reason=no-threat player={}", owner);
            return false;
        }
        COOLDOWN.put(owner, now + DECEIVE_TICKS + COOLDOWN_TICKS);
        return true;
    }

    /**
     * 开一次压制性干扰（3.2）：被锁定的那台雷达上出现大量假弹药，60 s，无冷却。
     *
     * <p>目标由 {@link #selectNext} 在"能照到我们的雷达"之间循环；假弹药按每 20 tick 1~2 条注入，
     * 上限 {@link #MAX_FAKE_MISSILES} 条在场，寿命 40~100 tick、速度 1.5~4.0 格/tick、方向随机
     * （固定 seed 可复现）。</p>
     */
    public static boolean suppress(ServerPlayer player) {
        // TODO(disabled): 定向压制暂时停用。
        FireControlCompat.LOGGER.info("esm: disabled suppress");
        if (true) {
            return false;
        }

        if (player == null || !(player.level() instanceof ServerLevel level)) {
            return false;
        }
        long now = level.getGameTime();
        com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity operator =
                com.qkdream.firecontrolcompat.datalink.DatalinkNetwork.operatorController(player);
        FireControlCompat.LOGGER.info(
                "esm-debug: suppress enter player={} controller={} bound={} threats={}",
                player.getUUID(), operator == null ? "-" : operator.getBlockPos().toShortString(),
                operator != null && EsmJammer.bound(operator),
                operator == null ? 0 : operator.getRadarContacts() == null ? 0 : operator.getRadarContacts().size());
        if (operator == null || !EsmJammer.bound(operator)) {
            FireControlCompat.LOGGER.info("esm: block reason=no-jammer player={}", player.getUUID());
            return false;
        }
        purge(level, now);
        for (Deception deception : ACTIVE.values()) {
            if (deception.until() > now) {
                FireControlCompat.LOGGER.info("esm: block reason=busy mode=deceive");
                return false;
            }
        }
        for (Suppress suppress : SUPPRESSING.values()) {
            if (suppress.until() > now) {
                FireControlCompat.LOGGER.info("esm: block reason=busy mode=suppress");
                return false;
            }
        }
        if (com.qkdream.firecontrolcompat.esm.EsmBarrage.active()) {
            FireControlCompat.LOGGER.info("esm: block reason=busy mode=barrage");
            return false;
        }
        List<StabilizerControllerBlockEntity> candidates = illuminatedRadars(level, player);
        if (candidates.isEmpty()) {
            FireControlCompat.LOGGER.info("esm: block reason=no-threat player={}", player.getUUID());
            return false;
        }
        BlockPos chosenPos = selectNext(level, player, candidates);
        if (chosenPos == null) {
            return false;
        }
        Suppress suppress = new Suppress(player.getUUID(), chosenPos.immutable(),
                now + SUPPRESS_TICKS, chosenPos.asLong() * 7717L);
        SUPPRESSING.put(suppress.victim(), suppress);
        MISSILES.remove(suppress.victim());
        FireControlCompat.LOGGER.info("esm: suppress on until={} target={} fakes=0",
                suppress.until(), suppress.victim().toShortString());
        return true;
    }

    /** {@code esm_target_select}：在威胁表里循环切换锁定的雷达。 */
    public static BlockPos selectNext(Level level, ServerPlayer player,
            List<StabilizerControllerBlockEntity> candidates) {
        // TODO(disabled): 目标选择暂时停用（避免与绑定流程互相干扰）。
        FireControlCompat.LOGGER.info("esm: disabled target-select");
        if (true) {
            return null;
        }
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        StabilizerControllerBlockEntity self =
                com.qkdream.firecontrolcompat.datalink.DatalinkNetwork.operatorController(player);
        if (self == null || !EsmJammer.bound(self)) {
            FireControlCompat.LOGGER.info("esm: block reason=no-jammer player={}",
                    player == null ? "-" : player.getUUID());
            return null;
        }
        for (StabilizerControllerBlockEntity radar : candidates) {
            try {
                FireControlCompat.LOGGER.info("esm: select-cand radar={} hasUs=true dist={} seen={}",
                        radar.getBlockPos().toShortString(),
                        String.format(java.util.Locale.ROOT, "%.1f", usDistance(radar, player)),
                        radar.getRadarContacts() == null ? 0 : radar.getRadarContacts().size());
            } catch (Throwable ignored) {
                // 一行诊断不影响选择
            }
        }
        int index = Math.floorMod(selectCursor(player), candidates.size());
        StabilizerControllerBlockEntity chosen = candidates.get(index);
        advanceCursor(player);
        FireControlCompat.LOGGER.info("esm: select pool={} target={} index={}/{}",
                candidates.size(), chosen.getBlockPos().toShortString(), index + 1, candidates.size());
        return chosen.getBlockPos().immutable();
    }

    private static final Map<UUID, Integer> SELECT_CURSOR = new ConcurrentHashMap<>();

    private static int selectCursor(ServerPlayer player) {
        return SELECT_CURSOR.getOrDefault(player.getUUID(), 0);
    }

    private static void advanceCursor(ServerPlayer player) {
        SELECT_CURSOR.merge(player.getUUID(), 1, Integer::sum);
    }

    /**
     * ECM/RWR 威胁表：**只在它的接触表里真的有我们**的雷达才算"发现了我"。
     *
     * <p>用户要求"目标选择只能选 ECM 发现的目标"：所以这里不再用"附近开机的雷达"，而是逐台看
     * {@code getRadarContacts()} 里有没有一条落在玩家附近（±24 格）的接触 —— 那就是它在照我。</p>
     */
    private static List<StabilizerControllerBlockEntity> illuminatedRadars(ServerLevel level,
            ServerPlayer player) {
        List<StabilizerControllerBlockEntity> radars = new ArrayList<>();
        for (StabilizerControllerBlockEntity controller : ControllerTracker.loadedControllers()) {
            if (controller == null || controller.isRemoved() || controller.getLevel() != level) {
                continue;
            }
            if (!controller.isRadarActive()) {
                continue;
            }
            // 只收"方块实体确实存在"的雷达：见过的虚空坐标就是没有 BE 的 pos。
            boolean valid;
            try {
                valid = controller.getLevel() != null && controller.getLevel()
                        .getBlockEntity(controller.getBlockPos()) instanceof StabilizerControllerBlockEntity;
            } catch (Throwable ignored) {
                valid = false;
            }
            boolean hasUs = hasUsAsContact(controller, player);
            double dist = usDistance(controller, player);
            FireControlCompat.LOGGER.info(
                    "esm: select-cand radar={} be={} hasUs={} dist={} seen={} valid={}",
                    controller.getBlockPos().toShortString(),
                    valid ? "StabilizerControllerBlockEntity" : "none", hasUs,
                    dist < 0.0D ? "none" : String.format(java.util.Locale.ROOT, "%.1f", dist),
                    controller.getRadarContacts() == null ? 0 : controller.getRadarContacts().size(),
                    valid);
            if (!valid || !hasUs) {
                continue;
            }
            radars.add(controller);
        }
        radars.sort(java.util.Comparator.comparingDouble(
                controller -> usDistance(controller, player)));
        return radars;
    }

    /** ECM"发现了我"的判定半径，格（用户指定 48）。 */
    public static final double ECM_HIT_RADIUS = 48.0D;

    /** 这台雷达的接触表里有没有一条落在玩家 `ECM_HIT_RADIUS` 内（并给出最近距离）。 */
    private static double usDistance(StabilizerControllerBlockEntity controller, ServerPlayer player) {
        try {
            java.util.List<StabilizerControllerBlockEntity.RadarContact> contacts =
                    controller.getRadarContacts();
            if (contacts == null) {
                return -1.0D;
            }
            double best = -1.0D;
            for (StabilizerControllerBlockEntity.RadarContact contact : contacts) {
                if (contact == null || contact.center() == null) {
                    continue;
                }
                double distance = Math.sqrt(contact.center().distanceToSqr(player.position()));
                if (best < 0.0D || distance < best) {
                    best = distance;
                }
            }
            return best;
        } catch (Throwable ignored) {
            return -1.0D;
        }
    }

    /** 这台雷达的接触表里有没有一条落在玩家附近（即它在照我）。 */
    private static boolean hasUsAsContact(StabilizerControllerBlockEntity controller,
            ServerPlayer player) {
        // 严格判定：必须真的找到一条接触（distance >= 0）且落在 ECM_HIT_RADIUS 内。
        // 之前 -1.0 这个"没找到"的哨兵被当成"找到了"，于是池子里混进了根本没照到我的雷达。
        double distance = usDistance(controller, player);
        return distance >= 0.0D && distance <= ECM_HIT_RADIUS;
    }

    /** 假弹药：按节奏生成、过期清掉、上限截断。 */
    private static List<StabilizerControllerBlockEntity.RadarContact> suppressFakes(Level level,
            BlockPos victim, long seed) {
        long now = level.getGameTime();
        List<FakeMissile> missiles = MISSILES.computeIfAbsent(victim, key -> new ArrayList<>());
        missiles.removeIf(missile -> missile == null || now - missile.born() > missile.lifetime());
        long lastBorn = missiles.isEmpty() ? Long.MIN_VALUE : missiles.get(missiles.size() - 1).born();
        boolean due = lastBorn == Long.MIN_VALUE || now - lastBorn >= SPAWN_INTERVAL;
        if (due && missiles.size() < MAX_FAKE_MISSILES) {
            java.util.Random random = new java.util.Random(seed + now / SPAWN_INTERVAL);
            int count = 1 + random.nextInt(2);
            for (int index = 0; index < count && missiles.size() < MAX_FAKE_MISSILES; index++) {
                StabilizerControllerBlockEntity.RadarContact contact =
                        fakeMissile(victim, seed, now, random, index);
                if (contact != null) {
                    missiles.add(new FakeMissile(contact, now, 40L + random.nextInt(61)));
                }
            }
        }
        List<StabilizerControllerBlockEntity.RadarContact> out = new ArrayList<>(missiles.size());
        for (FakeMissile missile : missiles) {
            if (missile != null) {
                out.add(missile.contact());
            }
        }
        return out;
    }

    /** 一条假弹药：从雷达周围某个方向以 1.5~4.0 格/tick 朝它飞来。 */
    private static StabilizerControllerBlockEntity.RadarContact fakeMissile(BlockPos victim, long seed,
            long now, java.util.Random random, int index) {
        Vec3 centre = Vec3.atCenterOf(victim);
        double angle = random.nextDouble() * Math.PI * 2.0D;
        double radius = 180.0D + random.nextDouble() * 120.0D;
        double speed = 1.5D + random.nextDouble() * 2.5D;
        Vec3 at = centre.add(Math.cos(angle) * radius, random.nextDouble() * 60.0D + 20.0D,
                Math.sin(angle) * radius);
        Vec3 velocity = centre.subtract(at).normalize().scale(speed);
        UUID id = new UUID(seed + now * 31L + index, 0x4D49535300000000L + index);
        AABB box = new AABB(at.x - 1.5D, at.y - 1.5D, at.z - 1.5D,
                at.x + 1.5D, at.y + 1.5D, at.z + 1.5D);
        try {
            return new StabilizerControllerBlockEntity.RadarContact(id, at, velocity, box,
                    java.util.Set.of(id), true);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 把某台雷达该看到的假目标交出去（由雷达扫描的注入点调用）。 */
    public static List<StabilizerControllerBlockEntity.RadarContact> fakesFor(
            StabilizerControllerBlockEntity controller) {
        try {
            if (controller == null || !(controller.getLevel() instanceof ServerLevel level)) {
                return List.of();
            }
            if (ACTIVE.isEmpty()) {
                return List.of();
            }
            Suppress suppress = SUPPRESSING.get(controller.getBlockPos());
            if (suppress != null && suppress.until() > level.getGameTime()) {
                return suppressFakes(level, suppress.victim(), suppress.seed());
            }
            Deception deception = ACTIVE.get(controller.getBlockPos());
            if (deception == null) {
                return List.of();
            }
            long now = level.getGameTime();
            if (deception.until() <= now) {
                purge(level, now);
                return List.of();
            }
            List<StabilizerControllerBlockEntity.RadarContact> fakes = new ArrayList<>(FAKE_COUNT);
            int before = controller.getRadarContacts() == null ? 0 : controller.getRadarContacts().size();
            for (int index = 0; index < FAKE_COUNT; index++) {
                Vec3 offset = offsetFor(deception.seed(), index);
                Vec3 at = deception.centre().add(offset);
                AABB box = new AABB(at.x - 2.0D, at.y - 1.0D, at.z - 2.0D,
                        at.x + 2.0D, at.y + 2.0D, at.z + 2.0D);
                UUID id = fakeId(deception.seed(), index);
                try {
                    fakes.add(new StabilizerControllerBlockEntity.RadarContact(id, at,
                            deception.velocity(), box, java.util.Set.of(id), false));
                } catch (Throwable ignored) {
                    // 构造器形状变了就整批放弃，不影响真实接触
                }
            }
            INJECTED_AT.put(controller.getBlockPos(), now);
            // 证据 ①：这一轮注入给哪台雷达、注入了几条、目标表前后多大。
            FireControlCompat.LOGGER.info(
                    "esm-debug: deceive inject radar={} fakes={} contactsBefore={} tick={}",
                    controller.getBlockPos().toShortString(), fakes.size(), before, now);
            return fakes;
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("esm: fake build failed: {}", failure.toString());
            return List.of();
        }
    }

    /** 固定 seed ⇒ 40 s 内同一批偏移，位置不抖。 */
    private static Vec3 offsetFor(long seed, int index) {
        java.util.Random random = new java.util.Random(seed * 31L + index);
        double angle = random.nextDouble() * Math.PI * 2.0D;
        double radius = 2.0D + random.nextDouble() * (SPREAD - 2.0D);
        double height = random.nextDouble() * 6.0D - 1.0D;
        return new Vec3(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
    }

    /**
     * 假目标 id：只由 {@code (会话 seed, 序号)} 决定，<b>不含 tick</b>。
     *
     * <p>高位标记 {@code 0x45534D44}（"ESMD"）用来在接触表里认出我们自己的假目标。</p>
     */
    private static UUID fakeId(long seed, int index) {
        return new UUID(seed + index * 7919L, 0x45534D4400000000L + index);
    }

    /**
     * 谁在照射本机：遍历雷达计算机，取一台"雷达开着、且本机在它的接触表里或距离足够近"的。
     *
     * <p>这是对 RWR 威胁表的一次简化：真正的威胁判定在 {@code RwrThreatFilterMixin} 那边，这里
     * 只要一台"能照到我们"的计算机，够用来决定假目标往谁的表里塞。</p>
     */
    private static StabilizerControllerBlockEntity illuminatedBy(ServerLevel level, ServerPlayer player) {
        StabilizerControllerBlockEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (StabilizerControllerBlockEntity controller : ControllerTracker.loadedControllers()) {
            if (controller == null || controller.isRemoved() || controller.getLevel() != level) {
                continue;
            }
            if (!controller.isRadarActive()) {
                continue;
            }
            double distance = Vec3.atCenterOf(controller.getBlockPos())
                    .distanceTo(player.position());
            if (distance < bestDistance) {
                bestDistance = distance;
                best = controller;
            }
        }
        return best;
    }

    /** 清掉过期的欺骗与冷却（证据 ③：过期时这一批撤了几条、还剩几个会话）。 */
    private static void purge(Level level, long now) {
        int before = ACTIVE.size();
        ACTIVE.entrySet().removeIf(entry -> entry.getValue().until() <= now);
        COOLDOWN.entrySet().removeIf(entry -> entry.getValue() <= now);
        if (ACTIVE.size() != before) {
            FireControlCompat.LOGGER.info("esm-debug: deceive expire removed={} alive={}",
                    before - ACTIVE.size(), ACTIVE.size());
        }
    }

    /**
     * 证据 ②：这台雷达下一次扫描时还看得到假目标吗。
     *
     * <p>由 {@code ControllerRadarScanMixin} 在写回之后调用：它按 {@code stillHasFakes} 直接回答
     * "注入有没有活过一次扫描" —— 这正是"注入了但没生效"最关键的一条。</p>
     */
    public static void reportNextScan(StabilizerControllerBlockEntity controller, long now) {
        try {
            if (controller == null || ACTIVE.isEmpty()) {
                return;
            }
            Long injected = INJECTED_AT.get(controller.getBlockPos());
            if (injected == null) {
                return;
            }
            java.util.List<StabilizerControllerBlockEntity.RadarContact> contacts =
                    controller.getRadarContacts();
            int total = contacts == null ? 0 : contacts.size();
            boolean still = false;
            if (contacts != null) {
                Deception deception = ACTIVE.get(controller.getBlockPos());
                for (StabilizerControllerBlockEntity.RadarContact contact : contacts) {
                    if (contact != null && contact.subLevelId() != null && deception != null
                            && contact.subLevelId().equals(fakeId(deception.seed(), 0))) {
                        still = true;
                        break;
                    }
                }
            }
            FireControlCompat.LOGGER.info(
                    "esm-debug: deceive next-scan radar={} contacts={} stillHasFakes={} ticksSinceInject={}",
                    controller.getBlockPos().toShortString(), total, still, now - injected);
        } catch (Throwable ignored) {
            // 一行诊断不值得打断扫描
        }
    }

    /** 每台雷达上一次注入的时刻（证据 ② 用）。 */
    private static final Map<BlockPos, Long> INJECTED_AT = new ConcurrentHashMap<>();
}

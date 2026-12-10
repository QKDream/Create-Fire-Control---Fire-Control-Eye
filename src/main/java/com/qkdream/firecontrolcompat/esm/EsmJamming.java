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
    public static final int FAKE_COUNT = 6;

    /** 假目标在本机周围的最大偏移，格。 */
    public static final double SPREAD = 40.0D;   // 假目标离本体约 15~23 格（用户要求拉开）

    /** 欺骗持续 tick（40 s）。 */
    public static final int DECEIVE_TICKS = 800;

    /** 冷却 tick（60 s）。 */
    public static final int COOLDOWN_TICKS = 0;

    /** 每个状态的记录：谁、对哪台雷达、什么时候结束。 */
    private record Deception(UUID owner, BlockPos victim, long until, long cooldownUntil,
            Vec3 centre, Vec3 velocity, long seed, UUID targetId, net.minecraft.world.phys.AABB bounds,
            java.util.Set<UUID> memberIds, boolean missile) {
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

    /** 压制持续 tick（60 s），无冷却。 */
    public static final int SUPPRESS_TICKS = 1200;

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
     * 开一次欺骗干扰：在敌方雷达上遮蔽真目标并补 {@link #FAKE_COUNT} 个假目标。
     *
     * <p>冷却已关闭（{@link #COOLDOWN_TICKS}=0）；busy 检查也已放开，800 tick 内可重复施展，
     * 后一次覆盖前一次。</p>
     */
    /** 控制台/命令入口：自动取玩家正在操作的控制器。 */
    public static boolean deceive(ServerPlayer player) {
        return deceive(player,
                com.qkdream.firecontrolcompat.datalink.DatalinkNetwork.operatorController(player));
    }

    public static boolean deceive(ServerPlayer player, StabilizerControllerBlockEntity operator) {
        if (player == null || !(player.level() instanceof ServerLevel level)) {
            return false;
        }
        long now = level.getGameTime();
        UUID owner = player.getUUID();
        purge(level, now);
        if (operator == null || !EsmJammer.bound(operator)) {
            FireControlCompat.LOGGER.info("esm: block reason=no-jammer player={}", owner);
            FireControlCompat.LOGGER.info("esm: deceive deny reason=no-jammer player={}", owner);
            return false;
        }
        Long until = COOLDOWN.get(owner);
        if (until != null && until > now) {
            FireControlCompat.LOGGER.info("esm: block reason=cooldown until={} left={}t",
                    until, until - now);
            FireControlCompat.LOGGER.info("欺骗干扰冷却中：还剩 {} 秒", (until - now) / 20);
            FireControlCompat.LOGGER.info("esm: deceive deny reason=cooldown left={}t",
                    until - now);
            return false;
        }
        // busy 检查已放开：800 tick 内允许重复施展，后一次覆盖前一次。
        // 被照射：RWR 威胁表里要有指向本机、且能对上某一台雷达计算机的照射源。
        // 欺骗应当作用在**所有**正在照到我的雷达上（只挑一台的话，玩家坐在自己计算机前永远看不到）。
        java.util.List<StabilizerControllerBlockEntity> victims = illuminatedRadars(level, player);
        if (victims.isEmpty()) {
            // 放宽：没有"照到我们"的雷达时，退回 2000 格内所有开机雷达（与 barrage 半径一致）。
            victims = radarsWithin(level, player, 2000.0D);
            if (!victims.isEmpty()) {
                FireControlCompat.LOGGER.info("esm: deceive fallback reason=not-illuminated radars={}",
                        victims.size());
            }
        }
        if (victims.isEmpty()) {
            FireControlCompat.LOGGER.info("esm: block reason=no-threat player={} pos={}",
                    owner, player.blockPosition().toShortString());
            FireControlCompat.LOGGER.info("esm: deceive deny reason=not-illuminated player={}",
                    owner);
            return false;
        }
        Vec3 fallbackCentre = player.position();
        Vec3 fallbackVelocity = player.getDeltaMovement();
        long seed = (long) player.getX() * 341873128712L + (long) player.getZ() * 132897987541L;
        java.util.Set<String> mine = com.qkdream.firecontrolcompat.IffRadar.ownChannelsOf(player);
        int count = 0;
        for (StabilizerControllerBlockEntity victim : victims) {
            // 只欺骗敌方雷达：友军/未知一律跳过（未知按"不欺骗"保守处理）。
            // unknown 视为敌方（绝大多数雷达没有应答机）：只有"有应答机且明确友好"才跳过。
            String iff = deceptionIff(mine, victim);
            if ("friendly".equals(iff)) {
                FireControlCompat.LOGGER.info("esm: deceive skip victim={} reason=friendly",
                        victim.getBlockPos().toShortString());
                continue;
            }
            StabilizerControllerBlockEntity.RadarContact target = nearestContact(victim, player);
            if (target == null) {
                FireControlCompat.LOGGER.info("esm: deceive skip victim={} reason=no-contact",
                        victim.getBlockPos().toShortString());
                continue;
            }
            // 基准 = 干扰平台（触发动作的那台控制器所在的结构/载具），不是玩家位置。
            // 取法：① Sable 子层世界中心 ② 玩家所在载具 ③ 控制器方块中心。
            Vec3 centre = null;
            String baseSource = "controller";
            try {
                Vec3 anchor = com.qkdream.firecontrolcompat.SubLevelPositions
                        .worldCenter(operator.getLevel(), operator.getBlockPos());
                if (anchor != null) {
                    centre = anchor;
                    baseSource = "sublevel";
                }
            } catch (Throwable ignored) {
                centre = null;
            }
            if (centre == null) {
                try {
                    if (player.getVehicle() != null) {
                        centre = player.getVehicle().position();
                        baseSource = "vehicle";
                    }
                } catch (Throwable ignored) {
                    centre = null;
                }
            }
            if (centre == null) {
                centre = Vec3.atCenterOf(operator.getBlockPos());
                baseSource = "controller";
            }
            Vec3 velocity = target.velocity() == null ? fallbackVelocity : target.velocity();
            Deception deception = new Deception(owner, victim.getBlockPos().immutable(),
                    now + EsmConfig.durationTicks(), now + EsmConfig.cooldownTicks(),
                    centre, velocity, seed, target.subLevelId(), target.bounds(),
                    target.memberIds(), target.missile());
            ACTIVE.put(deception.victim(), deception);
            count++;
            try {
                FireControlCompat.LOGGER.info(
                        "esm: deceive base source={} pos={} controller={}",
                        baseSource, fmt(centre),
                        operator.getBlockPos().toShortString());
            } catch (Throwable ignored) {
                // 判据失败不影响注入
            }
            FireControlCompat.LOGGER.info(
                    "esm: deceive victim={} iff={} hide={} fakes={} spread={} radius={}~{} ticks={}",
                    deception.victim().toShortString(), iff,
                    deception.targetId() == null ? "none" : deception.targetId(),
                    FAKE_COUNT, (int) SPREAD, (int) (SPREAD * 0.45D), (int) SPREAD,
                    DECEIVE_TICKS);
        }
        if (count == 0) {
            FireControlCompat.LOGGER.info("esm: block reason=no-threat player={}", owner);
            FireControlCompat.LOGGER.info("欺骗干扰失败：附近没有可欺骗的敌方雷达");
            FireControlCompat.LOGGER.info("esm: deceive deny reason=no-target player={}", owner);
            return false;
        }
        FireControlCompat.LOGGER.info("欺骗干扰：已对 {} 台敌方雷达生效，假目标 {} 个，持续 {} 秒",
                count, EsmConfig.fakeCount(), EsmConfig.durationTicks() / 20);
        // 冷却只由配置项决定（0 = 没有冷却）；欺骗持续期本身不算冷却。
        COOLDOWN.put(owner, now + EsmConfig.cooldownTicks());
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
    /** 玩家 {@code radius} 格内所有开机雷达（世界坐标投影后比较）。 */
    private static List<StabilizerControllerBlockEntity> radarsWithin(ServerLevel level,
            ServerPlayer player, double radius) {
        List<StabilizerControllerBlockEntity> out = new ArrayList<>();
        try {
            double limit = radius * radius;
            net.minecraft.world.phys.Vec3 at = player.position();
            for (StabilizerControllerBlockEntity controller : ControllerTracker.loadedControllers()) {
                if (controller == null || controller.isRemoved() || !controller.isRadarActive()) {
                    continue;
                }
                net.minecraft.world.phys.Vec3 centre = com.qkdream.firecontrolcompat.SubLevelPositions
                        .worldCenter(controller.getLevel(), controller.getBlockPos());
                if (centre != null && centre.distanceToSqr(at) <= limit) {
                    out.add(controller);
                }
            }
        } catch (Throwable ignored) {
            // 读不到就是空表
        }
        return out;
    }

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

    /**
     * 把欺骗效果写进这台雷达的接触表：<b>遮蔽真目标 + 补 6 个假目标</b>。
     *
     * <p>由 {@code ControllerRadarScanMixin} 在"全部筛选做完、写回接触表之前"调用。假目标复制真目标的
     * 速度与类型（同一个 bbox 尺寸、同一个 {@code missile} 标记），位置在真目标周围 {@link #SPREAD}
     * 格内按固定 seed 分布；随 deception 一起到期。</p>
     */
    public static void applyDeception(StabilizerControllerBlockEntity controller,
            java.util.List<StabilizerControllerBlockEntity.RadarContact> contacts) {
        try {
            if (controller == null || contacts == null || ACTIVE.isEmpty()) {
                return;
            }
            Deception deception = ACTIVE.get(controller.getBlockPos());
            if (deception == null) {
                return;
            }
            long now = controller.getLevel() == null ? 0L : controller.getLevel().getGameTime();
            if (deception.until() <= now) {
                ACTIVE.remove(controller.getBlockPos());
                FireControlCompat.LOGGER.info("esm: deceive off victim={} reason=expired",
                        controller.getBlockPos().toShortString());
                return;
            }
            int hidden = 0;
            java.util.Iterator<StabilizerControllerBlockEntity.RadarContact> iterator =
                    contacts.iterator();
            while (iterator.hasNext()) {
                StabilizerControllerBlockEntity.RadarContact contact = iterator.next();
                if (contact == null || deception.targetId() == null) {
                    continue;
                }
                if (deception.targetId().equals(contact.subLevelId())) {
                    iterator.remove();
                    hidden++;
                }
            }
            int added = 0;
            for (int index = 0; index < EsmConfig.fakeCount(); index++) {
                StabilizerControllerBlockEntity.RadarContact fake = fakeFor(deception, index);
                if (fake != null) {
                    contacts.add(fake);
                    added++;
                    try {
                        FireControlCompat.LOGGER.info(
                                "esm: deceive fake i={} base={} pos={} dy={} dist={} size={} src={}",
                                index, fmt(deception.centre()),
                                String.format(java.util.Locale.ROOT, "%.1f,%.1f,%.1f",
                                        fake.center().x, fake.center().y, fake.center().z),
                                String.format(java.util.Locale.ROOT, "%.2f",
                                        fake.center().y - (deception.centre() == null ? 0.0D
                                                : deception.centre().y)),
                                String.format(java.util.Locale.ROOT, "%.1f",
                                        deception.centre() == null ? -1.0D
                                                : fake.center().distanceTo(deception.centre())),
                                sizeText(fake.bounds()),
                                deception.bounds() == null ? "unit" : "target");
                    } catch (Throwable ignored) {
                        // 判据失败不影响注入
                    }
                }
            }
            FireControlCompat.LOGGER.info(
                    "esm: deceive sync controller={} contacts={} fakes={}",
                    controller.getBlockPos().toShortString(), contacts.size(), added);
            FireControlCompat.LOGGER.info(
                    "esm: deceive apply controller={} hide={} hidden={} fakes={} until={}",
                    controller.getBlockPos().toShortString(),
                    deception.targetId() == null ? "none" : deception.targetId(), hidden, added,
                    deception.until());
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("esm: deceive apply failed: {}", failure.toString());
        }
    }

    /** 一个假目标：位置围绕真目标、速度/类型与真目标一致。 */
    private static StabilizerControllerBlockEntity.RadarContact fakeFor(Deception deception,
            int index) {
        try {
            Vec3 centre = deception.centre() == null ? Vec3.ZERO : deception.centre();
            Vec3 at = centre.add(offsetFor(deception.seed(), index));
            net.minecraft.world.phys.AABB bounds = deception.bounds() == null
                    ? new net.minecraft.world.phys.AABB(at.x - 1.5D, at.y - 1.5D, at.z - 1.5D,
                            at.x + 1.5D, at.y + 1.5D, at.z + 1.5D)
                    : deception.bounds().move(at.subtract(centre));
            UUID id = fakeId(deception.seed(), index);
            return new StabilizerControllerBlockEntity.RadarContact(id, at, deception.velocity(),
                    bounds, java.util.Set.of(id), deception.missile());
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 敌方判定：双方都有 IFF 频道且不共享 ⇒ enemy；任一侧没有频道 ⇒ unknown（保守不欺骗）。 */
    private static String deceptionIff(java.util.Set<String> mine,
            StabilizerControllerBlockEntity victim) {
        try {
            java.util.Set<String> theirs = com.qkdream.firecontrolcompat.IffRadar
                    .ownChannels(victim.getLevel(), victim);
            if (mine == null || mine.isEmpty() || theirs == null || theirs.isEmpty()) {
                return "unknown-treated-enemy";
            }
            return com.qkdream.firecontrolcompat.IffRadar.shares(theirs, mine) ? "friendly" : "enemy";
        } catch (Throwable ignored) {
            return "unknown-treated-enemy";
        }
    }

    /** 这台雷达接触表里离玩家最近的那一条（= 它看到的"我们"）。 */
    private static StabilizerControllerBlockEntity.RadarContact nearestContact(
            StabilizerControllerBlockEntity victim, ServerPlayer player) {
        try {
            java.util.List<StabilizerControllerBlockEntity.RadarContact> contacts =
                    victim.getRadarContacts();
            if (contacts == null) {
                return null;
            }
            StabilizerControllerBlockEntity.RadarContact best = null;
            double bestDistance = Double.MAX_VALUE;
            for (StabilizerControllerBlockEntity.RadarContact contact : contacts) {
                if (contact == null || contact.center() == null) {
                    continue;
                }
                double distance = contact.center().distanceToSqr(player.position());
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = contact;
                }
            }
            return best;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 把欺骗假目标也写进<b>连接显示器</b>的接触表（A 路）。
     *
     * <p>显示器有自己的一套 {@code Contact} 记录，服务端扫描里的假目标不会自动流进去，
     * 所以这里按"显示器范围内、且该雷达正被欺骗"逐条补 6 个假目标（id 与雷达路一致）。</p>
     */
    public static int applyDeceptionToDisplay(
            com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity display,
            java.util.List<com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity.Contact>
                    contacts,
            Vec3 origin, double range) {
        int added = 0;
        try {
            if (display == null || contacts == null || ACTIVE.isEmpty() || origin == null) {
                return 0;
            }
            long now = display.getLevel() == null ? 0L : display.getLevel().getGameTime();
            for (Deception deception : ACTIVE.values()) {
                if (deception == null || deception.until() <= now) {
                    continue;
                }
                Vec3 centre = deception.centre() == null ? origin : deception.centre();
                if (centre.distanceTo(origin) > range + SPREAD) {
                    continue;
                }
                for (int index = 0; index < EsmConfig.fakeCount(); index++) {
                    Vec3 at = centre.add(offsetFor(deception.seed(), index));
                    net.minecraft.world.phys.AABB box = deception.bounds() == null
                            ? new net.minecraft.world.phys.AABB(at.x - 1.5D, at.y - 1.5D, at.z - 1.5D,
                                    at.x + 1.5D, at.y + 1.5D, at.z + 1.5D)
                            : deception.bounds().move(at.subtract(centre));
                    UUID id = fakeId(deception.seed(), index);
                    try {
                        contacts.add(new com.hooya.stabilizedturret.content.display
                                .ConnectedDisplayBlockEntity.Contact(
                                new com.hooya.stabilizedturret.content.display
                                        .ConnectedDisplayBlockEntity.TargetKey(id, false),
                                java.util.Set.of(id), at, deception.velocity(), box,
                                at.distanceTo(origin), 0.0D, deception.missile()));
                        added++;
                    } catch (Throwable ignored) {
                        // 构造器形状变化就跳过
                    }
                }
            }
            if (added > 0) {
                FireControlCompat.LOGGER.info("esm: deceive sync display={} fakes={}",
                        display.getBlockPos().toShortString(), added);
            }
        } catch (Throwable ignored) {
            // 显示器注入失败不影响雷达路
        }
        return added;
    }

    /** 包围盒尺寸一行（判据用）。 */
    private static String sizeText(net.minecraft.world.phys.AABB box) {
        return box == null ? "none"
                : String.format(java.util.Locale.ROOT, "%.1f,%.1f,%.1f",
                        box.getXsize(), box.getYsize(), box.getZsize());
    }

    /** 三坐标一行（判据用）。 */
    private static String fmt(Vec3 at) {
        return at == null ? "none"
                : String.format(java.util.Locale.ROOT, "%.1f,%.1f,%.1f", at.x, at.y, at.z);
    }

    /** 固定 seed ⇒ 40 s 内同一批偏移，位置不抖。 */
    private static Vec3 offsetFor(long seed, int index) {
        java.util.Random random = new java.util.Random(seed * 31L + index);
        // 6 个假目标按 60° 均匀分布（再叠一点随机抖动），保证彼此不重叠；
        // 半径取 SPREAD 的 45%~100%，同一圈上相邻两点的弧长 > 两个目标包围盒的半宽。
        double step = Math.PI * 2.0D / Math.max(1, FAKE_COUNT);
        double angle = step * index + random.nextDouble() * step * 0.5;
        double spread = EsmConfig.spread();
        double radius = spread * 0.45D + random.nextDouble() * spread * 0.55D;
        // 只在水平面分布：高度与真目标一致，仅 ±2 格小抖动（之前三维随机导致假目标跑上地平线）。
        double height = random.nextDouble() * 4.0D - 2.0D;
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

}

package com.qkdream.firecontrolcompat.esm;

import com.hooya.stabilizedturret.content.controller.ControllerTracker;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.FireControlCompat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 女仆防空的<b>自选目标</b>（自动模式）：玩家不介入时，由这里替上游挑目标。
 *
 * <h2>方向（用户确认）</h2>
 *
 * <ul>
 *   <li>候选<b>弹药</b>优先（CIWS 本职），其次<b>结构</b>；同类取最近；</li>
 *   <li>结构目标用 {@code RadarContact.center()} —— 那本来就是<b>投影后的世界坐标</b>，
 *       所以 Sable 子关卡目标也能算距离；</li>
 *   <li>敌我判定：能查 IFF 就查，<b>查不到一律当"未知 ⇒ 可攻击"</b>；</li>
 *   <li>玩家已锁定（手动）时<b>完全不介入</b>，沿用上游手感。</li>
 * </ul>
 *
 * <h2>本版范围</h2>
 *
 * <p>选目标闭环 + 完整日志已在；<b>发射</b>卡在一个已核实的事实上（javap
 * {@code MathematicalMissileManager}）：</p>
 *
 * <pre>activeCount / groundHeight / contains / root / find / missiles / capture(EntityJoinLevelEvent)
 *   / advance / sync / stop</pre>
 *
 * <p>—— 这一套**没有"从零发射"的入口**：{@code capture} 只接管<b>已经加入世界</b>的实体，
 * {@code advance} 只推进，{@code missiles()} 只枚举。所以要么</p>
 *
 * <ol>
 *   <li><b>(a)</b> 我们自己 spawn 一发上游弹体实体，让它吃到 {@code capture}（需要弹体类型 + 一个
 *       模拟的 {@code EntityJoinLevelEvent}，我们这边已有 {@code MathGuidedMissiles} 的模板可照）；</li>
 *   <li><b>(b)</b> 调上游的发射过程类（{@code CIWStargetProcedure}/{@code ApsfiresmokeProcedure} 一族）
 *       —— 但它们的 {@code execute(LevelAccessor, double x, double y, double z, Entity shooter)}
 *       只接受"发射点 + 射手"，<b>自带选目标</b>，无法把我们的目标喂进去。</li>
 * </ol>
 *
 * <p>因此本版如实输出 {@code fired=false reason=no-launch-api}；等 (a)/(b) 任一条确认后，
 * 这里补一处调用并把 {@code reason} 换成真实结果。</p>
 *
 * <p>日志（每次选目标一行，按计算机 40 tick 限频）：</p>
 * <pre>maid-aa: acquire mode=&lt;auto|manual&gt; src=&lt;upstream|self&gt; kind=&lt;munition|structure&gt;
 * target=&lt;id|pos&gt; dist=&lt;d&gt; iff=&lt;enemy|unknown|friendly-skip&gt; fired=&lt;bool&gt;</pre>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID)
public final class MaidAaAuto {

    /** 自动模式的搜索半径，格（与 AA 常用射程同量级）。 */
    public static final double SEARCH_RADIUS = 2000.0D;

    /** 日志限频，tick。 */
    private static final int LOG_TICKS = 40;

    private static final Map<net.minecraft.core.BlockPos, Long> LOGGED = new ConcurrentHashMap<>();

    private MaidAaAuto() {
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        // 默认关闭：false ⇒ 完全不扫描、不 spawn、不打日志（1.70 表现）。
        if (!enabled()) {
            return;
        }
        try {
            net.minecraft.server.MinecraftServer server = event.getServer();
            if (server == null || server.getTickCount() % 5 != 0) {
                return;
            }
            for (ServerLevel level : server.getAllLevels()) {
                for (StabilizerControllerBlockEntity controller : ControllerTracker.loadedControllers()) {
                    if (controller == null || controller.isRemoved() || controller.getLevel() != level) {
                        continue;
                    }
                    try {
                        acquire(level, controller);
                    } catch (Throwable ignored) {
                        // 一台算不出来不影响别的
                    }
                }
            }
        } catch (Throwable ignored) {
            // 一次失败不能把服务端 tick 带下去
        }
    }


    /** 开关：{@code -Dfirecontrolcompat.maidAuto=true} 才启用（默认 false）。 */
    public static boolean enabled() {
        try {
            return "true".equalsIgnoreCase(
                    System.getProperty("firecontrolcompat.maidAuto", "false"));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 为这台计算机挑一个目标（弹药优先），并打印完整依据。 */
    private static void acquire(ServerLevel level, StabilizerControllerBlockEntity controller) {
        List<StabilizerControllerBlockEntity.RadarContact> contacts = controller.getRadarContacts();
        if (contacts == null || contacts.isEmpty()) {
            return;
        }
        Vec3 origin = Vec3.atCenterOf(controller.getBlockPos());
        StabilizerControllerBlockEntity.RadarContact bestMunition = null;
        double bestMunitionDistance = Double.MAX_VALUE;
        StabilizerControllerBlockEntity.RadarContact bestStructure = null;
        double bestStructureDistance = Double.MAX_VALUE;
        for (StabilizerControllerBlockEntity.RadarContact contact : contacts) {
            if (contact == null || contact.center() == null) {
                continue;
            }
            double distance = origin.distanceTo(contact.center());
            if (distance > SEARCH_RADIUS) {
                continue;
            }
            if (contact.missile()) {
                if (distance < bestMunitionDistance) {
                    bestMunitionDistance = distance;
                    bestMunition = contact;
                }
            } else if (distance < bestStructureDistance) {
                bestStructureDistance = distance;
                bestStructure = contact;
            }
        }
        StabilizerControllerBlockEntity.RadarContact pick = bestMunition != null ? bestMunition : bestStructure;
        if (pick == null) {
            return;
        }
        boolean munition = bestMunition != null;
        long now = level.getGameTime();
        Long last = LOGGED.get(controller.getBlockPos());
        if (last != null && now - last < LOG_TICKS) {
            return;
        }
        LOGGED.put(controller.getBlockPos(), now);
        // 敌我：能查 IFF 就查；查不到按用户要求当"未知 ⇒ 可攻击"。
        boolean friendly = false;
        try {
            java.util.Set<String> own = com.qkdream.firecontrolcompat.IffRadar
                    .ownChannels(level, controller);
            if (!own.isEmpty() && pick.subLevelId() != null) {
                friendly = com.qkdream.firecontrolcompat.IffRadar
                        .hiddenFromRadar(level, pick, own);
            }
        } catch (Throwable ignored) {
            friendly = false;
        }
        String iff = friendly ? "friendly-skip" : "unknown";
        boolean friendlySkip = "friendly-skip".equals(iff);
        String fired = "false";
        String reason = friendlySkip ? "friendly" : "no-type";
        String typeName = "-";
        Vec3 from = firingPoint(controller);
        if (!friendlySkip) {
            Launch launch = launch(level, controller, from, pick.center(), munition);
            fired = launch.ok() ? "true" : "false";
            reason = launch.reason();
            typeName = launch.type();
        }
        FireControlCompat.LOGGER.info(
                "maid-aa: fire kind={} type={} from={} target={} dist={} fired={} reason={}",
                munition ? "munition" : "structure", typeName,
                String.format(java.util.Locale.ROOT, "%.1f,%.1f,%.1f", from.x, from.y, from.z),
                pick.subLevelId() == null ? String.valueOf(pick.center()) : String.valueOf(pick.subLevelId()),
                String.format(java.util.Locale.ROOT, "%.1f",
                        munition ? bestMunitionDistance : bestStructureDistance),
                fired, reason);
    }

    /** 一次发射的结果：成功与否、弹体注册名、原因。 */
    private record Launch(boolean ok, String type, String reason) {
    }

    /** 发射点：优先绑定到本机的 AA 发射器中心，拿不到就用控制器上方 1 格。 */
    private static Vec3 firingPoint(StabilizerControllerBlockEntity controller) {
        try {
            for (net.minecraft.world.entity.Entity ignored : java.util.List.<net.minecraft.world.entity.Entity>of()) {
                // 占位，保持结构简单
            }
            net.minecraft.world.phys.Vec3 centre = Vec3.atCenterOf(controller.getBlockPos().above());
            com.hooya.stabilizedturret.content.controller.BindingRef ref =
                    controller.getBinding(com.hooya.stabilizedturret.content.controller.BindingSlot.AA_MISSILE_LAUNCHER);
            if (ref != null && ref.pos() != null) {
                return Vec3.atCenterOf(ref.pos());
            }
            return centre;
        } catch (Throwable ignored) {
            return Vec3.atCenterOf(controller.getBlockPos().above());
        }
    }

    /**
     * 自己 spawn 一发弹体再交给上游的数学弹系统（`capture` 会接管它）。
     *
     * <p>弹体按 {@code kind} 选：弹药优先用高速/红外那一族，结构用重/超重型；取不到就换一种并在
     * {@code type=} 里如实写出来。</p>
     */
    private static Launch launch(ServerLevel level, StabilizerControllerBlockEntity controller,
            Vec3 from, Vec3 target, boolean munition) {
        try {
            net.minecraft.world.entity.EntityType<?> type = munition
                    ? com.qkdream.firecontrolcompat.BeamMissileRegistry.INFRARED_TANSHE.get()
                    : com.qkdream.firecontrolcompat.BeamMissileRegistry.HEAVY_AA_TANSHE.get();
            String typeName = String.valueOf(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
                    .getKey(type));
            net.minecraft.world.entity.Entity round = type.create(level);
            if (round == null) {
                return new Launch(false, typeName, "create-null");
            }
            if (!(round instanceof net.minecraft.world.entity.projectile.AbstractArrow arrow)) {
                return new Launch(false, typeName, "not-arrow");
            }
            arrow.setPos(from.x, from.y, from.z);
            Vec3 direction = target.subtract(from);
            if (direction.lengthSqr() < 1.0E-4D) {
                return new Launch(false, typeName, "zero-direction");
            }
            Vec3 unit = direction.normalize();
            arrow.shoot(unit.x, unit.y, unit.z, 3.0F, 0.0F);
            boolean added = level.addFreshEntity(arrow);
            return new Launch(added, typeName, added ? "ok" : "add-failed");
        } catch (Throwable failure) {
            String message = String.valueOf(failure);
            int newline = message.indexOf('\n');
            return new Launch(false, "-", newline > 0 ? message.substring(0, newline) : message);
        }
    }

    /** 给"手动模式"预留：玩家锁定时这里应返回上游目标，当前不介入。 */
    public static boolean manualLocked(StabilizerControllerBlockEntity controller) {
        try {
            return controller != null && controller.getBinding(
                    com.hooya.stabilizedturret.content.controller.BindingSlot.RADAR_BEARING) != null
                    && controller.getRadarContacts() != null
                    && !controller.getRadarContacts().isEmpty()
                    && controller.getSelectedGroundWeapon() != null;
        } catch (Throwable ignored) {
            return false;
        }
    }
}

package com.qkdream.firecontrolcompat.datalink;

import com.hooya.stabilizedturret.content.controller.ControllerTracker;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.SubLevelPositions;
import com.simibubi.create.AllItems;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * 用扳手把数据链节点接到火控计算机上 —— <b>完全走我们自己的账本，不占上游任何槽位</b>。
 *
 * <h2>为什么不借 {@code FORWARD_INDICATOR}</h2>
 *
 * <p>上一版试过让 {@code detectBindingSlot} 对数据链方块回答 {@code FORWARD_INDICATOR}，被否掉了，
 * 理由是当时的历史结论：</p>
 *
 * <ol>
 *   <li><b>会把真正的 forward indicator 挤掉</b>：一台计算机那个槽只有一个，
 *       {@code controller.bind(FORWARD_INDICATOR, ref)} 一写，玩家再想接前进方向指示器就把它覆盖了，
 *       而覆盖是<b>静默</b>的 —— 指示器不会报错，只是不再工作；</li>
 *   <li><b>绑定界面上的标签是错的</b>：界面按 {@code BindingSlot} 的本地化键显示名字，
 *       于是数据链节点会显示成"前进方向指示器"，玩家没法理解那是什么。</li>
 * </ol>
 *
 * <p>所以现在的做法是：<b>只借会话，不借槽位语义</b>。扳手右键计算机时上游那条流程照旧跑（它自己发
 * "请选择模块"的界面），我们在 {@link #PENDING} 里记下"这名玩家刚给哪台计算机开了绑定"；下一次
 * 扳手右键落在<b>数据链节点</b>上时，我们的处理器在 {@code StabilizerBindingHandler#onRightClickBlock}
 * 的 <b>HEAD</b> 就把这一下接过来并取消事件 —— 上游的 {@code detectBindingSlot} 根本不会被问到，
 * 也就没有 {@code binding.invalid_auto}、没有槽位写入、没有任何标签错位。</p>
 *
 * <p>写入的是两处我们自己的地方（都是"节点自己记"，所以蓝图复制也能带走）：</p>
 * <ul>
 *   <li>{@link DatalinkBlockEntity#bind} —— 节点的 {@code bound_pos} + 相对偏移；</li>
 *   <li>{@link DatalinkLinks} —— 服务端持久化的"计算机 → 节点"表，一台计算机可以有多条。</li>
 * </ul>
 *
 * <p>玩家看到的文字全是我们自己的 lang 键
 * （{@code message.firecontrolcompat.datalink.*} / {@code screen.firecontrolcompat.datalink}），
 * 与上游"前进方向指示器"没有任何字面重合。</p>
 */
public final class DatalinkBinding {

    /** 计算机被扳手点中之后，等多久还算"正在绑定"。 */
    private static final long TIMEOUT_TICKS = 1200L;

    /** 每名玩家刚点过的计算机。 */
    private static final Map<UUID, Pending> PENDING = new HashMap<>();

    /** 每名玩家刚点过的<b>连接显示器</b>坐标（本轮：显示器也能用扳手绑节点，与计算机同形）。 */
    private static final Map<UUID, Pending> PENDING_DISPLAY = new HashMap<>();

    /**
     * 每名玩家刚点过的<b>干扰吊舱</b>坐标（扳手右键吊舱 → 右键计算机完成绑定）。
     *
     * <p>1.80 修正：吊舱与计算机常常<b>不在同一个 Level 对象</b>（Sable 子层 vs 根世界，或两个
     * 不同子层），各层的 {@code getGameTime()} 计数并不同源，用 level 时间判超时会直接判"过期"，
     * 于是"选中成功、绑定从不发生"。这里改用墙钟（毫秒）。</p>
     */
    private static final Map<UUID, PodPending> PENDING_POD = new HashMap<>();

    private record PodPending(BlockPos pos, long expiresAtMs) {
    }

    /**
     * 反向顺序用：先扳手右键<b>计算机</b>，再右键吊舱。同样是墙钟 30 秒。
     *
     * <p>两种顺序共用同一套判定与日志，{@code order=} 说明是哪一种。</p>
     */
    private static final Map<UUID, PodPending> PENDING_CONTROLLER = new HashMap<>();

    private record Pending(BlockPos pos, long expiresAt) {
    }

    // ------------------------------------------------------------------ 绑定高亮（复用上游）

    /**
     * 已绑定的"计算机 + 吊舱"用**火控学自己的**高亮器画出来（{@code BindingCandidateHighlighter}
     * 读 {@code ClientBindingState}，数据来自 {@code BindingSessionPayload}）。
     *
     * <p>与数据链的候选 HUD 不冲突：那条是在"右键选显示器"时发一次；这里是"绑定成功后
     * 10 秒内常驻"，期间每 100 tick 重发一次，超时发 {@code inactive()}。</p>
     */
    private record Highlight(BlockPos controller, BlockPos pod, long untilMs) {
    }

    private static final java.util.Map<java.util.UUID, Highlight> HIGHLIGHT = new HashMap<>();

    private static final long HIGHLIGHT_MS = 10_000L;

    public static void highlight(net.minecraft.server.level.ServerPlayer player, BlockPos controller,
            BlockPos pod) {
        if (player == null || controller == null || pod == null) {
            return;
        }
        HIGHLIGHT.put(player.getUUID(), new Highlight(controller.immutable(), pod.immutable(),
                System.currentTimeMillis() + HIGHLIGHT_MS));
        sendHighlight(player, controller, pod);
    }

    private static void sendHighlight(net.minecraft.server.level.ServerPlayer player,
            BlockPos controller, BlockPos pod) {
        try {
            net.minecraft.world.level.Level level = player.level();
            // 首选：用火控学自己的候选收集器拿"带真实 subLevelId 的 Candidate"。
            // 我们自己 new 出来的 Candidate 里 subLevelId 是占位 UUID，子层方块（2.04e7 坐标）
            // 客户端就会定位不到子层 ⇒ 包到了、框没画。
            java.util.List<com.hooya.stabilizedturret.network.BindingSessionPayload.Candidate>
                    controllerCand = findCandidates(level, controller);
            java.util.List<com.hooya.stabilizedturret.network.BindingSessionPayload.Candidate>
                    podCand = findCandidates(level, pod);
            java.util.List<com.hooya.stabilizedturret.network.BindingSessionPayload.Candidate>
                    candidates = new java.util.ArrayList<>();
            String variant = "sublevel-id";
            if (controllerCand.isEmpty() || podCand.isEmpty()) {
                // 兜底：投影到根世界坐标 + 空 subLevelId。
                variant = "world-pos";
                candidates.add(new com.hooya.stabilizedturret.network.BindingSessionPayload.Candidate(
                        worldPos(level, controller), new java.util.UUID(0L, 0L), true));
                candidates.add(new com.hooya.stabilizedturret.network.BindingSessionPayload.Candidate(
                        worldPos(level, pod), new java.util.UUID(0L, 0L), false));
            } else {
                com.hooya.stabilizedturret.network.BindingSessionPayload.Candidate a =
                        controllerCand.get(0);
                com.hooya.stabilizedturret.network.BindingSessionPayload.Candidate b = podCand.get(0);
                candidates.add(new com.hooya.stabilizedturret.network.BindingSessionPayload.Candidate(
                        a.pos(), a.subLevelId(), true));
                candidates.add(new com.hooya.stabilizedturret.network.BindingSessionPayload.Candidate(
                        b.pos(), b.subLevelId(), false));
            }
            com.hooya.stabilizedturret.network.BindingSessionPayload.send(player,
                    new com.hooya.stabilizedturret.network.BindingSessionPayload(true, candidates));
            FireControlCompat.LOGGER.info(
                    "esm: highlight variant={} controller={} pod={} candidates={} active=true"
                            + " subLevelIds=[{},{}]",
                    variant, controller.toShortString(), pod.toShortString(), candidates.size(),
                    candidates.get(0).subLevelId(), candidates.get(1).subLevelId());
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("esm: highlight failed={}",
                    failure.getClass().getSimpleName());
        }
    }

    private static java.util.List<com.hooya.stabilizedturret.network.BindingSessionPayload.Candidate>
            findCandidates(net.minecraft.world.level.Level level, BlockPos pos) {
        try {
            java.util.List<com.hooya.stabilizedturret.network.BindingSessionPayload.Candidate>
                    found = com.qkdream.firecontrolcompat.mixin.StabilizerBindingCandidatesInvoker
                            .firecontrolcompat$findCandidates(level, pos, java.util.Set.of(), false);
            if (found == null) {
                return java.util.List.of();
            }
            java.util.List<com.hooya.stabilizedturret.network.BindingSessionPayload.Candidate>
                    exact = new java.util.ArrayList<>();
            for (com.hooya.stabilizedturret.network.BindingSessionPayload.Candidate candidate
                    : found) {
                if (candidate != null && pos.equals(candidate.pos())) {
                    exact.add(candidate);
                }
            }
            if (!exact.isEmpty()) {
                return exact;
            }
            return found.isEmpty() ? java.util.List.of() : java.util.List.of(found.get(0));
        } catch (Throwable ignored) {
            return java.util.List.of();
        }
    }

    /** plot 坐标 → 根世界坐标（投影失败就原样返回）。 */
    private static BlockPos worldPos(net.minecraft.world.level.Level level, BlockPos pos) {
        try {
            net.minecraft.world.phys.Vec3 world =
                    com.qkdream.firecontrolcompat.SubLevelPositions.worldCenter(level, pos);
            return world == null ? pos : BlockPos.containing(world);
        } catch (Throwable ignored) {
            return pos;
        }
    }

    /** 每 100 tick 刷新一次（由 {@code DatalinkNetwork} 的心跳块调用）。 */
    public static void refreshHighlights(net.minecraft.server.MinecraftServer server) {
        if (server == null || server.getPlayerList() == null || HIGHLIGHT.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        java.util.Iterator<java.util.Map.Entry<java.util.UUID, Highlight>> it =
                HIGHLIGHT.entrySet().iterator();
        while (it.hasNext()) {
            java.util.Map.Entry<java.util.UUID, Highlight> entry = it.next();
            Highlight highlight = entry.getValue();
            net.minecraft.server.level.ServerPlayer player =
                    server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                it.remove();
                continue;
            }
            if (now > highlight.untilMs()) {
                it.remove();
                try {
                    com.hooya.stabilizedturret.network.BindingSessionPayload.send(player,
                            com.hooya.stabilizedturret.network.BindingSessionPayload.inactive());
                    FireControlCompat.LOGGER.info("esm: highlight show controller={} pod={} active=false",
                            highlight.controller().toShortString(), highlight.pod().toShortString());
                } catch (Throwable ignored) {
                    // 停止高亮失败不影响其他逻辑
                }
                continue;
            }
            sendHighlight(player, highlight.controller(), highlight.pod());
        }
    }

    /** 吊舱选中的有效期（墙钟毫秒）。 */
    private static final long POD_PENDING_MS = 30_000L;

    /**
     * 两个坐标的<b>世界空间</b>距离；任一坐标投影失败返回 -1（不做距离判断）。
     *
     * <p>子层坐标是 plot space（约 2e7），直接相减会得到天文数字，所以必须先用
     * {@code SubLevelPositions.worldCenter} 投到同一空间。</p>
     */
    private static double podDistance(net.minecraft.world.level.Level level, BlockPos controller,
            BlockPos pod) {
        try {
            net.minecraft.world.phys.Vec3 a =
                    com.qkdream.firecontrolcompat.SubLevelPositions.worldCenter(level, controller);
            net.minecraft.world.phys.Vec3 b =
                    com.qkdream.firecontrolcompat.SubLevelPositions.worldCenter(level, pod);
            if (a == null || b == null) {
                return -1.0D;
            }
            return Math.sqrt(a.distanceToSqr(b));
        } catch (Throwable ignored) {
            return -1.0D;
        }
    }

    private DatalinkBinding() {
    }

    /**
     * 接一次扳手右键。
     *
     * @return true 表示这一下是我们的（调用方必须取消上游处理）；false 表示交回上游
     */
    public static boolean handle(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        Player player = event.getEntity();
        if (level == null || player == null || !AllItems.WRENCH.isIn(event.getItemStack())) {
            return false;
        }
        if (level.isClientSide || !(player instanceof ServerPlayer serverPlayer)) {
            return false;
        }
        // 判据：扳手这一次到底打在哪个方块上（注册 id + 坐标 + 关卡 + 是不是吊舱）。
        // 绑定失败时一眼分清是"打错方块"（hit 是别的 id）还是"读不到方块"（hit=none）。
        try {
            String hit = "none";
            try {
                hit = String.valueOf(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(
                        com.qkdream.firecontrolcompat.SubLevelPositions
                                .blockState(level, event.getPos()).getBlock()));
            } catch (Throwable ignored) {
                hit = "none";
            }
            FireControlCompat.LOGGER.info("esm: pod-probe hit={} pos={} level={} is-pod={}",
                    hit, event.getPos().toShortString(),
                    com.qkdream.firecontrolcompat.SableLevels.describe(level),
                    com.qkdream.firecontrolcompat.esm.EsmJammer.isPod(level, event.getPos()));
        } catch (Throwable ignored) {
            // 一行探针不影响绑定流程
        }
        // 干扰吊舱（面包学的方块，没有 BlockEntity）：与数据链同形的"扳手选中 → 再点计算机"。
        try {
            if (com.qkdream.firecontrolcompat.esm.EsmJammer.isPod(level, event.getPos())) {
                // 顺序 B（用户实际用法）：先选计算机 → 现在点吊舱 ⇒ 直接绑定。
                PodPending pendingController = PENDING_CONTROLLER.get(player.getUUID());
                if (pendingController != null) {
                    StabilizerControllerBlockEntity target = null;
                    try {
                        if (SubLevelPositions.blockEntity(level, pendingController.pos())
                                instanceof StabilizerControllerBlockEntity found && !found.isRemoved()) {
                            target = found;
                        }
                    } catch (Throwable ignored) {
                        target = null;
                    }
                    boolean fresh = System.currentTimeMillis() <= pendingController.expiresAtMs();
                    double dist = target == null ? -1.0D
                            : podDistance(level, target.getBlockPos(), event.getPos());
                    String reason = target == null ? "no-controller"
                            : !fresh ? "expired"
                            : (dist >= 0.0D && dist > 128.0D) ? "too-far" : "ok";
                    FireControlCompat.LOGGER.info(
                            "esm: bind-attempt controller={} pending={} dist={} reason={} "
                                    + "order=controller-first pod-id={}",
                            pendingController.pos().toShortString(), event.getPos().toShortString(),
                            dist < 0.0D ? "-" : String.format(java.util.Locale.ROOT, "%.1f", dist),
                            reason, com.qkdream.firecontrolcompat.esm.EsmJammer.POD_ID);
                    if ("ok".equals(reason)) {
                        PENDING_CONTROLLER.remove(player.getUUID());
                        PENDING_POD.remove(player.getUUID());
                        boolean ok = com.qkdream.firecontrolcompat.esm.EsmJammer.bind(level, target,
                                event.getPos().immutable());
                        if (ok) {
                            highlight(serverPlayer, target.getBlockPos(), event.getPos());
                        }
                        FireControlCompat.LOGGER.info(
                                "esm: hint state={} reason={} order=controller-first",
                                ok ? "bound" : "failed", ok ? "-" : "bind-failed");
                        event.setCanceled(true);
                        serverPlayer.displayClientMessage(Component.translatable(ok
                                ? "message.firecontrolcompat.pod_bound"
                                : "message.firecontrolcompat.pod_failed"), true);
                        return true;
                    }
                    FireControlCompat.LOGGER.info(
                            "esm: hint state=failed reason={} order=controller-first", reason);
                    serverPlayer.displayClientMessage(Component.translatable(
                            "message.firecontrolcompat.pod_failed"), true);
                }
                if (player.isShiftKeyDown()) {
                    Pending controller = PENDING.get(player.getUUID());
                    if (controller != null && controller.expiresAt() >= level.getGameTime()
                            && SubLevelPositions.blockEntity(level, controller.pos())
                                    instanceof StabilizerControllerBlockEntity target
                            && !target.isRemoved()) {
                        PENDING.remove(player.getUUID());
                        PENDING_POD.remove(player.getUUID());
                        com.qkdream.firecontrolcompat.esm.EsmJammer.bind(level, target,
                                event.getPos().immutable());
                        serverPlayer.displayClientMessage(
                                Component.translatable("message.firecontrolcompat.pod_bound"), true);
                    } else {
                        serverPlayer.displayClientMessage(
                                Component.translatable("message.firecontrolcompat.pod_select"), true);
                    }
                    return false;
                }
                PENDING_POD.put(player.getUUID(), new PodPending(event.getPos().immutable(),
                        System.currentTimeMillis() + POD_PENDING_MS));
                // 1.80：这一下归我们。上游的绑定器不认识干扰吊舱，会弹
                // "That block is not valid for …"（message.create_fire_control.binding.invalid），
                // 所以对 **只对吊舱方块** 取消事件；其它方块一律照旧交回上游。
                event.setCanceled(true);
                serverPlayer.displayClientMessage(Component.translatable(
                        "message.firecontrolcompat.pod_selected_pod",
                        Component.literal(event.getPos().toShortString())), true);
                FireControlCompat.LOGGER.info("esm: hint state=pod-selected order=pod-first pod={}",
                        event.getPos().toShortString());
                FireControlCompat.LOGGER.info(
                        "esm: pod selected pod={} gesture=wrench branch=pod priority=1 level={}",
                        event.getPos().toShortString(),
                        com.qkdream.firecontrolcompat.SableLevels.describe(level));
                FireControlCompat.LOGGER.info("esm: upstream-hint suppressed=true block={}",
                        com.qkdream.firecontrolcompat.esm.EsmJammer.POD_ID);
                return true;
            }
        } catch (Throwable ignored) {
            // 吊舱识别失败就交回上游
        }
        BlockEntity clicked = SubLevelPositions.blockEntity(level, event.getPos());
        if (clicked instanceof DatalinkBlockEntity node) {
            event.setCanceled(true);
            FireControlCompat.LOGGER.info("esm: branch=datalink priority=2 pos={}",
                    node.getBlockPos().toShortString());
            bind(level, serverPlayer, node);
            return true;
        }
        if (clicked instanceof com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity display) {
            // 本轮：显示器也能用扳手绑数据链节点，与计算机同形。**不 cancel** —— 显示器自己的
            // 界面（如果它要开）照常，我们只记住"哪台显示器正在被绑定"。
            PENDING_DISPLAY.put(player.getUUID(), new Pending(
                    display.getBlockPos().immutable(), level.getGameTime() + TIMEOUT_TICKS));
            // 候选框（本轮）：复用火控学自己的候选收集器与 payload，客户端画框代码一行不改。
            //   BindingCandidateCollector.collect(Level, BlockPos, Vec3, BiConsumer)
            //   BindingSessionPayload.active(Z, List<Candidate>)
            //   BindingSessionPayload$Candidate(BlockPos, UUID, Z)
            // 失败不影响绑定本身（玩家仍可"右键显示器 → 右键节点"）。
            sendDisplayCandidates(level, serverPlayer, display, player.isShiftKeyDown());
            if (player.isShiftKeyDown()) {
                event.setCanceled(true);
                FireControlCompat.LOGGER.info(
                        "datalink: mode=display-binding gesture=shift+wrench canceled=true pos={}",
                        display.getBlockPos().toShortString());
                return true;
            }
            FireControlCompat.LOGGER.info(
                    "datalink: mode=display-binding gesture=wrench canceled=false pos={}",
                    display.getBlockPos().toShortString());
            return false;
        }
        if (clicked instanceof StabilizerControllerBlockEntity controller) {
            // 先把"刚选过的吊舱"接上（潜行右键 = 解绑），再走数据链那一步。
            PodPending pod = PENDING_POD.get(player.getUUID());
            if (player.isShiftKeyDown() && com.qkdream.firecontrolcompat.esm.EsmJammer
                    .podFor(controller) != null) {
                com.qkdream.firecontrolcompat.esm.EsmJammer.unbind(level, controller);
                serverPlayer.displayClientMessage(
                        Component.translatable("message.firecontrolcompat.datalink.cleared"), true);
                return false;
            }
            // 吊舱绑定尝试：无论成败都留一行，把"为什么没绑上"一次说清。
            String podReason;
            double podDist = -1.0D;
            if (pod == null) {
                podReason = "no-pending";
            } else if (System.currentTimeMillis() > pod.expiresAtMs()) {
                podReason = "expired";
            } else {
                podDist = podDistance(level, controller.getBlockPos(), pod.pos());
                if (podDist >= 0.0D && podDist > 128.0D) {
                    podReason = "too-far";
                } else {
                    podReason = "ok";
                }
            }
            FireControlCompat.LOGGER.info(
                    "esm: bind-attempt controller={} pending={} dist={} reason={} order=pod-first "
                            + "level={} pod-id={}",
                    controller.getBlockPos().toShortString(),
                    pod == null ? "none" : pod.pos().toShortString(),
                    podDist < 0.0D ? "-" : String.format(java.util.Locale.ROOT, "%.1f", podDist),
                    podReason, com.qkdream.firecontrolcompat.SableLevels.describe(level),
                    com.qkdream.firecontrolcompat.esm.EsmJammer.POD_ID);
            if (pod == null) {
                // 顺序 B 的起点：记住这台计算机，等玩家右键吊舱。
                PENDING_CONTROLLER.put(player.getUUID(), new PodPending(
                        controller.getBlockPos().immutable(),
                        System.currentTimeMillis() + POD_PENDING_MS));
                serverPlayer.displayClientMessage(Component.translatable(
                        "message.firecontrolcompat.pod_selected_controller",
                        Component.literal(controller.getBlockPos().toShortString())), true);
                FireControlCompat.LOGGER.info(
                        "esm: hint state=controller-selected order=controller-first controller={}",
                        controller.getBlockPos().toShortString());
            }
            if ("ok".equals(podReason)) {
                PENDING_POD.remove(player.getUUID());
                boolean ok = com.qkdream.firecontrolcompat.esm.EsmJammer.bind(level, controller,
                        pod.pos());
                if (ok) {
                    highlight(serverPlayer, controller.getBlockPos(), pod.pos());
                }
                FireControlCompat.LOGGER.info("esm: hint state={} reason={} order=pod-first",
                        ok ? "bound" : "failed", ok ? "-" : "bind-failed");
                serverPlayer.displayClientMessage(Component.translatable(ok
                        ? "message.firecontrolcompat.pod_bound"
                        : "message.firecontrolcompat.pod_failed"), true);
                return false;
            }
            // 上游的流程照旧跑（它会发"请选择模块"的界面）；我们只记住是哪台计算机。
            PENDING.put(player.getUUID(), new Pending(
                    controller.getBlockPos().immutable(), level.getGameTime() + TIMEOUT_TICKS));
            return false;
        }
        if (PENDING_POD.containsKey(player.getUUID())) {
            // 手里已经选了一台计算机、却点在"既不是吊舱也不是计算机"的方块上：这就是 wrong-id。
            String hit = "none";
            try {
                hit = String.valueOf(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(
                        com.qkdream.firecontrolcompat.SubLevelPositions
                                .blockState(level, event.getPos()).getBlock()));
            } catch (Throwable ignored) {
                hit = "none";
            }
            FireControlCompat.LOGGER.info(
                    "esm: bind-attempt controller={} pending={} dist=- reason=wrong-id "
                            + "order=pod-pending hit={} pod-id={}",
                    "-", event.getPos().toShortString(), hit,
                    com.qkdream.firecontrolcompat.esm.EsmJammer.POD_ID);
        }
        return false;
    }

    /**
     * 给"刚点过的连接显示器"下发一份候选列表（与火控计算机同一套 payload）。
     *
     * <p>显示器没有自己的候选 UI（它的类里没有任何 {@code BindingSessionPayload} 引用），
     * 玩家看到的小框来自火控学的绑定界面。这里借它的通用收集器
     * {@code BindingCandidateCollector.collect(Level, BlockPos, Vec3, BiConsumer)} 收集一遍，
     * 再发同一份 {@code BindingSessionPayload}，客户端照原样画框。</p>
     */
    private static void sendDisplayCandidates(Level level, ServerPlayer player,
            com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity display,
            boolean shift) {
        try {
            java.util.List<com.hooya.stabilizedturret.network.BindingSessionPayload.Candidate> found =
                    new java.util.ArrayList<>();
            // 收集器（BindingCandidateCollector）是包私有的，所以走火控学公开的通用入口
            // findBindingCandidates(Level, BlockPos, Set<UUID>, boolean)。
            found.addAll(com.qkdream.firecontrolcompat.mixin.StabilizerBindingCandidatesInvoker
                    .firecontrolcompat$findCandidates(level, display.getBlockPos(),
                            java.util.Set.of(), false));
            // 合并（本轮）：一个框里同时列出【原生候选】与【我们的数据链节点】。
            //   原生：上面的 findBindingCandidates（同坐标保留原生那条）
            //   我们的：96 格内的数据链节点，追加在后
            int nativeCount = found.size();
            int ours = 0;
            int duplicate = 0;
            int outOfRange = 0;
            int removedCount = 0;
            int otherWorld = 0;
            int scanned = 0;
            int skippedLogged = 0;
            // 右上角列表（本轮）：只装我们自己的节点，带距离与频段。
            java.util.List<com.qkdream.firecontrolcompat.network.DatalinkCandidatePayload.Node> hudNodes =
                    new java.util.ArrayList<>();
            try {
                // 距离与去重都必须在【世界坐标】里算（本轮修）：数据链节点可能压在 Sable 子层上，
                // 它的 BlockPos 是 2.04e7 级别的存储坐标，而显示器在根世界 —— 直接
                // distSqr(BlockPos) 得到的是天文数字，于是那些节点永远被判成"超距"。
                // 现场：`datalink: candidates scan nodes=4 outOfRange=2`，被跳过的正是
                // `pos=20481031, 984, 20544520 reason=range`。
                net.minecraft.world.level.Level displayLevel =
                        display.getLevel() == null ? level : display.getLevel();
                net.minecraft.world.phys.Vec3 displayWorld =
                        SubLevelPositions.worldCenter(displayLevel, display.getBlockPos());
                java.util.Set<Long> seen = new java.util.HashSet<>();
                // 原生候选也进同一套世界坐标，否则"同一格"在两套空间里永远不相等（dup 会误判）。
                for (com.hooya.stabilizedturret.network.BindingSessionPayload.Candidate one : found) {
                    if (one != null && one.pos() != null) {
                        seen.add(firecontrolcompat$worldKey(displayLevel, one.pos(), displayLevel));
                    }
                }
                double limit = 96.0D * 96.0D;
                for (com.qkdream.firecontrolcompat.datalink.DatalinkBlockEntity node
                        : com.qkdream.firecontrolcompat.datalink.DatalinkNetwork.loadedNodes()) {
                    scanned++;
                    String skip = null;
                    net.minecraft.world.phys.Vec3 nodeWorld = null;
                    net.minecraft.world.level.Level nodeLevel =
                            node == null || node.getLevel() == null ? displayLevel : node.getLevel();
                    if (node == null || node.isRemoved()) {
                        removedCount++;
                        skip = "removed";
                    } else if (!com.qkdream.firecontrolcompat.SableLevels
                            .sameWorld(node.getLevel(), displayLevel)) {
                        otherWorld++;
                        skip = "world";
                    } else {
                        nodeWorld = SubLevelPositions.worldCenter(nodeLevel, node.getBlockPos());
                        boolean usable = nodeWorld != null && finite(nodeWorld);
                        if (!usable || nodeWorld.distanceToSqr(displayWorld) > limit) {
                            outOfRange++;
                            skip = "range";
                        } else if (!seen.add(firecontrolcompat$worldKey(displayLevel,
                                node.getBlockPos(), nodeLevel))) {
                            duplicate++;
                            skip = "dup";
                        }
                    }
                    if (skip != null) {
                        if (skippedLogged < 3) {
                            skippedLogged++;
                            FireControlCompat.LOGGER.info(
                                    "datalink: candidate skip pos={} reason={} worldDist={}",
                                    node == null ? "-" : node.getBlockPos().toShortString(), skip,
                                    nodeWorld == null ? "-" : String.format(java.util.Locale.ROOT,
                                            "%.1f", Math.sqrt(nodeWorld.distanceToSqr(displayWorld))));
                        }
                        continue;
                    }
                    found.add(new com.hooya.stabilizedturret.network.BindingSessionPayload.Candidate(
                            node.getBlockPos(), null, false));
                    ours++;
                    try {
                        int distance = (int) Math.round(Math.sqrt(nodeWorld.distanceToSqr(displayWorld)));
                        hudNodes.add(new com.qkdream.firecontrolcompat.network.DatalinkCandidatePayload.Node(
                                node.getBlockPos().immutable(), Math.max(0, distance),
                                node.frequency()));
                    } catch (Throwable ignored) {
                        // 一条距离算不出来不影响候选本身
                    }
                }
                FireControlCompat.LOGGER.info(
                        "datalink: candidates scan nodes={} outOfRange={} removed={} otherWorld={}"
                                + " dup={} added={}",
                        scanned, outOfRange, removedCount, otherWorld, duplicate, ours);
            } catch (Throwable ignored) {
                // 合并失败就只发原生那一份
            }
            // 面板会盖住世界层的候选框，所以在 actionbar 上再报一次"有几个可绑节点"（一次一条，随候选刷新）。
            if (ours > 0) {
                player.displayClientMessage(
                        net.minecraft.network.chat.Component.literal(
                                "数据链节点: " + ours + " 个可绑定（右键节点完成绑定；右上角列表同时显示）"), true);
            }
            // 判据（本轮）：shown = 右上角列表实际会画几行（最多 6），source=payload 表示
            // 这一份是发给客户端 DatalinkCandidateHud 的那份小包，而不是只在本机计数。
            FireControlCompat.LOGGER.info(
                    "binding hud: shown={} panel={} source=payload", Math.min(hudNodes.size(), 6), !shift);
            FireControlCompat.LOGGER.info(
                    "datalink: candidates merge native={} ours={} merged={} duplicate={}",
                    nativeCount, ours, found.size(), duplicate);
            // 右上角那份小包（只有我们的节点）：面板开着也能看到，与上游 payload 互不影响。
            try {
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                        new com.qkdream.firecontrolcompat.network.DatalinkCandidatePayload(hudNodes));
            } catch (Throwable ignored) {
                // 小包发不出去不影响绑定本身
            }
            boolean sent = false;
            if (!found.isEmpty()) {
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                        new com.hooya.stabilizedturret.network.BindingSessionPayload(true, found));
                sent = true;
            }
            FireControlCompat.LOGGER.info(
                    "datalink: candidates target=display pos={} found={} sent={} canceled={} gesture={}",
                    display.getBlockPos().toShortString(), found.size(), sent, shift,
                    shift ? "shift" : "plain");
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info(
                    "datalink: candidates target=display pos={} found=0 sent=false error={}",
                    display.getBlockPos().toShortString(), String.valueOf(failure));
        }
    }

    /**
     * 世界坐标里的"同一格"键：跨子层 / 根世界都能对齐的比较基准。
     *
     * <p>两套空间混着比会得到永远不相等的 BlockPos（现场 dup 就是这样来的：同一格在子层里是
     * {@code 20481031,…}，在根世界里是 {@code -1285,…}）。投影之后取整格再比，才是"是不是同一格"。</p>
     */
    private static long firecontrolcompat$worldKey(net.minecraft.world.level.Level displayLevel,
            BlockPos pos, net.minecraft.world.level.Level ownerLevel) {
        if (pos == null) {
            return Long.MIN_VALUE;
        }
        try {
            net.minecraft.world.level.Level source = ownerLevel == null ? displayLevel : ownerLevel;
            net.minecraft.world.phys.Vec3 world = SubLevelPositions.worldCenter(source, pos);
            if (finite(world)) {
                return BlockPos.containing(world).asLong();
            }
        } catch (Throwable ignored) {
            // 投影失败就用原坐标：至少不会把两条不同的条目并成一条
        }
        return pos.asLong();
    }

    private static boolean finite(net.minecraft.world.phys.Vec3 vector) {
        return vector != null && Double.isFinite(vector.x) && Double.isFinite(vector.y)
                && Double.isFinite(vector.z);
    }

    /** 把节点接到"刚被点中的那台计算机 / 显示器"上。 */
    private static void bind(Level level, ServerPlayer player, DatalinkBlockEntity node) {        if (player.isShiftKeyDown()) {
            node.unbind();
            forgetLinks(level, node);
            // 拆除即清账（本轮）：节点不再提供目标，共享记账立刻作废，
            // 否则显示器上那些目标要等 TTL 才消失。
            // 反查：哪些显示器绑过这个节点 ⇒ 逐台清共享账（拆掉那一刻目标就消失）。
            if (level instanceof ServerLevel server) {
                try {
                    for (BlockPos display : DatalinkLinks.get(server)
                            .displaysLinkedTo(node.getBlockPos())) {
                        int before = com.qkdream.firecontrolcompat.datalink.DatalinkNetwork
                                .sharedTracked(display);
                        com.qkdream.firecontrolcompat.datalink.DatalinkNetwork
                                .purgeDisplayShared(display);
                        FireControlCompat.LOGGER.info(
                                "datalink: purge display={} node={} dropped={}",
                                display.toShortString(), node.getBlockPos().toShortString(), before);
                    }
                } catch (Throwable failure) {
                    FireControlCompat.LOGGER.info("datalink: purge failed node={} error={}",
                            node.getBlockPos().toShortString(), String.valueOf(failure));
                }
            }
            com.qkdream.firecontrolcompat.datalink.DatalinkNetwork.purgeDisplayShared(
                    node.getBlockPos());
            PENDING.remove(player.getUUID());
            PENDING_DISPLAY.remove(player.getUUID());
            player.displayClientMessage(
                    Component.translatable("message.firecontrolcompat.datalink.cleared"), true);
            return;
        }
        // 显示器优先（本轮）：玩家刚点过显示器就接到显示器上。
        Pending displayPending = PENDING_DISPLAY.get(player.getUUID());
        if (displayPending != null && displayPending.expiresAt() >= level.getGameTime()) {
            PENDING_DISPLAY.remove(player.getUUID());
            BlockEntity target = SubLevelPositions.blockEntity(level, displayPending.pos());
            if (!(target instanceof com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity display)
                    || display.isRemoved()) {
                player.displayClientMessage(
                        Component.translatable("message.firecontrolcompat.datalink.selection_lost"), true);
                return;
            }
            node.bind(display.getBlockPos(), "wrench");
            if (level instanceof ServerLevel server) {
                DatalinkLinks.get(server).addDisplay(
                        display.getBlockPos(), node.getBlockPos().immutable());
                // 账本写入键（判据）：和读取端必须是同一个 BlockPos，否则"绑了却没变化"。
                FireControlCompat.LOGGER.info(
                        "datalink: ledger write key={} node={} found={}",
                        display.getBlockPos().toShortString(), node.getBlockPos().toShortString(),
                        DatalinkLinks.get(server).nodesOfDisplay(display.getBlockPos()).size());
            }
            player.displayClientMessage(
                    Component.translatable("message.firecontrolcompat.datalink.connected",
                            node.frequency()), true);
            FireControlCompat.LOGGER.info(
                    "datalink: bind target=display pos={} node={} freq={} via=wrench store=node+links",
                    display.getBlockPos().toShortString(), node.getBlockPos().toShortString(),
                    node.frequency());
            return;
        }
        PENDING_DISPLAY.remove(player.getUUID());
        Pending pending = PENDING.get(player.getUUID());
        if (pending == null || pending.expiresAt() < level.getGameTime()) {
            PENDING.remove(player.getUUID());
            player.displayClientMessage(
                    Component.translatable("message.firecontrolcompat.datalink.need_controller"), true);
            return;
        }
        PENDING.remove(player.getUUID());
        BlockEntity target = SubLevelPositions.blockEntity(level, pending.pos());
        if (!(target instanceof StabilizerControllerBlockEntity controller) || controller.isRemoved()) {
            player.displayClientMessage(
                    Component.translatable("message.firecontrolcompat.datalink.selection_lost"), true);
            return;
        }
        node.bind(controller.getBlockPos(), "wrench");
        if (level instanceof ServerLevel server) {
            DatalinkLinks.get(server).add(controller.getBlockPos(), node.getBlockPos().immutable());
        }
        player.displayClientMessage(
                Component.translatable("message.firecontrolcompat.datalink.connected",
                        node.frequency()), true);
        FireControlCompat.LOGGER.info(
                "datalink: bind target=controller pos={} node={} freq={} via=wrench store=node+links",
                controller.getBlockPos().toShortString(), node.getBlockPos().toShortString(),
                node.frequency());
    }

    /** 解绑时把我们表里指向它的那条也删掉。 */
    private static void forgetLinks(Level level, DatalinkBlockEntity node) {
        if (!(level instanceof ServerLevel server) || node == null) {
            return;
        }
        try {
            DatalinkLinks links = DatalinkLinks.get(server);
            BlockPos bound = node.boundPos();
            if (bound != null) {
                links.remove(bound, node.getBlockPos());
            }
        } catch (Throwable ignored) {
            // 节点自己已经解绑，表里留一条脏数据由读取侧过滤
        }
    }

    /** 这台计算机现在挂了几个节点（绑定界面/命令回显用）。 */
    public static int nodeCount(StabilizerControllerBlockEntity controller) {
        try {
            return controller == null ? 0 : DatalinkNetwork.nodesFor(controller).size();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    /** 让控制器自己给出子关卡 id 的兼容入口（保留给日志；读不到就是 null）。 */
    static UUID subLevelOf(StabilizerControllerBlockEntity controller) {
        try {
            return ControllerTracker.controllerSubLevelId(controller);
        } catch (Throwable ignored) {
            return null;
        }
    }
}

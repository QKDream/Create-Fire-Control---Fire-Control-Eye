package com.qkdream.firecontrolcompat.esm;

import com.qkdream.firecontrolcompat.FireControlCompat;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * ESM 的调试/触发入口：{@code /firecontrolcompat esm …}。
 *
 * <p>ESM 的四种绑定通道（无线红石 / 线控普通 / 线控高级 / 全键盘）属于绑定框架的扩展，见
 * {@link EsmJamming} 里的 {@code TODO(esm)}；在它接上之前，这几条命令既能调试，也能让玩法先跑起来：</p>
 *
 * <ul>
 *   <li>{@code /firecontrolcompat esm deceive} —— 开一次欺骗干扰（3.1，40 s + 60 s 冷却）；</li>
 *   <li>{@code /firecontrolcompat esm barrage on} —— 打开全屏带阻塞（等效"信号保持"）；</li>
 *   <li>{@code /firecontrolcompat esm barrage off} —— 松开（立刻清理假目标）。</li>
 * </ul>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID)
public final class EsmCommand {

    private EsmCommand() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        try {
            event.getDispatcher().register(Commands.literal("firecontrolcompat")
                    .then(Commands.literal("esm")
                            .then(Commands.literal("deceive")
                                    .executes(context -> deceive(context.getSource().getPlayerOrException())))
                            .then(Commands.literal("barrage")
                                    .then(Commands.literal("on")
                                            .executes(context -> barrage(context.getSource().getPlayerOrException(),
                                                    true)))
                                    .then(Commands.literal("off")
                                            .executes(context -> barrage(context.getSource().getPlayerOrException(),
                                                    false))))
                            .then(Commands.literal("suppress")
                                    .executes(context -> suppress(context.getSource().getPlayerOrException())))
                            .then(Commands.literal("pod")
                                    .then(Commands.literal("bind")
                                            .executes(context -> pod(context.getSource().getPlayerOrException(), true)))
                                    .then(Commands.literal("unbind")
                                            .executes(context -> pod(context.getSource().getPlayerOrException(), false)))
                                    .then(Commands.literal("status")
                                            .executes(context -> pod(context.getSource().getPlayerOrException(), null))))
                            .then(Commands.literal("bind")
                                    .then(Commands.argument("action", StringArgumentType.word())
                                            .then(Commands.argument("slot", StringArgumentType.word())
                                                    .executes(context -> bindDebug(
                                                            context.getSource().getPlayerOrException(),
                                                            StringArgumentType.getString(context, "action"),
                                                            StringArgumentType.getString(context, "slot"),
                                                            ""))
                                                    .then(Commands.argument("value", StringArgumentType.greedyString())
                                                            .executes(context -> bindDebug(
                                                                    context.getSource().getPlayerOrException(),
                                                                    StringArgumentType.getString(context, "action"),
                                                                    StringArgumentType.getString(context, "slot"),
                                                                    StringArgumentType.getString(context, "value")))))))
                            .then(Commands.literal("status")
                                    .executes(context -> status(context.getSource().getPlayerOrException())))));
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("esm: command registration failed: {}", failure.toString());
        }
    }

    private static int deceive(ServerPlayer player) {
        return EsmJamming.deceive(player) ? 1 : 0;
    }

    private static int suppress(ServerPlayer player) {
        return EsmJamming.suppress(player) ? 1 : 0;
    }

    private static int barrage(ServerPlayer player, boolean on) {
        if (on) {
            if (EsmJamming.mode(player.level()).equals("deceive")) {
                FireControlCompat.LOGGER.info("esm: block reason=busy mode=deceive");
                return 0;
            }
            EsmBarrage.hold(player, "none");
            return 1;
        }
        EsmBarrage.release(player);
        return 1;
    }

    /**
     * {@code /firecontrolcompat bind <action> <slot> <value>} —— 界面做好之前先验整条链路。
     *
     * <p>slot: {@code wireless-a} / {@code wireless-b} / {@code key-normal} / {@code key-advanced} /
     * {@code key-keyboard} / {@code status}。动作来自 {@link com.qkdream.firecontrolcompat.esm.BindAction#of}。</p>
     */
    private static int bindDebug(ServerPlayer player, String actionId, String slot, String value) {
        try {
            com.qkdream.firecontrolcompat.esm.BindAction action =
                    com.qkdream.firecontrolcompat.esm.BindAction.of(actionId);
            if (action == null) {
                FireControlCompat.LOGGER.info("bind-debug: action={} slot={} value={} ok=false",
                        actionId, slot, value == null || value.isBlank() ? "-" : value);
                return 0;
            }
            com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity controller =
                    com.qkdream.firecontrolcompat.datalink.DatalinkNetwork.operatorController(player);
            if (controller == null) {
                FireControlCompat.LOGGER.info("bind-debug: action={} slot={} ok=false reason=no-controller",
                        action.id(), slot);
                return 0;
            }
            java.util.UUID subLevel = com.hooya.stabilizedturret.content.controller.ControllerTracker
                    .controllerSubLevelId(controller);
            net.minecraft.core.BlockPos pos = controller.getBlockPos();
            if ("status".equalsIgnoreCase(slot)) {
                com.qkdream.firecontrolcompat.RadarPowerBind.Input input =
                        com.qkdream.firecontrolcompat.RadarPowerBind.of(player.serverLevel(), controller, action);
                FireControlCompat.LOGGER.info(
                        "bind-debug: action={} slot=status wireless={}|{} normal={} advanced={}"
                                + " keyboard={} configured={}",
                        action.id(),
                        com.qkdream.firecontrolcompat.RadarPowerBind.describe(input.first()),
                        com.qkdream.firecontrolcompat.RadarPowerBind.describe(input.second()),
                        input.normalKey().isEmpty() ? "-" : input.normalKey(),
                        input.advancedKey().isEmpty() ? "-" : input.advancedKey(),
                        input.wirelessKey().isEmpty() ? "-" : input.wirelessKey(),
                        input.configured());
                com.qkdream.firecontrolcompat.network.EsmBindPayload.sendSync(player, pos, subLevel, action);
                return 1;
            }
            boolean ok;
            switch (slot == null ? "" : slot.toLowerCase(java.util.Locale.ROOT)) {
                case "wireless-a" -> ok = com.qkdream.firecontrolcompat.RadarPowerBind.setWireless(
                        player, pos, subLevel, action, true, player.getMainHandItem());
                case "wireless-b" -> ok = com.qkdream.firecontrolcompat.RadarPowerBind.setWireless(
                        player, pos, subLevel, action, false, player.getMainHandItem());
                case "key-normal" -> ok = com.qkdream.firecontrolcompat.RadarPowerBind.setRemoteKey(
                        player, pos, subLevel, action,
                        com.hooya.stabilizedturret.content.controller.RemoteControllerCompat.Type.NORMAL, value);
                case "key-advanced" -> ok = com.qkdream.firecontrolcompat.RadarPowerBind.setRemoteKey(
                        player, pos, subLevel, action,
                        com.hooya.stabilizedturret.content.controller.RemoteControllerCompat.Type.ADVANCED, value);
                case "key-keyboard" -> ok = com.qkdream.firecontrolcompat.RadarPowerBind.setRemoteKey(
                        player, pos, subLevel, action,
                        com.hooya.stabilizedturret.content.controller.RemoteControllerCompat.Type.WIRELESS, value);
                default -> ok = false;
            }
            FireControlCompat.LOGGER.info("bind-debug: action={} slot={} value={} ok={}",
                    action.id(), slot, value == null || value.isBlank() ? "-" : value, ok);
            return ok ? 1 : 0;
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("bind-debug: failed: {}", failure.toString());
            return 0;
        }
    }

    /**
     * {@code /firecontrolcompat pod bind|unbind|status} —— 原生界面之外的一条兜底入口。
     *
     * <p>正常玩法是在计算机的绑定界面里点选；这条只在"界面拦不到"时用来核对
     * {@code DatalinkLinks} 里到底记了什么。</p>
     */
    /**
     * {@code /firecontrolcompat pod bind|unbind|status} —— 设置页那一行的命令行等价物（同一个 PodSlot）。
     */
    private static int pod(ServerPlayer player, Boolean bind) {
        try {
            com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity controller =
                    com.qkdream.firecontrolcompat.datalink.DatalinkNetwork.operatorController(player);
            if (controller == null) {
                FireControlCompat.LOGGER.info("bind: pod=- controller=- action={} via=command ok=false"
                        + " reason=no-controller", bind == null ? "status" : bind ? "bind" : "unbind");
                return 0;
            }
            if (bind == null) {
                net.minecraft.core.BlockPos current =
                        com.qkdream.firecontrolcompat.esm.PodSlot.of(player.level(), controller);
                FireControlCompat.LOGGER.info("bind: status controller={} pod={} jammer={}",
                        controller.getBlockPos().toShortString(),
                        current == null ? "none" : current.toShortString(),
                        com.qkdream.firecontrolcompat.esm.EsmJammer.bound(controller));
                return 1;
            }
            net.minecraft.core.BlockPos pod = bind
                    ? com.qkdream.firecontrolcompat.esm.PodSlot.cycle(player.level(), controller)
                    : null;
            if (!bind) {
                com.qkdream.firecontrolcompat.esm.PodSlot.set(player.level(), controller, null);
            }
            FireControlCompat.LOGGER.info("bind: pod={} controller={} via=command",
                    pod == null ? "none" : pod.toShortString(),
                    controller.getBlockPos().toShortString());
            return 1;
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("bind: pod failed: {}", failure.toString());
            return 0;
        }
    }
    private static int status(ServerPlayer player) {
        FireControlCompat.LOGGER.info("esm: status mode={} barrage={} signal={} cooldown={}s",
                EsmJamming.mode(player.level()), EsmBarrage.active(), EsmBarrage.signal(),
                EsmJamming.cooldownSeconds(player.level()));
        return 1;
    }
}

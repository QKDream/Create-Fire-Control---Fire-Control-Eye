package com.qkdream.firecontrolcompat.client;

import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.network.PodBindC2SPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 客户端右键入口（{@code InputEvent.InteractionKeyMappingTriggered} 在客户端一定会触发，
 * 绕开 {@code PlayerInteractEvent$RightClickBlock} 在该环境派发不到的问题）。
 *
 * <p>右键计算机 / hub ⇒ 本地选中（青框立即出现）+ C2S 通知服务端；右键吊舱 ⇒ 发绑定请求。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID, value = Dist.CLIENT)
public final class PodBindClientInput {

    private static long firecontrolcompat$lastIgnoreLog;

    private PodBindClientInput() {
    }

    @SubscribeEvent
    public static void onMouse(InputEvent.MouseButton.Pre event) {
        try {
            if (event.getButton() != 1 || event.getAction() != 1) {
                return;                     // 只处理鼠标右键"按下"
            }
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || minecraft.player == null || minecraft.level == null) {
                return;
            }
            if (minecraft.screen != null || minecraft.hitResult == null
                    || minecraft.hitResult.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK
                    || !(minecraft.hitResult instanceof BlockHitResult hit)) {
                return;
            }
            FireControlCompat.LOGGER.info("pod-bind: client-click pos={} type={} hand=main",
                    hit.getBlockPos().toShortString(), minecraft.hitResult.getType());
            BlockPos pos = hit.getBlockPos();
            String id = String.valueOf(BuiltInRegistries.BLOCK.getKey(
                    com.qkdream.firecontrolcompat.SubLevelPositions
                            .blockState(minecraft.level, pos).getBlock()));
            long now = minecraft.level.getGameTime();
            // 1.80: the pod binder item is gone, so nothing can hold it.
            boolean holdingBinder = false;
            if (!holdingBinder) {
                // 普通扳手/空手一律不响应（40 tick 限频打一行，证明确实挡住了）。
                long nowMs = System.currentTimeMillis();
                if (nowMs - firecontrolcompat$lastIgnoreLog >= 2000L) {
                    firecontrolcompat$lastIgnoreLog = nowMs;
                    FireControlCompat.LOGGER.info("pod-bind: ignore reason=no-binder");
                }
                return;
            }
            boolean sneaking = minecraft.player.isShiftKeyDown();
            boolean controller = "drivebywire:controller_hub".equals(id)
                    || com.qkdream.firecontrolcompat.SubLevelPositions
                            .blockEntity(minecraft.level, pos)
                            instanceof com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
            boolean bindingMode = ClientPodSelection.visible(now);
            if (controller && sneaking) {
                if (bindingMode) {
                    // 再次潜行右键 => 结束绑定模式
                    ClientPodSelection.accept(null, 0L);
                    PacketDistributor.sendToServer(new PodBindC2SPayload(BlockPos.ZERO, pos,
                            PodBindC2SPayload.MODE_CLEAR));
                    FireControlCompat.LOGGER.info("pod-bind: mode=exit pos={} ok=true",
                            pos.toShortString());
                } else {
                    ClientPodSelection.accept(pos, now + 600L);
                    PacketDistributor.sendToServer(new PodBindC2SPayload(BlockPos.ZERO, pos,
                            PodBindC2SPayload.MODE_SELECT));
                    FireControlCompat.LOGGER.info("pod-bind: mode=enter pos={} ok=true",
                            pos.toShortString());
                    minecraft.player.displayClientMessage(
                            net.minecraft.network.chat.Component.translatable(
                                    "message.firecontrolcompat.pod_select"), true);
                }
                return;
            }
            if (controller) {
                if (bindingMode) {
                    // 绑定模式中，普通右键计算机也退出（不再要求潜行）。
                    ClientPodSelection.accept(null, 0L);
                    PacketDistributor.sendToServer(new PodBindC2SPayload(BlockPos.ZERO, pos,
                            PodBindC2SPayload.MODE_CLEAR));
                    FireControlCompat.LOGGER.info("pod-bind: mode=exit via=click-controller pos={}",
                            pos.toShortString());
                    minecraft.player.displayClientMessage(
                            net.minecraft.network.chat.Component.translatable(
                                    "message.firecontrolcompat.pod_mode_exit"), true);
                }
                return;      // 其余情况：完全不管（上游原生界面）
            }
            boolean pod = "firecontrolcompat:datalink_pod".equals(id)
                    || "firecontrolcompat:datalink_antenna".equals(id)
                    || "mianbaos_modernwarfare:electronic_jaming_pod".equals(id);
            if (!pod) {
                return;
            }
            BlockPos selected = ClientPodSelection.pos();
            if (selected == null || !ClientPodSelection.visible(now)) {
                minecraft.player.displayClientMessage(
                        net.minecraft.network.chat.Component.translatable(
                                "message.firecontrolcompat.no_controller"), true);
                return;
            }
            PacketDistributor.sendToServer(new PodBindC2SPayload(pos, selected,
                    PodBindC2SPayload.MODE_BIND));
            ClientPodSelection.accept(null, 0L);      // 绑完退出绑定模式
            FireControlCompat.LOGGER.info("pod-bind: mode=bind pos={} ok=true", pos.toShortString());
        } catch (Throwable failure) {
            String message = String.valueOf(failure);
            int newline = message.indexOf('\n');
            FireControlCompat.LOGGER.info("pod-bind: client-input failed {}",
                    newline > 0 ? message.substring(0, newline) : message);
        }
    }

    /**
     * 拿绑定器右键计算机/吊舱时，拦掉这一次 use —— 上游的绑定界面就不会弹。
     * 只对"绑定器 + 计算机/吊舱"生效；其它物品、其它方块一律不取消。
     */
    @SubscribeEvent
    public static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        try {
            if (!event.isUseItem() || event.isAttack()) {
                return;
            }
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || minecraft.player == null || minecraft.level == null) {
                return;
            }
            // 1.80: the pod binder item is gone; this entry point is unreachable.
            if (true) {
                return;
            }
            if (!(minecraft.hitResult instanceof BlockHitResult hit)
                    || minecraft.hitResult.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) {
                return;
            }
            BlockPos pos = hit.getBlockPos();
            String id = String.valueOf(BuiltInRegistries.BLOCK.getKey(
                    com.qkdream.firecontrolcompat.SubLevelPositions
                            .blockState(minecraft.level, pos).getBlock()));
            boolean pod = "firecontrolcompat:datalink_pod".equals(id)
                    || "firecontrolcompat:datalink_antenna".equals(id)
                    || "mianbaos_modernwarfare:electronic_jaming_pod".equals(id);
            boolean controller = "drivebywire:controller_hub".equals(id)
                    || com.qkdream.firecontrolcompat.SubLevelPositions
                            .blockEntity(minecraft.level, pos)
                            instanceof com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
            if (!pod && !controller) {
                return;
            }
            event.setCanceled(true);
            FireControlCompat.LOGGER.info("pod-bind: suppress-use pos={} kind={}",
                    pos.toShortString(), pod ? "pod" : "controller");
        } catch (Throwable ignored) {
            // 拦截失败也要让绑定流程照常走（MouseButton.Pre 仍会处理）
        }
    }
}

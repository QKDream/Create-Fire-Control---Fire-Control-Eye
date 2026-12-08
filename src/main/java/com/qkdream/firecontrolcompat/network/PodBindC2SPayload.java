package com.qkdream.firecontrolcompat.network;

import com.qkdream.firecontrolcompat.FireControlCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * C2S：两段式绑定的两个动作。
 *
 * <ul>
 *   <li>{@link #MODE_SELECT}：记住"我选中了哪台计算机"（服务端存 600 tick，青框由客户端本地画）；</li>
 *   <li>{@link #MODE_BIND}：把吊舱绑到那台计算机（服务端校验距离 ≤ {@link #MAX_DISTANCE}）。</li>
 * </ul>
 */
public record PodBindC2SPayload(BlockPos pod, BlockPos controller, int mode)
        implements CustomPacketPayload {

    public static final int MODE_SELECT = 0;
    public static final int MODE_BIND = 1;
    public static final int MODE_CLEAR = 2;

    /** 吊舱与计算机允许的最大世界距离，格。 */
    public static final double MAX_DISTANCE = 64.0D;

    /** reject 日志的限频时间戳（2 秒）。 */
    private static long firecontrolcompat$lastRejectLog;

    public static final ResourceLocation ID =
            ResourceLocation.fromNamespaceAndPath(FireControlCompat.MOD_ID, "pod_bind_c2s");

    public static final Type<PodBindC2SPayload> TYPE = new Type<>(ID);

    public static final StreamCodec<RegistryFriendlyByteBuf, PodBindC2SPayload> CODEC =
            new StreamCodec<>() {
                @Override
                public PodBindC2SPayload decode(RegistryFriendlyByteBuf buffer) {
                    return new PodBindC2SPayload(buffer.readBlockPos(), buffer.readBlockPos(),
                            buffer.readVarInt());
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buffer, PodBindC2SPayload payload) {
                    buffer.writeBlockPos(payload.pod());
                    buffer.writeBlockPos(payload.controller());
                    buffer.writeVarInt(payload.mode());
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(TYPE, CODEC, PodBindC2SPayload::handleServer);
    }

    public static void handleServer(PodBindC2SPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            try {
                if (!(context.player() instanceof net.minecraft.server.level.ServerPlayer player)) {
                    return;
                }
                if (!(player.level() instanceof net.minecraft.server.level.ServerLevel level)) {
                    return;
                }
                // 来源校验：只接受"手里真的拿着绑定器"的请求（服务端自己读背包，客户端无法伪造）。
                // 1.80: the pod binder item is gone; the binder flow can no longer be started.
                boolean holdingBinder = false;
                // 火箭炮底座（面包学远火）：上游 detectBindingSlot 硬编码 instanceof，认不出它，
                // 所以这里先自己处理；命中就结束（不进入吊舱校验）。
                if (com.qkdream.firecontrolcompat.esm.RocketMounts.handle(level, payload.controller(), player)) {
                    return;
                }
                if (!holdingBinder) {
                    long nowMs = System.currentTimeMillis();
                    if (nowMs - firecontrolcompat$lastRejectLog >= 2000L) {
                        firecontrolcompat$lastRejectLog = nowMs;
                        FireControlCompat.LOGGER.info("pod-bind: reject reason=no-binder");
                    }
                    return;
                }
                if (payload.mode() == MODE_CLEAR) {
                    com.qkdream.firecontrolcompat.esm.RocketMountBindings
                            .unbind(level, payload.controller());
                    net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                            new com.qkdream.firecontrolcompat.network.RocketMountCountPayload(
                                    com.qkdream.firecontrolcompat.esm.RocketMountBindings.count(level)));
                    com.qkdream.firecontrolcompat.esm.PodSelection.clear(player, level, "toggle");
                    FireControlCompat.LOGGER.info("pod-bind: mode=exit pos={} ok=true",
                            payload.controller().toShortString());
                    return;
                }
                if (payload.mode() == MODE_SELECT) {
                    if (level.getBlockEntity(payload.controller())
                            instanceof com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity controller) {
                        com.qkdream.firecontrolcompat.esm.PodSelection
                                .select(player, controller, level.getGameTime());
                        FireControlCompat.LOGGER.info("pod-bind: c2s-select controller={} by={}",
                                payload.controller().toShortString(), player.getUUID());
                    }
                    return;
                }
                // MODE_BIND
                boolean podValid = com.qkdream.firecontrolcompat.esm.PodSelection.isPod(level, payload.pod());
                boolean controllerValid = level.getBlockEntity(payload.controller())
                        instanceof com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
                double distance = -1.0D;
                if (podValid && controllerValid) {
                    distance = Math.sqrt(payload.pod().distSqr(payload.controller()));
                }
                String reason;
                boolean ok = false;
                if (!podValid || !controllerValid) {
                    reason = "invalid";
                } else if (distance > MAX_DISTANCE) {
                    reason = "too-far";
                } else if (level.getBlockEntity(payload.controller())
                        instanceof com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity controller2
                        && com.qkdream.firecontrolcompat.esm.PodSlot.set(level, controller2, payload.pod())) {
                    ok = true;
                    reason = "ok";
                    com.qkdream.firecontrolcompat.esm.PodSelection
                            .clear(player, level, "bound");
                } else {
                    reason = "invalid";
                }
                FireControlCompat.LOGGER.info(
                        "pod-bind: c2s pod={} controller={} dist={} ok={} reason={}",
                        payload.pod().toShortString(), payload.controller().toShortString(),
                        distance < 0.0D ? "-"
                                : String.format(java.util.Locale.ROOT, "%.1f", distance),
                        ok, reason);
                if (ok && level.getBlockEntity(payload.controller())
                        instanceof com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity controller3) {
                    PacketDistributor.sendToPlayer(player,
                            new PodSlotPayload(payload.controller(), null,
                                    controller3.getBlockPos().toShortString()));
                }
            } catch (Throwable failure) {
                String message = String.valueOf(failure);
                int newline = message.indexOf('\n');
                FireControlCompat.LOGGER.info("pod-bind: c2s failed {}",
                        newline > 0 ? message.substring(0, newline) : message);
            }
        });
    }
}

package com.qkdream.firecontrolcompat.network;

import com.qkdream.firecontrolcompat.FireControlCompat;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S：请求把"我们这边"的 ESM 绑定全量回显到这个玩家（打开上游全键盘遥控器界面时发一次）。
 *
 * <p>只读请求，不写任何表；服务端收到后用 {@link EsmBindPayload#sendSync} 逐动作回显，
 * 客户端写进 {@code EsmBindState} 镜像，占用显示才有数据。</p>
 */
public record EsmBindRefreshPayload() implements CustomPacketPayload {

    public static final Type<EsmBindRefreshPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "esm_bind_refresh"));

    public static final StreamCodec<RegistryFriendlyByteBuf, EsmBindRefreshPayload> STREAM_CODEC =
            StreamCodec.unit(new EsmBindRefreshPayload());

    public static void register(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent event) {
        net.neoforged.neoforge.network.registration.PayloadRegistrar registrar =
                event.registrar("1");
        registrar.playToServer(TYPE, STREAM_CODEC, EsmBindRefreshPayload::handleServer);
    }

    @Override
    public Type<EsmBindRefreshPayload> type() {
        return TYPE;
    }

    public static void handleServer(EsmBindRefreshPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            refresh(player);
        });
    }

    /** 把三个动作的绑定全量回显（读控制器 BE，不写）。 */
    public static void refresh(ServerPlayer player) {
        int entries = 0;
        try {
            com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity controller =
                    com.qkdream.firecontrolcompat.datalink.DatalinkNetwork.operatorController(player);
            if (controller == null) {
                FireControlCompat.LOGGER.info("esm: remote-ui sync player={} entries=0 reason=no-controller",
                        player.getUUID().toString().substring(0, 8));
                return;
            }
            java.util.UUID sub = com.hooya.stabilizedturret.content.controller.ControllerTracker
                    .controllerSubLevelId(controller);
            for (com.qkdream.firecontrolcompat.esm.BindAction action
                    : com.qkdream.firecontrolcompat.esm.BindAction.values()) {
                EsmBindPayload.sendSync(player, controller.getBlockPos(), sub, action);
                entries++;
            }
            FireControlCompat.LOGGER.info("esm: remote-ui sync player={} entries={}",
                    player.getUUID().toString().substring(0, 8), entries);
        } catch (Throwable ignored) {
            // 回显失败只影响界面显示
        }
    }
}

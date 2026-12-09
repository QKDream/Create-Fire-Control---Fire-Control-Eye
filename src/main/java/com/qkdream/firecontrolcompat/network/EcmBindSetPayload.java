package com.qkdream.firecontrolcompat.network;

import com.hooya.stabilizedturret.content.controller.ControllerTracker;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.esm.EcmBind;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 客户端 → 服务端：ECM 设置行点了一下。<b>写</b>某一槽，或者只是<b>要</b>一次回显（打开页面）。
 *
 * <p>落库直接走 {@link EcmBind#set}，一个字段、一条语义都不改；本类只负责把"哪一槽、什么值"
 * 翻成那五个槽名，再补一行页面专用的判据（{@code source=ui} —— {@code EcmBind} 自己那一行
 * 不知道是谁按的）：</p>
 *
 * <pre>ecm: bind slot=&lt;wirelessA|wirelessB|remote1|remote2|remote3&gt; value=&lt;k|uuid&gt; controller=&lt;pos&gt; source=ui</pre>
 *
 * <p>{@code value} 为空串表示清空该槽（与 {@link EcmBind#set} 的语义一致）。</p>
 */
public record EcmBindSetPayload(BlockPos controllerPos, UUID controllerSubLevel, int slot,
        String value) implements CustomPacketPayload {

    /** 无线红石 A 那一半。 */
    public static final int SLOT_WIRELESS_A = 0;
    /** 无线红石 B 那一半。 */
    public static final int SLOT_WIRELESS_B = 1;
    /** 线控遥控器（普通）。 */
    public static final int SLOT_REMOTE1 = 2;
    /** 线控遥控器（高级）。 */
    public static final int SLOT_REMOTE2 = 3;
    /** 全键盘遥控器。 */
    public static final int SLOT_REMOTE3 = 4;
    /** 只回显、不写：页面靠它拿到五槽 + 候选表（这就是"打开界面"那一下）。 */
    public static final int SLOT_OPEN = 5;

    public static final Type<EcmBindSetPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "ecm_bind_set")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, EcmBindSetPayload> STREAM_CODEC =
            StreamCodec.of(EcmBindSetPayload::write, EcmBindSetPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, EcmBindSetPayload payload) {
        buffer.writeBlockPos(payload.controllerPos == null ? BlockPos.ZERO : payload.controllerPos);
        buffer.writeBoolean(payload.controllerSubLevel != null);
        if (payload.controllerSubLevel != null) {
            buffer.writeUUID(payload.controllerSubLevel);
        }
        buffer.writeVarInt(payload.slot);
        buffer.writeUtf(payload.value == null ? "" : payload.value, 64);
    }

    private static EcmBindSetPayload read(RegistryFriendlyByteBuf buffer) {
        BlockPos pos = buffer.readBlockPos();
        UUID sub = buffer.readBoolean() ? buffer.readUUID() : null;
        return new EcmBindSetPayload(pos, sub, buffer.readVarInt(), buffer.readUtf(64));
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(TYPE, STREAM_CODEC, EcmBindSetPayload::handleServer);
    }

    /** 槽号 → {@link EcmBind} 的槽名；未知返回 {@code null}。 */
    public static String slotName(int slot) {
        return switch (slot) {
            case SLOT_WIRELESS_A -> EcmBind.SLOT_WIRELESS_A;
            case SLOT_WIRELESS_B -> EcmBind.SLOT_WIRELESS_B;
            case SLOT_REMOTE1 -> EcmBind.SLOT_REMOTE1;
            case SLOT_REMOTE2 -> EcmBind.SLOT_REMOTE2;
            case SLOT_REMOTE3 -> EcmBind.SLOT_REMOTE3;
            default -> null;
        };
    }

    public static void handleServer(EcmBindSetPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player) || payload.controllerPos == null) {
                return;
            }
            try {
                StabilizerControllerBlockEntity controller =
                        ControllerTracker.findLoadedForSettings(player, payload.controllerPos,
                                payload.controllerSubLevel);
                if (controller == null) {
                    return;
                }
                String slot = slotName(payload.slot);
                if (slot != null) {
                    String value = payload.value == null ? "" : payload.value;
                    boolean ok = EcmBind.set(player.level(), controller, slot, value);
                    if (ok) {
                        FireControlCompat.LOGGER.info(
                                "ecm: bind slot={} value={} controller={} source=ui",
                                slot, value.isBlank() ? "cleared" : value,
                                controller.getBlockPos().toShortString());
                    }
                }
            } catch (Throwable failure) {
                FireControlCompat.LOGGER.info("ecm: bind failed controller={} err={}",
                        payload.controllerPos.toShortString(),
                        failure.getClass().getSimpleName());
            }
            // 无论写没写，都把五槽现在的样子回给这个玩家：页面照服务端说的画。
            EcmBindSyncPayload.send(player, payload.controllerPos, payload.controllerSubLevel);
        });
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

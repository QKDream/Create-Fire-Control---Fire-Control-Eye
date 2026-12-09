package com.qkdream.firecontrolcompat.network;

import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 客户端 → 服务端：操作手<b>这一 tick 按着哪些信号键</b>。
 *
 * <h2>为什么需要它</h2>
 *
 * <p>火控学的遥控输入有两道门：{@code DriveByWireCompat.signals} 读的是 drivebywire 控制器方块
 * 的信号表，{@code RemoteInputTracker} 只收<b>正在遥控会话里</b>的玩家
 * （{@code RemoteControlTracker.matchesActiveSession}）报上来的键。坐着操纵飞机的飞行员两样都
 * 没有 —— 于是"绑了键、按下、什么也没发生"，这正是玩家报的"ECM 与两种干扰不可用"。</p>
 *
 * <p>所以这条包只送<b>一个事实</b>：这个玩家现在按着哪些信号（键名与火控学自己那张键表同一套，
 * 由客户端的 {@code ControllerKeyMappingCompat.pressedSignals} 给出）。服务端把它按玩家存起来，
 * 只在<b>那台计算机的操作手</b>身上用（见 {@code EsmHoldState}），不广播、不做判定以外的用途。</p>
 *
 * <p>只在集合<b>变化时</b>发一次，最坏 37 个短字符串，正常情况是空集。</p>
 */
public record EcmHoldPayload(Set<String> pressed) implements CustomPacketPayload {

    /** 一条包最多带多少个键（普通 6 + 高级 25 + 全键盘 6 的并集上限）。 */
    public static final int MAX_KEYS = 48;

    public static final Type<EcmHoldPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "ecm_hold")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, EcmHoldPayload> STREAM_CODEC =
            StreamCodec.of(EcmHoldPayload::write, EcmHoldPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, EcmHoldPayload payload) {
        Set<String> pressed = payload.pressed == null ? Set.of() : payload.pressed;
        // 先过滤再数数：按"过滤后的条数"写头，读端才不会多读/少读（协议一旦错位整条连接就废了）。
        java.util.List<String> keys = new java.util.ArrayList<>(Math.min(pressed.size(), MAX_KEYS));
        for (String key : pressed) {
            if (key == null || key.isBlank()) {
                continue;
            }
            keys.add(key);
            if (keys.size() >= MAX_KEYS) {
                break;
            }
        }
        buffer.writeVarInt(keys.size());
        for (String key : keys) {
            buffer.writeUtf(key, 32);
        }
    }

    private static EcmHoldPayload read(RegistryFriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        Set<String> pressed = new LinkedHashSet<>();
        for (int index = 0; index < count && index < MAX_KEYS; index++) {
            pressed.add(buffer.readUtf(32));
        }
        return new EcmHoldPayload(pressed);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(TYPE, STREAM_CODEC, EcmHoldPayload::handleServer);
    }

    public static void handleServer(EcmHoldPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
                com.qkdream.firecontrolcompat.esm.EsmHoldState.accept(player, payload.pressed());
            }
        });
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

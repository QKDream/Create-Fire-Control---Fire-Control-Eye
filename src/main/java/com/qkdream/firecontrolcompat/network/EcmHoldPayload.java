package com.qkdream.firecontrolcompat.network;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 客户端 → 服务端：操作手<b>这一 tick 按着哪些键</b>，分两套名字。
 *
 * <h2>为什么是两套</h2>
 *
 * <p>1.0.5.1 的 {@code ControllerKeyMappingCompat} 里，这两条路径给出的是<b>不同的名字</b>：</p>
 * <ul>
 *   <li>{@code pressedSignals(NORMAL/ADVANCED)} ⇒ 上游键位表（{@code keyUp} / {@code buttonA}）；</li>
 *   <li>{@code signalForKeyboardKey(WIRELESS, keyCode, scanCode)} ⇒
 *       {@code ControllerInput.channel(false, keyCode)}，也就是 {@code key_82} 这种<b>原始键码</b>。
 *       设置页把「全键盘」槽存成这一种。</li>
 * </ul>
 *
 * <p>所以包里带两个集合：{@code pressed}（上游键位）与 {@code raw}（原始键盘扫描）。
 * 服务端按槽的类型取用，两套名字就不会再"永不相等"。</p>
 */
public record EcmHoldPayload(Set<String> pressed, Set<String> raw) implements CustomPacketPayload {

    /** 一条包、每个集合最多带多少个键。 */
    public static final int MAX_KEYS = 64;

    public static final Type<EcmHoldPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "ecm_hold")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, EcmHoldPayload> STREAM_CODEC =
            StreamCodec.of(EcmHoldPayload::write, EcmHoldPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, EcmHoldPayload payload) {
        writeSet(buffer, payload.pressed);
        writeSet(buffer, payload.raw);
    }

    private static void writeSet(RegistryFriendlyByteBuf buffer, Set<String> set) {
        Set<String> values = set == null ? Set.of() : set;
        // 先过滤再数数：按"过滤后的条数"写头，读端才不会多读/少读（协议一旦错位整条连接就废了）。
        List<String> keys = new ArrayList<>(Math.min(values.size(), MAX_KEYS));
        for (String key : values) {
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

    private static Set<String> readSet(RegistryFriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        Set<String> out = new LinkedHashSet<>();
        for (int index = 0; index < count && index < MAX_KEYS; index++) {
            out.add(buffer.readUtf(32));
        }
        return out;
    }

    private static EcmHoldPayload read(RegistryFriendlyByteBuf buffer) {
        return new EcmHoldPayload(readSet(buffer), readSet(buffer));
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(TYPE, STREAM_CODEC, EcmHoldPayload::handleServer);
    }

    public static void handleServer(EcmHoldPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
                com.qkdream.firecontrolcompat.esm.EsmHoldState.accept(player, payload.pressed(),
                        payload.raw());
            }
        });
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
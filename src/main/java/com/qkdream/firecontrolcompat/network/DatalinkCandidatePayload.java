package com.qkdream.firecontrolcompat.network;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 服务器 → 客户端：<b>只有我们的数据链节点</b>的那一份候选表。
 *
 * <h2>为什么要单独一份</h2>
 *
 * <p>普通扳手右键显示器时，面包学会打开它的显示器面板；面板会盖住世界层的候选框，于是玩家
 * <b>看不到</b>任何"可绑节点"。上游的 {@code BindingSessionPayload} 我们已经在发（面板本身会读它），
 * 但它的条目里没有"距离 / 频段"，也没有"这是数据链节点"的标记 —— 客户端要画右上角那几行
 * 就需要这三个字段。</p>
 *
 * <p>所以这里再发一份小包：<b>每一条都是我们自己的节点</b>，带距离（格）与频段。
 * 客户端 {@code DatalinkCandidateHud} 收下后画在右上角，面板开着也在。</p>
 */
public record DatalinkCandidatePayload(List<Node> nodes) implements CustomPacketPayload {

    /** 一个可绑定的数据链节点：坐标、到显示器的距离（格，整数）、频段。 */
    public record Node(BlockPos pos, int distance, int frequency) {
    }

    public static final Type<DatalinkCandidatePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("firecontrolcompat", "datalink_candidates")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, DatalinkCandidatePayload> STREAM_CODEC =
            StreamCodec.of(DatalinkCandidatePayload::write, DatalinkCandidatePayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, DatalinkCandidatePayload payload) {
        List<Node> nodes = payload.nodes() == null ? List.of() : payload.nodes();
        buffer.writeVarInt(nodes.size());
        for (Node node : nodes) {
            buffer.writeBlockPos(node.pos() == null ? BlockPos.ZERO : node.pos());
            buffer.writeVarInt(Math.max(0, node.distance()));
            buffer.writeVarInt(Math.max(0, node.frequency()));
        }
    }

    private static DatalinkCandidatePayload read(RegistryFriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        List<Node> nodes = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            nodes.add(new Node(buffer.readBlockPos(), buffer.readVarInt(), buffer.readVarInt()));
        }
        return new DatalinkCandidatePayload(nodes);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(TYPE, STREAM_CODEC, DatalinkCandidatePayload::handleClient);
    }

    public static void handleClient(DatalinkCandidatePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.qkdream.firecontrolcompat.client.DatalinkCandidateHud
                .accept(payload.nodes()));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

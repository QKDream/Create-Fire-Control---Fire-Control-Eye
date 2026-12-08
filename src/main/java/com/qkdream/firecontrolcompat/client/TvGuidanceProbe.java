package com.qkdream.firecontrolcompat.client;

import com.hooya.stabilizedturret.client.ClientTelevisionGuidanceState;
import com.qkdream.firecontrolcompat.FireControlCompat;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * 电视制导的<b>收端</b>证据：每 tick 看一眼火控学自己的
 * {@link ClientTelevisionGuidanceState#isActive()}，在它翻转的那一 tick 打一行。
 *
 * <p>为什么要在收端单独打一行：服务端"发了包"和客户端"进了相机"是两件事，中间还隔着注册通道、
 * 实体在客户端是否已经存在（相机只能放在客户端已经知道的实体上）。只打发送端的行，出问题时
 * 永远分不清"没发"和"发了没接住"。这一行出现 {@code active=true} 就说明包到了、相机接管了；
 * 只有发送端有、这一行没有，就是包没到或实体还没同步过来。</p>
 *
 * <p>方向从 {@code getCameraYaw()/getCameraPitch()} 读（火控把相机方向对外只开放这两个），
 * 因此 {@code dir=} 写成 {@code yaw,pitch}，没有公开的向量版本可用。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID, value = Dist.CLIENT)
public final class TvGuidanceProbe {

    private static boolean lastActive;

    /** 包体私有的 {@code missileId} 字段，反射拿一次。 */
    private static java.lang.reflect.Field missileIdField;
    private static boolean looked;

    private TvGuidanceProbe() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        try {
            boolean active = ClientTelevisionGuidanceState.isActive();
            if (active == lastActive) {
                return;
            }
            lastActive = active;
            String direction = "-";
            if (active) {
                direction = String.format(java.util.Locale.ROOT, "%.1f,%.1f",
                        ClientTelevisionGuidanceState.getCameraYaw(),
                        ClientTelevisionGuidanceState.getCameraPitch());
            }
            // missile= 从包体私有的 missileId 反射读（getMissileVisual() 在解不出来时只返回 null，
            // 连 id 都看不到）；resolved= 用同一个 UUID 去客户端关卡里解析一次 —— 这一项就是
            // "包到了但实体还没同步"与"相机/输入有问题"的分界线。
            java.util.UUID id = missileId();
            boolean resolved = false;
            net.minecraft.world.entity.Entity visual = null;
            try {
                Minecraft minecraft = Minecraft.getInstance();
                if (id != null && minecraft.level instanceof net.minecraft.client.multiplayer.ClientLevel client) {
                    // 客户端按 UUID 找实体：level.getEntity 收的是 int id，getEntities() 在 1.21.1 的
                    // Level 上没有无参重载，所以直接遍历客户端正在渲染的实体表（只在翻转那一 tick 跑一次）。
                    for (net.minecraft.world.entity.Entity candidate : client.entitiesForRendering()) {
                        if (candidate != null && id.equals(candidate.getUUID())) {
                            visual = candidate;
                            break;
                        }
                    }
                    resolved = visual != null && !visual.isRemoved();
                }
            } catch (Throwable ignored) {
                resolved = false;
            }
            FireControlCompat.LOGGER.info(
                    "ir-atgm tv: client-accept active={} missile={} resolved={} dir={}"
                            + " has-direction={} visual={} player={}",
                    active, id, resolved, direction, ClientTelevisionGuidanceState.hasDirection(),
                    visual == null ? "none" : visual.getUUID().toString(),
                    Minecraft.getInstance().player == null
                            ? "-" : Minecraft.getInstance().player.getUUID());
        } catch (Throwable ignored) {
            // 一行诊断不能把客户端 tick 带下去
        }
    }

    /**
     * 包体私有的 {@code ClientTelevisionGuidanceState.missileId}，反射读一次并把 {@link Field} 缓存。
     *
     * <p>用它而不是 {@code getMissileVisual()}：解不出实体时那个方法只会返回 {@code null}，
     * 连"本该是哪个 UUID"都看不到，而 {@code resolved=false} 这条判据要的正是那个 UUID。</p>
     */
    private static java.util.UUID missileId() {
        if (!looked) {
            looked = true;
            try {
                missileIdField = ClientTelevisionGuidanceState.class.getDeclaredField("missileId");
                missileIdField.setAccessible(true);
            } catch (Throwable ignored) {
                missileIdField = null;
            }
        }
        if (missileIdField == null) {
            return null;
        }
        try {
            Object value = missileIdField.get(null);
            return value instanceof java.util.UUID id ? id : null;
        } catch (Throwable ignored) {
            return null;
        }
    }
}

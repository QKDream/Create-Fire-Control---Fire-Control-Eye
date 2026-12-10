package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.display.ConnectedDisplayBlockEntity;
import com.qkdream.firecontrolcompat.CompatScanner;
import com.qkdream.firecontrolcompat.EmpEffect;
import com.qkdream.firecontrolcompat.FireControlLeadSettings;
import com.qkdream.firecontrolcompat.IffRadar;
import com.qkdream.firecontrolcompat.RadarBlindZone;
import com.qkdream.firecontrolcompat.RadarEmitters;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Injects vestalihy / CBCMS / TAOV contacts into the connected display radar
 * right before {@code updateTrackedContacts} stores the scan result, so the
 * automatic missile defense reacts to them through the vanilla pipeline.
 *
 * <p>The stored list goes through the same radar gate as the fire control
 * computer's scan: platforms sharing an IFF channel with the display's rig stay
 * invisible to it, and the speed gate is honoured when it is armed.</p>
 *
 * <p>The gate also takes the EMP blackout into account: while the display sits
 * inside a burst it stores an empty sweep and is not registered as an emitter,
 * so the screen goes blind for the length of the blackout.</p>
 */
@Mixin(ConnectedDisplayBlockEntity.class)
public abstract class ConnectedDisplayScanMixin {

    @Shadow
    private double radarRange;

    @Shadow
    private Vec3 radarVelocity;

    @Invoker("radarOrigin")
    public abstract Vec3 invokeRadarOrigin();

    @Invoker("updateTrackedContacts")
    public abstract void invokeUpdateTrackedContacts(
            List<ConnectedDisplayBlockEntity.Contact> contacts,
            long time,
            Set<String> iffChannels,
            Set<UUID> friendlyPlayers);

    @Redirect(
            method = "scan",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/hooya/stabilizedturret/content/display/ConnectedDisplayBlockEntity;"
                            + "updateTrackedContacts(Ljava/util/List;JLjava/util/Set;Ljava/util/Set;)V"
            )
    )
    private void firecontrolcompat$redirectUpdateTrackedContacts(
            ConnectedDisplayBlockEntity instance,
            List<ConnectedDisplayBlockEntity.Contact> found,
            long time,
            Set<String> iffChannels,
            Set<UUID> friendlyPlayers
    ) {
        Level level = instance.getLevel();
        if (EmpEffect.isDown(level, instance.getBlockPos())) {
            found.clear();
            this.invokeUpdateTrackedContacts(found, time, iffChannels, friendlyPlayers);
            return;
        }
        CompatScanner.appendDisplayContacts(instance, found, this.invokeRadarOrigin(), this.radarRange, this.radarVelocity);
        CompatScanner.stripStealthCruiseContactsDisplay(level, found, this.invokeRadarOrigin());
        // 欺骗干扰：把假目标补进显示器的接触表（A 路），判据 esm: deceive sync display=… fakes=…
        try {
            com.qkdream.firecontrolcompat.esm.EsmJamming.applyDeceptionToDisplay(
                    instance, found, this.invokeRadarOrigin(), this.radarRange);
        } catch (Throwable ignored) {
            // 显示器注入失败不影响其它接触
        }
        // 低空盲区（模拟地球曲率）：显示器也是雷达，同一道曲率判定，同样在接触全部生成之后、
        // 写进接触表之前。地形遮挡是另一条链路（appendDisplayContacts 末尾的
        // stripTerrainBlockedDisplay），两者互不合并。
        try {
            int before = found.size();
            // 返回值以前**被丢弃**（调了但没用），本轮起显式接住并对账：
            //   blind: scope=display reconcile in=<n> out=<n> delta=<n> report=<returned|null> ok=<bool>
            // ok=true 表示"这次调用确实改动了接触表（或确实没改动且报告为空）"，
            // 于是 hidden=0 时能立刻区分"判据没命中"与"判了但没写回"。
            com.qkdream.firecontrolcompat.RadarBlindZone.Report report =
                    com.qkdream.firecontrolcompat.RadarBlindZone
                            .applyDisplay(level, this.invokeRadarOrigin(), found);
            int after = found.size();
            boolean ok = report != null || before == after;
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "blind: scope=display reconcile in={} out={} delta={} report={} ok={}",
                    before, after, before - after,
                    report == null ? "null" : "returned", ok);
        } catch (Throwable failure) {
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "display radar: blind zone strip failed: {}", failure.toString());
        }
        RadarEmitters.rememberDisplay(instance);
        // 数据链共享（本轮）：显示器也是雷达，它看得见的目标应当包括"别的雷达经数据链送来的"。
        // 位置在盲区之后、写进接触表之前 —— 与控制器侧同一个位置。共享来的接触不再按本机地平线
        // 二次剔除（来源雷达已经从别的位置看见它了），只按 id 去重。
        try {
            java.util.List<ConnectedDisplayBlockEntity.Contact> shared =
                    com.qkdream.firecontrolcompat.datalink.DatalinkNetwork
                            .sharedForDisplay(instance, found);
            if (shared != null && !shared.isEmpty()) {
                java.util.Set<UUID> present = new java.util.HashSet<>();
                for (ConnectedDisplayBlockEntity.Contact contact : found) {
                    if (contact != null && contact.key() != null && contact.key().id() != null) {
                        present.add(contact.key().id());
                    }
                }
                for (ConnectedDisplayBlockEntity.Contact contact : shared) {
                    if (contact == null) {
                        continue;
                    }
                    UUID id = contact.key() == null ? null : contact.key().id();
                    if (id != null && !present.add(id)) {
                        continue;
                    }
                    found.add(contact);
                }
            }
            // 本轮真正由数据链补进来的 id（记时间戳，TTL 靠它判断"多久没再提供"）。
            if (shared != null && !shared.isEmpty()) {
                java.util.Set<UUID> fresh = new java.util.HashSet<>();
                for (ConnectedDisplayBlockEntity.Contact contact : shared) {
                    if (contact != null && contact.key() != null && contact.key().id() != null) {
                        fresh.add(contact.key().id());
                    }
                }
                com.qkdream.firecontrolcompat.datalink.DatalinkNetwork.noteSharedDisplay(
                        instance.getBlockPos().immutable(), fresh, level.getGameTime());
                com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                        "datalink: shared display={} ids={} fresh={} stale={} sources=none",
                        instance.getBlockPos().toShortString(), fresh.size(), fresh.size(), 0);
                // 共享 TTL：顺序固定为 merge → noteShared（上一步已刷新时间戳）→ 过期判定。
                // 本轮 fresh 的 id **一律不判过期**（它们的时间戳刚被写成 now），
                // 所以不会再出现"同一轮里 shared ids=4 紧接着 expire dropped=4"的自相矛盾。
                java.util.List<UUID> stale = com.qkdream.firecontrolcompat.datalink.DatalinkNetwork
                        .staleShared(instance.getBlockPos(), level.getGameTime(), fresh,
                                com.qkdream.firecontrolcompat.datalink.DatalinkNetwork
                                        .SHARED_TTL_TICKS);
                if (!stale.isEmpty()) {
                    java.util.Set<UUID> drop = new java.util.HashSet<>(stale);
                    found.removeIf(contact -> contact == null
                            || (contact.key() != null && drop.contains(contact.key().id())));
                    com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                            "datalink: expire mode=display display={} dropped={} remaining={}"
                                    + " now={} lastSeen=ttl-check ttl={}",
                            instance.getBlockPos().toShortString(), stale.size(),
                            com.qkdream.firecontrolcompat.datalink.DatalinkNetwork
                                    .sharedTracked(instance.getBlockPos()),
                            level.getGameTime(),
                            com.qkdream.firecontrolcompat.datalink.DatalinkNetwork.SHARED_TTL_TICKS);
                }
            }
        } catch (Throwable failure) {
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "display radar: datalink merge failed: {}", failure.toString());
        }
        if (level != null) {
            Set<String> own = IffRadar.ownChannels(level, instance);
            if (!own.isEmpty()) {
                found.removeIf(contact -> IffRadar.hiddenFromDisplayRadar(level, contact, own));
            }
        }
        this.invokeUpdateTrackedContacts(found, time, iffChannels, friendlyPlayers);
    }
}

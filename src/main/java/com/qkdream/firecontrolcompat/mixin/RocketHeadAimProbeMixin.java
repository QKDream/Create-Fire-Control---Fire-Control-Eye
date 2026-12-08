package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.BindingRef;
import com.hooya.stabilizedturret.content.controller.BindingSlot;
import com.hooya.stabilizedturret.content.controller.StabilizerControllerBlockEntity;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.RocketArtilleryTable;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 火箭炮头瞄的<b>闸门探针</b>：一台控制器每认出一次"绑定的是火箭炮底座"，就把它当时过不过闸打一行。
 *
 * <h2>为什么是这一行</h2>
 *
 * <p>{@code ServerAimSessionHandler.onPlayerTick} 的头瞄链路（1.0.3 javap）：</p>
 *
 * <ol>
 *   <li>{@code ControllerTracker.findForVehicle(level, player.getVehicle())} 拿到控制器，拿不到就发
 *       {@code inactivePayload} 直接 return；</li>
 *   <li>然后每 100 tick 检查一次 {@code hasAircraftEquipment || podView || hasRemoteWeaponStations ||
 *       isHeadAimReady()}，四条都不成立就把 {@link #statusMessage} 的文本打到玩家聊天栏；</li>
 *   <li>{@code isHeadAimReady()} 自身要求：{@code headAimEnabled} 为真、{@code level} 非空、
 *       {@code bindings} 里有 <b>YAW 和 PITCH</b>（或 remoteWeaponStations 非空）、
 *       且 {@code getMeasuredAimDirection()} 长度 &gt; 1e-8。</li>
 * </ol>
 *
 * <p>所以"火箭炮头瞄不生效"只可能是上面某一道：没有 SEAT 绑定（找不到控制器）、缺 YAW/PITCH、
 * 或量不出瞄准方向。上一版怀疑的 {@code getMountedCannonEntityId/Uuid/SubLevelId} 三个 getter
 * <b>不在任何一条闸上</b>：全包只有 {@code ServerAimSessionHandler} 引用它们，而它只是把三个值塞进
 * {@code AimSessionPayload} 的同名字段；那三个字段在<b>整个上游 jar 里没有任何读取方</b>
 * （客户端只用 {@code cannonMountPos}）。因此假 id 不会让上层的实体查询失败——它只是没人用。</p>
 *
 * <h2>这行怎么读</h2>
 *
 * <pre>rocket mount: head-aim gate block=&lt;id&gt; pos=&lt;x,y,z&gt; mount=&lt;pos&gt;
 *   enabled=&lt;bool&gt; ready=&lt;bool&gt; yaw=&lt;pos|missing&gt; pitch=&lt;pos|missing&gt;
 *   seat=&lt;pos|missing&gt; dir=&lt;x,y,z|none&gt; msg=&lt;head_aim.…&gt;</pre>
 *
 * <p>只读，不改任何返回值；{@code require = 0}，拿不到就什么都不发生。</p>
 */
@Mixin(StabilizerControllerBlockEntity.class)
public abstract class RocketHeadAimProbeMixin {

    /** 已经打过的那几台控制器（方块坐标），一台一次，免得刷屏。 */
    private static final Set<Long> REPORTED = ConcurrentHashMap.newKeySet();

    @Inject(method = "isHeadAimReady", at = @At("RETURN"), require = 0)
    private void firecontrolcompat$reportHeadAimGate(CallbackInfoReturnable<Boolean> cir) {
        // 总开关关着 ⇒ 探针也静默（这一族功能整个没开，打出来只会误导）
        if (!com.qkdream.firecontrolcompat.RocketMounts.enabled()) {
            return;
        }
        try {
            StabilizerControllerBlockEntity self = (StabilizerControllerBlockEntity) (Object) this;
            Level level = self.getLevel();
            if (level == null) {
                return;
            }
            BindingRef mount = self.getBinding(BindingSlot.CANNON_MOUNT);
            if (mount == null || mount.pos() == null) {
                return;
            }
            if (RocketArtilleryTable.forMount(level, mount.pos()) == null) {
                return;
            }
            long key = self.getBlockPos().asLong();
            if (!REPORTED.contains(key) && REPORTED.size() >= 64) {
                // 上限到顶：新控制器不再记录，已记录的那几台保持一次性
                return;
            }
            if (!REPORTED.add(key)) {
                return;
            }
            BindingRef yaw = self.getBinding(BindingSlot.YAW);
            BindingRef pitch = self.getBinding(BindingSlot.PITCH);
            BindingRef seat = self.getBinding(BindingSlot.SEAT);
            Vec3 direction = self.getMeasuredAimDirection();
            FireControlCompat.LOGGER.info(
                    "rocket mount: head-aim gate block={} pos={} mount={} enabled={} ready={}"
                            + " yaw={} pitch={} seat={} dir={} msg={}",
                    level.getBlockState(self.getBlockPos()).getBlock(),
                    self.getBlockPos(), mount.pos(),
                    self.isHeadAimEnabled(), cir.getReturnValue(),
                    firecontrolcompat$pos(yaw), firecontrolcompat$pos(pitch), firecontrolcompat$pos(seat),
                    direction == null ? "none"
                            : String.format(java.util.Locale.ROOT, "%.3f,%.3f,%.3f",
                                    direction.x, direction.y, direction.z),
                    self.getHeadAimStatusMessage().getString());
            // 一句话判决：到底缺哪个条件（服务端侧），与客户端那条 headaim 行配对看。
            boolean hasDirection = direction != null && direction.lengthSqr() > 1.0E-8D;
            com.qkdream.firecontrolcompat.HeadAimSelfCheck.logServerVerdict(
                    self.isHeadAimEnabled(), Boolean.TRUE.equals(cir.getReturnValue()),
                    yaw != null, pitch != null, self.hasRemoteWeaponStations(), hasDirection,
                    self.getHeadAimStatusMessage().getString());
        } catch (Throwable ignored) {
            // 探针永不参与判定
        }
    }

    private static String firecontrolcompat$pos(BindingRef ref) {
        return ref == null || ref.pos() == null ? "missing" : String.valueOf(ref.pos());
    }
}

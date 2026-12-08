package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.client.ClientTelevisionGuidanceState;
import com.qkdream.firecontrolcompat.FireControlCompat;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 电视制导视角把相机<b>沿弹体前向挪一点</b>，别让尾焰/尾烟挡住画面下半。
 *
 * <h2>为什么在这里</h2>
 *
 * <p>电视视角的相机是火控学自己按制导方向重建的（它的 {@code CameraMixin} 把相机挂到弹上），
 * 我们不去改它的算法，只在它算完之后（{@code Camera#setup} 的 TAIL）把最终的相机位置沿<b>当前视线
 * 方向</b>再推 {@link #TV_CAMERA_FORWARD} 格。这样：</p>
 *
 * <ul>
 *   <li>只在电视会话期间生效（{@link ClientTelevisionGuidanceState#isActive()}，与切换键、HUD 同一个
 *       状态），退出后下一个 tick 就恢复原样 —— 没有累积、没有需要还原的状态；</li>
 *   <li>玩家自己的第一/第三人称相机完全不受影响（那时状态为假）；</li>
 *   <li>不碰相机实体、不碰制导方向，只改最终坐标。</li>
 * </ul>
 *
 * <p>日志：进入电视视角时一行 {@code ir-atgm tv: camera forward=… offset=…}。</p>
 */
@Mixin(Camera.class)
public abstract class TvCameraForwardMixin {

    /** 相机沿视线前移的距离，格。 */
    private static final double TV_CAMERA_FORWARD = 3.0D;

    /** {@code Camera#setPosition(Vec3)} 是 protected，只能以 shadow 方式调用。 */
    @Shadow
    protected abstract void setPosition(Vec3 pos);

    @Inject(method = "setup", at = @At("TAIL"), require = 0)
    private void firecontrolcompat$pushTvCamera(BlockGetter area, Entity entity, boolean detached,
            boolean thirdPersonReverse, float partialTick, CallbackInfo ci) {
        try {
            if (!ClientTelevisionGuidanceState.isActive()) {
                // 不是电视会话：一个像素都不动。
                lastLoggedMissile = -1;
                return;
            }
            Camera camera = (Camera) (Object) this;
            Vector3f look = camera.getLookVector();
            if (look == null) {
                return;
            }
            Vec3 forward = new Vec3(look.x(), look.y(), look.z());
            if (forward.lengthSqr() < 1.0E-6D) {
                return;
            }
            Vec3 offset = forward.normalize().scale(TV_CAMERA_FORWARD);
            Vec3 base = camera.getPosition();
            setPosition(new Vec3(base.x + offset.x, base.y + offset.y, base.z + offset.z));
            reportOnce(entity, offset);
        } catch (Throwable ignored) {
            // 挪相机失败就用原视角，绝不能因为这一下让画面崩
        }
    }

    /** 上一次报过的那发弹（按实体 id），同一发只报一行。 */
    private static int lastLoggedMissile = -1;

    private static void reportOnce(Entity entity, Vec3 offset) {
        try {
            int id = entity == null ? -1 : entity.getId();
            if (id == lastLoggedMissile) {
                return;
            }
            lastLoggedMissile = id;
            FireControlCompat.LOGGER.info(
                    "ir-atgm tv: camera forward={} offset={} entity={}",
                    TV_CAMERA_FORWARD,
                    String.format(java.util.Locale.ROOT, "%.2f,%.2f,%.2f",
                            offset.x, offset.y, offset.z),
                    id);
        } catch (Throwable ignored) {
            // 一行诊断不值得打断一帧
        }
    }
}

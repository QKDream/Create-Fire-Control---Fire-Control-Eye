package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.content.controller.BindingRef;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.RocketArtilleryTable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 让远火 / 中型火箭炮在"火炮底座"这一路里算作<b>已激活</b>。
 *
 * <h2>上游的两个闸门（javap 1.0.3 定位）</h2>
 *
 * <ul>
 *   <li>{@code CannonMountCompat.isCannonMount(BlockEntity)} —— 这个方块实体算不算火炮底座；</li>
 *   <li>{@code CannonMountCompat.hasAssembledCannon(Level, BindingRef)} —— 这门底座<b>是否真的
 *       装好了一门炮</b>（"已激活"）。</li>
 * </ul>
 *
 * <p>它们被 {@code ServerAimSessionHandler}（服务端瞄准会话 → 下发 {@code AimSessionPayload}）、
 * {@code StabilizerControllerBlockEntity}、{@code ControllerTracker}、{@code FiniteAimTarget}
 * 使用。火箭炮没有"组装好的炮管"，所以第二个闸门恒为 false —— 于是它不出现在瞄准会话里。</p>
 *
 * <p>两条注入都只对本模组认的火箭炮底座（远火/中型，只认"头"）把返回值抬成 {@code true}；
 * 其余方块一律原样返回，真火炮的判定一个字都没动。</p>
 *
 * <h2>2026-11 更正：三个 getter 不再造假值</h2>
 *
 * <p>上一版还在 {@code getMountedCannonEntityId / getMountedCannonEntityUuid /
 * getMountedCannonSubLevelId} 上返回"按坐标算出的假值"（负数 id + name-based uuid），
 * 理由是"上游拿这个 id 去 getEntity() 查不到就静默失败"。<b>这个理由是错的</b>，证据：</p>
 *
 * <ul>
 *   <li>把 177 个 jar 全扫一遍，引用这三个 getter 的类<b>只有</b>
 *       {@code com.hooya.stabilizedturret.network.ServerAimSessionHandler}；</li>
 *   <li>而它的字节码里那三个 {@code invokestatic} 的返回值只作为
 *       {@code AimSessionPayload} 构造参数落进 {@code cannonEntityId / cannonEntityUuid /
 *       cannonSubLevelId} 三个字段；</li>
 *   <li>这三个字段名在<b>整个上游 jar 里没有第二个出现处</b>（客户端只读 {@code cannonMountPos}），
 *       也就是<b>没有读取方</b>，更没有任何 {@code getEntity(id)}。</li>
 * </ul>
 *
 * <p>假值既救不了头瞄，又会让"这门底座真的指向一个实体"变成一句假话。所以这三个注入<b>整块删除</b>，
 * 让上游照它自己的口径返回 -1 / null（"解析不到"就是空）。头瞄真正的闸门见
 * {@link RocketHeadAimProbeMixin}：它一次一台控制器，把 YAW/PITCH/SEAT/measured-aim-direction
 * 全打出来。</p>
 */
@Mixin(targets = "com.hooya.stabilizedturret.content.controller.CannonMountCompat")
public abstract class CannonMountRocketMixin {

    private static boolean firecontrolcompat$logged;

    @Inject(method = "isCannonMount", at = @At("RETURN"), cancellable = true, require = 0)
    private static void firecontrolcompat$rocketIsCannonMount(
            BlockEntity blockEntity, CallbackInfoReturnable<Boolean> cir) {
        // 总开关关着 ⇒ 不改返回值，火控学按自己口径认为"这不是火炮底座"
        if (!com.qkdream.firecontrolcompat.RocketMounts.enabled()) {
            return;
        }
        if (Boolean.TRUE.equals(cir.getReturnValue())) {
            return;
        }
        try {
            if (blockEntity != null
                    && RocketArtilleryTable.forMount(blockEntity.getLevel(), blockEntity.getBlockPos()) != null) {
                cir.setReturnValue(Boolean.TRUE);
                firecontrolcompat$log("isCannonMount", blockEntity.getLevel(), blockEntity.getBlockPos());
            }
        } catch (Throwable ignored) {
            // 拿不准就当不是：保持上游答案
        }
    }

    @Inject(method = "hasAssembledCannon", at = @At("RETURN"), cancellable = true, require = 0)
    private static void firecontrolcompat$rocketHasAssembledCannon(
            Level level, BindingRef ref, CallbackInfoReturnable<Boolean> cir) {
        // 总开关关着 ⇒ 不改返回值（"火箭炮没有组装好的炮管"就是上游的原始答案）
        if (!com.qkdream.firecontrolcompat.RocketMounts.enabled()) {
            return;
        }
        if (Boolean.TRUE.equals(cir.getReturnValue())) {
            return;
        }
        try {
            BlockPos pos = ref == null ? null : ref.pos();
            if (pos != null && RocketArtilleryTable.forMount(level, pos) != null) {
                cir.setReturnValue(Boolean.TRUE);
                firecontrolcompat$log("hasAssembledCannon", level, pos);
            }
        } catch (Throwable ignored) {
            // 同上
        }
    }

    private static void firecontrolcompat$log(String which, Level level, BlockPos pos) {
        if (firecontrolcompat$logged) {
            return;
        }
        firecontrolcompat$logged = true;
        try {
            FireControlCompat.LOGGER.info(
                    "rocket mount: active=true which={} block={} pos={}",
                    which,
                    level == null || pos == null ? "-"
                            : String.valueOf(BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock())),
                    pos);
        } catch (Throwable ignored) {
            // 诊断行不值得一次崩溃
        }
    }
}

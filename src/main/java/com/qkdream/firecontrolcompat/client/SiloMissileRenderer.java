package com.qkdream.firecontrolcompat.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.SiloLaunch;
import com.qkdream.firecontrolcompat.SiloLaunchable;
import com.qkdream.firecontrolcompat.SiloVehicles;
import com.qkdream.firecontrolcompat.client.model.SiloMissileAnimatable;
import com.qkdream.firecontrolcompat.client.model.SiloMissileModel;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import software.bernie.geckolib.renderer.GeoObjectRenderer;

/**
 * 垂直发射器（silo）里"看得见里面那发弹"的绘制器 —— <b>在原渲染器之后追加</b>，不注册、不替换。
 *
 * <h2>2026-11 第八轮：三处修正</h2>
 *
 * <ol>
 *   <li><b>只对 silo 打日志</b>：上一版对所有方块实体都走一遍，日志上限 64 条被
 *       {@code rope_connector}/{@code fluid_hatch} 这类方块吃光，真正的 silo 一条都没打出来。
 *       现在非 silo <b>直接返回、一个字节都不写</b>，并且不再有"最多 64 条"的上限。</li>
 *   <li><b>认弹方式改了</b>：以前扫容器找物品，而面包学的 silo 把重弹记在 persistent data 的
 *       {@code fcheavy} double 上（槽里通常是空的）⇒ 永远认不到。现在交给
 *       {@link SiloVehicles#forBlockEntity} 按"每种弹药自己的表示法"判断。</li>
 *   <li><b>模型按注册项取</b>：geo/贴图/缩放都来自 {@link SiloLaunchable}，所以后续新增弹种以后
 *       注册一行就有自己的模型，这个渲染器不用改。</li>
 * </ol>
 */
public final class SiloMissileRenderer {

    /** silo head 的方块 id —— 只有它才绘制。 */
    private static final net.minecraft.resources.ResourceLocation SILO_BLOCK =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                    "mianbaos_modernwarfare", "groundmissilelauncherhead");

    /** silo tail 的方块 id —— 只用来打一行"我没画"，<b>绝不</b>复用去绘制。 */
    private static final net.minecraft.resources.ResourceLocation SILO_TAIL_BLOCK =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                    "mianbaos_modernwarfare", "groundmissilelaunchertail");

    /** 每个模型一个 GeoObjectRenderer（baked model 缓存在实例上）。 */
    private static final Map<String, GeoObjectRenderer<SiloMissileAnimatable>> RENDERERS =
            new ConcurrentHashMap<>();

    /** 已经打过日志的（方块坐标|模型）。 */
    private static final Set<String> LOGGED = ConcurrentHashMap.newKeySet();

    private SiloMissileRenderer() {
    }

    /**
     * {@code GeoObjectRenderer.preRender} 在 pose 里<b>自己</b>再平移的量（javap 实证：
     * {@code ldc 0.5f / ldc 0.51f / ldc 0.5f / PoseStack.translate(FFF)V}，之后即 {@code return}）。
     *
     * <p>这是"上一版整发弹偏到井外"的根因：我们又在外面加了一次 {@code +0.5}，等于 X/Z 各多走
     * 半格，而且这半格还在这发弹自己的 80°/90° 旋转内侧，被一起拧掉。</p>
     */
    private static final float GEO_OBJECT_X = 0.5F;

    private static final float GEO_OBJECT_Y = 0.51F;

    private static final float GEO_OBJECT_Z = 0.5F;

    /** {@code inside/fit} 的浮点宽容（格）：0.05 = 投影/浮点误差，不是给"偏出去"留余地。 */
    private static final double CONTAIN_TOL = 0.05D;

    /** 在原渲染器画完之后调用：silo 里装了已注册弹药就在柱体中心再叠一发对应模型。 */
    public static void drawAfterOriginal(BlockEntity blockEntity, float partialTick,
                                         PoseStack poseStack, MultiBufferSource bufferSource) {
        try {
            if (blockEntity == null || blockEntity.getLevel() == null || poseStack == null
                    || bufferSource == null) {
                return;
            }
            // ① 只认 silo 的两个方块：其它方块实体一个字节都不写（上一轮日志被吃光的原因）
            String part = firecontrolcompat$siloPart(blockEntity);
            if (part == null) {
                return;
            }
            // ② 只画一份：tail 段虽然也是 EntityBlock、也会被 dispatcher 过一遍，但
            //    <b>绝不在这里画</b> —— 否则 3 段会叠 3 份模型。只留一行"我没画"的判据。
            if (!"head".equals(part)) {
                firecontrolcompat$logSkippedPart(blockEntity);
                return;
            }
            SiloLaunchable vehicle = SiloVehicles.forBlockEntity(blockEntity);
            if (vehicle == null) {
                // ③ 是否认到弹（present）：槽内容 + fcheavy tag 一起打出来
                if (LOGGED.add("probe|" + blockEntity.getBlockPos().asLong())) {
                    FireControlCompat.LOGGER.info(
                            "silo model: probe pos={} tag=fcheavy={} holds=false slots={}",
                            blockEntity.getBlockPos(),
                            String.format(java.util.Locale.ROOT, "%.0f",
                                    SiloLaunch.ammoTag(blockEntity)),
                            SiloLaunch.describeSlots(blockEntity));
                }
                return;
            }
            // ④ 是否进了我们的 hook：每个 silo 每 40 tick 一行（没有 64 条上限）
            long gameTick = firecontrolcompat$gameTime(blockEntity);
            if (gameTick % 40L == 0L) {
                FireControlCompat.LOGGER.info("silo model: hit pos={} block={} geo={} item={}",
                        blockEntity.getBlockPos(), firecontrolcompat$blockId(blockEntity),
                        vehicle.modelGeo(), vehicle.itemId());
            }
            SiloLaunchable.Transform transform = vehicle.transform();
            // ⑤ 多方块实测：head + 2 段 tail = 3 格柱体，head 在顶段（k=2）
            SiloLaunch.Column column = SiloLaunch.column(blockEntity);
            // 柱体中心（BE 局部坐标，单位 = 格）：完全来自现扫的柱体，不写死任何偏移。
            // Y 再减 topInset：3 格长的弹体与 3 格柱体正好齐平顶面会"冒头"，往下沉一点留余量。
            double centreX = 0.5D + (column.found() ? column.dx() : 0.0D);
            double centreY = 0.5D + (column.found() ? column.dy() : 0.0D) - transform.topInset();
            double centreZ = 0.5D + (column.found() ? column.dz() : 0.0D);
            String modelKey = String.valueOf(vehicle.modelGeo());
            GeoObjectRenderer<SiloMissileAnimatable> renderer = RENDERERS.computeIfAbsent(modelKey,
                    key -> new GeoObjectRenderer<>(
                            new SiloMissileModel(vehicle.modelGeo(), vehicle.modelTexture())));
            float scale = transform.scale();
            float yaw = firecontrolcompat$yaw(blockEntity.getBlockState());
            // 与实体渲染器同一套朝向数学（nosePlusZ：YP(-yaw) → XP(pitch)）。
            // 48N6 的弹头在 -Z（用户实测反推：XP(-90) 时尾巴朝上 ⇒ 弹头必在 -Z；
            // 鼻锥 bone frustum_1/frustum_2 也在 z=-17/-23，双向确认）。
            // 所以"弹头朝上"是 XP(+rotX) = XP(+90)：把 (0,0,-1) 抬到 +Y。
            float pitch = transform.rotX();
            int light = firecontrolcompat$light(blockEntity);
            poseStack.pushPose();
            // ① 柱体中心 → ② facing 绕 Y → ③ 竖直（绕 X）→ ④ 缩放
            poseStack.translate(centreX, centreY, centreZ);
            poseStack.mulPose(Axis.YP.rotationDegrees(-yaw));
            poseStack.mulPose(Axis.XP.rotationDegrees(pitch));
            poseStack.scale(scale, scale, scale);
            // ⑤ 抵消 GeoObjectRenderer.preRender 自带的 (0.5, 0.51, 0.5)，再把几何中心搬到原点
            poseStack.translate(-transform.pivotX() - GEO_OBJECT_X,
                    -transform.pivotY() - GEO_OBJECT_Y,
                    -transform.pivotZ() - GEO_OBJECT_Z);
            // 判据：用马上就要生效的矩阵，把模型 8 个角算成世界 AABB（绘制前，只读）
            if (LOGGED.add("draw|" + blockEntity.getBlockPos().asLong() + "|" + modelKey)) {
                firecontrolcompat$logPose(blockEntity, poseStack.last().pose(), transform, column,
                        centreX, centreY, centreZ, yaw, pitch);
            }
            RenderType renderType = RenderType.entityCutoutNoCull(vehicle.modelTexture());
            VertexConsumer consumer = bufferSource.getBuffer(renderType);
            renderer.render(poseStack, SiloMissileAnimatable.INSTANCE, bufferSource, renderType,
                    consumer, light, partialTick);
            poseStack.popPose();
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info(
                    "silo model: chain=original+ours pos={} rendered=false error={}",
                    blockEntity == null ? "none" : blockEntity.getBlockPos(),
                    String.valueOf(failure));
        }
    }

    /**
     * ⑦⑧⑨ 绘制前的判据（每个 silo 只打一次）：用<b>马上要生效的矩阵</b>把模型 8 个角算成世界 AABB。
     *
     * <p>不是估算：{@code matrix} 就是 {@code poseStack.last().pose()}，即
     * {@code T(柱体中心) · YP(-yaw) · XP(+rotX) · S · T(-pivot - geoOffset)}。
     * GeckoLib 的 {@code GeoObjectRenderer.preRender} 还会把顶点再
     * {@code +(0.5, 0.51, 0.5)}，所以喂进去的角点要先补上这个偏移，两边正好抵消。</p>
     *
     * <pre>
     * silo model: orient nose=up noseErrDeg=0.00 vertical=true noseZ=-0 pitch=90.0 rotX=90.0 pos=…
     * silo model: multiblock part=head k=2 columnH=3 offY=-1.00 spanY=[-2.00,1.00] columnY=[-2.00,1.00] fit=true ...
     * silo model: world-aabb min=(x,y,z) max=(x,y,z) columnMin=(x,y,z) columnMax=(x,y,z) inside=true vertical=true ...
     * </pre>
     *
     * <p>三个判据：</p>
     * <ul>
     *   <li>{@code vertical}：弹体轴（模型 Z，正负无关）与世界 +Y 的夹角 {@code axisErrDeg < 1°}；</li>
     *   <li>{@code nose=up}：弹头方向（模型空间 {@code (0,0,noseZ)}）旋转后落在 +Y 一侧、
     *       {@code noseErrDeg ≈ 0}；</li>
     *   <li>{@code inside}/{@code fit}：AABB 落在实测柱体内。</li>
     * </ul>
     */
    private static void firecontrolcompat$logPose(BlockEntity blockEntity,
            org.joml.Matrix4f matrix, SiloLaunchable.Transform transform,
            SiloLaunch.Column column, double centreX, double centreY, double centreZ,
            float yaw, float pitch) {
        try {
            SiloLaunchable.Bounds b = transform.bounds();
            BlockPos pos = blockEntity.getBlockPos();
            double minX = Double.MAX_VALUE;
            double minY = Double.MAX_VALUE;
            double minZ = Double.MAX_VALUE;
            double maxX = -Double.MAX_VALUE;
            double maxY = -Double.MAX_VALUE;
            double maxZ = -Double.MAX_VALUE;
            double[] xs = {b.minX(), b.maxX()};
            double[] ys = {b.minY(), b.maxY()};
            double[] zs = {b.minZ(), b.maxZ()};
            org.joml.Vector3f point = new org.joml.Vector3f();
            for (double x : xs) {
                for (double y : ys) {
                    for (double z : zs) {
                        // 补上 GeckoLib 自己那一次 +(0.5, 0.51, 0.5)，与 pose 里的抵消互为逆
                        point.set((float) (x + GEO_OBJECT_X), (float) (y + GEO_OBJECT_Y),
                                (float) (z + GEO_OBJECT_Z));
                        matrix.transformPosition(point);
                        minX = Math.min(minX, pos.getX() + point.x);
                        minY = Math.min(minY, pos.getY() + point.y);
                        minZ = Math.min(minZ, pos.getZ() + point.z);
                        maxX = Math.max(maxX, pos.getX() + point.x);
                        maxY = Math.max(maxY, pos.getY() + point.y);
                        maxZ = Math.max(maxZ, pos.getZ() + point.z);
                    }
                }
            }
            // 柱体（世界坐标）：横截面就是本格 1×1，竖向 = 实测柱体
            double colMinX = pos.getX();
            double colMaxX = pos.getX() + 1.0D;
            double colMinZ = pos.getZ();
            double colMaxZ = pos.getZ() + 1.0D;
            double colMinY = pos.getY() + column.minY();
            double colMaxY = pos.getY() + column.maxY();
            // 弹体轴（模型 +Z，符号无关）旋转后与世界 +Y 的夹角 —— 只判"竖不竖"
            org.joml.Vector3f axis = new org.joml.Vector3f(0.0F, 0.0F, 1.0F);
            matrix.transformDirection(axis);
            double axisLength = Math.sqrt(axis.x * axis.x + axis.y * axis.y + axis.z * axis.z);
            double cos = axisLength < 1.0E-9D ? 0.0D
                    : Math.min(1.0D, Math.abs(axis.y) / axisLength);
            double axisErrDeg = Math.toDegrees(Math.acos(cos));
            boolean vertical = axisErrDeg < 1.0D;
            // 弹头方向（模型空间 (0,0,noseZ)）旋转后落在世界哪边 —— 判"头朝上还是尾巴朝上"。
            // 48N6 的 noseZ = -1；这一行的存在就是为了不用肉眼看图。
            org.joml.Vector3f nose = new org.joml.Vector3f(0.0F, 0.0F, (float) transform.noseZ());
            matrix.transformDirection(nose);
            double noseLength = Math.sqrt(nose.x * nose.x + nose.y * nose.y + nose.z * nose.z);
            double noseCos = noseLength < 1.0E-9D ? 0.0D
                    : Math.max(-1.0D, Math.min(1.0D, nose.y / noseLength));
            double noseErrDeg = Math.toDegrees(Math.acos(noseCos));
            boolean noseUp = noseCos > 0.0D;
            boolean inside = minX >= colMinX - CONTAIN_TOL && maxX <= colMaxX + CONTAIN_TOL
                    && minZ >= colMinZ - CONTAIN_TOL && maxZ <= colMaxZ + CONTAIN_TOL
                    && minY >= colMinY - CONTAIN_TOL && maxY <= colMaxY + CONTAIN_TOL;
            boolean fit = minY >= colMinY - CONTAIN_TOL && maxY <= colMaxY + CONTAIN_TOL;
            // ⑩ 顶部判据：用户报"略微冒头"。topOver = AABB 顶面 - 柱体顶面（>0 就是冒出去）。
            // rawTopOver 是"没下沉时"的值（下沉是整体平移，所以直接加回来即可）。
            double topOver = maxY - colMaxY;
            double bottomOver = colMinY - minY;
            double inset = transform.topInset();
            FireControlCompat.LOGGER.info(
                    "silo model: fit-check topOver={} bottomOver={} inset={} rawTopOver={}"
                            + " ok={} aabbTop={} columnTop={} pos={}",
                    firecontrolcompat$f("%.3f", topOver),
                    firecontrolcompat$f("%.3f", bottomOver),
                    firecontrolcompat$f("%.3f", inset),
                    firecontrolcompat$f("%.3f", topOver + inset),
                    topOver <= 0.0D,
                    firecontrolcompat$f("%.3f", maxY),
                    firecontrolcompat$f("%.3f", colMaxY), pos);
            FireControlCompat.LOGGER.info(
                    "silo model: orient nose={} noseErrDeg={} vertical={} noseZ={}"
                            + " pitch={} rotX={} pos={}",
                    noseUp ? "up" : "down", firecontrolcompat$f("%.2f", noseErrDeg), vertical,
                    firecontrolcompat$f("%.0f", transform.noseZ()),
                    firecontrolcompat$f("%.1f", pitch),
                    firecontrolcompat$f("%.1f", transform.rotX()), pos);
            FireControlCompat.LOGGER.info(
                    "silo model: world-aabb min=({},{},{}) max=({},{},{}) columnMin=({},{},{})"
                            + " columnMax=({},{},{}) inside={} vertical={} axisErrDeg={}"
                            + " yaw={} pitch={} rotX={} scale={} pos={}",
                    firecontrolcompat$f("%.3f", minX),
                    firecontrolcompat$f("%.3f", minY),
                    firecontrolcompat$f("%.3f", minZ),
                    firecontrolcompat$f("%.3f", maxX),
                    firecontrolcompat$f("%.3f", maxY),
                    firecontrolcompat$f("%.3f", maxZ),
                    firecontrolcompat$f("%.3f", colMinX),
                    firecontrolcompat$f("%.3f", colMinY),
                    firecontrolcompat$f("%.3f", colMinZ),
                    firecontrolcompat$f("%.3f", colMaxX),
                    firecontrolcompat$f("%.3f", colMaxY),
                    firecontrolcompat$f("%.3f", colMaxZ),
                    inside, vertical, firecontrolcompat$f("%.2f", axisErrDeg),
                    firecontrolcompat$f("%.1f", yaw), firecontrolcompat$f("%.1f", pitch),
                    firecontrolcompat$f("%.1f", transform.rotX()),
                    firecontrolcompat$f("%.2f", transform.scale()), pos);
            FireControlCompat.LOGGER.info(
                    "silo model: multiblock part={} k={} columnH={} offY={} spanY=[{},{}]"
                            + " columnY=[{},{}] fit={} auto=false vertical={} rotX={} scale={}"
                            + " len={} centre=({},{},{}) pos={}",
                    column.part(), column.k(), column.height(),
                    firecontrolcompat$f("%.2f", column.dy()),
                    firecontrolcompat$f("%.2f", minY - pos.getY()),
                    firecontrolcompat$f("%.2f", maxY - pos.getY()),
                    firecontrolcompat$f("%.2f", column.minY()),
                    firecontrolcompat$f("%.2f", column.maxY()),
                    fit, vertical,
                    firecontrolcompat$f("%.1f", transform.rotX()),
                    firecontrolcompat$f("%.2f", transform.scale()),
                    firecontrolcompat$f("%.3f", transform.modelLength() * transform.scale()),
                    firecontrolcompat$f("%.2f", centreX),
                    firecontrolcompat$f("%.2f", centreY),
                    firecontrolcompat$f("%.2f", centreZ), pos);
        } catch (Throwable ignored) {
            // 诊断行不值得一次崩溃
        }
    }

    /**
     * tail 段的一行判据（每个坐标只打一次）：证明"整根柱体只画一份"。
     *
     * <pre>silo model: multiblock part=tail k=1 columnH=3 offY=0.00 spanY=[0.00,0.00] columnY=[-1.00,2.00] fit=false drawn=false</pre>
     */
    private static void firecontrolcompat$logSkippedPart(BlockEntity blockEntity) {
        try {
            if (!LOGGED.add("tail|" + blockEntity.getBlockPos().asLong())) {
                return;
            }
            SiloLaunch.Column column = SiloLaunch.column(blockEntity);
            FireControlCompat.LOGGER.info(
                    "silo model: multiblock part=tail k={} columnH={} offY={} spanY=[0.00,0.00]"
                            + " columnY=[{},{}] fit=false drawn=false reason=head-only pos={}",
                    column.k(), column.height(),
                    firecontrolcompat$f("%.2f", column.offY()),
                    firecontrolcompat$f("%.2f", column.minY()),
                    firecontrolcompat$f("%.2f", column.maxY()),
                    blockEntity.getBlockPos());
        } catch (Throwable ignored) {
            // 诊断行不值得一次崩溃
        }
    }

    /** 只有面包学的 silo 两个方块参与本渲染器；返回 {@code head} / {@code tail} / {@code null}。 */
    private static String firecontrolcompat$siloPart(BlockEntity blockEntity) {
        try {
            net.minecraft.resources.ResourceLocation id =
                    BuiltInRegistries.BLOCK.getKey(blockEntity.getBlockState().getBlock());
            if (SILO_BLOCK.equals(id)) {
                return "head";
            }
            if (SILO_TAIL_BLOCK.equals(id)) {
                return "tail";
            }
        } catch (Throwable ignored) {
            // 读不到 id 就不认
        }
        return null;
    }

    /** 日志里的数字一律用这个（{@code Locale.ROOT}，避免某些区域设置把小数点写成逗号）。 */
    private static String firecontrolcompat$f(String format, double value) {
        return String.format(java.util.Locale.ROOT, format, value);
    }

    private static long firecontrolcompat$gameTime(BlockEntity blockEntity) {
        try {
            return blockEntity.getLevel().getGameTime();
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static int firecontrolcompat$light(BlockEntity blockEntity) {
        try {
            return LevelRenderer.getLightColor(blockEntity.getLevel(), blockEntity.getBlockPos());
        } catch (Throwable ignored) {
            return LightTexture.FULL_BRIGHT;
        }
    }

    private static float firecontrolcompat$yaw(BlockState state) {
        try {
            Property<?> property = state.getBlock().getStateDefinition().getProperty("facing");
            if (property instanceof DirectionProperty directionProperty) {
                Direction facing = state.getValue(directionProperty);
                return switch (facing) {
                    case EAST -> 90.0F;
                    case SOUTH -> 180.0F;
                    case WEST -> 270.0F;
                    default -> 0.0F;
                };
            }
        } catch (Throwable ignored) {
            // 读不到就按 0
        }
        return 0.0F;
    }

    private static String firecontrolcompat$blockId(BlockEntity blockEntity) {
        try {
            return String.valueOf(BuiltInRegistries.BLOCK.getKey(
                    blockEntity.getBlockState().getBlock()));
        } catch (Throwable ignored) {
            return "-";
        }
    }
}

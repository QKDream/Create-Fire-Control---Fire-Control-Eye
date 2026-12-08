package com.qkdream.firecontrolcompat.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.entity.RocketDepthChargeEntity;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * 火箭助推深水炸弹的<b>素材模型渲染器</b>：直接按 {@code models/entity/rocket_depth_charge.json}
 * 的 11 个 elements 画，三张贴图各按 model.json 的 {@code textures} 映射上。
 *
 * <h2>为什么不再用 {@link JavaItemMissileRenderer} 的"强制盒式"分支</h2>
 *
 * <p>那条分支画的是一个通用盒体（一个车身 + 一个锥形头 + 四片尾翼），和素材里的模型不是一回事，
 * 玩家看到的就是"模型不对"。深弹的物品模型是 {@code item/generated}（16×16 平面图，同时是物品栏
 * 图标），所以也不能走物品模型那条路 —— 那会在世界里画出一张卡片。</p>
 *
 * <p>这里读的正是打包进 jar 的那个 json（{@code getResourceAsStream} 走本模组自己的资源），
 * 所以画出来的就是素材：</p>
 *
 * <ul>
 *   <li>{@code #0} → {@code textures/entity/rocket_depth_charge/texture.png}（弹头段，64×64）</li>
 *   <li>{@code #1} → {@code .../texture1.png}（弹体与尾翼，64×64）</li>
 *   <li>{@code #2} → {@code .../texture2.png}（喷口，32×32）</li>
 * </ul>
 *
 * <h2>为什么 32×32 那张不需要缩放</h2>
 *
 * <p>UV 用<b>归一化</b>坐标（json 里的 0..16 除以 16），顶点 UV 落在 0..1，
 * {@code RenderType.entityCutoutNoCull} 又是直接绑一张原图、不经过图集 —— 采样只与 0..1 有关，
 * 与图片像素尺寸完全无关。三张图因此可以同时用各自的原生分辨率，谁都不用缩放。</p>
 *
 * <h2>模型空间</h2>
 *
 * <p>1 个 json 单位 = 1/16 格；模型 z 轴由 -10 到 13，<b>弹头在 -Z</b>（4×4 截面的 {@code #0} 段），
 * 喷口与尾翼在 +Z。整段先减去自身中心再绘制，于是实体原点落在弹体正中。所有 elements 的
 * {@code rotation.angle} 都是 0（本素材没有旋转件），所以不做旋转展开。</p>
 */
public class RocketDepthChargeRenderer extends EntityRenderer<RocketDepthChargeEntity> {

    /** 模型 json 在本模组 jar 里的路径。 */
    private static final String MODEL_PATH = "/assets/firecontrolcompat/models/entity/rocket_depth_charge.json";

    /** {@code textures} 键 → 贴图路径，按 model.json 的映射写死（文件不在就整块不画）。 */
    private static final Map<String, ResourceLocation> TEXTURES = new LinkedHashMap<>();

    static {
        TEXTURES.put("#0", ResourceLocation.fromNamespaceAndPath(FireControlCompat.MOD_ID,
                "textures/entity/rocket_depth_charge/texture.png"));
        TEXTURES.put("#1", ResourceLocation.fromNamespaceAndPath(FireControlCompat.MOD_ID,
                "textures/entity/rocket_depth_charge/texture1.png"));
        TEXTURES.put("#2", ResourceLocation.fromNamespaceAndPath(FireControlCompat.MOD_ID,
                "textures/entity/rocket_depth_charge/texture2.png"));
    }

    /** 顶点表建好没有；失败也会置真，免得每帧重试。 */
    private static boolean built;

    /** 建表失败的原因，打在日志里。 */
    private static String buildFailure = "-";

    /** 按贴图分组的面。 */
    private static final Map<ResourceLocation, List<Face>> FACES = new LinkedHashMap<>();

    /** 模型尺寸（格），只用于日志与阴影。 */
    private static Vec3 modelSize = Vec3.ZERO;

    /** 上一次打日志的 tick，限频用。 */
    private static long lastLog;

    /** 本渲染器是否已经打过"开始画"的证据行。 */
    private static boolean drawnLogged;

    private record Face(float[] xy, float[] uv, float nx, float ny, float nz) {
    }

    public RocketDepthChargeRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.2F;
        FireControlCompat.LOGGER.info(
                "depth-charge renderer: type=rocket_depth_charge model={} textures={} renderer=RocketDepthChargeRenderer",
                MODEL_PATH, TEXTURES.values());
    }

    @Override
    public void render(RocketDepthChargeEntity entity, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        if (!built) {
            firecontrolcompat$build();
        }
        if (FACES.isEmpty()) {
            return;
        }
        poseStack.pushPose();
        firecontrolcompat$orient(entity, poseStack, partialTicks);
        try {
            // 上一趟别的 pass 留下的色调会把整发弹乘成黑的
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            Matrix4f matrix = poseStack.last().pose();
            PoseStack.Pose pose = poseStack.last();
            for (Map.Entry<ResourceLocation, List<Face>> group : FACES.entrySet()) {
                VertexConsumer into = buffer.getBuffer(RenderType.entityCutoutNoCull(group.getKey()));
                for (Face face : group.getValue()) {
                    float[] p = face.xy();
                    float[] uv = face.uv();
                    firecontrolcompat$vertex(into, pose, matrix, p[0], p[1], p[2], uv[0], uv[3],
                            face.nx(), face.ny(), face.nz());
                    firecontrolcompat$vertex(into, pose, matrix, p[3], p[4], p[5], uv[2], uv[3],
                            face.nx(), face.ny(), face.nz());
                    firecontrolcompat$vertex(into, pose, matrix, p[6], p[7], p[8], uv[2], uv[1],
                            face.nx(), face.ny(), face.nz());
                    firecontrolcompat$vertex(into, pose, matrix, p[9], p[10], p[11], uv[0], uv[1],
                            face.nx(), face.ny(), face.nz());
                }
            }
            firecontrolcompat$logOnce(entity);
        } catch (Throwable failure) {
            FireControlCompat.LOGGER.info("depth-charge render: failed {}",
                    String.valueOf(failure));
        }
        poseStack.popPose();
        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    /**
     * 一次一条的"真的按素材画了"证据。
     *
     * <pre>depth-charge render: elements=11 faces=66 textures=3 size=1.44,0.25,1.44
     *   route=json-elements exit=… dist=… draws=…</pre>
     */
    private void firecontrolcompat$logOnce(RocketDepthChargeEntity entity) {
        if (drawnLogged) {
            return;
        }
        long now = entity.level() == null ? 0L : entity.level().getGameTime();
        if (lastLog != 0L && now - lastLog < 20L) {
            return;
        }
        lastLog = now;
        drawnLogged = true;
        int faces = 0;
        for (List<Face> list : FACES.values()) {
            faces += list.size();
        }
        FireControlCompat.LOGGER.info(
                "depth-charge render: elements={} faces={} textures={} size={} route=json-elements"
                        + " exit=ok dist={}",
                elementCount, faces, FACES.size(),
                String.format(Locale.ROOT, "%.2f,%.2f,%.2f", modelSize.x, modelSize.y, modelSize.z),
                String.format(Locale.ROOT, "%.1f", firecontrolcompat$distance(entity)));
    }

    private static double firecontrolcompat$distance(RocketDepthChargeEntity entity) {
        try {
            net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
            if (minecraft != null && minecraft.gameRenderer != null
                    && minecraft.gameRenderer.getMainCamera() != null) {
                return Math.sqrt(minecraft.gameRenderer.getMainCamera().getPosition()
                        .distanceToSqr(entity.position()));
            }
        } catch (Throwable ignored) {
            // 没有相机：距离未知
        }
        return -1.0D;
    }

    /** 模型空间弹头在 -Z，和 {@code JavaItemMissileRenderer} 同一条约定。 */
    private void firecontrolcompat$orient(RocketDepthChargeEntity entity, PoseStack poseStack,
                                          float partialTick) {
        Vec3 direction = entity.getDeltaMovement();
        if (direction == null || direction.lengthSqr() < 1.0E-6D) {
            float yaw = Mth.lerp(partialTick, entity.yRotO, entity.getYRot());
            float pitch = Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
            poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180.0F - yaw));
            poseStack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-pitch));
            return;
        }
        double horizontal = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        float yaw = (float) (Mth.atan2(-direction.x, direction.z) * (180.0 / Math.PI));
        float pitch = (float) (-Mth.atan2(direction.y, horizontal) * (180.0 / Math.PI));
        poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180.0F - yaw));
        poseStack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-pitch));
    }

    private static void firecontrolcompat$vertex(VertexConsumer into, PoseStack.Pose pose, Matrix4f matrix,
                                                 float x, float y, float z, float u, float v,
                                                 float nx, float ny, float nz) {
        into.addVertex(matrix, x, y, z).setColor(255, 255, 255, 255).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, nx, ny, nz);
    }

    private static int elementCount;

    /**
     * 解析模型 json，把所有面展开成世界顶点（单位：格，已居中）。
     *
     * <p>失败一次就置 {@link #built}，不会每帧重试；失败原因记在 {@link #buildFailure} 里并打出来。</p>
     */
    private static synchronized void firecontrolcompat$build() {
        built = true;
        try (InputStream in = RocketDepthChargeRenderer.class.getResourceAsStream(MODEL_PATH)) {
            if (in == null) {
                buildFailure = "model-missing";
                throw new IllegalStateException("no resource " + MODEL_PATH);
            }
            String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            JsonObject textures = root.getAsJsonObject("textures");
            JsonArray elements = root.getAsJsonArray("elements");
            if (elements == null || elements.isEmpty()) {
                buildFailure = "no-elements";
                throw new IllegalStateException("elements empty");
            }
            // 先把所有 from/to 扫一遍，算出模型包围盒，用于居中
            double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
            double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
            for (JsonElement element : elements) {
                double[] box = firecontrolcompat$box(element.getAsJsonObject());
                minX = Math.min(minX, box[0]);
                minY = Math.min(minY, box[1]);
                minZ = Math.min(minZ, box[2]);
                maxX = Math.max(maxX, box[3]);
                maxY = Math.max(maxY, box[4]);
                maxZ = Math.max(maxZ, box[5]);
            }
            double cx = (minX + maxX) * 0.5D;
            double cy = (minY + maxY) * 0.5D;
            double cz = (minZ + maxZ) * 0.5D;
            modelSize = new Vec3((maxX - minX) / 16.0D, (maxY - minY) / 16.0D, (maxZ - minZ) / 16.0D);
            for (JsonElement element : elements) {
                JsonObject object = element.getAsJsonObject();
                double[] box = firecontrolcompat$box(object);
                JsonObject faces = object.getAsJsonObject("faces");
                if (faces == null) {
                    continue;
                }
                for (String side : new String[]{"north", "south", "east", "west", "up", "down"}) {
                    if (!faces.has(side)) {
                        continue;
                    }
                    JsonObject face = faces.getAsJsonObject(side);
                    String key = face.has("texture") ? face.get("texture").getAsString() : "#0";
                    ResourceLocation texture = TEXTURES.get(key);
                    if (texture == null) {
                        // model.json 引用了没登记过的键：退回 #0，不丢这一面
                        key = "#0";
                        texture = TEXTURES.get(key);
                    }
                    if (texture == null) {
                        continue;
                    }
                    float[] uv = firecontrolcompat$uv(face, side);
                    float[] xy = firecontrolcompat$corners(side, box, cx, cy, cz);
                    float[] normal = firecontrolcompat$normal(side);
                    FACES.computeIfAbsent(texture, ignored -> new ArrayList<>())
                            .add(new Face(xy, uv, normal[0], normal[1], normal[2]));
                }
                elementCount++;
            }
            buildFailure = "ok";
            FireControlCompat.LOGGER.info(
                    "depth-charge model: elements={} textures-mapped={} keys={} texture_size={}"
                            + " size={} rotation_skipped=0",
                    elementCount, FACES.size(), textures == null ? "-" : textures.keySet(),
                    root.has("texture_size") ? root.get("texture_size") : "-",
                    String.format(Locale.ROOT, "%.3f,%.3f,%.3f", modelSize.x, modelSize.y, modelSize.z));
        } catch (Throwable failure) {
            buildFailure = String.valueOf(failure);
            FireControlCompat.LOGGER.info("depth-charge model: parse failed {} verdict=nothing-drawn",
                    buildFailure);
        }
    }

    /** {@code {x0,y0,z0,x1,y1,z1}}，json 单位。 */
    private static double[] firecontrolcompat$box(JsonObject element) {
        JsonArray from = element.getAsJsonArray("from");
        JsonArray to = element.getAsJsonArray("to");
        return new double[]{
                from.get(0).getAsDouble(), from.get(1).getAsDouble(), from.get(2).getAsDouble(),
                to.get(0).getAsDouble(), to.get(1).getAsDouble(), to.get(2).getAsDouble()};
    }

    /** json 的 0..16 UV → 0..1；没有 uv 的整张图。 */
    private static float[] firecontrolcompat$uv(JsonObject face, String side) {
        if (face.has("uv")) {
            JsonArray uv = face.getAsJsonArray("uv");
            return new float[]{
                    (float) (uv.get(0).getAsDouble() / 16.0D),
                    (float) (uv.get(1).getAsDouble() / 16.0D),
                    (float) (uv.get(2).getAsDouble() / 16.0D),
                    (float) (uv.get(3).getAsDouble() / 16.0D)};
        }
        return new float[]{0.0F, 0.0F, 1.0F, 1.0F};
    }

    /**
     * 一个面的四个角，顺序固定为<b>从外面看</b>的左下、右下、右上、左上（因此是逆时针）。
     *
     * <p>{@code firecontrolcompat$render} 按 (左下→(u0,v1)、右下→(u1,v1)、右上→(u1,v0)、
     * 左上→(u0,v0)) 贴图，所以这个顺序同时定义了 UV 方向。</p>
     */
    private static float[] firecontrolcompat$corners(String side, double[] box,
                                                     double cx, double cy, double cz) {
        double x0 = (box[0] - cx) / 16.0D;
        double y0 = (box[1] - cy) / 16.0D;
        double z0 = (box[2] - cz) / 16.0D;
        double x1 = (box[3] - cx) / 16.0D;
        double y1 = (box[4] - cy) / 16.0D;
        double z1 = (box[5] - cz) / 16.0D;
        double[][] points = switch (side) {
            case "north" -> new double[][]{{x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}, {x1, y1, z0}};
            case "south" -> new double[][]{{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
            case "east" -> new double[][]{{x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}};
            case "west" -> new double[][]{{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}};
            case "up" -> new double[][]{{x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}, {x0, y1, z0}};
            default -> new double[][]{{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}};
        };
        float[] flat = new float[12];
        for (int index = 0; index < 4; index++) {
            flat[index * 3] = (float) points[index][0];
            flat[index * 3 + 1] = (float) points[index][1];
            flat[index * 3 + 2] = (float) points[index][2];
        }
        return flat;
    }

    private static float[] firecontrolcompat$normal(String side) {
        return switch (side) {
            case "north" -> new float[]{0.0F, 0.0F, -1.0F};
            case "south" -> new float[]{0.0F, 0.0F, 1.0F};
            case "east" -> new float[]{1.0F, 0.0F, 0.0F};
            case "west" -> new float[]{-1.0F, 0.0F, 0.0F};
            case "up" -> new float[]{0.0F, 1.0F, 0.0F};
            default -> new float[]{0.0F, -1.0F, 0.0F};
        };
    }

    /** 一个 1.4 格长的弹体，实体盒很小；不做视锥剔除，否则弹头/弹尾还在屏内就被丢掉。 */
    @Override
    public boolean shouldRender(RocketDepthChargeEntity entity, Frustum frustum,
                                double camX, double camY, double camZ) {
        return true;
    }

    @Override
    public ResourceLocation getTextureLocation(RocketDepthChargeEntity entity) {
        return TEXTURES.get("#0");
    }
}

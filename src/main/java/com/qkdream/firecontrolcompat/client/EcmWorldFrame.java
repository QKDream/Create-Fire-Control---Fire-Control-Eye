package com.qkdream.firecontrolcompat.client;

import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.PerfProbe;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * 机载雷达 ECM 模式的框：套在<b>世界里的雷达结构</b>上，<b>固定大小</b>，不随距离缩放。
 *
 * <h2>为什么是世界空间</h2>
 *
 * <p>上一版把绿框画在 TWS 面板的接触网格里（{@code EcmHudRenderer} 的 2D 那一套），玩家看到
 * 的是"雷达屏上有个绿框"，而他要的是"世界里那部照我的雷达被圈出来了" —— 和火控学的锁定框同一种
 * 表达。所以框跟着场景走：视角一转框跟着目标转，目标出画框跟着消失。</p>
 *
 * <h2>为什么固定大小</h2>
 *
 * <p>玩家原话：「ECM 框大小不要变，就画成大小不变的方框就行」。所以不再按投影出来的包围盒算宽高
 * （那会"近处一个大框、3000 格一个小点"），而是<b>恒定的 36×36 像素</b>：中心仍然钉在源的结构
 * 上，尺寸不跟距离走。这也顺手省掉了每帧八个角的投影 —— 每源每帧只剩一次投影。</p>
 *
 * <h2>为什么不在 {@code RenderLevelStageEvent} 里画 3D 线框</h2>
 *
 * <p>世界空间的 3D 线框（{@code LevelRenderer.renderLineBox}）在 3200 格上只有亚像素宽，一条线
 * 都看不见；而"锁定框"要的正是远距离也读得出。所以这里是"世界坐标 → 屏幕投影"：用火控学自己的
 * {@code RadarHudRenderer.project}（反射取得，和本模组的 {@code LockFrameHud} 同一个入口），所以
 * 它和包体的锁定框共用一套相机、视场与缩放。视锥裁剪是免费的：{@code project} 对相机背后返回
 * {@code null}，投影完再按屏幕矩形裁一次。遮挡判断按需求是可选项，这里不做。</p>
 *
 * <h2>性能：结构盒不在渲染线程里算</h2>
 *
 * <p>1.80 的 TPS 报告把这里也列进了嫌疑（每帧每源 ±2 格方块并集）。现在方块并集只在
 * <b>客户端 tick</b> 里做，每源每 {@link #RESCAN_TICKS} tick 一次（源换了方块也会立刻重算），
 * 渲染阶段只查一张表、投影一个点。解析本身有 {@code perf: ecm-frame-resolve} 计时行。</p>
 *
 * <p>淡出语义不变，由 {@link EcmState} 记：最后被照之后的 10 tick 满亮，再用 30 tick 线性淡到
 * 透明，40 tick 一律清掉。</p>
 */
@EventBusSubscriber(modid = FireControlCompat.MOD_ID, value = Dist.CLIENT)
public final class EcmWorldFrame {

    /**
     * 框的<b>整边像素</b>，与火控学自己画接触框用的那张贴图同源。
     *
     * <p>javap {@code TargetLockFrame.renderRadarContact(GuiGraphics,int x,int y,int guiHeight,int
     * colour)} 的字节码是：{@code translate(x,y)} → {@code scale(guiHeight/1440)} →
     * {@code blit(radar_contact, -38, -38, 76, 76, …)}。所以包体在屏幕上画的框边长就是</p>
     *
     * <pre>76 * guiHeight / 1440  （像素，1440 高时 76 px，中心在 (x,y)）</pre>
     *
     * <p>这里用的就是同一个 76 与同一个 {@code guiHeight/1440}：<b>不是</b>另一条式子，而是同一次
     * 换算的整数版；{@code esm-debug:} 那行会把两边各自的像素数打出来对照。
     * （{@code TargetLockFrame.halfSide} 里的 72 是<b>锁定框贴图</b>的尺寸，不是接触框那张 76 的
     * 贴图 —— 上一轮换成 72 就是差了这 4 px，玩家说的"还是有问题"很可能正是它。）</p>
     *
     * <p>不乘任何距离/透视因子：这是屏幕空间里轴对齐的正方形，只随 GUI 高度变化。</p>
     */
    private static int frameSize(int guiHeight) {
        return Math.max(2, Math.round(76.0F * guiHeight / 1440.0F));
    }

    /** 火控学那张贴图的边长单位（{@code blit} 里的 76），只用于文档与日志。 */
    private static final float LOCK_SPRITE_UNITS = 76.0F;

    /** 屏幕外的裁切余量，像素：贴边的框还画，完全出画的不画。 */
    private static final int CULL_MARGIN = 64;

    /** 结构包围盒最多这么大（格），超了就退回"源上方的小立方体"。 */
    private static final int MAX_SPAN_XZ = 7;
    private static final int MAX_SPAN_Y = 6;

    /** 结构包围盒多久重算一次（tick）。 */
    private static final int RESCAN_TICKS = 20;

    /** 结构盒缓存，按源 id 记；源一多就整张清掉重来。 */
    private static final Map<UUID, Box> BOXES = new HashMap<>();

    private static final int TRACKED_SOURCES = 64;

    private static long lastLogTick = -1L;

    private static Method projectMethod;
    private static Method pointX;
    private static Method pointY;
    private static boolean looked;

    private EcmWorldFrame() {
    }

    // ---------------------------------------------------------------- tick：算结构盒

    /**
     * 每 tick 一次：刷新结构盒，并推进客户端 perf 窗口。
     *
     * <p>方块并集只在这里做，渲染阶段不再碰方块。源没了就顺手把它的盒子丢掉，免得表一直长。</p>
     */
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            Level level = minecraft == null ? null : minecraft.level;
            if (level != null) {
                PerfProbe.tickClient(level.getGameTime());
            }
            if (level == null || !EcmState.enabled()) {
                BOXES.clear();
                return;
            }
            List<EcmState.Source> sources = EcmState.sources();
            if (sources.isEmpty()) {
                BOXES.clear();
                return;
            }
            long now = level.getGameTime();
            for (EcmState.Source source : sources) {
                try {
                    if (source == null || source.position() == null) {
                        continue;
                    }
                    BlockPos anchor = BlockPos.containing(source.position());
                    Box cached = BOXES.get(source.id());
                    if (cached != null && cached.anchor().equals(anchor)
                            && Math.abs(now - cached.at()) < RESCAN_TICKS) {
                        continue;
                    }
                    long started = PerfProbe.ECM_FRAME_RESOLVE.begin();
                    AABB box;
                    try {
                        box = resolve(level, anchor);
                    } finally {
                        PerfProbe.ECM_FRAME_RESOLVE.record(started);
                    }
                    BOXES.put(source.id(), new Box(anchor, now, box));
                } catch (Throwable ignored) {
                    // 一条源算不出来不影响其它源。
                }
            }
            if (BOXES.size() > TRACKED_SOURCES) {
                BOXES.clear();
            }
        } catch (Throwable ignored) {
            // 一个提示框不能把 tick 带下去。
        }
    }

    // ---------------------------------------------------------------- 画：固定大小的框

    /** 一帧一次，在 HUD 画完之后。 */
    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        try {
            draw(event.getGuiGraphics());
            // 1.0.5：ESM 状态行不再挂在面包学雷达面板上（面板几何已变成包私有的 Placement），
            // 改由这里画在固定屏幕位置；关掉时也写 OFF / NO JAMMER，玩家才知道为什么没有绿框。
            Minecraft status = Minecraft.getInstance();
            if (status != null && status.level != null && status.player != null
                    && !status.options.hideGui && status.screen == null) {
                EcmHudRenderer.drawCentred(event.getGuiGraphics(), status);
            }
        } catch (Throwable ignored) {
            // 一个提示框不能把一帧带下去。
        }
    }

    private static void draw(GuiGraphics graphics) {
        Minecraft minecraft = Minecraft.getInstance();
        if (graphics == null || minecraft.level == null || minecraft.player == null
                || minecraft.options.hideGui || minecraft.screen != null) {
            return;
        }
        if (!EcmState.enabled()) {
            return;
        }
        List<EcmState.Source> sources = EcmState.sources();
        if (sources.isEmpty()) {
            return;
        }
        init();
        if (projectMethod == null || pointX == null || pointY == null) {
            return;
        }
        int guiWidth = graphics.guiWidth();
        int guiHeight = graphics.guiHeight();
        int size = frameSize(guiHeight);
        int half = size / 2;
        boolean debug = EcmState.debugFrame();
        int drawn = 0;
        int debugSources = 0;
        for (EcmState.Source source : sources) {
            try {
                if (source == null) {
                    continue;
                }
                Box box = BOXES.get(source.id());
                // 中心：源结构包围盒的中心（拿得到时）；拿不到就是源坐标上移半格 —— 方块中心。
                Vec3 middle = box != null
                        ? box.box().getCenter()
                        : (source.position() == null ? null : source.position().add(0.0D, 0.5D, 0.0D));
                if (middle == null) {
                    continue;
                }
                int[] centre = project(minecraft, middle, guiWidth, guiHeight);
                if (centre == null) {
                    // 相机背后或过于贴近近平面：包体自己的 project 就返回 null，这里算视锥外。
                    continue;
                }
                if (centre[0] < -CULL_MARGIN || centre[0] > guiWidth + CULL_MARGIN
                        || centre[1] < -CULL_MARGIN || centre[1] > guiHeight + CULL_MARGIN) {
                    continue;
                }
                if (debug) {
                    // 并排自证：先让**火控学自己的绘制代码**在同一个中心画它的接触框（白色），
                    // 再画我们的绿框。两边都是屏幕轴对齐正方形，尺寸差/中心差可以直接量。
                    boolean reference = drawLockReference(graphics, centre[0], centre[1], guiHeight);
                    if (debugSources < 3) {
                        debugSources++;
                        debugLine(minecraft, centre, size, guiHeight, reference);
                    }
                }
                int colour = EcmHudRenderer.colourFor(source.ageTicks());
                drawFrame(graphics, centre[0] - half, centre[1] - half,
                        centre[0] - half + size, centre[1] - half + size, colour);
                drawn++;
            } catch (Throwable ignored) {
                // 一条源画不出来不影响其它源。
            }
        }
        log(minecraft, sources.size(), drawn);
    }

    /**
     * 让火控学的接触框在 (cx,cy) 上画一次（调试用）。
     *
     * <p>反射调 {@code TargetLockFrame.renderRadarContact(GuiGraphics,int,int,int,int)}：那是包体
     * 自己把 {@code radar_contact} 贴图 {@code blit(-38,-38,76,76)} 到 {@code scale(guiHeight/1440)}
     * 上的方法，所以它的尺寸<b>不是</b>我们算的，而是包体画的。白色的。</p>
     *
     * @return 反射是否可用（不可用时 {@code esm-debug:} 会写 {@code reference=unavailable}）
     */
    private static boolean drawLockReference(GuiGraphics graphics, int cx, int cy, int guiHeight) {
        if (!referenceLooked) {
            referenceLooked = true;
            try {
                referenceMethod = Class.forName("com.hooya.stabilizedturret.client.TargetLockFrame")
                        .getDeclaredMethod("renderRadarContact", GuiGraphics.class,
                                int.class, int.class, int.class, int.class);
                referenceMethod.setAccessible(true);
            } catch (Throwable ignored) {
                referenceMethod = null;
            }
        }
        if (referenceMethod == null) {
            return false;
        }
        try {
            referenceMethod.invoke(null, graphics, cx, cy, guiHeight, 0xFFFFFFFF);
            return true;
        } catch (Throwable ignored) {
            referenceMethod = null;
            return false;
        }
    }

    private static Method referenceMethod;
    private static boolean referenceLooked;

    /** {@code esm-debug: lock=size=<px> center=<x,y> | esm=size=<px> center=<x,y>}，20 tick 一行。 */
    private static void debugLine(Minecraft minecraft, int[] centre, int size, int guiHeight,
            boolean reference) {
        try {
            if (minecraft.level == null) {
                return;
            }
            long now = minecraft.level.getGameTime();
            if (lastDebugTick >= 0L && now - lastDebugTick < 20L) {
                return;
            }
            lastDebugTick = now;
            int lockSize = Math.round(LOCK_SPRITE_UNITS * guiHeight / 1440.0F);
            FireControlCompat.LOGGER.info(
                    "esm-debug: lock=size={} center={},{} | esm=size={} center={},{}"
                            + " gui-h={} reference={}",
                    lockSize, centre[0], centre[1], size, centre[0], centre[1], guiHeight,
                    reference ? "pack" : "unavailable");
        } catch (Throwable ignored) {
            // 一行诊断写不出来不是功能失效
        }
    }

    private static long lastDebugTick = -1L;

    private static int[] project(Minecraft minecraft, Vec3 world, int guiWidth, int guiHeight) {
        try {
            Object point = projectMethod.invoke(null, minecraft, world, guiWidth, guiHeight, 1.0F);
            if (point == null) {
                return null;
            }
            return new int[] {(int) pointX.invoke(point), (int) pointY.invoke(point)};
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 一个方框：细边整框 + 四角加粗，和锁定框同一种读法。尺寸见 {@link #frameSize(int)}。 */
    private static void drawFrame(GuiGraphics graphics, int left, int top, int right, int bottom, int colour) {
        int thickness = 1;
        graphics.fill(left, top, right + 1, top + thickness, colour);
        graphics.fill(left, bottom - thickness + 1, right + 1, bottom + 1, colour);
        graphics.fill(left, top, left + thickness, bottom + 1, colour);
        graphics.fill(right - thickness + 1, top, right + 1, bottom + 1, colour);
        int arm = Math.max(4, (right - left) / 3);
        int thick = 3;
        graphics.fill(left, top, left + arm, top + thick, colour);
        graphics.fill(right - arm + 1, top, right + 1, top + thick, colour);
        graphics.fill(left, bottom - thick + 1, left + arm, bottom + 1, colour);
        graphics.fill(right - arm + 1, bottom - thick + 1, right + 1, bottom + 1, colour);
        graphics.fill(left, top, left + thick, top + arm, colour);
        graphics.fill(right - thick + 1, top, right + 1, top + arm, colour);
        graphics.fill(left, bottom - arm + 1, left + thick, bottom + 1, colour);
        graphics.fill(right - thick + 1, bottom - arm + 1, right + 1, bottom + 1, colour);
    }

    /** 一秒一行的 {@code ecm frame: …}，现场能确认"框到底是在世界里画了"。 */
    private static void log(Minecraft minecraft, int sources, int drawn) {
        try {
            if (minecraft.level == null) {
                return;
            }
            long now = minecraft.level.getGameTime();
            if (lastLogTick >= 0L && now - lastLogTick < 20L) {
                return;
            }
            lastLogTick = now;
            int guiHeight = minecraft.getWindow() == null
                    ? 480 : minecraft.getWindow().getGuiScaledHeight();
            FireControlCompat.LOGGER.info(
                    "ecm frame: space=world sources={} drawn={} size={}px sprite-units={} gui-h={}",
                    sources, drawn, frameSize(guiHeight), LOCK_SPRITE_UNITS, guiHeight);
        } catch (Throwable ignored) {
            // 日志写不出来不是功能失效。
        }
    }

    private static void init() {
        if (looked) {
            return;
        }
        looked = true;
        try {
            projectMethod = Class.forName("com.hooya.stabilizedturret.client.RadarHudRenderer")
                    .getDeclaredMethod("project", Minecraft.class, Vec3.class, int.class, int.class, float.class);
            projectMethod.setAccessible(true);
            Class<?> pointType = projectMethod.getReturnType();
            pointX = pointType.getDeclaredMethod("x");
            pointX.setAccessible(true);
            pointY = pointType.getDeclaredMethod("y");
            pointY.setAccessible(true);
        } catch (Throwable ignored) {
            projectMethod = null;
        }
    }

    /** 一条源结构盒的缓存：锚点方块、算它的时刻、以及盒子本身。 */
    private record Box(BlockPos anchor, long at, AABB box) {
    }

    /**
     * 一条源在世界里的物理范围。
     *
     * <p>雷达源给的是天线/发射机的世界坐标，把它落到方块上，再把周围那一小块非空气方块并成一个
     * 盒子：一般的地面雷达是"底座 + 天线"，七格见方、六格高足够把整个结构圈住。并出来的盒子比
     * {@link #MAX_SPAN_XZ}/{@link #MAX_SPAN_Y} 还大，说明这一片是地形而不是结构，退回单格立方体，
     * 免得一个框把半座山圈进去。锚点不是方块（空中的机载雷达、飞在路上的弹）时就用源上方一格半的
     * 立方体。</p>
     */
    private static AABB resolve(Level level, BlockPos anchor) {
        AABB fallback = new AABB(anchor).inflate(0.5D, 1.0D, 0.5D);
        if (level == null || !level.hasChunkAt(anchor)) {
            return fallback;
        }
        try {
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            double minX = 0.0D;
            double minY = 0.0D;
            double minZ = 0.0D;
            double maxX = 0.0D;
            double maxY = 0.0D;
            double maxZ = 0.0D;
            boolean any = false;
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    for (int dy = -1; dy <= 2; dy++) {
                        cursor.set(anchor.getX() + dx, anchor.getY() + dy, anchor.getZ() + dz);
                        BlockState state = level.getBlockState(cursor);
                        if (state.isAir()) {
                            continue;
                        }
                        AABB one = state.getShape(level, cursor).isEmpty()
                                ? new AABB(cursor)
                                : state.getShape(level, cursor).bounds().move(cursor);
                        if (one.getXsize() <= 0.0D || one.getYsize() <= 0.0D || one.getZsize() <= 0.0D) {
                            continue;
                        }
                        if (!any) {
                            minX = one.minX;
                            minY = one.minY;
                            minZ = one.minZ;
                            maxX = one.maxX;
                            maxY = one.maxY;
                            maxZ = one.maxZ;
                            any = true;
                        } else {
                            minX = Math.min(minX, one.minX);
                            minY = Math.min(minY, one.minY);
                            minZ = Math.min(minZ, one.minZ);
                            maxX = Math.max(maxX, one.maxX);
                            maxY = Math.max(maxY, one.maxY);
                            maxZ = Math.max(maxZ, one.maxZ);
                        }
                    }
                }
            }
            if (!any) {
                return fallback;
            }
            if (maxX - minX > MAX_SPAN_XZ || maxZ - minZ > MAX_SPAN_XZ || maxY - minY > MAX_SPAN_Y) {
                // 这一片是地形，不是结构：只圈源自己那一格，加上上方一格给天线留点高度。
                return fallback;
            }
            return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
        } catch (Throwable ignored) {
            return fallback;
        }
    }
}

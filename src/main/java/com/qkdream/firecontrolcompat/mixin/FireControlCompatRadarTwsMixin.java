package com.qkdream.firecontrolcompat.mixin;

import com.hooya.stabilizedturret.client.ClientAimState;
import com.hooya.stabilizedturret.client.ClientRadarState;
import com.hooya.stabilizedturret.client.ClientTelevisionGuidanceState;
import com.hooya.stabilizedturret.client.RadarHudRenderer;
import com.hooya.stabilizedturret.mixin.client.GameRendererAccessor;
import com.qkdream.firecontrolcompat.FireControlCompat;
import com.qkdream.firecontrolcompat.client.LeadArrowRenderer;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The radar HUD overlay: <b>exactly one</b> side draws the picture, and this class says which.
 *
 * <h2>The rule (2026-10-26, re-stated for the 1.80 display fix)</h2>
 *
 * <p>{@code RadarHudRenderer#render} only draws contacts inside its own guard - aircraft radar, a
 * scoped sight, or any camera but the first-person one
 * ({@code RadarHudRenderer#renderWorldFrames :635-682, 0.9.4}). A gunner sitting at a computer in
 * the <b>unscoped first-person</b> camera therefore gets <b>no frames at all</b> - which is the
 * normal way an operator sits.</p>
 *
 * <p>So the picture is drawn by whichever side has one:</p>
 * <ul>
 *   <li>the pack draws (scoped / third person / aircraft radar) ⇒ <b>we draw nothing</b> but the
 *       lead arrow, because a second frame would sit a few pixels off the pack's;</li>
 *   <li>the pack draws nothing (first person, unscoped) ⇒ <b>we draw</b> one mark per contact plus
 *       the lock frame, so a track that exists on the server is never invisible
 *       (报告 ⑤-B：「地面 TWS 看不到」).</li>
 * </ul>
 *
 * <p>The drawing is the one removed on 2026-10-26 and preserved in
 * {@code _bak_src/task4_tws_20261026_223328/FireControlCompatRadarTwsMixin.java}; it is restored
 * here behind the "the pack draws nothing" gate, so it can never double a pack frame.</p>
 *
 * <p>Every state change prints</p>
 *
 * <pre>tws: source=&lt;pack|ours&gt; contacts=&lt;n&gt; groundContacts=&lt;n&gt; drawn=&lt;n&gt;
 *      aircraft=&lt;bool&gt; scoped=&lt;bool&gt; first-person=&lt;bool&gt; reason=&lt;..&gt;</pre>
 *
 * <p>{@code groundContacts} is an <b>estimate</b> on the client (flat vertical speed and a short
 * box); the authoritative count is the server's {@code blind: … ground=<n>}.</p>
 */
@Mixin(RadarHudRenderer.class)
public abstract class FireControlCompatRadarTwsMixin {

    /** The pack's radar-contact green and lock amber, as literals. */
    @Unique
    private static final int CONTACT_GREEN = -798041913;

    @Unique
    private static final int LOCK_AMBER = -151734170;

    @Inject(method = "render", at = @At("RETURN"), require = 0)
    private static void firecontrolcompat$twsOverlay(RenderGuiEvent.Post event, CallbackInfo ci) {
        try {
            firecontrolcompat$drawTws(event);
        } catch (Throwable failure) {
            firecontrolcompat$reportTws(0, 0, 0, true, "exception:" + failure);
        }
    }

    /**
     * Whether fire control is drawing the radar frames this frame.
     *
     * <p>Mirrors the condition in {@code RadarHudRenderer#render} :54 exactly.</p>
     */
    @Unique
    private static boolean firecontrolcompat$packDrawsFrames(Minecraft minecraft) {
        try {
            return ClientRadarState.isAircraftMode()
                    || ClientAimState.isScoped()
                    || minecraft.options.getCameraType() != net.minecraft.client.CameraType.FIRST_PERSON;
        } catch (Throwable ignored) {
            // Unreadable state: assume the pack is drawing, because a missing frame is recoverable
            // with a camera change and a duplicate frame is the defect an earlier round removed.
            return true;
        }
    }

    /** Draws when - and only when - fire control's own frames are not on screen. */
    @Unique
    private static void firecontrolcompat$drawTws(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!ClientRadarState.isActive()
                || ClientAimState.isPodView()
                || ClientTelevisionGuidanceState.isActive()
                || minecraft.options.hideGui
                || minecraft.screen != null) {
            return;
        }
        List<ClientRadarState.Contact> contacts = ClientRadarState.getContacts();
        if (contacts == null) {
            firecontrolcompat$reportTws(0, 0, 0, true, "no-contact-table");
            return;
        }
        int groundContacts = firecontrolcompat$groundCount(contacts);
        if (firecontrolcompat$packDrawsFrames(minecraft)) {
            // The pack's TargetLockFrame / CannonLeadHud own the picture; ours would be a duplicate
            // drawn a few pixels off, which is the overlap the 2026-10-26 round removed.
            firecontrolcompat$reportTws(contacts.size(), 0, groundContacts, true, "pack-owns-frames");
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        int drawn = firecontrolcompat$drawOwnFrames(graphics, minecraft, partialTick, contacts);
        firecontrolcompat$reportTws(contacts.size(), drawn, groundContacts, false,
                drawn > 0 ? "ours-pack-draws-nothing" : "no-contacts");
    }

    /**
     * One mark per contact - the drawing removed on 2026-10-26, restored behind the gate.
     *
     * @return how many contacts were drawn on screen
     */
    @Unique
    private static int firecontrolcompat$drawOwnFrames(
            GuiGraphics graphics, Minecraft minecraft, float partialTick,
            List<ClientRadarState.Contact> contacts) {
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        UUID locked = ClientRadarState.getLockedTarget();
        int drawn = 0;
        ClientRadarState.Contact lockedContact = null;
        for (ClientRadarState.Contact contact : contacts) {
            if (contact == null) {
                continue;
            }
            int[] point = firecontrolcompat$project(
                    minecraft, contact.center(), width, height, partialTick);
            if (point == null) {
                continue;
            }
            int half = firecontrolcompat$halfSize(minecraft, contact, height, partialTick);
            boolean isLocked = locked != null && locked.equals(contact.id());
            if (isLocked) {
                firecontrolcompat$connectedSquare(graphics, point[0], point[1], half, LOCK_AMBER, 2);
                firecontrolcompat$selectionBars(graphics, point[0], point[1], half, LOCK_AMBER);
                lockedContact = contact;
            } else {
                firecontrolcompat$cornerSquare(graphics, point[0], point[1], half, CONTACT_GREEN, 2);
                firecontrolcompat$contactDot(graphics, point[0], point[1], CONTACT_GREEN);
            }
            drawn++;
        }
        if (lockedContact != null) {
            firecontrolcompat$groundLeadArrow(graphics, minecraft, partialTick, lockedContact);
        }
        return drawn;
    }

    /**
     * 客户端能算出的"地面接触"估计值：竖直速度基本为零、包围盒不高（服务端 {@code blind: … ground=}
     * 才是准的）。用途只有一个 —— 把"有接触但没画"和"根本没有接触"在日志里分开。
     */
    @Unique
    private static int firecontrolcompat$groundCount(List<ClientRadarState.Contact> contacts) {
        int ground = 0;
        for (ClientRadarState.Contact contact : contacts) {
            if (contact == null) {
                continue;
            }
            try {
                AABB bounds = contact.bounds();
                Vec3 velocity = contact.velocity();
                boolean flat = velocity == null || Math.abs(velocity.y) < 0.05D;
                boolean low = bounds == null || (bounds.maxY - bounds.minY) <= 8.0D;
                if (flat && low) {
                    ground++;
                }
            } catch (Throwable ignored) {
                // 一条读不出来不影响计数
            }
        }
        return ground;
    }

    /**
     * One line per change, at most one every {@link #TWS_LOG_TICKS} ticks.
     *
     * <p>The stamp is tested against {@code 0} directly and never subtracted from
     * {@code Long.MIN_VALUE}: that comparison wraps and silences the line for every positive game
     * time, which is how three earlier "no contacts" reports went unread.</p>
     */
    @Unique
    private static void firecontrolcompat$reportTws(
            int contacts, int drawn, int groundContacts, boolean packFrames, String reason) {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            long now = minecraft.level == null ? 0L : minecraft.level.getGameTime();
            if (contacts == firecontrolcompat$lastContacts && drawn == firecontrolcompat$lastDrawn
                    && groundContacts == firecontrolcompat$lastGround
                    && packFrames == firecontrolcompat$lastPack
                    && reason.equals(firecontrolcompat$lastReason)
                    && firecontrolcompat$twsLogAt != 0L && now - firecontrolcompat$twsLogAt < TWS_LOG_TICKS) {
                return;
            }
            firecontrolcompat$twsLogAt = now;
            firecontrolcompat$lastContacts = contacts;
            firecontrolcompat$lastDrawn = drawn;
            firecontrolcompat$lastGround = groundContacts;
            firecontrolcompat$lastPack = packFrames;
            firecontrolcompat$lastReason = reason;
            boolean aircraft = false;
            boolean scoped = false;
            boolean firstPerson = false;
            try {
                aircraft = ClientRadarState.isAircraftMode();
                scoped = ClientAimState.isScoped();
                firstPerson = minecraft.options.getCameraType()
                        == net.minecraft.client.CameraType.FIRST_PERSON;
            } catch (Throwable ignored) {
                // 三项读不出来就保持 false
            }
            FireControlCompat.LOGGER.info(
                    "tws: source={} contacts={} groundContacts={} drawn={} aircraft={} scoped={}"
                            + " first-person={} reason={}",
                    packFrames ? "pack" : "ours", contacts, groundContacts, drawn,
                    aircraft, scoped, firstPerson, reason);
        } catch (Throwable ignored) {
            // Reporting must never take the HUD down.
        }
    }

    @Unique
    private static final int TWS_LOG_TICKS = 40;

    @Unique
    private static long firecontrolcompat$twsLogAt;

    @Unique
    private static int firecontrolcompat$lastContacts = -1;

    @Unique
    private static int firecontrolcompat$lastDrawn = -1;

    @Unique
    private static int firecontrolcompat$lastGround = -1;

    @Unique
    private static boolean firecontrolcompat$lastPack;

    @Unique
    private static String firecontrolcompat$lastReason = "";

    /** Half the side of one contact's mark, from the size the contact's box takes on screen. */
    @Unique
    private static int firecontrolcompat$halfSize(
            Minecraft minecraft, ClientRadarState.Contact contact, int height, float partialTick) {
        AABB bounds = contact.bounds();
        if (bounds != null) {
            int[] size = firecontrolcompat$projectBounds(minecraft, bounds, height, partialTick);
            if (size != null && size[0] > 0 && size[1] > 0) {
                return Mth.clamp((Math.max(size[0], size[1]) + 1) / 2 + 2, 7, 96);
            }
        }
        return Mth.clamp(height / 96, 7, 18);
    }

    /** Four corner brackets: a track that is not locked, framed the way a TWS frames it. */
    @Unique
    private static void firecontrolcompat$cornerSquare(
            GuiGraphics graphics, int x, int y, int half, int color, int thickness) {
        int arm = Math.max(4, half / 2);
        graphics.fill(x - half, y - half, x - half + arm, y - half + thickness, color);
        graphics.fill(x - half, y - half, x - half + thickness, y - half + arm, color);
        graphics.fill(x + half - arm, y - half, x + half, y - half + thickness, color);
        graphics.fill(x + half - thickness, y - half, x + half, y - half + arm, color);
        graphics.fill(x - half, y + half - thickness, x - half + arm, y + half, color);
        graphics.fill(x - half, y + half - arm, x - half + thickness, y + half, color);
        graphics.fill(x + half - arm, y + half - thickness, x + half, y + half, color);
        graphics.fill(x + half - thickness, y + half - arm, x + half, y + half, color);
    }

    /** A closed square around the boxed track, so the lock ring sits exactly on its frame. */
    @Unique
    private static void firecontrolcompat$connectedSquare(
            GuiGraphics graphics, int x, int y, int half, int color, int thickness) {
        graphics.fill(x - half, y - half, x + half + 1, y - half + thickness, color);
        graphics.fill(x - half, y + half - thickness + 1, x + half + 1, y + half + 1, color);
        graphics.fill(x - half, y - half, x - half + thickness, y + half + 1, color);
        graphics.fill(x + half - thickness + 1, y - half, x + half + 1, y + half + 1, color);
    }

    /** The two bars either side of the boxed track. */
    @Unique
    private static void firecontrolcompat$selectionBars(
            GuiGraphics graphics, int x, int y, int half, int color) {
        int gap = half + 3;
        graphics.fill(x - gap, y - half, x - gap + 2, y + half + 1, color);
        graphics.fill(x + gap - 1, y - half, x + gap + 1, y + half + 1, color);
    }

    /** The contact point itself, for a track seen at a distance. */
    @Unique
    private static void firecontrolcompat$contactDot(GuiGraphics graphics, int x, int y, int color) {
        graphics.fill(x - 1, y - 1, x + 2, y + 2, color);
    }

    @Unique
    private static int[] firecontrolcompat$projectBounds(
            Minecraft minecraft, AABB bounds, int height, float partialTicks) {
        Camera camera = minecraft.gameRenderer.getMainCamera();
        Vector3f look = camera.getLookVector();
        Vector3f left = camera.getLeftVector();
        Vector3f up = camera.getUpVector();
        Vec3 lookVector = new Vec3(look.x, look.y, look.z);
        Vec3 leftVector = new Vec3(left.x, left.y, left.z);
        Vec3 upVector = new Vec3(up.x, up.y, up.z);
        double scale = firecontrolcompat$pixelScale(minecraft, camera, height, partialTicks);
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        int count = 0;
        for (double cornerX : new double[] {bounds.minX, bounds.maxX}) {
            for (double cornerY : new double[] {bounds.minY, bounds.maxY}) {
                for (double cornerZ : new double[] {bounds.minZ, bounds.maxZ}) {
                    Vec3 offset = new Vec3(cornerX, cornerY, cornerZ).subtract(camera.getPosition());
                    double forward = offset.dot(lookVector);
                    if (forward <= 0.05D) {
                        continue;
                    }
                    double sx = -offset.dot(leftVector) * scale / forward;
                    double sy = -offset.dot(upVector) * scale / forward;
                    minX = Math.min(minX, sx);
                    maxX = Math.max(maxX, sx);
                    minY = Math.min(minY, sy);
                    maxY = Math.max(maxY, sy);
                    count++;
                }
            }
        }
        if (count == 0) {
            return null;
        }
        return new int[] {(int) Math.ceil(maxX - minX), (int) Math.ceil(maxY - minY)};
    }

    /**
     * The lead arrow at the locked contact, if it has a velocity worth leading.
     *
     * @return whether an arrow was actually drawn
     */
    @Unique
    private static boolean firecontrolcompat$groundLeadArrow(
            GuiGraphics graphics, Minecraft minecraft, float partialTick,
            ClientRadarState.Contact lockedContact) {
        if (ClientAimState.isOpticalLockActive()) {
            return false;
        }
        int[] origin = firecontrolcompat$project(
                minecraft, lockedContact.center(), graphics.guiWidth(), graphics.guiHeight(), partialTick);
        if (origin == null) {
            return false;
        }
        Vec3 leadVelocity =
                LeadArrowRenderer.stabilizedContactVelocity(
                        lockedContact.id(), lockedContact.velocity());
        if (leadVelocity == null) {
            return false;
        }
        LeadArrowRenderer.draw(
                graphics, origin[0], origin[1], minecraft, partialTick,
                lockedContact.center(), leadVelocity);
        return true;
    }

    @Unique
    private static int[] firecontrolcompat$project(
            Minecraft minecraft, Vec3 position, int width, int height, float partialTicks) {
        Camera camera = minecraft.gameRenderer.getMainCamera();
        Vec3 offset = position.subtract(camera.getPosition());
        Vector3f look = camera.getLookVector();
        Vector3f left = camera.getLeftVector();
        Vector3f up = camera.getUpVector();
        Vec3 lookVector = new Vec3(look.x, look.y, look.z);
        Vec3 leftVector = new Vec3(left.x, left.y, left.z);
        Vec3 upVector = new Vec3(up.x, up.y, up.z);
        double forward = offset.dot(lookVector);
        if (forward <= 0.05D) {
            return null;
        }
        double scale = firecontrolcompat$pixelScale(minecraft, camera, height, partialTicks);
        int x = width / 2 + (int) Math.round(-offset.dot(leftVector) * scale / forward);
        int y = height / 2 + (int) Math.round(-offset.dot(upVector) * scale / forward);
        return new int[] {x, y};
    }

    /** Pixels per unit at one block of depth, from the field of view the pack draws with. */
    @Unique
    private static double firecontrolcompat$pixelScale(
            Minecraft minecraft, Camera camera, int height, float partialTicks) {
        double fov = ((GameRendererAccessor) minecraft.gameRenderer)
                .stabilizedTurret$getFov(camera, partialTicks, true);
        return (height * 0.5D) / Math.tan(Math.toRadians(fov) * 0.5D);
    }
}

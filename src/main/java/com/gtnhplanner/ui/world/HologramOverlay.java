package com.gtnhplanner.ui.world;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;

import com.gtnhplanner.data.flowchart.Plan;
import com.gtnhplanner.hologram.Hologram;
import com.gtnhplanner.hologram.HologramColors;
import com.gtnhplanner.hologram.HologramLayout;
import com.gtnhplanner.hologram.HologramLinks;
import com.gtnhplanner.hologram.HologramPick;
import com.gtnhplanner.hologram.HologramStore;
import com.gtnhplanner.ui.PlannerSettings;
import com.gtnhplanner.ui.theme.Fmt;
import com.gtnhplanner.ui.theme.Hyb;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/**
 * The holograms of docs/design/holograms.md drawn over the world: real panels, depth tested with no depth writes (walls
 * hide them), billboarded, small as a tag until looked at, then open.
 */
public final class HologramOverlay {

    public static final HologramOverlay INSTANCE = new HologramOverlay();

    private static final float PIXEL = 0.0125f;
    /** Ticks a block's name stays trusted, and a plan's existence. */
    private static final int RECHECK = 20, PLAN_RECHECK = 40;

    /** The hologram open this frame, or null. */
    @Nullable
    private static Hologram lookedAt;

    /** The hologram open now (the one the crosshair is on), or null. */
    @Nullable
    public static Hologram lookedAt() {
        return lookedAt;
    }

    private static final class Entry {

        long checkedAt = -1_000_000L; // never checked: far enough back that now - checkedAt cannot overflow
        boolean blockOk;
        long planCheckedAt = -1_000_000L;
        boolean planGone;
        int version = -1;
        HologramLayout.Mode mode;
        Fmt.RateUnit unit;
        long layoutEpoch;
        HologramLayout.Panel panel;
        boolean wasOpen;
    }

    private final Map<Hologram, Entry> entries = new IdentityHashMap<>();
    private int seenVersion = -1;
    private final RenderItem itemRenderer = new RenderItem();
    private final RenderBlocks blockRenderer = new RenderBlocks();
    private final FloatBuffer fadeColor = BufferUtils.createFloatBuffer(4);

    /** What the crosshair is on this frame, for the tooltip. */
    @Nullable
    private HologramLayout.Elem hoveredIcon;

    private HologramOverlay() {}

    /** The icon the crosshair is on, as of the last frame drawn, or null. */
    @Nullable
    public HologramLayout.Elem hovered() {
        return hoveredIcon;
    }

    private static void lap(final long since, final String name) {
        if (com.gtnhplanner.dev.DevPerf.on()) com.gtnhplanner.dev.DevPerf.time(name, System.nanoTime() - since);
    }

    @SubscribeEvent
    public void onRenderWorld(final RenderWorldLastEvent event) {
        lookedAt = null;
        hoveredIcon = null;
        HologramCards.INSTANCE.begin();
        final Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.thePlayer == null || mc.gameSettings.hideGUI || !PlannerSettings.hologramsShown())
            return;
        final HologramStore store = HologramStore.get();
        if (store.size() == 0) return;
        final long started = System.nanoTime();
        if (store.version() != seenVersion) {
            seenVersion = store.version();
            entries.clear();
        }
        final int dim = mc.theWorld.provider.dimensionId;
        final long now = mc.theWorld.getTotalWorldTime();
        final double camX = WorldMarks.cameraX(), camY = WorldMarks.cameraY(), camZ = WorldMarks.cameraZ();
        final double range = PlannerSettings.hologramDistance();
        final Vec3 look = mc.renderViewEntity == null ? mc.thePlayer.getLook(event.partialTicks)
            : mc.renderViewEntity.getLook(event.partialTicks);
        final float yaw = RenderManager.instance.playerViewY;
        final float pitch = mc.gameSettings.thirdPersonView == 2 ? -RenderManager.instance.playerViewX
            : RenderManager.instance.playerViewX;
        final MovingObjectPosition over = mc.objectMouseOver;
        final boolean onBlock = over != null && over.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK;
        final Fmt.RateUnit unit = PlannerSettings.rateUnit();
        final FontRenderer font = mc.fontRenderer;
        if (PlannerSettings.hologramLook() == PlannerSettings.HOLOGRAM_LOOK_CARD) {
            cardsWorld(mc, store, dim, now, range, look, over, onBlock, event.partialTicks);
            lap(started, "ar.holograms");
            return;
        }

        final List<Visible> visible = new ArrayList<>();
        Visible best = null, blockBest = null;
        double bestT = Double.MAX_VALUE;
        for (final Hologram h : store.inDim(dim)) {
            final double[] at = com.gtnhplanner.hologram.HologramPlacement.anchor(h);
            final double ax = at[0], ay = at[1], az = at[2];
            final double dx = ax - camX, dy = ay - camY, dz = az - camZ;
            final double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist >= range) continue;
            final Entry e = entries.computeIfAbsent(h, k -> new Entry());
            if (!blockOk(mc, h, e, now)) continue;
            final float fade = (float) Math.min(1, (range - dist) / (range * 0.25));
            final Visible v = new Visible(h, e, dx, dy, dz, fade);
            visible.add(v);
            // Open if the crosshair is on its block or on its panel (as it is now drawn).
            final HologramLayout.Panel shown = panel(
                h,
                e,
                e.wasOpen ? HologramLayout.Mode.OPEN : HologramLayout.Mode.COMPACT,
                unit,
                now,
                font);
            double t = Double.MAX_VALUE;
            final double[] hit = HologramPick.panelHit(
                camX,
                camY,
                camZ,
                look.xCoord,
                look.yCoord,
                look.zCoord,
                ax,
                ay,
                az,
                yaw,
                pitch,
                PIXEL,
                shown.width(),
                shown.height());
            if (hit != null) {
                t = hit[0];
                v.hitU = hit[1];
                v.hitV = hit[2];
            }
            if (onBlock && over.blockX == h.x && over.blockY == h.y && over.blockZ == h.z) {
                // The crosshair on a hologram's own block wins over any panel hit.
                blockBest = v;
            }
            if (t < bestT) {
                bestT = t;
                best = v;
            }
        }
        if (blockBest != null) best = blockBest;
        if (best != null) lookedAt = best.h;
        lap(started, "ar.holograms");
        if (visible.isEmpty()) {
            for (final Entry e : entries.values()) e.wasOpen = false;
            return;
        }
        // Far ones first, so near ones blend over them.
        visible.sort((a, b) -> Double.compare(b.dist2(), a.dist2()));
        // The open one last, over every other panel.
        if (best != null && visible.remove(best)) visible.add(best);
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        try {
            for (final Visible v : visible) {
                final boolean open = v == best;
                v.e.wasOpen = open;
                final HologramLayout.Panel p = panel(
                    v.h,
                    v.e,
                    open ? HologramLayout.Mode.OPEN : HologramLayout.Mode.COMPACT,
                    unit,
                    now,
                    font);
                v.p = p;
                if (open && v.hitU >= 0) {
                    // The hit was measured against the panel as drawn last frame: measure again on the open one.
                    final double[] hit = HologramPick.panelHit(
                        camX,
                        camY,
                        camZ,
                        look.xCoord,
                        look.yCoord,
                        look.zCoord,
                        v.dx + camX,
                        v.dy + camY,
                        v.dz + camZ,
                        yaw,
                        pitch,
                        PIXEL,
                        p.width(),
                        p.height());
                    if (hit != null) {
                        hoveredIcon = p.iconAt(hit[1], hit[2]);
                        v.hitU = hit[1];
                        v.hitV = hit[2];
                    } else v.hitU = -1;
                }
            }
            // The lines go under the panels, so a panel covers where its own line starts.
            drawLinks(mc, store, visible, best, dim, now, event.partialTicks, yaw, pitch, camX, camY, camZ, unit, font);
            for (final Visible v : visible) drawPanel(mc, v.p, v, yaw, pitch);
        } finally {
            GL11.glPopAttrib();
        }
        for (final Entry e : entries.values()) if (!isVisible(visible, e)) e.wasOpen = false;
        lap(started, "ar.holograms");
    }

    // region card look

    /**
     * The world pass of the Card look (the gear's Holograms Look): no panels and no 3D lines; which holograms are in
     * range, which one the crosshair is on (its block, else the nearest block the view ray enters, through walls) and
     * the
     * lines to draw go to {@link HologramCards}, which projects and draws them as cards with the overlay.
     */
    private void cardsWorld(final Minecraft mc, final HologramStore store, final int dim, final long now,
        final double range, final Vec3 look, @Nullable final MovingObjectPosition over, final boolean onBlock,
        final float partial) {
        final Vec3 eye = Vec3.createVectorHelper(WorldMarks.cameraX(), WorldMarks.cameraY(), WorldMarks.cameraZ());
        final List<HologramCards.Cand> cands = new ArrayList<>();
        HologramCards.Cand best = null, blockBest = null;
        double bestT = Double.MAX_VALUE;
        for (final Hologram h : store.inDim(dim)) {
            final double[] at = com.gtnhplanner.hologram.HologramPlacement.anchor(h);
            final double dx = at[0] - eye.xCoord, dy = at[1] - eye.yCoord, dz = at[2] - eye.zCoord;
            final double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist >= range) continue;
            final Entry e = entries.computeIfAbsent(h, k -> new Entry());
            if (!blockOk(mc, h, e, now)) continue;
            final float fade = (float) Math.min(1, (range - dist) / (range * 0.25));
            final HologramCards.Cand c = new HologramCards.Cand(h, at, dist, fade, planGoneOf(h, e, now));
            cands.add(c);
            if (onBlock && over.blockX == h.x && over.blockY == h.y && over.blockZ == h.z) blockBest = c;
            else {
                final double t = WorldLinks.enter(eye, look, new double[] { h.x, h.y, h.z, h.x + 1, h.y + 1, h.z + 1 });
                if (t >= 0 && t < range && t < bestT) {
                    bestT = t;
                    best = c;
                }
            }
        }
        if (blockBest != null) best = blockBest;
        final PlannerSettings.HologramLines mode = PlannerSettings.hologramLines();
        refreshLinks(mc, store, dim, mode != PlannerSettings.HologramLines.OFF);
        HologramCards.INSTANCE.frame(
            cands,
            best == null ? null : best.h,
            mode == PlannerSettings.HologramLines.OFF ? List.of() : links,
            seenVersion);
        if (best != null) lookedAt = best.h;
    }

    /** Whether the linked card's plan is gone, looked at every couple of seconds. */
    private boolean planGoneOf(final Hologram h, final Entry e, final long now) {
        if (h.isLinked() && (now - e.planCheckedAt >= PLAN_RECHECK || now < e.planCheckedAt)) {
            e.planCheckedAt = now;
            e.planGone = planGone(h);
        }
        return e.planGone;
    }

    /** What the cards found under the crosshair this frame: the icon (or null) and the hologram looked at (or null). */
    void hover(@Nullable final HologramLayout.Elem icon, @Nullable final Hologram looked) {
        hoveredIcon = icon;
        lookedAt = looked;
    }

    // endregion

    private static boolean isVisible(final List<Visible> visible, final Entry e) {
        for (final Visible v : visible) if (v.e == e) return true;
        return false;
    }

    private static final class Visible {

        final Hologram h;
        final Entry e;
        final double dx, dy, dz;
        final float fade;
        double hitU = -1, hitV = -1;
        HologramLayout.Panel p;

        Visible(final Hologram h, final Entry e, final double dx, final double dy, final double dz, final float fade) {
            this.h = h;
            this.e = e;
            this.dx = dx;
            this.dy = dy;
            this.dz = dz;
            this.fade = fade;
        }

        double dist2() {
            return dx * dx + dy * dy + dz * dz;
        }
    }

    /** Whether the block is still the one the hologram was made on, looked at every few ticks. */
    private static boolean blockOk(final Minecraft mc, final Hologram h, final Entry e, final long now) {
        if (now - e.checkedAt < RECHECK && now >= e.checkedAt) return e.blockOk;
        e.checkedAt = now;
        e.blockOk = false;
        if (mc.theWorld.blockExists(h.x, h.y, h.z)) {
            final Block b = mc.theWorld.getBlock(h.x, h.y, h.z);
            if (b != null && !b.isAir(mc.theWorld, h.x, h.y, h.z)) {
                final Object name = Block.blockRegistry.getNameForObject(b);
                e.blockOk = name != null && name.toString()
                    .equals(h.blockName);
            }
        }
        return e.blockOk;
    }

    /** The panel for the mode, rebuilt when the store, the mode, the rate unit or (every 2 s) the plans changed. */
    private HologramLayout.Panel panel(final Hologram h, final Entry e, final HologramLayout.Mode mode,
        final Fmt.RateUnit unit, final long now, final FontRenderer font) {
        if (h.isLinked() && (now - e.planCheckedAt >= PLAN_RECHECK || now < e.planCheckedAt)) {
            e.planCheckedAt = now;
            final boolean gone = planGone(h);
            if (gone != e.planGone) e.panel = null;
            e.planGone = gone;
        }
        if (e.panel == null || e.mode != mode || e.unit != unit || e.version != seenVersion) {
            e.panel = HologramLayout.layout(h, mode, unit, e.planGone, font::getStringWidth);
            e.mode = mode;
            e.unit = unit;
            e.version = seenVersion;
        }
        return e.panel;
    }

    private static boolean planGone(final Hologram h) {
        if (h.link == null || h.link.plan()
            .isEmpty()) return false;
        return Plan.getInstance()
            .resolveWorldLink(h.link) == null;
    }

    // region lines

    /**
     * The matches between every hologram of the dimension (Factory Holograms': however far from the player), worked
     * out when the store or the dimension changes, never per frame.
     */
    private List<HologramLinks.Link> links = List.of();
    private int linksVersion = -1, linksDim = Integer.MIN_VALUE;
    private boolean linksOn;
    private final Map<Hologram, Visible> byHologram = new IdentityHashMap<>();
    /** Holograms whose block is not there (or whose chunk is not loaded) this frame: their lines are left out. */
    private final java.util.Set<Hologram> unusable = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    /** What Focus mode follows: the icon the crosshair is on, else the recipe whose rows it is on (-1 all). */
    @Nullable
    private HologramLayout.Port focusPort;
    private int focusRecipe = -1;
    /** The hologram whose lines show in Focus mode, when it was last looked at (world ticks), and the link painter. */
    @Nullable
    private Hologram focus;
    private double focusAt = -1_000_000;
    private final HologramLinkPaint linkPaint = new HologramLinkPaint();
    /** Ticks the lines of the last hologram looked at stay (10 s), the last of which they fade out. */
    private static final double FOCUS_STAY = 200, FOCUS_FADE = 20;

    private void refreshLinks(final Minecraft mc, final HologramStore store, final int dim, final boolean on) {
        if (on == linksOn && store.version() == linksVersion && dim == linksDim) return;
        final long started = System.nanoTime();
        linksOn = on;
        linksVersion = store.version();
        linksDim = dim;
        if (!on) {
            links = List.of();
            return;
        }
        final List<HologramLinks.Node> nodes = new ArrayList<>();
        for (final Hologram h : store.inDim(dim)) {
            final HologramLinks.Node n = HologramLinks.nodeOf(h);
            if (n != null) nodes.add(n);
        }
        links = HologramLinks.compute(nodes);
        lap(started, "ar.hologramLinks.compute");
    }

    /**
     * Draws the lines for the mode, as Factory Holograms does: every link whose two blocks are there, and either of
     * whose holograms is within the distance plus 16 blocks, even when the far one's panel is not drawn (its line
     * then meets where its compact panel would put the icon).
     */
    private void drawLinks(final Minecraft mc, final HologramStore store, final List<Visible> visible,
        @Nullable final Visible best, final int dim, final long now, final float partial, final float yaw,
        final float pitch, final double camX, final double camY, final double camZ, final Fmt.RateUnit unit,
        final FontRenderer font) {
        final long started = System.nanoTime();
        final PlannerSettings.HologramLines mode = PlannerSettings.hologramLines();
        refreshLinks(mc, store, dim, mode != PlannerSettings.HologramLines.OFF);
        if (mode == PlannerSettings.HologramLines.OFF || links.isEmpty()) return;
        final double time = now + partial;
        float alpha = 1f;
        final boolean focusMode = mode == PlannerSettings.HologramLines.FOCUS;
        if (focusMode) {
            if (best != null) {
                focus = best.h;
                focusAt = time;
                final boolean onIt = best.hitU >= 0;
                focusPort = onIt && hoveredIcon != null ? best.p.portOf(hoveredIcon) : null;
                focusRecipe = onIt ? best.p.recipeAt(best.hitV) : -1;
            }
            final double elapsed = time - focusAt;
            if (focus == null || elapsed < 0 || elapsed >= FOCUS_STAY) return;
            // Looking away drops the icon, not the recipe (Factory Holograms').
            if (best == null) focusPort = null;
            alpha = elapsed <= FOCUS_STAY - FOCUS_FADE ? 1f : (float) ((FOCUS_STAY - elapsed) / FOCUS_FADE);
        }
        byHologram.clear();
        unusable.clear();
        for (final Visible v : visible) byHologram.put(v.h, v);
        final double reach = PlannerSettings.hologramDistance() + 16;
        final HologramLinks.RecipeOf recipeOf = (owner, output, index) -> {
            final Visible v = view(mc, (Hologram) owner, camX, camY, camZ, now, unit, font);
            final HologramLayout.Port port = v == null ? null : v.p.port(output, index);
            return port == null ? -1 : port.recipe();
        };
        final List<HologramLinkPaint.Segment> segments = new ArrayList<>();
        for (final HologramLinks.Link l : links) {
            if (focusMode && !HologramLinks.selects(l, focus, focusPort, focusRecipe, recipeOf)) continue;
            final Hologram ha = (Hologram) l.from()
                .owner(),
                hb = (Hologram) l.to()
                    .owner();
            if (!near(ha, camX, camY, camZ, reach) && !near(hb, camX, camY, camZ, reach)) continue;
            final Visible a = view(mc, ha, camX, camY, camZ, now, unit, font),
                b = view(mc, hb, camX, camY, camZ, now, unit, font);
            if (a == null || b == null) continue;
            final double[] from = endpoint(a, true, l.fromSlot(), yaw, pitch),
                to = endpoint(b, false, l.toSlot(), yaw, pitch);
            segments.add(
                new HologramLinkPaint.Segment(
                    from,
                    to,
                    1f,
                    a.h.color < 0 ? Hyb.SOURCE_INK : 0xFF000000 | HologramColors.line(a.h.color)));
        }
        if (!segments.isEmpty())
            linkPaint.draw(segments, time / 20.0, alpha, PlannerSettings.hologramLinesThroughWalls());
        lap(started, "ar.hologramLinks");
    }

    private static boolean near(final Hologram h, final double x, final double y, final double z, final double range) {
        final double dx = h.x + 0.5 - x, dy = h.y + 0.5 - y, dz = h.z + 0.5 - z;
        return dx * dx + dy * dy + dz * dz <= range * range;
    }

    /**
     * The hologram as a line sees it: as drawn this frame, else (a far one) its compact panel at its anchor; null when
     * its block is not there.
     */
    @Nullable
    private Visible view(final Minecraft mc, final Hologram h, final double camX, final double camY, final double camZ,
        final long now, final Fmt.RateUnit unit, final FontRenderer font) {
        final Visible drawn = byHologram.get(h);
        if (drawn != null) return drawn;
        if (unusable.contains(h)) return null;
        final Entry e = entries.computeIfAbsent(h, k -> new Entry());
        if (!blockOk(mc, h, e, now)) {
            unusable.add(h);
            return null;
        }
        final double[] at = com.gtnhplanner.hologram.HologramPlacement.anchor(h);
        final Visible v = new Visible(h, e, at[0] - camX, at[1] - camY, at[2] - camZ, 1f);
        v.p = panel(h, e, HologramLayout.Mode.COMPACT, unit, now, font);
        byHologram.put(h, v);
        return v;
    }

    /** Where a link meets a panel, relative to the camera: its icon's middle, else the panel's edge. */
    private static double[] endpoint(final Visible v, final boolean output, final int index, final float yaw,
        final float pitch) {
        final HologramLayout.Port port = v.p.port(output, index);
        final double px = port != null ? port.x() : output ? v.p.width() : 0;
        final double py = port != null ? port.y() : v.p.height() / 2.0;
        // The panel is drawn turned by -yaw about Y after pitch about X, scaled -PIXEL, centred on its middle.
        final double lx = -(px - v.p.width() / 2.0) * PIXEL, ly = -(py - v.p.height() / 2.0) * PIXEL;
        final double rp = Math.toRadians(pitch), ry = Math.toRadians(yaw);
        final double y1 = ly * Math.cos(rp), z1 = ly * Math.sin(rp);
        final double x2 = lx * Math.cos(ry) - z1 * Math.sin(ry), z2 = lx * Math.sin(ry) + z1 * Math.cos(ry);
        return new double[] { v.dx + x2, v.dy + y1, v.dz + z2 };
    }

    // endregion

    // region drawing

    private void drawPanel(final Minecraft mc, final HologramLayout.Panel p, final Visible v, final float yaw,
        final float pitch) {
        final FontRenderer font = mc.fontRenderer;
        final float fade = v.fade * (p.dim() ? 0.55f : 1f);
        final float prevX = OpenGlHelper.lastBrightnessX, prevY = OpenGlHelper.lastBrightnessY;
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        try {
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240f, 240f);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glAlphaFunc(GL11.GL_GREATER, 0.001f);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glDepthMask(false);
            GL11.glTranslated(v.dx, v.dy, v.dz);
            GL11.glRotatef(-yaw, 0f, 1f, 0f);
            GL11.glRotatef(pitch, 1f, 0f, 0f);
            GL11.glScalef(-PIXEL, -PIXEL, 0.001f);
            GL11.glTranslatef(-p.width() / 2f, -p.height() / 2f, 0f);

            GL11.glDisable(GL11.GL_TEXTURE_2D);
            final int color = v.h.color;
            final float solid = HologramColors.clampOpacity(v.h.opacity) / 100f;
            rect(
                0,
                0,
                p.width(),
                p.height(),
                color < 0 ? Hyb.RING : 0xFF000000 | HologramColors.frame(color),
                0.9f * fade * solid);
            rect(
                1,
                1,
                p.width() - 1,
                p.height() - 1,
                color < 0 ? Hyb.PICTURE : 0xFF000000 | HologramColors.background(color),
                0.88f * fade * solid);
            for (final HologramLayout.Elem el : p.elems()) {
                switch (el.kind()) {
                    case HAIRLINE -> rect(el.x(), el.y(), el.x() + el.w(), el.y() + el.h(), el.color(), fade);
                    case DOT -> {
                        rect(el.x() - 1, el.y() - 1, el.x() + el.w() + 1, el.y() + el.h() + 1, Hyb.SHADOW, fade);
                        rect(el.x(), el.y(), el.x() + el.w(), el.y() + el.h(), el.color(), fade);
                    }
                    case TIER -> {
                        final Hyb.Tier t = Hyb.tier(el.text());
                        rect(el.x(), el.y(), el.x() + el.w(), el.y() + el.h(), t.border(), fade);
                        rect(el.x() + 1, el.y() + 1, el.x() + el.w() - 1, el.y() + el.h() - 1, t.bg(), fade);
                    }
                    case ICON -> {
                        if (el == hoveredIcon)
                            rect(el.x() - 1, el.y() - 1, el.x() + 17, el.y() + 17, 0xFFFFFF, 0.3f * fade);
                    }
                    default -> {}
                }
            }
            GL11.glColor4f(1f, 1f, 1f, 1f);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            for (final HologramLayout.Elem el : p.elems()) {
                if (el.kind() == HologramLayout.Kind.TEXT)
                    text(font, el.text(), el.x(), el.y(), el.scale(), el.color(), fade);
                else if (el.kind() == HologramLayout.Kind.TIER) {
                    final Hyb.Tier t = Hyb.tier(el.text());
                    text(font, el.text(), el.x() + 3, el.y() + 2, 1f, Hyb.contrastInk(t.bg()), fade);
                }
            }
            setTextureFade(fade);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            for (final HologramLayout.Elem el : p.elems()) {
                if (el.kind() != HologramLayout.Kind.ICON) continue;
                if (el.stack() != null) drawItem(mc, el.stack(), Math.round(el.x()), Math.round(el.y()));
                else if (el.fluid() != null) drawFluid(mc, el.fluid(), el.x(), el.y(), fade);
            }
        } finally {
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, prevX, prevY);
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
        }
    }

    private static void text(final FontRenderer font, final String s, final float x, final float y, final float scale,
        final int argb, final float fade) {
        final int a = Math.round((argb >>> 24) * fade);
        if (a < 8) return;
        GL11.glPushMatrix();
        GL11.glTranslatef(x, y, 0f);
        GL11.glScalef(scale, scale, 1f);
        font.drawString(s, 0, 0, a << 24 | argb & 0xFFFFFF);
        GL11.glPopMatrix();
    }

    private static void rect(final float l, final float t, final float r, final float b, final int color,
        final float alpha) {
        final int a = (color >>> 24) == 0 ? 255 : color >>> 24;
        GL11.glColor4f((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, alpha * a / 255f);
        final Tessellator tess = Tessellator.instance;
        tess.startDrawingQuads();
        tess.addVertex(l, b, 0);
        tess.addVertex(r, b, 0);
        tess.addVertex(r, t, 0);
        tess.addVertex(l, t, 0);
        tess.draw();
    }

    /** A fluid by registry name as its still sprite in its colour. */
    private void drawFluid(final Minecraft mc, final String name, final float x, final float y, final float fade) {
        final Fluid f = FluidRegistry.getFluid(name);
        if (f == null) return;
        final FluidStack stack = new FluidStack(f, 1000);
        final IIcon icon = f.getIcon(stack);
        if (icon == null) return;
        final int c = f.getColor(stack);
        // An item drawn before it can leave another texture unit active, or Angelica's cache holding a texture its
        // popped attributes took back: the atlas goes on unit 0 and is unbound first so that it binds for real.
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        mc.getTextureManager()
            .bindTexture(TextureMap.locationBlocksTexture);
        GL11.glColor4f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, fade);
        final Tessellator tess = Tessellator.instance;
        tess.startDrawingQuads();
        tess.addVertexWithUV(x + 1, y + 15, 0, icon.getMinU(), icon.getMaxV());
        tess.addVertexWithUV(x + 15, y + 15, 0, icon.getMaxU(), icon.getMaxV());
        tess.addVertexWithUV(x + 15, y + 1, 0, icon.getMaxU(), icon.getMinV());
        tess.addVertexWithUV(x + 1, y + 1, 0, icon.getMinU(), icon.getMinV());
        tess.draw();
        GL11.glColor4f(1f, 1f, 1f, 1f);
    }

    /** RenderItem overwrites glColor's alpha; a texture-environment constant fades icons instead. */
    private void setTextureFade(final float fade) {
        fadeColor.clear();
        fadeColor.put(1f)
            .put(1f)
            .put(1f)
            .put(fade);
        fadeColor.flip();
        GL11.glTexEnv(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_COLOR, fadeColor);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL13.GL_COMBINE);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_COMBINE_RGB, GL11.GL_MODULATE);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE0_RGB, GL11.GL_TEXTURE);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE1_RGB, GL13.GL_PRIMARY_COLOR);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_OPERAND0_RGB, GL11.GL_SRC_COLOR);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_OPERAND1_RGB, GL11.GL_SRC_COLOR);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_COMBINE_ALPHA, GL11.GL_MODULATE);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE0_ALPHA, GL11.GL_TEXTURE);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE1_ALPHA, GL13.GL_CONSTANT);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_OPERAND0_ALPHA, GL11.GL_SRC_ALPHA);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_OPERAND1_ALPHA, GL11.GL_SRC_ALPHA);
    }

    private void drawItem(final Minecraft mc, final ItemStack stack, final int x, final int y) {
        if (stack == null || stack.getItem() == null) return;
        final float prevZ = itemRenderer.zLevel;
        final boolean prevTint = blockRenderer.useInventoryTint;
        final float prevX = OpenGlHelper.lastBrightnessX, prevY = OpenGlHelper.lastBrightnessY;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        try {
            // As drawFluid: the item's own atlas must bind for real after the item before it popped its attributes.
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            GL11.glEnable(GL12.GL_RESCALE_NORMAL);
            RenderHelper.enableGUIStandardItemLighting();
            itemRenderer.zLevel = 0f;
            if (!ForgeHooksClient.renderInventoryItem(
                blockRenderer,
                mc.getTextureManager(),
                stack,
                itemRenderer.renderWithColor,
                itemRenderer.zLevel,
                x,
                y)) {
                final Block block = Block.getBlockFromItem(stack.getItem());
                if (block != null && stack.getItemSpriteNumber() == 0
                    && RenderBlocks.renderItemIn3d(block.getRenderType())
                    && block.getRenderBlockPass() == 0) {
                    drawOpaqueBlock(mc, stack, block, x, y);
                } else {
                    itemRenderer.renderItemIntoGUI(mc.fontRenderer, mc.getTextureManager(), stack, x, y);
                }
            }
        } finally {
            itemRenderer.zLevel = prevZ;
            blockRenderer.useInventoryTint = prevTint;
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, prevX, prevY);
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    private void drawOpaqueBlock(final Minecraft mc, final ItemStack stack, final Block block, final int x,
        final int y) {
        mc.getTextureManager()
            .bindTexture(TextureMap.locationBlocksTexture);
        GL11.glEnable(GL11.GL_BLEND);
        OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(GL11.GL_GREATER, 0.001f);
        GL11.glTranslatef(x - 2, y + 3, -3f + itemRenderer.zLevel);
        GL11.glScalef(10f, 10f, 10f);
        GL11.glTranslatef(1f, 0.5f, 1f);
        GL11.glScalef(1f, 1f, -1f);
        GL11.glRotatef(210f, 1f, 0f, 0f);
        GL11.glRotatef(45f, 0f, 1f, 0f);
        if (itemRenderer.renderWithColor) {
            final int c = stack.getItem()
                .getColorFromItemStack(stack, 0);
            GL11.glColor4f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, 1f);
        }
        GL11.glRotatef(-90f, 0f, 1f, 0f);
        blockRenderer.useInventoryTint = itemRenderer.renderWithColor;
        blockRenderer.renderBlockAsItem(block, stack.getItemDamage(), 1f);
    }

    // endregion

    // region the tooltip

    /**
     * The vanilla crosshair again, over the cards (they are drawn after it): as GuiIngame draws it, only when it would
     * show.
     */
    private static void crosshair(final ScaledResolution sr, final Minecraft mc) {
        mc.getTextureManager()
            .bindTexture(Gui.icons);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_ONE_MINUS_DST_COLOR, GL11.GL_ONE_MINUS_SRC_COLOR);
        GL11.glColor4f(1, 1, 1, 1);
        mc.ingameGUI.drawTexturedModalRect(sr.getScaledWidth() / 2 - 7, sr.getScaledHeight() / 2 - 7, 0, 0, 16, 16);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1, 1, 1, 1);
    }

    /**
     * Whether this frame's vanilla crosshair was held back, to be drawn over the cards: drawn twice it would invert
     * itself away where no card covers it.
     */
    private static boolean crosshairHeld;

    @SubscribeEvent(priority = cpw.mods.fml.common.eventhandler.EventPriority.LOWEST)
    public void onCrosshair(final RenderGameOverlayEvent.Pre event) {
        if (event.type != RenderGameOverlayEvent.ElementType.CROSSHAIRS) return;
        event.setCanceled(true);
        crosshairHeld = true;
    }

    /** The tooltip of the icon under the crosshair, by the screen's middle. */
    @SubscribeEvent
    public void onOverlay(final RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL) return;
        final Minecraft mc = Minecraft.getMinecraft();
        // The cards (the Card look), under the tooltip; the crosshair over them.
        HologramCards.INSTANCE.draw(event.resolution, mc);
        if (crosshairHeld) {
            crosshairHeld = false;
            crosshair(event.resolution, mc);
        }
        final HologramLayout.Elem icon = hoveredIcon;
        if (icon == null || lookedAt == null || mc.currentScreen != null || mc.gameSettings.hideGUI) return;
        final List<String> lines = new ArrayList<>();
        if (icon.stack() != null) {
            @SuppressWarnings("unchecked")
            final List<String> tip = icon.stack()
                .getTooltip(mc.thePlayer, mc.gameSettings.advancedItemTooltips);
            lines.addAll(tip);
        } else if (!icon.tip()
            .isEmpty()) lines.add(icon.tip());
        if (lines.isEmpty()) return;
        final String hint = HologramNei.hint(icon);
        if (hint != null) lines.add("§7" + hint);
        final FontRenderer font = mc.fontRenderer;
        final ScaledResolution res = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        int w = 0;
        for (final String s : lines) w = Math.max(w, font.getStringWidth(s));
        final int h = lines.size() * 10 - (lines.size() > 1 ? 0 : 2);
        final int x = res.getScaledWidth() / 2 + 12, y = res.getScaledHeight() / 2 + 12;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        Gui.drawRect(x - 3, y - 3, x + w + 3, y + h + 3, 0xF0100010);
        Gui.drawRect(x - 3, y - 3, x + w + 3, y - 2, 0xFF5000FF);
        for (int i = 0; i < lines.size(); i++) font.drawStringWithShadow(lines.get(i), x, y + i * 10, 0xFFFFFFFF);
        GL11.glPopAttrib();
    }

    // endregion

    /** For the dev harness: how many holograms are being drawn right now is not tracked; this clears the caches. */
    public void clearCaches() {
        entries.clear();
        seenVersion = -1;
        linksVersion = -1;
    }
}

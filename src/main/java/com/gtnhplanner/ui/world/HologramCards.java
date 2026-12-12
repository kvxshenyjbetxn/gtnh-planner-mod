package com.gtnhplanner.ui.world;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.util.glu.GLU;

import com.gtnhplanner.hologram.Hologram;
import com.gtnhplanner.hologram.HologramColors;
import com.gtnhplanner.hologram.HologramLayout;
import com.gtnhplanner.hologram.HologramLinks;
import com.gtnhplanner.hologram.HologramPlacement;
import com.gtnhplanner.ui.PlannerSettings;
import com.gtnhplanner.ui.canvas.WireColors;
import com.gtnhplanner.ui.card.HoloCardView;
import com.gtnhplanner.ui.theme.Fmt;
import com.gtnhplanner.ui.theme.Hyb;

/**
 * The holograms drawn as cards (the gear's Holograms Look: Card; docs/design/holograms.md): each one a flat card of the
 * plan card's family ({@link HoloCardView}) standing just above its hologram's spot on the screen, as
 * {@link PlanOverlay}
 * stands the plan's: the same size within ten blocks and shrinking beyond, popping up as it is looked at, kept clear of
 * the other cards, the machine labels, the wire tags and the corners' panels, a line back to its spot when pushed off
 * it. {@link HologramOverlay} finds what is in range and looked at in the world pass ({@link #frame}); the cards are
 * drawn with the overlay ({@link #draw}).
 */
final class HologramCards {

    static final HologramCards INSTANCE = new HologramCards();

    /** Cards are drawn at this share of their size within this many blocks, shrinking with distance beyond. */
    private static final float FULL_SIZE_WITHIN = 10f, SIZE = 0.55f;
    /** A card pops up from this share of its size as it is looked at. */
    private static final float POP_SIZE = 0.8f;
    /** How solid a card is drawn, at rest and looked at. */
    private static final float SOLID = 0.85f, SOLID_LOOKED = 0.97f;
    /** How quickly a card comes up or goes down: a share of the way a second. */
    private static final float EASE = 12;
    private static final float GHOST_GAP = 4, CARD_GAP = 3;
    /** Most cards laid out and drawn in a frame (the nearest ones). */
    private static final int MAX_CARDS = 48;
    /** Lines in Focus mode stay this long after the hologram was looked at, the last second fading. */
    private static final double FOCUS_STAY = 10, FOCUS_FADE = 1;

    /** A hologram in range this frame, found by {@link HologramOverlay}. */
    static final class Cand {

        final Hologram h;
        final double[] at;
        final double dist;
        final float fade;
        final boolean planGone;

        Cand(final Hologram h, final double[] at, final double dist, final float fade, final boolean planGone) {
            this.h = h;
            this.at = at;
            this.dist = dist;
            this.fade = fade;
            this.planGone = planGone;
        }
    }

    /** What is kept of a hologram between frames. */
    private static final class State {

        float a;
        boolean open;
        boolean planGone;
        HoloCardView.Layout compact, full;
        /** Where it is going {x, y} and where it is drawn now {x, y}, in its own widths and heights from home. */
        final float[] off = new float[4];
        long stamp;
        /** The rectangle drawn last frame (on the frame {@code shown}), what the crosshair is tested against. */
        float lastL, lastT, lastW, lastH;
        long shown = -1;
        /**
         * Recorded when it became looked at, relative to its anchor's point on the screen (so it is the world's, not
         * the screen's): the compact card's rectangle and the open card's, kept while it stays looked at and closes.
         */
        boolean rec;
        float cdx, cdy, cw, ch, odx, ody, ow, oh;

        /** Whether the crosshair is in either recorded rectangle, the anchor being at (ax, ay). */
        boolean insideRec(final float ax, final float ay, final float px, final float py) {
            return in(px, py, ax + cdx, ay + cdy, cw, ch) || in(px, py, ax + odx, ay + ody, ow, oh);
        }

        boolean covers(final float px, final float py) {
            return in(px, py, lastL, lastT, lastW, lastH);
        }

        /** Inside a rectangle grown by {@link #HOLD} on every side (the looked-at test only, never layout). */
        private static boolean in(final float px, final float py, final float x, final float y, final float w,
            final float h) {
            return px >= x - HOLD && px < x + w + HOLD && py >= y - HOLD && py < y + h + HOLD;
        }
    }

    /** A card this frame. */
    private static final class Slot {

        final Cand c;
        final State st;
        HoloCardView.Layout lay;
        float alpha, scale, w, h, sx, sy, bx, by, left, top;
        /** Its anchor's point on the screen this frame, and the open card's size when it is to be recorded. */
        float ax, ay, ow, oh;
        /** Where its line ends on the screen: its block's middle. */
        float px, py;
        float[] rect;
        boolean big, home, record;

        Slot(final Cand c, final State st) {
            this.c = c;
            this.st = st;
        }

        boolean covers(final float px, final float py) {
            return px >= left && px < left + w && py >= top && py < top + h;
        }
    }

    private final FloatBuffer modelview = BufferUtils.createFloatBuffer(16),
        projection = BufferUtils.createFloatBuffer(16);
    private final IntBuffer viewport = BufferUtils.createIntBuffer(16);
    private final FloatBuffer out = BufferUtils.createFloatBuffer(3);
    private double camX, camY, camZ;

    private final Map<Hologram, State> states = new IdentityHashMap<>();
    private int version = -1;
    private long frameNo, laidOut, lastAt;
    /** This frame's world pass, or none (nothing to draw). */
    private boolean valid;
    private List<Cand> cands = List.of();
    private List<HologramLinks.Link> links = List.of();
    @Nullable
    private Hologram blockLooked;
    /**
     * The card the crosshair is on, kept for {@link #GRACE} ms after it leaves: a card being read stays up. Decided
     * from the rectangle each card was drawn at last frame, never from the one this frame's decision changes.
     */
    @Nullable
    private Hologram holder;
    private long holderUntil;
    private static final long GRACE = 500;
    /** The margin round a card's hold rectangles, in GUI pixels. */
    private static final float HOLD = 12;

    // Focus mode's lines: the hologram last looked at, when, and what of it the crosshair was on.
    @Nullable
    private Hologram focus;
    private double focusAt = -1e9;
    @Nullable
    private HologramLayout.Port focusPort;
    private int focusRecipe = -1;

    private HologramCards() {}

    /** A new frame's world pass begins: nothing is drawn unless {@link #frame} is called. */
    void begin() {
        valid = false;
    }

    /**
     * The world pass: the holograms in range, the one the crosshair is on by its block (or the view ray through
     * walls), the lines between them, and the camera's matrices for projecting.
     */
    void frame(final List<Cand> list, @Nullable final Hologram looked, final List<HologramLinks.Link> matches,
        final int storeVersion) {
        modelview.clear();
        projection.clear();
        viewport.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, modelview);
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, projection);
        GL11.glGetInteger(GL11.GL_VIEWPORT, viewport);
        camX = WorldMarks.cameraX();
        camY = WorldMarks.cameraY();
        camZ = WorldMarks.cameraZ();
        if (storeVersion != version) {
            version = storeVersion;
            states.clear();
        }
        cands = list;
        blockLooked = looked;
        links = matches;
        valid = true;
    }

    // region drawing

    /** Draws the cards; true when it drew any card or tag. */
    boolean draw(final ScaledResolution sr, final Minecraft mc) {
        if (!valid || mc.currentScreen != null || mc.gameSettings.hideGUI || cands.isEmpty()) {
            holder = null;
            if (valid && cands.isEmpty()) lastAt = 0;
            return false;
        }
        final long started = System.nanoTime();
        final long nowNs = System.nanoTime();
        final float step = lastAt == 0 ? 1 : Math.min(1, (nowNs - lastAt) / 1e9f * EASE);
        lastAt = nowNs;
        frameNo++;
        final float cx = sr.getScaledWidth() / 2f, cy = sr.getScaledHeight() / 2f;
        // The card looked at: the crosshair on its block or the ray through it, or in the compact card or the open one
        // (the recorded rectangles, moved with the card's anchor; before it is recorded, where it was drawn last
        // frame). It stays so for GRACE ms after none of these holds. Only last frame's or recorded rectangles are
        // used, never the one this frame's decision is about to change.
        final long nowMs = System.currentTimeMillis();
        boolean holderOn = false, blockOn = false;
        Hologram nearestOn = null;
        double coverDist = Double.MAX_VALUE;
        for (final Cand c : cands) {
            final State st = states.get(c.h);
            boolean on = c.h == blockLooked;
            if (st != null && st.rec) {
                final float[] an = anchorOf(c, sr, mc);
                if (an == null) {
                    // Its anchor is off the screen or behind the camera: let go at once.
                    st.rec = false;
                    if (c.h == holder) {
                        holder = null;
                        holderUntil = 0;
                    }
                    continue;
                }
                on |= st.insideRec(an[0], an[1], cx, cy);
            } else if (st != null) on |= st.shown == frameNo - 1 && st.covers(cx, cy);
            if (!on) continue;
            if (c.h == holder) holderOn = true;
            if (c.h == blockLooked) blockOn = true;
            if (c.dist < coverDist) {
                nearestOn = c.h;
                coverDist = c.dist;
            }
        }
        final Hologram cover = holderOn ? holder : blockOn ? blockLooked : nearestOn;
        if (cover != null) {
            holder = cover;
            holderUntil = nowMs + GRACE;
        } else if (nowMs > holderUntil) holder = null;
        final Hologram looked = holder;
        final Fmt.RateUnit unit = PlannerSettings.rateUnit();
        final float screenArea = sr.getScaledWidth() * sr.getScaledHeight();
        final java.util.function.ToIntFunction<String> measure = Hyb::width;

        final List<Cand> near = new ArrayList<>(cands);
        near.sort(Comparator.comparingDouble(c -> c.dist));
        final List<Slot> slots = new ArrayList<>();
        for (final Cand c : near) {
            if (slots.size() >= MAX_CARDS && c.h != looked) continue;
            final State st = states.computeIfAbsent(c.h, k -> new State());
            st.stamp = frameNo;
            st.a += ((c.h == looked ? 1 : 0) - st.a) * step;
            if (st.a > 0.55f) st.open = true;
            else if (st.a < 0.45f) st.open = false;
            // Closed again at its compact home: the recorded places are let go.
            if (st.rec && c.h != looked && st.a < 0.02f) st.rec = false;
            final Slot s = new Slot(c, st);
            s.lay = layoutOf(st, c, measure);
            final double[] box = { c.h.x, c.h.y, c.h.z, c.h.x + 1, c.h.y + 1, c.h.z + 1 };
            s.rect = screenBox(box, sr, mc);
            final float[] r = s.rect;
            if (r == null || r[2] < 0 || r[0] > sr.getScaledWidth() || r[3] < 0 || r[1] > sr.getScaledHeight()) {
                st.rec = false;
                if (c.h == holder) holder = null;
                continue;
            }
            final float[] v = onScreen(r, sr);
            s.big = v != null
                && ((v[2] - v[0]) * (v[3] - v[1]) > 0.22f * screenArea || v[3] - v[1] > 0.5f * sr.getScaledHeight());
            // Sized as the plan's cards: full size near, shrinking with distance, popping up as it is looked at.
            s.scale = (float) (SIZE * Math.min(1, FULL_SIZE_WITHIN / Math.max(0.5, c.dist)))
                * (POP_SIZE + (1 - POP_SIZE) * st.a);
            if (s.scale <= 0.02f) continue;
            s.alpha = c.fade * (SOLID + (SOLID_LOOKED - SOLID) * st.a);
            s.w = s.lay.w * s.scale;
            s.h = s.lay.h * s.scale;
            final float[] spot = screen(c.at[0], c.at[1], c.at[2], sr, mc);
            s.ax = spot != null ? spot[0] : (r[0] + r[2]) / 2;
            s.ay = spot != null ? spot[1] : r[1];
            if (c.h == looked && !st.rec) {
                // Becoming looked at: the open card's size, for recording where it opens (arrange does).
                if (st.full == null) st.full = openLayout(c, measure);
                final float base = (float) (SIZE * Math.min(1, FULL_SIZE_WITHIN / Math.max(0.5, c.dist)));
                s.record = true;
                s.ow = st.full.w * base;
                s.oh = st.full.h * base;
            }
            if (s.big) {
                // Close up, the block fills the view: the card stands by the crosshair, up and to the right.
                s.sx = s.bx = cx + 16 + s.w / 2;
                s.sy = s.by = cy - 16 - s.h / 2;
            } else {
                s.bx = spot != null ? spot[0] : (r[0] + r[2]) / 2;
                s.by = spot != null ? spot[1] : r[1];
                s.sx = s.bx;
                s.sy = s.by - GHOST_GAP - s.h / 2;
            }
            if (s.big) {
                s.px = s.bx;
                s.py = s.by;
            } else {
                final double[] mid = HologramPlacement.blockCentre(c.h);
                final float[] pin = screen(mid[0], mid[1], mid[2], sr, mc);
                s.px = pin != null ? pin[0] : (r[0] + r[2]) / 2;
                s.py = pin != null ? pin[1] : (r[1] + r[3]) / 2;
            }
            slots.add(s);
        }
        states.values()
            .removeIf(st -> st.stamp < frameNo - 120);
        // The one looked at takes its place first, then the rest nearest first.
        slots.sort(
            Comparator.comparingInt((Slot s) -> s.c.h == looked ? 0 : 1)
                .thenComparingDouble(s -> s.c.dist));
        arrange(slots, looked, sr);
        for (final Slot s : slots) {
            s.st.lastL = s.left;
            s.st.lastT = s.top;
            s.st.lastW = s.w;
            s.st.lastH = s.h;
            s.st.shown = frameNo;
        }

        // What the crosshair is on: the nearest card it is over (the one drawn on top).
        Slot over = null;
        for (final Slot s : slots) if (over == null && s.covers(cx, cy)) over = s;
        HologramLayout.Elem hover = null;
        float hoverU = -1, hoverV = -1;
        if (over != null) {
            hoverU = (cx - over.left) / over.scale;
            hoverV = (cy - over.top) / over.scale;
            if (over.st.open) hover = over.lay.iconAt(hoverU, hoverV);
        }
        HologramOverlay.INSTANCE.hover(hover, looked);

        // Far to near, the one looked at last (and ringed).
        slots.sort(
            Comparator.comparingInt((Slot s) -> s.c.h == looked ? 1 : 0)
                .thenComparingDouble(s -> -s.c.dist));
        // The lines and their tags (as the plan's wires): the lines under the cards, the tags over them.
        final List<HRun> runs = linkRuns(slots, looked, over, hover, hoverV, unit, sr);
        final int labels = PlannerSettings.arWireLabels();
        for (final HRun r : runs) {
            r.tag = r.vis != null && (labels == PlannerSettings.WIRE_LABELS_ALWAYS
                || labels == PlannerSettings.WIRE_LABELS_LOOKED && (r.key.equals(litKey) || r.a.c.h == looked
                    || r.b.c.h == looked
                    || r.a.st.a > TAG_FROM
                    || r.b.st.a > TAG_FROM));
        }
        if (!runs.isEmpty()) placer.place(runs, tagRoom(slots, sr));
        // What the crosshair is on: a tag, else (looking at no card) the line within reach.
        HRun lit = null;
        for (final HRun r : runs) if (r.tag && r.covers(cx, cy)) lit = r;
        if (lit == null && looked == null && over == null) {
            float nearest = WIRE_REACH;
            for (final HRun r : runs) {
                final float d = PlanOverlay.distance(cx, cy, r.ax, r.ay, r.bx, r.by);
                if (d < nearest) {
                    nearest = d;
                    lit = r;
                }
            }
        }
        litKey = lit == null ? null : lit.key;
        Hyb.beginBatch();
        for (final HRun r : runs) {
            Hyb.fadeOut = 1 - r.alpha;
            WireArt.wire(r.ax, r.ay, r.bx, r.by, r.scale, r.colour, r.flowing, r == lit, r.arrows);
        }
        Hyb.fadeOut = 0;
        Hyb.endBatch();
        for (final Slot s : slots) {
            final boolean ringed = s.c.h == looked;
            Hyb.fadeOut = 1 - s.alpha;
            card(s, ringed, unit, s == over ? hover : null);
        }
        for (final HRun r : runs) if (r.tag && r != lit) {
            Hyb.fadeOut = 1 - r.alpha;
            tag(r, false);
        }
        if (lit != null && labels != PlannerSettings.WIRE_LABELS_OFF) {
            Hyb.fadeOut = 1 - lit.alpha;
            tag(lit, true);
        }
        Hyb.fadeOut = 0;
        GL11.glColor4f(1, 1, 1, 1);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        if (com.gtnhplanner.dev.DevPerf.on())
            com.gtnhplanner.dev.DevPerf.time("ar.holoCards", System.nanoTime() - started);
        return !slots.isEmpty() || !runs.isEmpty();
    }

    private HoloCardView.Layout layoutOf(final State st, final Cand c,
        final java.util.function.ToIntFunction<String> m) {
        if (st.planGone != c.planGone) {
            st.planGone = c.planGone;
            st.compact = null;
            st.full = null;
        }
        if (st.open) {
            if (st.full == null) st.full = openLayout(c, m);
            return st.full;
        }
        if (st.compact == null) st.compact = HoloCardView.layout(c.h, false, c.planGone, m);
        return st.compact;
    }

    /** The open card, with the hint that its icons take NEI's keys (when those are usable). */
    private static HoloCardView.Layout openLayout(final Cand c, final java.util.function.ToIntFunction<String> m) {
        return HoloCardView.layout(c.h, true, c.planGone, m, HologramNei.cardHint());
    }

    /**
     * A card where the layout put it, off its spot, with a line from its nearest edge to its block's middle, ending in
     * a pin.
     */
    private static void card(final Slot p, final boolean ringed, final Fmt.RateUnit unit,
        @Nullable final HologramLayout.Elem hover) {
        if (!p.home) {
            final int line = ringed ? 0x90000000 | Hyb.LIT & 0xFFFFFF : 0x90A4A8B0;
            final float ex = Math.max(p.left, Math.min(p.left + p.w, p.px)),
                ey = Math.max(p.top, Math.min(p.top + p.h, p.py));
            if (Math.hypot(p.px - ex, p.py - ey) > 1) WireArt.band(ex, ey, p.px, p.py, 2, line);
            Hyb.rect(p.px - 2, p.py - 2, 4, 4, line);
        }
        GL11.glPushMatrix();
        GL11.glTranslatef(Math.round(p.left), Math.round(p.top), 0);
        GL11.glScalef(p.scale, p.scale, 1);
        HoloCardView.draw(p.lay, p.c.h, ringed, unit, hover);
        GL11.glPopMatrix();
    }

    // endregion

    // region the lines

    /**
     * How far the crosshair reaches to a line, in GUI pixels; a line's tag shows once a card it joins is this looked
     * at.
     */
    private static final float WIRE_REACH = 24, TAG_FROM = 0.3f;

    /** What a resource looks like on a line: its icon, name and the wire colour the board gives it (0: none). */
    private record Look(@Nullable ItemStack item, @Nullable FluidStack fluid, String name, int colour) {}

    private final Map<HologramLinks.Res, Look> looks = new HashMap<>();
    private final TagPlacer placer = new TagPlacer();
    /** The line the crosshair was on last frame (its tag shows in Where-you-look mode). */
    @Nullable
    private String litKey;

    /**
     * A line between two holograms' cards this frame, as the plan's wires are: its ends on the screen (moved aside into
     * its lane), the arrowheads sliding to the taker, and its tag.
     */
    private static final class HRun extends WireTag {

        final Slot a, b;
        final float ax, ay, bx, by, alpha;
        final List<float[]> arrows;
        final int colour;
        final boolean flowing;
        final Look look;
        final String name, rate;
        /** The links it draws as one (one for a plain line); a bundle's tag rows, and whether it is open. */
        int members = 1;
        List<WireArt.Row> rows = List.of();
        boolean open;

        boolean bundle() {
            return members > 1;
        }

        HRun(final String key, final Slot a, final Slot b, final float[] from, final float[] to, final float scale,
            final float alpha, final List<float[]> arrows, final int colour, final boolean flowing, final Look look,
            final String name, final String rate) {
            super(key, scale);
            this.a = a;
            this.b = b;
            this.ax = from[0];
            this.ay = from[1];
            this.bx = to[0];
            this.by = to[1];
            this.alpha = alpha;
            this.arrows = arrows;
            this.colour = colour;
            this.flowing = flowing;
            this.look = look;
            this.name = name;
            this.rate = rate;
        }
    }

    private Look lookOf(final HologramLinks.Res from, final HologramLinks.Res to) {
        final HologramLinks.Res res = from.item() != null && from.damage() == HologramLinks.WILDCARD ? to : from;
        Look look = looks.get(res);
        if (look != null) return look;
        if (looks.size() > 256) looks.clear();
        ItemStack stack = null;
        FluidStack fluid = null;
        String name = "";
        if (res.fluid() != null) {
            final Fluid f = FluidRegistry.getFluid(res.fluid());
            if (f != null) {
                fluid = new FluidStack(f, 1000);
                name = fluid.getLocalizedName();
            } else name = res.fluid();
        } else if (res.item() instanceof Item item) {
            stack = new ItemStack(item, 1, res.damage() == HologramLinks.WILDCARD ? 0 : res.damage());
            name = stack.getDisplayName();
        }
        look = new Look(stack, fluid, name, WireColors.of(stack, res.fluid()));
        looks.put(res, look);
        return look;
    }

    /**
     * The lines between the holograms drawn (as the panels': none, the looked-at one's, all), flat on the screen as the
     * plan's wires are ({@link WireArt}): the resource's colour, the maker's output side to the taker's input side,
     * arrowheads sliding towards the taker, several between one pair side by side in lanes. Empty with the lines off.
     */
    private List<HRun> linkRuns(final List<Slot> slots, @Nullable final Hologram looked, @Nullable final Slot over,
        @Nullable final HologramLayout.Elem hover, final float hoverV, final Fmt.RateUnit unit,
        final ScaledResolution sr) {
        final PlannerSettings.HologramLines mode = PlannerSettings.hologramLines();
        final List<HRun> out = new ArrayList<>();
        if (mode == PlannerSettings.HologramLines.OFF || links.isEmpty()) return out;
        final double time = System.currentTimeMillis() / 1000.0;
        float alpha = 1f;
        final boolean focusMode = mode == PlannerSettings.HologramLines.FOCUS;
        if (focusMode) {
            if (looked != null) {
                focus = looked;
                focusAt = time;
                final Slot f = slotOf(slots, looked);
                final boolean onIt = over != null && over.c.h == looked;
                focusPort = onIt && hover != null && f != null ? f.lay.portOf(hover) : null;
                focusRecipe = onIt && f != null ? f.lay.recipeAt(hoverV) : -1;
            }
            final double elapsed = time - focusAt;
            if (focus == null || elapsed < 0 || elapsed >= FOCUS_STAY) return out;
            if (looked == null) focusPort = null;
            alpha = elapsed <= FOCUS_STAY - FOCUS_FADE ? 1f : (float) ((FOCUS_STAY - elapsed) / FOCUS_FADE);
        }
        final HologramLinks.RecipeOf recipeOf = (owner, output, index) -> {
            final Slot s = slotOf(slots, (Hologram) owner);
            final HologramLayout.Port port = s == null ? null : s.lay.port(output, index);
            return port == null ? -1 : port.recipe();
        };
        final List<HologramLinks.Link> shown = new ArrayList<>();
        for (final HologramLinks.Link l : links)
            if (!focusMode || HologramLinks.selects(l, focus, focusPort, focusRecipe, recipeOf)) shown.add(l);
        final float sw = sr.getScaledWidth(), sh = sr.getScaledHeight();
        // The links from one hologram to another are one line; lines of a pair of holograms go side by side.
        for (final WireBundles.Bundle<HologramLinks.Link> bundle : WireBundles.group(
            shown,
            l -> l.from()
                .owner(),
            l -> l.to()
                .owner())) {
            final HRun r = run(bundle.members(), bundle.lane(), alpha, time, slots, unit, sw, sh, looked);
            if (r != null) out.add(r);
        }
        return out;
    }

    @Nullable
    private HRun run(final List<HologramLinks.Link> members, final float lane, final float alpha, final double clock,
        final List<Slot> slots, final Fmt.RateUnit unit, final float sw, final float sh,
        @Nullable final Hologram looked) {
        final HologramLinks.Link l = members.get(0);
        final boolean bundle = members.size() > 1;
        final Hologram ha = (Hologram) l.from()
            .owner(),
            hb = (Hologram) l.to()
                .owner();
        final Slot a = slotOf(slots, ha), b = slotOf(slots, hb);
        if (a == null || b == null) return null;
        final float[] from = edge(a, true, l.fromSlot()), to = edge(b, false, l.toSlot());
        if (bundle) {
            // One line level with the middle of the wires it stands for.
            float fy = 0, ty = 0;
            for (final HologramLinks.Link m : members) {
                fy += edge(a, true, m.fromSlot())[1];
                ty += edge(b, false, m.toSlot())[1];
            }
            from[1] = fy / members.size();
            to[1] = ty / members.size();
        }
        final float len = (float) Math.hypot(to[0] - from[0], to[1] - from[1]);
        if (len < 4) return null;
        final float scale = (a.scale + b.scale) / 2;
        // Lanes: a step across the line, measured the same way for both directions of a pair.
        final boolean forward = System.identityHashCode(ha) < System.identityHashCode(hb);
        final float ux = (forward ? to[0] - from[0] : from[0] - to[0]) / len,
            uy = (forward ? to[1] - from[1] : from[1] - to[1]) / len;
        final float step = lane * (WireArt.lineWidth(scale) + 2 + Math.max(3, 10 * scale));
        final float ox = -uy * step, oy = ux * step;
        from[0] += ox;
        from[1] += oy;
        to[0] += ox;
        to[1] += oy;
        final Look look = lookOf(l);
        final Fmt.RateUnit u = unit;
        final double first = flowOf(l, u);
        final boolean flowing = bundle ? members.stream()
            .anyMatch(m -> flowOf(m, u) != 0) : first != 0;
        final String rate = rateOf(l, unit);
        final int colour = bundle ? BUNDLE_COLOUR
            : look.colour() != 0 ? 0xFF000000 | look.colour()
                : ha.color < 0 ? Hyb.SOURCE_INK : 0xFF000000 | HologramColors.line(ha.color);
        // Arrowheads set out along the line by the blocks between the two holograms, as the plan's wires' are.
        final double dx = ha.x - hb.x, dy = ha.y - hb.y, dz = ha.z - hb.z;
        final double world = Math.sqrt(dx * dx + dy * dy + dz * dz);
        final float ex = to[0] - from[0], ey = to[1] - from[1], el = (float) Math.hypot(ex, ey);
        final List<float[]> arrows = new ArrayList<>();
        for (final double[] spot : WireArt.arrowSpots(world, clock, 0, 1)) {
            final float t = (float) spot[0];
            arrows.add(new float[] { from[0] + ex * t, from[1] + ey * t, ex / el, ey / el, (float) spot[1] });
        }
        final String key = bundle ? System.identityHashCode(ha) + "/" + System.identityHashCode(hb) + "/bundle"
            : System.identityHashCode(ha) + "/" + System.identityHashCode(hb) + "/" + l.fromSlot() + "/" + l.toSlot();
        final HRun r = new HRun(
            key,
            a,
            b,
            from,
            to,
            scale,
            alpha * Math.min(a.alpha, b.alpha),
            arrows,
            colour,
            flowing,
            look,
            Hyb.fit(look.name(), 120),
            rate);
        if (bundle) {
            r.members = members.size();
            r.open = key.equals(litKey) || ha == looked || hb == looked;
            final List<WireArt.Row> rows = new ArrayList<>(members.size());
            for (final HologramLinks.Link m : members) {
                final Look ml = lookOf(m);
                rows.add(new WireArt.Row(ml.item(), ml.fluid(), false, true, rateOf(m, unit), Hyb.fit(ml.name(), 120)));
            }
            r.rows = rows;
            r.tw = WireArt.bundleWidth(rows, rows.size(), r.open) * scale;
            r.th = WireArt.bundleHeight(rows.size(), r.open) * scale;
        } else {
            r.tw = WireArt.tagWidth(r.name, rate) * scale;
            r.th = WireArt.TAG_H * scale;
        }
        // On its own line, on the part of it on the screen; lines sharing a pair of cards have theirs staggered along.
        final float hw = r.tw / 2 + 2, hh = r.th / 2 + 2;
        r.vis = PlanOverlay.clip(from[0], from[1], to[0], to[1], hw, hh, sw - hw, sh - hh);
        final float share = Math.max(0.12f, Math.min(0.88f, 0.5f + lane * 0.2f));
        r.anchorX = r.vis == null ? (from[0] + to[0]) / 2 : r.vis[0] + (r.vis[2] - r.vis[0]) * share;
        r.anchorY = r.vis == null ? (from[1] + to[1]) / 2 : r.vis[1] + (r.vis[3] - r.vis[1]) * share;
        r.tx = r.anchorX - r.tw / 2;
        r.ty = r.anchorY - r.th / 2;
        r.ux = ex / el;
        r.uy = ey / el;
        return r;
    }

    /** The colour of a line carrying several links. */
    private static final int BUNDLE_COLOUR = 0xFFB8BBC4;

    private Look lookOf(final HologramLinks.Link l) {
        return lookOf(
            l.from()
                .outputs()
                .get(l.fromSlot()),
            l.to()
                .inputs()
                .get(l.toSlot()));
    }

    /** What flows: the smaller of what the maker makes and the taker takes, as far as their cards say. */
    private static double flowOf(final HologramLinks.Link l, final Fmt.RateUnit unit) {
        final double ma = HologramLinks.rateOf(
            (Hologram) l.from()
                .owner(),
            true,
            l.fromSlot()),
            mb = HologramLinks.rateOf(
                (Hologram) l.to()
                    .owner(),
                false,
                l.toSlot());
        return ma >= 0 && mb >= 0 ? Math.min(ma, mb) : Math.max(ma, mb);
    }

    private String rateOf(final HologramLinks.Link l, final Fmt.RateUnit unit) {
        final double flow = flowOf(l, unit);
        return flow < 0 ? "" : Fmt.rate(flow, unit, lookOf(l).fluid() != null);
    }

    private static void tag(final HRun r, final boolean lit) {
        if (r.bundle()) {
            WireArt.bundleTag(r, BUNDLE_COLOUR, lit, r.rows, r.members, r.open);
            return;
        }
        final Look k = r.look;
        WireArt.tag(r, r.colour, lit, true, k.item(), k.fluid(), false, r.rate, r.name, true);
    }

    /** What a tag keeps clear of ({x0, y0, x1, y1}): the plan overlay's, the corners' panels, the cards, the blocks. */
    private static List<float[]> tagRoom(final List<Slot> slots, final ScaledResolution sr) {
        final List<float[]> boxes = new ArrayList<>();
        for (final float[] t : PlanOverlay.taken()) boxes.add(new float[] { t[0], t[1], t[0] + t[2], t[1] + t[3] });
        for (final int[] b : new int[][] { Minimap.bounds(sr), PinList.bounds(), PlacementKeys.stripBounds(),
            LinkPicker.titleBounds() }) if (b != null) boxes.add(new float[] { b[0], b[1], b[0] + b[2], b[1] + b[3] });
        for (final Slot s : slots) {
            boxes.add(new float[] { s.left, s.top, s.left + s.w, s.top + s.h });
            if (s.rect != null && !s.big && s.st.a > 0.5f) boxes.add(s.rect);
        }
        return boxes;
    }

    @Nullable
    private static Slot slotOf(final List<Slot> slots, final Hologram h) {
        for (final Slot s : slots) if (s.c.h == h) return s;
        return null;
    }

    /** Where a line meets a card, on the screen: its output (right) or input (left) edge, level with the row's tile. */
    private static float[] edge(final Slot s, final boolean output, final int index) {
        final HologramLayout.Port port = s.st.open ? s.lay.port(output, index) : null;
        final float y = port != null ? s.top + port.y() * s.scale : s.top + s.h / 2;
        return new float[] { output ? s.left + s.w : s.left, y };
    }

    // endregion

    // region making room

    /**
     * Moves cards out of each other's way as {@link PlanOverlay} does its own: the one looked at first, then nearest
     * first, each keeps where it is (at home, just above its spot) while that is clear and otherwise takes the clear
     * place nearest home, aside, up or down past its block, a line pointing back to it. Clear is on the screen and off
     * the cards already placed, the plan overlay's cards, labels and wire tags, the corners' panels, its own block and
     * the block looked at. A card goes home again once that is clear, and moves quickly rather than gliding.
     */
    private void arrange(final List<Slot> slots, @Nullable final Hologram looked, final ScaledResolution sr) {
        final long now = System.currentTimeMillis();
        final float ease = laidOut == 0 ? 1 : (float) (1 - Math.exp(-(now - laidOut) / 50.0));
        laidOut = now;
        final float sw = sr.getScaledWidth(), sh = sr.getScaledHeight();
        final List<float[]> taken = new ArrayList<>(PlanOverlay.taken());
        for (final int[] b : new int[][] { Minimap.bounds(sr), PinList.bounds(), PlacementKeys.stripBounds(),
            LinkPicker.titleBounds() }) if (b != null) taken.add(new float[] { b[0], b[1], b[2], b[3] });
        final List<Slot> keep = new ArrayList<>();
        for (final Slot s : slots) {
            if (s.rect != null && !s.big && s.st.a > 0.5f && s.c.h == looked) keep.add(s);
        }
        for (final Slot p : slots) {
            if (p.st.rec) {
                // Looked at, or closing: between its compact place and the open one, both the world's (an offset from
                // its anchor's point this frame), kept on the screen. The offsets follow so it eases on from here once
                // let go, and the others move round it.
                final State st = p.st;
                final float t = Math.max(0, Math.min(1, st.a));
                final float ccx = p.ax + st.cdx + st.cw / 2, ccy = p.ay + st.cdy + st.ch / 2,
                    ocx = p.ax + st.odx + st.ow / 2, ocy = p.ay + st.ody + st.oh / 2;
                final float[] o = st.off;
                p.left = Math.max(2, Math.min(sw - 2 - p.w, ccx + (ocx - ccx) * t - p.w / 2));
                p.top = Math.max(2, Math.min(sh - 2 - p.h, ccy + (ocy - ccy) * t - p.h / 2));
                o[0] = o[2] = (p.left - p.sx + p.w / 2) / p.w;
                o[1] = o[3] = (p.sy - p.h / 2 - p.top) / p.h;
                p.bx = p.ax;
                p.by = p.ay;
                final float gap = p.by - (p.top + p.h);
                p.home = p.bx >= p.left - 1 && p.bx <= p.left + p.w + 1 && gap >= -1 && gap <= GHOST_GAP + 2;
                taken.add(new float[] { p.left, p.top, p.w, p.h });
                continue;
            }
            final float[] own = p.big ? new float[] { -1e6f, -1e6f, 0, 0 } : around(p.rect);
            final List<float[]> others = new ArrayList<>(taken);
            for (final Slot k : keep) if (k != p) others.add(around(k.rect));
            final float[] o = p.st.off;
            float bestX = o[0], bestY = o[1];
            final boolean clear = clear(p, bestX, bestY, others, own, sw, sh);
            final float now0 = cost(p, bestX, bestY);
            if (!clear || now0 > 0) {
                // A clear place, nearest home first; where it is now is clear too, only one much nearer home.
                float best = clear ? now0 * 0.6f : Float.MAX_VALUE;
                final float across = 1.5f + own[2] / p.w / 2, down = 1.5f + own[3] / p.h;
                final float stepX = Math.max(0.125f, across / 20), stepY = Math.max(0.25f, (down + 1.5f) / 28);
                for (int j = -(int) (down / stepY); j * stepY <= 1.5f; j++)
                    for (int i = -(int) (across / stepX); i * stepX <= across; i++) {
                        final float dx = i * stepX, dy = j * stepY, c = cost(p, dx, dy);
                        if (c < best && clear(p, dx, dy, others, own, sw, sh)) {
                            best = c;
                            bestX = dx;
                            bestY = dy;
                        }
                    }
            }
            o[0] = bestX;
            o[1] = bestY;
            o[2] += (o[0] - o[2]) * ease;
            o[3] += (o[1] - o[3]) * ease;
            p.left = Math.max(2, Math.min(sw - 2 - p.w, p.sx + o[2] * p.w - p.w / 2));
            p.top = Math.max(2, Math.min(sh - 2 - p.h, p.sy - o[3] * p.h - p.h / 2));
            final float gap = p.by - (p.top + p.h);
            p.home = p.bx >= p.left - 1 && p.bx <= p.left + p.w + 1 && gap >= -1 && gap <= GHOST_GAP + 2;
            taken.add(new float[] { p.sx + o[0] * p.w - p.w / 2, p.sy - o[1] * p.h - p.h / 2, p.w, p.h });
            if (p.record) {
                // Looked at from now: its compact card where it stands, and the open one up and to the right of the
                // crosshair (as the plan overlay's), both as offsets from the anchor's point.
                final State st = p.st;
                st.cdx = p.left - p.ax;
                st.cdy = p.top - p.ay;
                st.cw = p.w;
                st.ch = p.h;
                final float ol = Math.max(2, Math.min(sw - 2 - p.ow, sw / 2 + 16)),
                    ot = Math.max(2, Math.min(sh - 2 - p.oh, sh / 2 - 16 - p.oh));
                st.odx = ol - p.ax;
                st.ody = ot - p.ay;
                st.ow = p.ow;
                st.oh = p.oh;
                st.rec = true;
            }
        }
    }

    /** A block's rectangle on the screen {x0, y0, x1, y1} with room around it, as {x, y, w, h}. */
    private static float[] around(final float[] r) {
        return new float[] { r[0] - GHOST_GAP, r[1] - GHOST_GAP, r[2] - r[0] + 2 * GHOST_GAP,
            r[3] - r[1] + 2 * GHOST_GAP };
    }

    /** How far from home an offset takes a card; going up costs a little more than going aside, down more again. */
    private static float cost(final Slot p, final float dx, final float dy) {
        return Math.abs(dx) * p.w + (dy >= 0 ? 1.15f : 1.4f) * Math.abs(dy) * p.h;
    }

    private static boolean clear(final Slot p, final float dx, final float dy, final List<float[]> taken,
        final float[] own, final float sw, final float sh) {
        final float x = p.sx + dx * p.w - p.w / 2, y = p.sy - dy * p.h - p.h / 2;
        if (p.w < sw - 4 && (x < 2 || x + p.w > sw - 2) || p.h < sh - 4 && (y < 2 || y + p.h > sh - 2)) return false;
        if (x < own[0] + own[2] - 0.5f && own[0] + 0.5f < x + p.w
            && y < own[1] + own[3] - 0.5f
            && own[1] + 0.5f < y + p.h) return false;
        final float gx = x - CARD_GAP, gy = y - CARD_GAP, w = p.w + 2 * CARD_GAP, h = p.h + 2 * CARD_GAP;
        for (final float[] t : taken)
            if (gx < t[0] + t[2] && t[0] < gx + w && gy < t[1] + t[3] && t[1] < gy + h) return false;
        return true;
    }

    // endregion

    // region projecting

    /**
     * What a box covers on the screen {x0, y0, x1, y1}, from its corners in front of the camera; null when none are.
     */
    @Nullable
    private float[] screenBox(final double[] box, final ScaledResolution sr, final Minecraft mc) {
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        int corners = 0;
        for (int i = 0; i < 8; i++) {
            final float[] at = screen(
                (i & 1) == 0 ? box[0] : box[3],
                (i & 2) == 0 ? box[1] : box[4],
                (i & 4) == 0 ? box[2] : box[5],
                sr,
                mc);
            if (at == null) continue;
            corners++;
            x0 = Math.min(x0, at[0]);
            y0 = Math.min(y0, at[1]);
            x1 = Math.max(x1, at[0]);
            y1 = Math.max(y1, at[1]);
        }
        return corners == 0 ? null : new float[] { x0, y0, x1, y1 };
    }

    /** The part of a box {x0, y0, x1, y1} on the screen, or null when none is. */
    @Nullable
    private static float[] onScreen(final float[] r, final ScaledResolution sr) {
        final float x0 = Math.max(0, r[0]), y0 = Math.max(0, r[1]), x1 = Math.min(sr.getScaledWidth(), r[2]),
            y1 = Math.min(sr.getScaledHeight(), r[3]);
        return x1 > x0 && y1 > y0 ? new float[] { x0, y0, x1, y1 } : null;
    }

    /** A hologram's anchor on the screen this frame, or null when it is behind the camera or off the screen. */
    @Nullable
    private float[] anchorOf(final Cand c, final ScaledResolution sr, final Minecraft mc) {
        final float[] a = screen(c.at[0], c.at[1], c.at[2], sr, mc);
        return a == null || a[0] < 0 || a[0] > sr.getScaledWidth() || a[1] < 0 || a[1] > sr.getScaledHeight() ? null
            : a;
    }

    @Nullable
    private float[] screen(final double x, final double y, final double z, final ScaledResolution sr,
        final Minecraft mc) {
        out.clear();
        if (!GLU.gluProject(
            (float) (x - camX),
            (float) (y - camY),
            (float) (z - camZ),
            modelview,
            projection,
            viewport,
            out)) return null;
        final float wz = out.get(2);
        if (wz <= 0 || wz >= 1) return null;
        final int f = sr.getScaleFactor();
        return new float[] { out.get(0) / f, (mc.displayHeight - out.get(1)) / f };
    }

    // endregion
}

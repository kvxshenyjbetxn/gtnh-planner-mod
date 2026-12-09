package com.gtnhplanner.ui.world;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import org.lwjgl.opengl.GL11;

import com.gtnhplanner.ui.card.RecipeCard;
import com.gtnhplanner.ui.theme.Hyb;

/**
 * How a wire and its tag look over the world, shared by {@link PlanOverlay}'s wires and the hologram cards' lines
 * ({@link HologramCards}): the resource's colour on a dark edge, arrowheads sliding towards the end, and a tag with the
 * icon, the rate big and the name small.
 */
final class WireArt {

    private WireArt() {}

    /** A wire's tag, unscaled: its height, icon and the rate's size against the name's. */
    static final int TAG_H = 26, TAG_ICON = 20;

    static final float TAG_RATE = 1.5f;

    /** Arrowheads along a wire: how far apart and how fast they move, in blocks and blocks a second. */
    static final double ARROW_GAP = 0.8, ARROW_SPEED = 0.67;

    /** How far from either end of a wire its arrowheads fade, in blocks. */
    static final double ARROW_FADE = 0.35;

    /**
     * Where arrowheads are along a wire {@code length} blocks long at a clock, as {t, fade}: {@code t} the share of the
     * wire, kept between {@code lo} and {@code hi}, fading in as it leaves one end and out as it reaches the other.
     */
    static List<double[]> arrowSpots(final double length, final double clock, final double lo, final double hi) {
        final List<double[]> out = new ArrayList<>();
        if (length <= 0) return out;
        for (double at = (clock * ARROW_SPEED) % ARROW_GAP; at < length; at += ARROW_GAP) {
            final double t = at / length;
            if (t <= lo || t >= hi) continue;
            out.add(new double[] { t, Math.min(1, Math.min(t - lo, hi - t) * length / ARROW_FADE) });
        }
        return out;
    }

    /** A tag's width, unscaled, for its name and rate. */
    static float tagWidth(final String name, final String rate) {
        return TAG_ICON + 9 + Math.max(Hyb.width(name), Hyb.width(rate) * TAG_RATE) + 5;
    }

    /**
     * A wire as the board draws one, in the resource's colour on a dark edge, with arrowheads {x, y, direction x,
     * direction y, fade} sliding along towards the end; faint where nothing flows yet; edged in the highlight when lit.
     */
    static void wire(final float ax, final float ay, final float bx, final float by, final float scale,
        final int colour, final boolean flowing, final boolean lit, final List<float[]> arrows) {
        if (Math.hypot(bx - ax, by - ay) < 4) return;
        final float w = lineWidth(scale), arrow = arrowWidth(scale);
        // Its own colour always; lit, its edge is the highlight instead of dark.
        final int edge = lit ? Hyb.LIT : flowing ? 0xB0000000 : 0x70000000;
        band(ax, ay, bx, by, w + (lit ? 3 : 2), edge);
        band(ax, ay, bx, by, w, flowing || lit ? colour : colour & 0x00FFFFFF | 0x99000000);
        // The arrowheads, set out along the wire.
        final float head = 5.6f * arrow, half = 3f * arrow;
        final int tip = Hyb.mix(colour, 0xFFFFFFFF, 0.3f);
        for (final float[] a : arrows) {
            final float px = a[0], py = a[1], ux = a[2], uy = a[3], fade = a[4];
            final float fx = px + ux * head * 0.6f, fy = py + uy * head * 0.6f;
            final float tx = px - ux * head * 0.4f, ty = py - uy * head * 0.4f;
            Hyb.triangle(
                fx + ux,
                fy + uy,
                tx - uy * (half + 1),
                ty + ux * (half + 1),
                tx + uy * (half + 1),
                ty - ux * (half + 1),
                faded(lit ? Hyb.LIT : 0xB0000000, fade));
            Hyb.triangle(fx, fy, tx - uy * half, ty + ux * half, tx + uy * half, ty - ux * half, faded(tip, fade));
        }
    }

    /** The size arrowheads are measured in, on the screen, at a scale: they stop growing early. */
    static float arrowWidth(final float scale) {
        return Math.max(1.1f, Math.min(1.5f, 3f * scale));
    }

    /** How thick a wire is drawn on the screen at a scale. */
    static float lineWidth(final float scale) {
        return 2 * Math.max(1.2f, 3f * scale);
    }

    /** A colour at a share of its own opacity. */
    static int faded(final int argb, final float share) {
        return (int) ((argb >>> 24) * share) << 24 | argb & 0xFFFFFF;
    }

    /** A straight band {@code w} wide from one point to another. */
    static void band(final float ax, final float ay, final float bx, final float by, final float w, final int colour) {
        final float len = (float) Math.hypot(bx - ax, by - ay), h = w / 2;
        final float nx = -(by - ay) / len * h, ny = (bx - ax) / len * h;
        Hyb.triangle(ax + nx, ay + ny, bx + nx, by + ny, bx - nx, by - ny, colour);
        Hyb.triangle(ax + nx, ay + ny, bx - nx, by - ny, ax - nx, ay - ny, colour);
    }

    /**
     * What a wire carries, at its tag's place: the item or fluid, how much in large type, and its name small under it,
     * on a plain soft dark backing in the wire's colour, ringed in the highlight when lit. {@code icon} false draws no
     * icon (a wire with no flow); {@code centreName} sets the name in the tag's middle when there is no rate.
     */
    static void tag(final WireTag r, final int wireColour, final boolean lit, final boolean icon,
        @Nullable final ItemStack item, @Nullable final FluidStack fluid, final boolean power, final String rate,
        final String name, final boolean centreName) {
        final int wire = 0xFF000000 | wireColour & 0xFFFFFF;
        // Off its wire: a line from its spot on the wire to its nearest edge, in the wire's colour, a dot on the wire.
        if (r.leader) {
            final float px = Math.max(r.tx, Math.min(r.tx + r.tw, r.anchorX)),
                py = Math.max(r.ty, Math.min(r.ty + r.th, r.anchorY));
            if (Math.hypot(px - r.anchorX, py - r.anchorY) > 1) band(r.anchorX, r.anchorY, px, py, 1.5f, wire);
            Hyb.rect(r.anchorX - 1.5f, r.anchorY - 1.5f, 3, 3, wire);
        }
        GL11.glPushMatrix();
        GL11.glTranslatef(r.tx, r.ty, 0);
        GL11.glScalef(r.scale, r.scale, 1);
        final int w = Math.round(r.tw / r.scale), h = TAG_H;
        // In its wire's colours: a backing tinted with it and an edge of it (the highlight's when lit).
        // Nearly black for the text, only a hint of the wire in it; the edge says which wire.
        Hyb.rect(0, 0, w, h, 0xE8000000 | Hyb.mix(0xFF141518, wire, 0.88f) & 0xFFFFFF);
        // The edge alone, so none of its colour shows through the backing.
        Hyb.ring(-1, -1, w + 2, h + 2, 1, lit ? 0xE0000000 | Hyb.LIT & 0xFFFFFF : wire);
        if (icon) {
            if (power) RecipeCard.euIcon(4, 3, TAG_ICON);
            // An item from the icon atlas, one quad, not drawn as an item every frame.
            else if (item == null || !com.gtnhplanner.ui.theme.IconShadows.icon(item, 4, 3, TAG_ICON))
                Hyb.icon(item, fluid, 4, 3, TAG_ICON, 0);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
        }
        final int text = 4 + TAG_ICON + 5;
        // No text shadows on the dark backing: each would draw the text twice, every frame.
        if (centreName && rate.isEmpty()) Hyb.text(name, text, (TAG_H - 7) / 2f, 1f, Hyb.INK, false);
        else {
            Hyb.text(rate, text, 3, TAG_RATE, Hyb.INK, false);
            Hyb.text(name, text, 3 + 8 * TAG_RATE + 2, 1f, 0xFFB8BBC4, false);
        }
        GL11.glPopMatrix();
    }
}

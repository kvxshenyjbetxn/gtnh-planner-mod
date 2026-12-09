package com.gtnhplanner.hologram;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;

/**
 * Pairs an output of one hologram with the same resource as an input of another (docs/design/holograms.md). Pure: no
 * drawing, no game. The pairing is worked out off the frame and kept until the holograms change.
 */
public final class HologramLinks {

    public static final double MAX_DISTANCE = 48.0;
    public static final int MAX_LINKS = 1024;
    /** The damage value that stands for any damage. */
    public static final int WILDCARD = 32767;

    private HologramLinks() {}

    /**
     * One resource a hologram makes or takes: an item (its identity and damage; NBT is ignored) or a fluid by name.
     */
    public record Res(@Nullable Object item, int damage, @Nullable String fluid) {

        public static Res ofItem(final Object item, final int damage) {
            return new Res(item, damage, null);
        }

        public static Res ofFluid(final String name) {
            return new Res(null, 0, name);
        }

        public static Res of(final ItemStack s) {
            return ofItem(s.getItem(), s.getItem() == null ? 0 : s.getItemDamage());
        }

        /** Of a flow: its fluid else its item; null for a power flow (neither). */
        @Nullable
        public static Res of(final Summary.Rate r) {
            if (r.fluid() != null) return ofFluid(r.fluid());
            if (r.stack() != null) return of(r.stack());
            return null;
        }

        /** The same item (either damage may be the wildcard) or the same fluid. */
        public boolean matches(final Res o) {
            if (fluid != null || o.fluid != null) return fluid != null && fluid.equals(o.fluid);
            if (item == null || !Objects.equals(item, o.item)) return false;
            return damage == o.damage || damage == WILDCARD || o.damage == WILDCARD;
        }
    }

    /** A hologram as the pairing sees it. {@code owner} is whatever the caller wants back. */
    public record Node(Object owner, int dim, double x, double y, double z, boolean showLinks, List<Res> inputs,
        List<Res> outputs) {}

    /** The output {@code fromSlot} of {@code from} feeds the input {@code toSlot} of {@code to}. */
    public record Link(Node from, int fromSlot, Node to, int toSlot) {}

    // region resources

    /** Every resource a hologram takes or makes, in the order its panel numbers them. */
    public static List<Res> resources(final Hologram h, final boolean outputs) {
        final List<Res> out = new ArrayList<>();
        if (h.isLinked()) {
            if (h.summary == null || h.summary.gone()) return out;
            return resources(h.summary, outputs);
        }
        for (final Hologram.Recipe r : h.recipes)
            for (final ItemStack s : outputs ? r.outputs : r.inputs) if (s != null) out.add(Res.of(s));
        return out;
    }

    /** A linked hologram's: the full lists, else (a save from before them) the shown flows. */
    public static List<Res> resources(final Summary s, final boolean outputs) {
        final List<Summary.Rate> full = outputs ? s.allOutputs() : s.allInputs();
        final List<Summary.Rate> from = full.isEmpty() ? outputs ? s.outputs() : s.inputs() : full;
        final List<Res> out = new ArrayList<>();
        for (final Summary.Rate r : from) {
            final Res res = Res.of(r);
            if (res != null) out.add(res);
        }
        return out;
    }

    /**
     * What a linked hologram's {@code slot}th resource of a side moves a second, as its card's last summary has it;
     * -1 when that is not known (a custom hologram, a card that is gone, no such slot). Slots number as
     * {@link #resources(Hologram, boolean)} does.
     */
    public static double rateOf(final Hologram h, final boolean outputs, final int slot) {
        if (!h.isLinked() || h.summary == null || h.summary.gone()) return -1;
        final Summary s = h.summary;
        final List<Summary.Rate> full = outputs ? s.allOutputs() : s.allInputs();
        final List<Summary.Rate> shown = outputs ? s.outputs() : s.inputs();
        int i = 0;
        for (final Summary.Rate r : full.isEmpty() ? shown : full) {
            final Res res = Res.of(r);
            if (res == null || i++ != slot) continue;
            if (r.perSecond() > 0) return r.perSecond();
            // A save from before the full lists kept no rates: the shown flows have them.
            for (final Summary.Rate o : shown) {
                final Res other = Res.of(o);
                if (other != null && other.matches(res) && o.perSecond() > 0) return o.perSecond();
            }
            return 0;
        }
        return -1;
    }

    /** The node of a hologram, or null when it has nothing to link or takes no part. */
    @Nullable
    public static Node nodeOf(final Hologram h) {
        if (!h.showLinks) return null;
        final List<Res> in = resources(h, false), out = resources(h, true);
        if (in.isEmpty() && out.isEmpty()) return null;
        return new Node(h, h.dim, h.x + 0.5, h.y + 0.5, h.z + 0.5, true, in, out);
    }

    // endregion

    /**
     * Every pair of an output and an input that match, between two different holograms of one dimension within
     * {@link #MAX_DISTANCE} of each other (to {@link #MAX_LINKS} in all). A node that does not show links has none.
     */
    public static List<Link> compute(final List<Node> nodes) {
        final List<Link> links = new ArrayList<>();
        final double max2 = MAX_DISTANCE * MAX_DISTANCE;
        // A grid of cells as wide as the reach, so each node looks only at its own and the cells around it.
        final Map<Long, List<Node>> cells = new HashMap<>();
        for (final Node n : nodes) {
            if (!n.showLinks) continue;
            cells.computeIfAbsent(cell(n.dim, cellOf(n.x), cellOf(n.y), cellOf(n.z)), k -> new ArrayList<>())
                .add(n);
        }
        for (final Node a : nodes) {
            if (!a.showLinks || a.outputs.isEmpty()) continue;
            final int cx = cellOf(a.x), cy = cellOf(a.y), cz = cellOf(a.z);
            for (int ix = -1; ix <= 1; ix++) for (int iy = -1; iy <= 1; iy++) for (int iz = -1; iz <= 1; iz++) {
                final List<Node> near = cells.get(cell(a.dim, cx + ix, cy + iy, cz + iz));
                if (near == null) continue;
                for (final Node b : near) {
                    if (a == b || a.dim != b.dim || b.inputs.isEmpty()) continue;
                    final double dx = a.x - b.x, dy = a.y - b.y, dz = a.z - b.z;
                    if (dx * dx + dy * dy + dz * dz > max2) continue;
                    for (int o = 0; o < a.outputs.size(); o++) for (int i = 0; i < b.inputs.size(); i++) {
                        if (!a.outputs.get(o)
                            .matches(b.inputs.get(i))) continue;
                        links.add(new Link(a, o, b, i));
                        if (links.size() >= MAX_LINKS) return links;
                    }
                }
            }
        }
        return links;
    }

    /** Which recipe of a hologram holds its {@code index}th output or input; -1 when it has no recipes to tell. */
    @FunctionalInterface
    public interface RecipeOf {

        int of(Object owner, boolean output, int index);
    }

    /**
     * Whether Focus mode shows a link, as Factory Holograms picks them: of the hologram looked at only; of one icon
     * when the crosshair is on it ({@code icon} the port; null for none), else of one recipe when it is on that
     * recipe's rows ({@code recipe} 0 or more), else all of its own.
     */
    public static boolean selects(final Link l, final Object focus, @Nullable final HologramLayout.Port icon,
        final int recipe, final RecipeOf recipeOf) {
        final boolean out = l.from.owner == focus;
        if (!out && l.to.owner != focus) return false;
        final int slot = out ? l.fromSlot : l.toSlot;
        if (icon != null) return icon.output() == out && icon.index() == slot;
        return recipe < 0 || recipeOf.of(focus, out, slot) == recipe;
    }

    private static int cellOf(final double v) {
        return (int) Math.floor(v / MAX_DISTANCE);
    }

    private static long cell(final int dim, final int x, final int y, final int z) {
        long h = dim;
        h = h * 31 + x;
        h = h * 31 + y;
        h = h * 31 + z;
        return h;
    }

    // region the ribbon

    public static final double ARROW_SPACING = 0.9, ARROW_SPEED = 1.2, ARROW_END_FADE = 0.35;

    /** Ribbon half-width in blocks; it grows with the camera's distance so the line stays seen. */
    public static double ribbonHalfWidth(final double distance) {
        return Math.max(0.035, 0.0022 * distance);
    }

    /** Extra half-width of the dark outline around the ribbon. */
    public static double outlineExtra(final double distance) {
        return Math.max(0.018, 0.0011 * distance);
    }

    /** Arc positions of the moving arrowheads along a path of the given length. */
    public static double[] arrowPositions(final double totalArc, final double time) {
        if (totalArc <= 0) return new double[0];
        double offset = (time * ARROW_SPEED) % ARROW_SPACING;
        if (offset < 0) offset += ARROW_SPACING;
        int n = 0;
        for (double s = offset; s < totalArc; s += ARROW_SPACING) n++;
        final double[] r = new double[n];
        for (int k = 0; k < n; k++) r[k] = offset + k * ARROW_SPACING;
        return r;
    }

    /** 0 to 1: an arrow fades out near both ends of the path. */
    public static double arrowFade(final double s, final double totalArc) {
        return Math.max(0.0, Math.min(1.0, Math.min(s, totalArc - s) / ARROW_END_FADE));
    }

    /** Quadratic Bezier from p0 to p2 whose control point is the midpoint raised in +Y. */
    public static double[] curvePoint(final double[] p0, final double[] p2, final double t) {
        final double dx = p0[0] - p2[0], dy = p0[1] - p2[1], dz = p0[2] - p2[2];
        final double lift = Math.max(0.3, Math.min(4.0, 0.2 * Math.sqrt(dx * dx + dy * dy + dz * dz)));
        final double cx = (p0[0] + p2[0]) / 2, cy = (p0[1] + p2[1]) / 2 + lift, cz = (p0[2] + p2[2]) / 2;
        final double u = 1 - t;
        return new double[] { u * u * p0[0] + 2 * u * t * cx + t * t * p2[0],
            u * u * p0[1] + 2 * u * t * cy + t * t * p2[1], u * u * p0[2] + 2 * u * t * cz + t * t * p2[2] };
    }

    // endregion
}

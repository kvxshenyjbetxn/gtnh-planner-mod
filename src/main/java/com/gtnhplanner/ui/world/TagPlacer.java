package com.gtnhplanner.ui.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Places wire tags ({@link WireTag}) on the screen, kept from frame to frame by their wires: where each is going {dx,
 * dy} from its spot on its wire, where it is drawn now {dx, dy}, so it glides when it moves.
 */
final class TagPlacer {

    private final Map<String, float[]> tagSpots = new HashMap<>();
    private long tagsAt;

    /**
     * Places the wire tags, nearest wires first, clear of everything already on the screen ({@code taken}, {x0, y0, x1,
     * y1}: the machines' labels, the cards, the machine looked at, the minimap) and of each other. A tag stays on its
     * wire wherever along it there is room, the nearest such place to its spot first; only with no room anywhere on its
     * wire does it step off it lane by lane, either side, a line back to it; with no clear place at all, the least
     * covered. It keeps a clear place it has rather than hopping, goes home as soon as home is clear, and glides
     * between
     * places.
     */
    void place(final List<? extends WireTag> runs, final List<float[]> taken) {
        final long now = System.currentTimeMillis();
        final float ease = tagsAt == 0 ? 1 : (float) (1 - Math.exp(-(now - tagsAt) / 70.0));
        tagsAt = now;
        if (tagSpots.size() > 512) tagSpots.clear();
        final List<WireTag> order = new ArrayList<>();
        for (final WireTag r : runs) if (r.tag) order.add(r);
        order.sort(Comparator.comparingDouble((WireTag r) -> -r.scale));
        final List<float[]> boxes = new ArrayList<>(taken);
        for (final WireTag r : order) {
            // {target dx, dy, drawn dx, dy, target off its wire (1)}
            final float[] spot = tagSpots.computeIfAbsent(r.key, k -> new float[5]);
            final float[] go = choose(r, spot, boxes);
            spot[0] = go[0];
            spot[1] = go[1];
            spot[4] = go[2];
            spot[2] += (spot[0] - spot[2]) * ease;
            spot[3] += (spot[1] - spot[3]) * ease;
            r.tx = r.anchorX + spot[2] - r.tw / 2;
            r.ty = r.anchorY + spot[3] - r.th / 2;
            // Off its wire by more than its own size across it: a line back to its spot.
            final float across = Math.abs(spot[2] * -r.uy + spot[3] * r.ux);
            r.leader = across > Math.abs(r.ux) * r.th / 2 + Math.abs(r.uy) * r.tw / 2 + 2;
            final float gx = r.anchorX + go[0] - r.tw / 2, gy = r.anchorY + go[1] - r.th / 2;
            boxes.add(new float[] { gx, gy, gx + r.tw, gy + r.th });
        }
    }

    /** Where a tag goes now, {dx, dy, off its wire (1) or not (0)}: see {@link #place}. */
    private float[] choose(final WireTag r, final float[] spot, final List<float[]> boxes) {
        if (clearAt(r, 0, 0, boxes)) return new float[] { 0, 0, 0 };
        final boolean kept = (spot[0] != 0 || spot[1] != 0) && clearAt(r, spot[0], spot[1], boxes);
        // Along its wire, nearest its spot first.
        final List<float[]> on = alongWire(r);
        for (final float[] c : on) if (clearAt(r, c[0], c[1], boxes)) {
            // A clear place it has on its wire, unless this one is much nearer home.
            if (kept && spot[4] == 0 && Math.hypot(spot[0], spot[1]) < Math.hypot(c[0], c[1]) * 1.6f)
                return new float[] { spot[0], spot[1], 0 };
            return c;
        }
        if (kept) return new float[] { spot[0], spot[1], spot[4] };
        // Off its wire lane by lane, either side, a little along it too, nearest its spot first.
        final float nx = -r.uy, ny = r.ux, ux = r.ux, uy = r.uy;
        final float reach = Math.abs(nx) * r.tw / 2 + Math.abs(ny) * r.th / 2 + 5;
        final float across = Math.abs(nx) * r.tw + Math.abs(ny) * r.th + 3;
        final float along = Math.abs(ux) * r.tw + Math.abs(uy) * r.th + 3;
        final List<float[]> off = new ArrayList<>();
        for (int m = 1; m <= 6; m++) {
            final float d = reach + (m - 1) * across;
            for (final int side : new int[] { -1, 1 }) for (final int k : new int[] { 0, -1, 1, -2, 2 })
                off.add(new float[] { nx * side * d + ux * k * along, ny * side * d + uy * k * along, 1 });
        }
        off.sort(Comparator.comparingDouble(c -> Math.hypot(c[0], c[1])));
        for (final float[] c : off) if (clearAt(r, c[0], c[1], boxes)) return c;
        // Nowhere clear: the least covered, on its wire before off it.
        float[] best = new float[] { spot[0], spot[1], spot[4] };
        float least = overlap(r, spot[0], spot[1], boxes);
        for (final List<float[]> list : List.of(on, off)) for (final float[] c : list) {
            final float o = overlap(r, c[0], c[1], boxes);
            if (o < least * 0.8f) {
                least = o;
                best = c;
            }
        }
        return best;
    }

    /** Places along a tag's wire, its shown part end to end, as offsets from its spot, nearest first. */
    private static List<float[]> alongWire(final WireTag r) {
        final List<float[]> out = new ArrayList<>();
        if (r.vis == null) return out;
        final int steps = 16;
        for (int i = 0; i <= steps; i++) {
            final float f = 0.03f + 0.94f * i / steps;
            out.add(
                new float[] { r.vis[0] + (r.vis[2] - r.vis[0]) * f - r.anchorX,
                    r.vis[1] + (r.vis[3] - r.vis[1]) * f - r.anchorY, 0 });
        }
        out.sort(Comparator.comparingDouble(c -> Math.hypot(c[0], c[1])));
        return out;
    }

    /** Whether a tag moved by (dx, dy) from its spot keeps clear of every box. */
    private static boolean clearAt(final WireTag r, final float dx, final float dy, final List<float[]> boxes) {
        final float x0 = r.anchorX + dx - r.tw / 2, y0 = r.anchorY + dy - r.th / 2, x1 = x0 + r.tw, y1 = y0 + r.th;
        for (final float[] b : boxes)
            if (x0 < b[2] + 2 && b[0] < x1 + 2 && y0 < b[3] + 2 && b[1] < y1 + 2) return false;
        return true;
    }

    /** How much of a tag moved by (dx, dy) from its spot other boxes cover, in square pixels. */
    private static float overlap(final WireTag r, final float dx, final float dy, final List<float[]> boxes) {
        final float x0 = r.anchorX + dx - r.tw / 2, y0 = r.anchorY + dy - r.th / 2, x1 = x0 + r.tw, y1 = y0 + r.th;
        float sum = 0;
        for (final float[] b : boxes) {
            final float w = Math.min(x1 + 2, b[2]) - Math.max(x0 - 2, b[0]),
                h = Math.min(y1 + 2, b[3]) - Math.max(y0 - 2, b[1]);
            if (w > 0 && h > 0) sum += w * h;
        }
        return sum;
    }
}

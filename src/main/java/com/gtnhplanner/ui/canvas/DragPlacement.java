package com.gtnhplanner.ui.canvas;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Collision search for one drag. Positions are relative to the start of the drag, in board pixels. */
final class DragPlacement {

    private static final int STEP = 10, RINGS = 40;
    private static final int REACH = STEP * RINGS;

    record Box(int x, int y, int w, int h) {

        boolean overlaps(final Box other, final int dx, final int dy, final int margin) {
            final long left = (long) x + dx, top = (long) y + dy;
            return left - margin < (long) other.x + other.w && other.x < left + w + margin
                && top - margin < (long) other.y + other.h
                && other.y < top + h + margin;
        }
    }

    private final List<Box> carried;
    private final List<Box> obstacles = new ArrayList<>();
    private final List<Box> nearby = new ArrayList<>();

    DragPlacement(final List<Box> carried, final List<Box> stationary) {
        this.carried = carried;
        // Allow a selection to be pulled out of an overlap it already had at pickup.
        for (final Box box : stationary) if (!touches(box, 0, 0, 0)) obstacles.add(box);
    }

    private boolean touches(final Box box, final int dx, final int dy, final int margin) {
        for (final Box moving : carried) if (moving.overlaps(box, dx, dy, margin)) return true;
        return false;
    }

    int[] nearestClear(final int dx, final int dy) {
        // An unobstructed move needs no shortlist. On a collision, cover every ring in one pass.
        if (!blocked(dx, dy, obstacles)) return new int[] { dx, dy };
        nearby.clear();
        for (final Box box : obstacles) if (touches(box, dx, dy, REACH)) nearby.add(box);
        return around(dx, dy, (x, y) -> blocked(x, y, nearby));
    }

    private boolean blocked(final int dx, final int dy, final List<Box> boxes) {
        for (final Box moving : carried) for (final Box box : boxes) if (moving.overlaps(box, dx, dy, 0)) return true;
        return false;
    }

    interface Blocked {

        boolean at(int x, int y);
    }

    /** The centre is already blocked. Preserve the original ring order and fallback for lifted drawers too. */
    static int[] around(final int wantX, final int wantY, final Blocked blocked) {
        for (int r = 1; r <= RINGS; r++) for (final int[] o : ring(r)) {
            final int x = wantX + o[0] * STEP, y = wantY + o[1] * STEP;
            if (!blocked.at(x, y)) return new int[] { x, y };
        }
        return new int[] { wantX, wantY };
    }

    private static final Map<Integer, List<int[]>> OFFSETS = new HashMap<>();

    /** The grid steps {dx, dy} at ring {@code r} (the larger of |dx| and |dy| is r), nearest first, then top left. */
    private static List<int[]> ring(final int r) {
        return OFFSETS.computeIfAbsent(r, k -> {
            final List<int[]> out = new ArrayList<>();
            for (int dy = -k; dy <= k; dy++) for (int dx = -k; dx <= k; dx++)
                if (Math.max(Math.abs(dx), Math.abs(dy)) == k) out.add(new int[] { dx, dy });
            out.sort((a, b) -> {
                final int d = a[0] * a[0] + a[1] * a[1] - (b[0] * b[0] + b[1] * b[1]);
                return d != 0 ? d : a[1] != b[1] ? a[1] - b[1] : a[0] - b[0];
            });
            return out;
        });
    }
}

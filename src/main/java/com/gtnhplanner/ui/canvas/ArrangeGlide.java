package com.gtnhplanner.ui.canvas;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Display offsets from the committed Arrange positions for one visit to a board. */
final class ArrangeGlide {

    private static final long DURATION_MS = 250;
    private final long view, start;

    private record Move(int[] from, int[] to) {

        int offset(final int axis, final float remaining) {
            return Math.round((from[axis] - to[axis]) * remaining);
        }
    }

    private final Map<UUID, Move> moves = new HashMap<>();
    private float remaining = 1;

    ArrangeGlide(final long view, final long start, final Map<UUID, int[]> from, final Map<UUID, int[]> to) {
        this.view = view;
        this.start = start;
        from.forEach((id, p) -> moves.put(id, new Move(p, to.get(id))));
    }

    boolean belongsTo(final long currentView) {
        return view == currentView;
    }

    boolean advance(final long currentView, final long now) {
        if (!belongsTo(currentView) || now - start >= DURATION_MS) return false;
        final float t = 1 - Math.max(0, now - start) / (float) DURATION_MS;
        remaining = t * t * t;
        return true;
    }

    int offset(final UUID id, final int axis) {
        final Move move = moves.get(id);
        return move == null ? 0 : move.offset(axis, remaining);
    }

    int position(final UUID id, final int axis, final int fallback) {
        final Move move = moves.get(id);
        return move == null ? fallback : move.to[axis] + move.offset(axis, remaining);
    }
}

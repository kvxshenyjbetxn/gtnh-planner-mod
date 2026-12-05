package com.gtnhplanner.hologram;

/**
 * The editor's pure rules: how a side of icons fills (the editor shows what is filled, packed to the front, and the
 * next empty cell) and how an offset steps.
 */
public final class EditorRules {

    /** An offset's step, and with Shift. */
    public static final float STEP = 0.25f, STEP_SHIFT = 1f;

    private EditorRules() {}

    /** The offset one step in a direction (-1 or 1), kept within the limits. */
    public static float step(final float offset, final int direction, final boolean shift) {
        return Hologram.clampOffset(offset + (direction < 0 ? -1 : 1) * (shift ? STEP_SHIFT : STEP));
    }

    /** Whether a step in that direction goes anywhere (the offset is not at its limit). */
    public static boolean canStep(final float offset, final int direction) {
        return direction < 0 ? offset > -Hologram.MAX_OFFSET : offset < Hologram.MAX_OFFSET;
    }

    /** How many icons a side holds, counted from the front. */
    public static <T> int filled(final T[] side) {
        int n = 0;
        while (n < side.length && side[n] != null) n++;
        return n;
    }

    /** The cells the editor shows for a side: its icons and the next empty one (none past the last). */
    public static <T> int cells(final T[] side) {
        return Math.min(side.length, filled(side) + 1);
    }

    /** Packs a side's icons to its front, keeping their order. */
    public static <T> void pack(final T[] side) {
        int to = 0;
        for (int i = 0; i < side.length; i++) {
            if (side[i] == null) continue;
            final T v = side[i];
            side[i] = null;
            side[to++] = v;
        }
    }

    /**
     * Puts an icon in a cell: over the one there, or at the end when the cell is the empty one. False when it fits no
     * cell.
     */
    public static <T> boolean place(final T[] side, final int cell, final T value) {
        pack(side);
        final int n = filled(side);
        if (cell < 0 || cell > n || cell >= side.length) return false;
        side[cell] = value;
        return true;
    }

    /** Takes the icon out of a cell, the ones after it moving up. */
    public static <T> void clear(final T[] side, final int cell) {
        pack(side);
        if (cell < 0 || cell >= side.length) return;
        for (int i = cell; i < side.length - 1; i++) side[i] = side[i + 1];
        side[side.length - 1] = null;
    }
}

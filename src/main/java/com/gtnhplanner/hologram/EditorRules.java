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

    /** The tier names a hologram can carry, lowest first. */
    public static final String[] TIERS = { "ULV", "LV", "MV", "HV", "EV", "IV", "LuV", "ZPM", "UV", "UHV", "UEV", "UIV",
        "UMV", "UXV", "MAX" };

    /** The most machines a hologram can say. */
    public static final int MAX_COUNT = 999_999;

    private static final java.util.regex.Pattern NUMBER = java.util.regex.Pattern.compile("\\d+(?:\\.\\d+)?");

    /** The tier after (1) or before (-1) this one, through none ("") and the names, wrapping round. */
    public static String cycleTier(final String tier, final int direction) {
        int at = -1;
        for (int i = 0; i < TIERS.length; i++) if (TIERS[i].equals(tier)) at = i;
        final int slots = TIERS.length + 1;
        final int next = ((at + 1 + (direction < 0 ? -1 : 1)) % slots + slots) % slots;
        return next == 0 ? "" : TIERS[next - 1];
    }

    /** The tier name as the editor keeps it: one of {@link #TIERS} (any case), else "" for none. */
    public static String tierName(final String tier) {
        if (tier == null) return "";
        for (final String t : TIERS) if (t.equalsIgnoreCase(tier.trim())) return t;
        return "";
    }

    /** The count a typed field says: its digits only, 0 for none, at most {@link #MAX_COUNT}. */
    public static int parseCount(final String text) {
        final String digits = digitsOnly(text);
        if (digits.isEmpty()) return 0;
        return Math.min(MAX_COUNT, Integer.parseInt(digits));
    }

    /** A field's text kept to digits and at most six of them. */
    public static String digitsOnly(final String text) {
        final StringBuilder out = new StringBuilder();
        if (text != null) {
            for (final char c : text.toCharArray()) if (c >= '0' && c <= '9' && out.length() < 6) out.append(c);
        }
        return out.toString();
    }

    /**
     * The machine count a card's count text says ("x4", "2/4", "x2.5"): its last number, a fraction rounded up; 0 for
     * none.
     */
    public static int countFromText(final String text) {
        if (text == null) return 0;
        final java.util.regex.Matcher m = NUMBER.matcher(text.replaceAll("(?<=\\d),(?=\\d{3})", ""));
        String last = null;
        while (m.find()) last = m.group();
        if (last == null) return 0;
        try {
            return (int) Math.min(MAX_COUNT, Math.max(0, Math.ceil(Double.parseDouble(last))));
        } catch (final NumberFormatException e) {
            return 0;
        }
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

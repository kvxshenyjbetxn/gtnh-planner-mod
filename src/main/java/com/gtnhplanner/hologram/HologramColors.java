package com.gtnhplanner.hologram;

import java.util.Locale;

/**
 * The colours a hologram can wear (docs/design/holograms.md): sixteen presets in Minecraft's dye order, hex reading and
 * writing, and the shades a panel takes from its colour. Colours are 0xRRGGBB; {@link #STANDARD} (-1) is the planner's
 * own look. Pure.
 */
public final class HologramColors {

    /** The standard look, no colour of its own. */
    public static final int STANDARD = -1;
    /** Lowest and highest background opacity, in percent. */
    public static final int MIN_OPACITY = 10, MAX_OPACITY = 100;

    public static final String[] NAMES = { "White", "Orange", "Magenta", "Light Blue", "Yellow", "Lime", "Pink", "Gray",
        "Light Gray", "Cyan", "Purple", "Blue", "Brown", "Green", "Red", "Black" };
    public static final int[] PRESETS = { 0xF9FFFE, 0xF9801D, 0xC74EBD, 0x3AB3DA, 0xFED83D, 0x80C71F, 0xF38BAA,
        0x474F52, 0x9D9D97, 0x169C9C, 0x8932B8, 0x3C44AA, 0x835432, 0x5E7C16, 0xB02E26, 0x1D1D21 };

    private static final int NEAR_BLACK = 0x101114, WHITE = 0xFFFFFF;

    private HologramColors() {}

    /** Opacity brought within 10 to 100. */
    public static int clampOpacity(final int percent) {
        return Math.max(MIN_OPACITY, Math.min(MAX_OPACITY, percent));
    }

    /** The preset's index for a colour, or -1 when it is none of them. */
    public static int presetIndex(final int color) {
        for (int i = 0; i < PRESETS.length; i++) if (PRESETS[i] == color) return i;
        return -1;
    }

    /** "Light Blue" for a preset, "#RRGGBB" for any other colour, "Standard" for none. */
    public static String name(final int color) {
        if (color < 0) return "Standard";
        final int i = presetIndex(color);
        return i >= 0 ? NAMES[i] : hex(color);
    }

    /** "#RRGGBB" or "RRGGBB" as a colour; -1 when it is neither. */
    public static int parseHex(final String text) {
        if (text == null) return STANDARD;
        String s = text.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() != 6) return STANDARD;
        for (int i = 0; i < 6; i++) if (Character.digit(s.charAt(i), 16) < 0) return STANDARD;
        return Integer.parseInt(s, 16);
    }

    /** A colour as "#RRGGBB". */
    public static String hex(final int color) {
        return String.format(Locale.ROOT, "#%06X", color & 0xFFFFFF);
    }

    /** The panel's background: a dark shade of the colour. */
    public static int background(final int base) {
        return mix(NEAR_BLACK, base & 0xFFFFFF, 0.28f);
    }

    /** The panel's frame: the colour itself, lightened when it is too dark to show against the background. */
    public static int frame(final int base) {
        final int c = base & 0xFFFFFF;
        return luminance(c) < 0.2f ? mix(c, WHITE, 0.4f) : c;
    }

    /** Text that reads on {@link #background}: near white, a touch of the colour in it. */
    public static int text(final int base) {
        return mix(WHITE, base & 0xFFFFFF, 0.12f);
    }

    /** A link's colour: the frame's, which always shows against the world. */
    public static int line(final int base) {
        return frame(base);
    }

    /** Relative brightness, 0 to 1. */
    public static float luminance(final int rgb) {
        return (0.2126f * (rgb >> 16 & 255) + 0.7152f * (rgb >> 8 & 255) + 0.0722f * (rgb & 255)) / 255f;
    }

    private static int mix(final int a, final int b, final float t) {
        final int r = Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
        final int g = Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
        final int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }
}

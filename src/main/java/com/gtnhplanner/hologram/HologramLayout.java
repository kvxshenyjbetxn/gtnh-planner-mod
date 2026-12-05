package com.gtnhplanner.hologram;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;

import com.gtnhplanner.ui.theme.Fmt;
import com.gtnhplanner.ui.theme.Hyb;

/**
 * Where everything of a hologram's panel sits, in panel pixels (0.0125 blocks each), so the renderer only walks the
 * list. Pure: text is measured by the caller's function (the game font's, or a stand-in in tests).
 */
public final class HologramLayout {

    public enum Mode {
        TAG,
        OPEN
    }

    public enum Kind {
        /** An item, or a fluid by name; both null is an empty slot. */
        ICON,
        TEXT,
        /** A voltage tier chip, {@code text} its name; {@code w} by {@code h} its box. */
        TIER,
        /** A status dot, {@code color} its colour. */
        DOT,
        HAIRLINE
    }

    /**
     * One thing on the panel. {@code tip} is what an icon's tooltip says for a fluid or a power flow (an item's own
     * tooltip is its stack's).
     */
    public record Elem(Kind kind, float x, float y, float w, float h, int color, String text, float scale,
        @Nullable ItemStack stack, @Nullable String fluid, String tip) {}

    /** The panel: its size, what is on it, and whether it is drawn dimmed (a card that is gone). */
    public record Panel(int width, int height, List<Elem> elems, boolean dim) {

        /** The icon under a panel pixel, or null. */
        @Nullable
        public Elem iconAt(final double u, final double v) {
            for (final Elem e : elems) {
                if (e.kind != Kind.ICON || (e.stack == null && e.fluid == null && e.tip.isEmpty())) continue;
                if (u >= e.x && u < e.x + e.w && v >= e.y && v < e.y + e.h) return e;
            }
            return null;
        }
    }

    public static final int TAG_HEIGHT = 18, TAG_MIN = 80, TAG_MAX = 120, ICON = 16, OPEN_MAX_TEXT = 150;
    static final float SMALL = 0.75f;
    static final int PAD = 4, CELL = 18, CHIP_H = 12;
    public static final int GREEN = 0xFF55FF55, GREY = 0xFF8B8B8B;
    static final int GONE_INK = Hyb.MUTED;

    private HologramLayout() {}

    /**
     * @param planGone the linked card's plan no longer exists
     * @param width    the width of a string at scale 1
     */
    public static Panel layout(final Hologram h, final Mode mode, final Fmt.RateUnit unit, final boolean planGone,
        final ToIntFunction<String> width) {
        if (h.isLinked()) {
            final Summary s = h.summary;
            final boolean gone = planGone || s != null && s.gone();
            return mode == Mode.TAG ? linkedTag(s, gone, width) : linkedOpen(s, gone, unit, width);
        }
        return mode == Mode.TAG ? customTag(h, width) : customOpen(h, width);
    }

    // region shortening

    /**
     * The text cut to fit {@code room} by whole words: the longest run of its leading words (with ".." after when
     * some went) that fits; "" when not even the first word does.
     */
    public static String shorten(@Nullable final String text, final int room, final ToIntFunction<String> width) {
        if (text == null) return "";
        final String t = text.trim();
        if (t.isEmpty() || width.applyAsInt(t) <= room) return t;
        final String[] words = t.split("\\s+");
        for (int k = words.length - 1; k >= 1; k--) {
            final String c = String.join(" ", java.util.Arrays.copyOf(words, k)) + "..";
            if (width.applyAsInt(c) <= room) return c;
        }
        return "";
    }

    // endregion

    // region tag

    private static Panel linkedTag(@Nullable final Summary s, final boolean gone, final ToIntFunction<String> width) {
        final List<Elem> out = new ArrayList<>();
        if (s == null) {
            out.add(text("?", 6, 5, Hyb.INK));
            out.add(dot(TAG_MIN - 10, GREY));
            return new Panel(TAG_MIN, TAG_HEIGHT, out, gone);
        }
        float x = 2;
        if (s.mainOutput() != null) {
            out.add(icon(x, 1, s.mainOutput(), null, s.name()));
            x += ICON + 3;
        } else {
            x = PAD;
        }
        if (!s.countText()
            .isEmpty()) {
            out.add(text(s.countText(), x, 5, Hyb.INK));
            x += width.applyAsInt(s.countText()) + 3;
        }
        if (!s.tier()
            .isEmpty()) {
            final int cw = width.applyAsInt(
                Hyb.tier(s.tier())
                    .name())
                + 6;
            out.add(
                new Elem(
                    Kind.TIER,
                    x,
                    3,
                    cw,
                    CHIP_H,
                    0,
                    Hyb.tier(s.tier())
                        .name(),
                    1f,
                    null,
                    null,
                    ""));
            x += cw + 3;
        }
        final int w = Math.max(TAG_MIN, Math.min(TAG_MAX, (int) Math.ceil(x) + 6 + 3));
        out.add(dot(w - 9, s.gone() || gone ? GREY : s.tone() == 0 ? GREEN : s.tone() | 0xFF000000));
        return new Panel(w, TAG_HEIGHT, out, gone);
    }

    private static Panel customTag(final Hologram h, final ToIntFunction<String> width) {
        final List<Elem> out = new ArrayList<>();
        final ItemStack first = firstIcon(h);
        if (first != null) out.add(icon(2, 1, first, null, h.title));
        final int x = first != null ? 2 + ICON + 3 : PAD;
        final String full = h.title == null ? "" : h.title.trim();
        final int natural = x + width.applyAsInt(full) + 4;
        final int w = Math.max(TAG_MIN, Math.min(TAG_MAX, natural));
        final String title = shorten(full, w - x - 4, width);
        if (!title.isEmpty()) out.add(text(title, x, 5, Hyb.INK));
        return new Panel(w, TAG_HEIGHT, out, false);
    }

    /** A custom hologram's first output icon, else its first input. */
    @Nullable
    static ItemStack firstIcon(final Hologram h) {
        for (final Hologram.Recipe r : h.recipes) for (final ItemStack s : r.outputs) if (s != null) return s;
        for (final Hologram.Recipe r : h.recipes) for (final ItemStack s : r.inputs) if (s != null) return s;
        return null;
    }

    // endregion

    // region open

    private static Panel linkedOpen(@Nullable final Summary s, final boolean gone, final Fmt.RateUnit unit,
        final ToIntFunction<String> width) {
        final List<Elem> out = new ArrayList<>();
        if (s == null) {
            final String a = "?", b = "open its plan";
            final int w = Math.max(TAG_MIN, width.applyAsInt(b) + 2 * PAD);
            out.add(text(a, PAD, PAD, Hyb.INK));
            out.add(text(b, PAD, PAD + 11, Hyb.MUTED));
            return new Panel(w, PAD + 22 + PAD, out, gone);
        }
        final int ink = gone ? GONE_INK : Hyb.INK;
        // Row 2 first, to know how wide the panel is.
        final List<Cell> ins = cells(s.inputs(), unit, width), outs = cells(s.outputs(), unit, width);
        final String moreIn = s.moreInputs() > 0 ? "+" + s.moreInputs() : "",
            moreOut = s.moreOutputs() > 0 ? "+" + s.moreOutputs() : "";
        final int arrowW = width.applyAsInt("->") + 6;
        int rowW = arrowW;
        for (final Cell c : ins) rowW += c.w;
        for (final Cell c : outs) rowW += c.w;
        if (!moreIn.isEmpty()) rowW += width.applyAsInt(moreIn) + 4;
        if (!moreOut.isEmpty()) rowW += width.applyAsInt(moreOut) + 4;
        final String euLine = euLine(s);
        final int chipW = s.tier()
            .isEmpty() ? 0
                : width.applyAsInt(
                    Hyb.tier(s.tier())
                        .name())
                    + 6;
        final int nameRoom = OPEN_MAX_TEXT - (chipW == 0 ? 0 : chipW + 4);
        final String name = shorten(s.name(), nameRoom, width);
        final int nameW = width.applyAsInt(name) + (chipW == 0 ? 0 : chipW + 4);
        final int inner = Math.max(Math.max(rowW, nameW), width.applyAsInt(euLine));
        final int w = Math.max(TAG_MIN, inner + 2 * PAD);

        int y = PAD;
        out.add(text(name, PAD, y + 2, ink));
        if (chipW > 0) out.add(
            new Elem(
                Kind.TIER,
                PAD + width.applyAsInt(name) + 4,
                y,
                chipW,
                CHIP_H,
                0,
                Hyb.tier(s.tier())
                    .name(),
                1f,
                null,
                null,
                ""));
        y += CHIP_H + 3;
        // The flows, centred as a row.
        float x = PAD + (inner - rowW) / 2f;
        for (final Cell c : ins) x = place(out, c, x, y);
        if (!moreIn.isEmpty()) {
            out.add(text(moreIn, x + 1, y + 5, ink));
            x += width.applyAsInt(moreIn) + 4;
        }
        out.add(text("->", x + 3, y + 5, Hyb.MUTED));
        x += arrowW;
        for (final Cell c : outs) x = place(out, c, x, y);
        if (!moreOut.isEmpty()) out.add(text(moreOut, x + 1, y + 5, ink));
        y += CELL + 8 + 2;
        if (!euLine.isEmpty()) {
            out.add(text(euLine, PAD, y, gone ? GONE_INK : Hyb.ENERGY));
            y += 10;
        }
        if (gone) {
            out.add(text("card gone", PAD, y, Hyb.RED_INK));
            y += 10;
        }
        return new Panel(w, y + PAD - 1, out, gone);
    }

    private static String euLine(final Summary s) {
        final StringBuilder b = new StringBuilder();
        if (s.euPerTick() > 0) b.append(Fmt.power(s.euPerTick()))
            .append(" EU/t");
        if (s.madeEuPerTick() > 0) b.append(b.length() > 0 ? "  " : "")
            .append("+")
            .append(Fmt.power(s.madeEuPerTick()))
            .append(" EU/t");
        return b.toString();
    }

    /** One flow in a row: its icon over its rate. */
    private record Cell(Summary.Rate rate, String label, int w, int labelW) {}

    private static List<Cell> cells(final List<Summary.Rate> rates, final Fmt.RateUnit unit,
        final ToIntFunction<String> width) {
        final List<Cell> out = new ArrayList<>();
        for (final Summary.Rate r : rates) {
            final String label = Fmt.rate(r.perSecond(), unit, r.fluid() != null);
            final int lw = Math.round(width.applyAsInt(label) * SMALL);
            out.add(new Cell(r, label, Math.max(CELL, lw + 2), lw));
        }
        return out;
    }

    private static float place(final List<Elem> out, final Cell c, final float x, final int y) {
        final Summary.Rate r = c.rate;
        final float ix = x + (c.w - ICON) / 2f;
        if (r.stack() == null && r.fluid() == null) out.add(text("EU", ix + 2, y + 5, Hyb.ENERGY));
        else out.add(icon(ix, y + 1, r.stack(), r.fluid(), r.label()));
        out.add(small(c.label, x + (c.w - c.labelW) / 2f, y + CELL + 1, Hyb.MUTED));
        return x + c.w;
    }

    private static Panel customOpen(final Hologram h, final ToIntFunction<String> width) {
        final List<Elem> out = new ArrayList<>();
        final int cols = 4, arrowW = width.applyAsInt("->") + 6;
        final String title = shorten(h.title, 200, width);
        boolean named = false;
        for (final Hologram.Recipe r : h.recipes) named |= !shorten(r.name, 200, width).isEmpty();
        if (firstIcon(h) == null && !named && !title.isEmpty()) return customTag(h, width);
        int maxIn = 0, maxOut = 0;
        for (final Hologram.Recipe r : h.recipes) {
            maxIn = Math.max(maxIn, Math.min(cols, count(r.inputs)));
            maxOut = Math.max(maxOut, Math.min(cols, count(r.outputs)));
        }
        final int gridIn = Math.max(1, maxIn) * CELL, gridOut = Math.max(1, maxOut) * CELL;
        int inner = gridIn + arrowW + gridOut;
        inner = Math.max(inner, width.applyAsInt(title));
        for (final Hologram.Recipe r : h.recipes)
            inner = Math.max(inner, width.applyAsInt(shorten(r.name, 200, width)));
        final int w = Math.max(TAG_MIN, inner + 2 * PAD);
        int y = PAD;
        if (!title.isEmpty()) {
            out.add(text(title, (w - width.applyAsInt(title)) / 2f, y, Hyb.INK));
            y += 11;
        }
        boolean first = true;
        for (final Hologram.Recipe r : h.recipes) {
            final boolean icons = count(r.inputs) + count(r.outputs) > 0;
            if (!icons && shorten(r.name, w - 2 * PAD, width).isEmpty()) continue;
            if (!first) {
                out.add(new Elem(Kind.HAIRLINE, PAD, y + 1, w - 2 * PAD, 1, Hyb.FRAME, "", 1f, null, null, ""));
                y += 4;
            }
            first = false;
            final String name = shorten(r.name, w - 2 * PAD, width);
            if (!name.isEmpty()) {
                out.add(text(name, (w - width.applyAsInt(name)) / 2f, y, Hyb.MUTED));
                y += 10;
            }
            if (!icons) continue;
            final float left = (w - (gridIn + arrowW + gridOut)) / 2f;
            final int rowsIn = rows(count(r.inputs), cols), rowsOut = rows(count(r.outputs), cols);
            grid(out, r.inputs, left, y, cols);
            out.add(text("->", left + gridIn + 3, y + 5, Hyb.MUTED));
            grid(out, r.outputs, left + gridIn + arrowW, y, cols);
            y += Math.max(1, Math.max(rowsIn, rowsOut)) * CELL + 2;
        }
        if (out.isEmpty()) {
            out.add(text("empty", PAD, y, Hyb.MUTED));
            y += 10;
        }
        return new Panel(w, y + PAD - 1, out, false);
    }

    private static void grid(final List<Elem> out, final ItemStack[] stacks, final float x, final int y,
        final int cols) {
        int i = 0;
        for (final ItemStack s : stacks) {
            if (s == null) continue;
            out.add(icon(x + (i % cols) * CELL + 1, y + (i / cols) * CELL + 1, s, null, ""));
            i++;
        }
    }

    private static int count(final ItemStack[] a) {
        int n = 0;
        for (final ItemStack s : a) if (s != null) n++;
        return n;
    }

    private static int rows(final int n, final int cols) {
        return (n + cols - 1) / cols;
    }

    // endregion

    private static Elem text(final String s, final float x, final float y, final int color) {
        return new Elem(Kind.TEXT, x, y, 0, 9, color, s, 1f, null, null, "");
    }

    private static Elem small(final String s, final float x, final float y, final int color) {
        return new Elem(Kind.TEXT, x, y, 0, 7, color, s, SMALL, null, null, "");
    }

    private static Elem icon(final float x, final float y, @Nullable final ItemStack stack,
        @Nullable final String fluid, @Nullable final String tip) {
        return new Elem(Kind.ICON, x, y, ICON, ICON, 0, "", 1f, stack, fluid, tip == null ? "" : tip);
    }

    private static Elem dot(final float x, final int color) {
        return new Elem(Kind.DOT, x, 6, 6, 6, color, "", 1f, null, null, "");
    }
}

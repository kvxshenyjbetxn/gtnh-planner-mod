package com.gtnhplanner.ui.card;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.lwjgl.opengl.GL11;

import com.gtnhplanner.hologram.Hologram;
import com.gtnhplanner.hologram.HologramColors;
import com.gtnhplanner.hologram.HologramLayout;
import com.gtnhplanner.hologram.Summary;
import com.gtnhplanner.ui.theme.Fmt;
import com.gtnhplanner.ui.theme.Hyb;

/**
 * A hologram drawn as a card in the plan card's family (docs/design/holograms.md, Card look): the clean card's surface,
 * hairlines, tier chips, port tiles and well ({@link CardPaint}, {@link CardLayout}) around the hologram's own content,
 * in card units at the origin like {@link CleanCardView}. Compact cards show mini tiles under the
 * header. Open cards show a linked machine between its rails or a custom hologram's recipes with captions.
 * {@link #layout} is pure (text measured by the caller's function) and
 * kept by the overlay; {@link #draw} walks it.
 */
public final class HoloCardView {

    private HoloCardView() {}

    public static final int W = CardLayout.W;
    /** The least width of a compact card. */
    public static final int MIN_COMPACT = 120;
    /** The most width a compact card takes for its name; a longer name is shortened. */
    public static final int MAX_COMPACT = 200;

    /** The height of the "Card gone" note along the foot of a card whose card is gone. */
    public static final int NOTE_H = 14;

    static final int PAD = 6, HEAD_ICON = 20, TILE = 22, CELL = 24, COLS = 5, ARROW = 28;
    /** The compact card's tiles: size, gap, most columns and rows a side, the space round the arrow. */
    public static final int MINI = 18, MINI_GAP = 2, MINI_COLS = 4, MINI_ROWS = 3, MINI_SIDE_GAP = 5;
    private static final int COMPACT_RECIPES = 4;
    private static final int BODY_MIN = 2 * CardLayout.ROW, MACHINE = 40;
    private static final float[] NAME_SIZES = { 1.5f, 1.25f, 1f };
    private static final float COUNT_SIZE = 1.5f;

    public record Text(String s, float x, float y, float scale, int color) {}

    public record Chip(String label, int x, int y, int w) {}

    public record Icon(float x, float y, float size, @Nullable ItemStack stack) {}

    public record Tile(float x, float y, @Nullable ItemStack stack) {}

    /** A compact card's small tile: an item or a fluid (registry name), or neither for a "+N" tile. */
    public record Mini(float x, float y, int size, @Nullable ItemStack stack, @Nullable String fluid) {}

    /** A linked card's port row: its tile, icon and words, at {@code y} on the card's input or output rail. */
    public record Row(boolean output, int y, @Nullable ItemStack stack, @Nullable String fluid, boolean power,
        double perSecond, String name) {}

    public record Hair(float x, float y, float w) {}

    /** Where everything of a hologram's card sits, in card units. Read only once built. */
    public static final class Layout {

        public int w, h;
        public final boolean open;
        public boolean gone;
        public final List<Text> texts = new ArrayList<>();
        @Nullable
        public Chip chip;
        @Nullable
        public Icon head;
        public final List<Tile> tiles = new ArrayList<>();
        /** A compact card's inputs and outputs as small tiles (icons only). */
        public final List<Mini> minis = new ArrayList<>();
        public final List<Row> rows = new ArrayList<>();
        public final List<Hair> hairs = new ArrayList<>();
        @Nullable
        public int[] well;
        @Nullable
        public ItemStack machine;
        public float machineX, machineY;
        /** Every icon that has a tooltip, as the panels' ({@link HologramLayout.Elem}), card-local. */
        public final List<HologramLayout.Elem> elems = new ArrayList<>();
        /** Each resource's icon in the card, indexed as {@code HologramLinks.resources} numbers them. */
        public final List<HologramLayout.Port> ports = new ArrayList<>();
        public final List<HologramLayout.Band> bands = new ArrayList<>();

        Layout(final boolean open) {
            this.open = open;
        }

        /** The icon under a card-local point, or null. */
        @Nullable
        public HologramLayout.Elem iconAt(final double u, final double v) {
            for (final HologramLayout.Elem e : elems) {
                if (u >= e.x() && u < e.x() + e.w() && v >= e.y() && v < e.y() + e.h()) return e;
            }
            return null;
        }

        @Nullable
        public HologramLayout.Port portOf(final HologramLayout.Elem e) {
            for (final HologramLayout.Port p : ports)
                if (Math.abs(p.x() - (e.x() + e.w() / 2)) < 0.01 && Math.abs(p.y() - (e.y() + e.h() / 2)) < 0.01)
                    return p;
            return null;
        }

        @Nullable
        public HologramLayout.Port port(final boolean output, final int index) {
            for (final HologramLayout.Port p : ports) if (p.output() == output && p.index() == index) return p;
            return null;
        }

        /** The recipe whose rows hold card row {@code v}, or -1. */
        public int recipeAt(final double v) {
            for (final HologramLayout.Band b : bands) if (v >= b.top() && v < b.bottom()) return b.recipe();
            return -1;
        }
    }

    // region sizes (as asked by the brief: for a hologram and its look)

    public static int width(final Hologram h, final boolean open) {
        return layout(h, open, false, Hyb::width).w;
    }

    public static int height(final Hologram h, final boolean open) {
        return layout(h, open, false, Hyb::width).h;
    }

    /** Draws a card laid out afresh (the overlay keeps its layouts and calls {@link #draw(Layout, Hologram, ...)}). */
    public static void draw(final Hologram h, final boolean open, final boolean ringed, final Fmt.RateUnit unit) {
        draw(layout(h, open, false, Hyb::width), h, ringed, unit, null);
    }

    // endregion

    // region layout

    /**
     * The card for a hologram, compact or open. {@code planGone}: the linked card's plan no longer exists.
     *
     * @param width the width of a string at scale 1
     */
    public static Layout layout(final Hologram h, final boolean open, final boolean planGone,
        final ToIntFunction<String> width) {
        return layout(h, open, planGone, width, null);
    }

    /** The height of the quiet hint line along the foot of an open card that has icons. */
    public static final int HINT_H = 11;

    /**
     * As {@link #layout(Hologram, boolean, boolean, ToIntFunction)}, with {@code hint} (one muted line, null for none)
     * along the foot of an open card that has at least one icon.
     */
    public static Layout layout(final Hologram h, final boolean open, final boolean planGone,
        final ToIntFunction<String> width, @Nullable final String hint) {
        final Layout l = h.isLinked() ? linked(h, h.summary, open, planGone, width)
            : custom(h, open, open && hint != null ? width.applyAsInt(hint) + 2 * PAD : 0, width);
        if (hint != null && l.open && !l.elems.isEmpty()) {
            final String s = fit(hint, l.w - 2 * PAD, width);
            if (!s.isEmpty()) {
                l.texts.add(new Text(s, crisp((l.w - width.applyAsInt(s)) / 2f), l.h - 3, 1f, Hyb.MUTED));
                l.h += HINT_H;
            }
        }
        return l;
    }

    private static float crisp(final float v) {
        return Math.round(v * 2) / 2f;
    }

    /** The name at the largest size that fits {@code room}, else plain and shortened with dots. */
    private static Text name(final String s, final float x, final int room, final ToIntFunction<String> m) {
        String shown = s;
        float size = 1f;
        boolean fits = false;
        for (final float sz : NAME_SIZES) {
            if (m.applyAsInt(s) * sz <= room) {
                size = sz;
                fits = true;
                break;
            }
        }
        if (!fits) shown = fit(s, room, m);
        return new Text(shown, x, crisp(CardLayout.HEAD_Y + (CardLayout.HEAD - 7 * size) / 2f), size, Hyb.INK);
    }

    /** The text cut to {@code room} pixels, ending in dots when it had to be; "" when not even a letter fits. */
    public static String fit(final String s, final int room, final ToIntFunction<String> m) {
        if (m.applyAsInt(s) <= room) return s;
        for (int n = s.length() - 1; n > 0; n--) {
            final String c = s.substring(0, n)
                .stripTrailing() + "...";
            if (m.applyAsInt(c) <= room) return c;
        }
        return "";
    }

    /**
     * The header: an optional icon, the name large, then the count and the tier chip on the right. {@code fit}: the
     * card is as wide as that needs (from {@link #MIN_COMPACT} to {@link #W}); else it is {@link #W}.
     */
    private static void head(final Layout l, @Nullable final String name, @Nullable final ItemStack icon,
        final String tierName, final String countText, final boolean fit, final boolean centre,
        final ToIntFunction<String> m) {
        head(l, name, icon, tierName, countText, fit, centre, 0, m);
    }

    private static void head(final Layout l, @Nullable final String name, @Nullable final ItemStack icon,
        final String tierName, final String countText, final boolean fit, final boolean centre, final int minWidth,
        final ToIntFunction<String> m) {
        final int left = icon != null ? PAD + HEAD_ICON + 6 : 8;
        final int chipW = tierName.isEmpty() ? 0 : Math.max(36, Math.round(m.applyAsInt(tierName) * 1.5f) + 12);
        final int countW = countText.isEmpty() ? 0 : Math.round(m.applyAsInt(countText) * COUNT_SIZE);
        final int right = chipW + (chipW > 0 && countW > 0 ? 6 : 0) + countW;
        final int gap = right > 0 ? 8 : 0;
        final String nm = name == null ? "" : name;
        final int width = fit ? Math.max(
            Math.max(MIN_COMPACT, Math.min(W, minWidth)),
            Math.min(
                MAX_COMPACT,
                left + Math.round(m.applyAsInt(nm) * NAME_SIZES[0]) + gap + right + CardLayout.HEAD_Y))
            : W;
        l.w = width;
        if (icon != null) {
            l.head = new Icon(PAD, (CardLayout.HEADER - HEAD_ICON) / 2f, HEAD_ICON, icon);
            l.elems.add(
                new HologramLayout.Elem(
                    HologramLayout.Kind.ICON,
                    PAD,
                    (CardLayout.HEADER - HEAD_ICON) / 2f,
                    HEAD_ICON,
                    HEAD_ICON,
                    0,
                    "",
                    1f,
                    icon,
                    null,
                    ""));
        }
        if (!nm.isEmpty()) {
            final int room = width - left - gap - right - CardLayout.HEAD_Y;
            Text t = name(nm, left, room, m);
            if (centre) {
                // A custom hologram's title sits in the middle of the space its chips leave.
                final float tw = m.applyAsInt(t.s()) * t.scale();
                t = new Text(t.s(), crisp(left + Math.max(0, room - tw) / 2f), t.y(), t.scale(), t.color());
            }
            l.texts.add(t);
        }
        if (chipW > 0) l.chip = new Chip(tierName, width - CardLayout.HEAD_Y - chipW, CardLayout.HEAD_Y, chipW);
        if (countW > 0) {
            l.texts.add(
                new Text(
                    countText,
                    width - CardLayout.HEAD_Y - chipW - (chipW > 0 ? 6 : 0) - countW,
                    crisp(CardLayout.HEAD_Y + (CardLayout.HEAD - 7 * COUNT_SIZE) / 2f),
                    COUNT_SIZE,
                    Hyb.INK));
        }
        l.h = CardLayout.HEADER;
    }

    private static Layout linked(final Hologram hologram, @Nullable final Summary s, final boolean open,
        final boolean planGone, final ToIntFunction<String> m) {
        final boolean wide = open && s != null;
        final Layout l = new Layout(wide);
        l.gone = planGone || s != null && s.gone();
        if (s == null) {
            head(l, "Linked card", null, "", "", true, false, m);
            return note(l);
        }
        final String tier = s.tier()
            .isEmpty() ? ""
                : Hyb.tier(s.tier())
                    .name();
        if (!open) {
            final List<Res> ins = new ArrayList<>(), outs = new ArrayList<>();
            for (final Summary.Rate r : s.allInputs()
                .isEmpty() ? s.inputs() : s.allInputs()) add(ins, r.stack(), r.fluid());
            for (final Summary.Rate r : s.allOutputs()
                .isEmpty() ? s.outputs() : s.allOutputs()) add(outs, r.stack(), r.fluid());
            final Body body = Body.of(ins, outs, m);
            head(l, s.name(), s.mainOutput(), tier, s.countText(), true, false, body == null ? 0 : body.width, m);
            if (body != null) place(l, body, m);
            return note(l);
        }
        head(l, s.name(), null, tier, "", false, false, m);
        l.hairs.add(new Hair(1, CardLayout.HEADER, W - 2));
        final List<Row> ins = rows(s, false), outs = rows(s, true);
        final int top = CardLayout.RAILS_Y;
        final int[] inH = side(l, ins, false, s.moreInputs(), top, m),
            outH = side(l, outs, true, s.moreOutputs(), top, m);
        final int body = Math.max(BODY_MIN, Math.max(inH[0], outH[0]));
        // The machine and its count in the well between the rails.
        final int[] well = CardLayout.well(body);
        l.well = well;
        final boolean count = !s.countText()
            .isEmpty();
        final int block = (s.machine() != null ? MACHINE : 0) + (s.machine() != null && count ? 4 : 0)
            + (count ? CardLayout.RUN_H : 0);
        int y = well[1] + Math.max(0, (well[3] - block) / 2);
        final float cx = well[0] + well[2] / 2f;
        if (s.machine() != null) {
            l.machine = s.machine();
            l.machineX = cx - MACHINE / 2f;
            l.machineY = y;
            y += MACHINE + 4;
        }
        if (count) {
            l.texts.add(
                new Text(
                    s.countText(),
                    crisp(cx - m.applyAsInt(s.countText()) * Hyb.FIGURE / 2f),
                    y,
                    Hyb.FIGURE,
                    Hyb.INK));
        }
        l.h = top + body + 6;
        return note(l);
    }

    // region the compact body: inputs, an arrow and outputs as small icon tiles

    /** A resource of the compact body: an item or a fluid (by registry name). */
    private record Res(@Nullable ItemStack stack, @Nullable String fluid) {}

    /** Adds a resource unless the same is there (item and meta, or fluid); power (neither) is left out. */
    private static void add(final List<Res> list, @Nullable final ItemStack stack, @Nullable final String fluid) {
        if (stack == null && fluid == null) return;
        for (final Res r : list) {
            if (fluid != null ? fluid.equals(r.fluid())
                : r.stack() != null && r.fluid() == null
                    && r.stack()
                        .getItem() == stack.getItem()
                    && (stack.getItem() == null ? r.stack() == stack
                        : r.stack()
                            .getItemDamage() == stack.getItemDamage()))
                return;
        }
        list.add(new Res(fluid != null ? null : stack, fluid));
    }

    /** One side of the compact body: the tiles it shows ("+N" last when cut), its columns and rows. */
    private record Side(List<Res> shown, int more, int cols, int rows, int w, int h) {

        static Side of(final List<Res> all) {
            if (all.isEmpty()) return null;
            final int cols = Math.min(MINI_COLS, all.size());
            final int cap = cols * MINI_ROWS;
            final boolean cut = all.size() > cap;
            final List<Res> shown = cut ? all.subList(0, cap - 1) : all;
            final int count = shown.size() + (cut ? 1 : 0), rows = (count + cols - 1) / cols;
            return new Side(
                shown,
                cut ? all.size() - (cap - 1) : 0,
                cols,
                rows,
                cols * MINI + (cols - 1) * MINI_GAP,
                rows * MINI + (rows - 1) * MINI_GAP);
        }
    }

    /** The compact body's two sides (either may be null) and what it needs. */
    private static final class Body {

        final Side in, out;
        final int arrow, width, height;

        Body(final Side in, final Side out, final int arrow) {
            this.in = in;
            this.out = out;
            this.arrow = arrow;
            this.height = Math.max(in == null ? 0 : in.h(), out == null ? 0 : out.h());
            this.width = Math.min(W, 2 * PAD + content(in, out, arrow));
        }

        static int content(final Side in, final Side out, final int arrow) {
            final int a = in == null ? 0 : in.w(), b = out == null ? 0 : out.w();
            return a + b + (in != null && out != null ? 2 * MINI_SIDE_GAP + arrow : 0);
        }

        @Nullable
        static Body of(final List<Res> ins, final List<Res> outs, final ToIntFunction<String> m) {
            final Side in = Side.of(ins), out = Side.of(outs);
            if (in == null && out == null) return null;
            return new Body(in, out, Math.round(m.applyAsInt("->") * 1.5f));
        }
    }

    /** Puts the compact body under the header (the card's width already holds it). */
    private static void place(final Layout l, final Body b, final ToIntFunction<String> m) {
        final int top = CardLayout.HEADER + 5;
        l.hairs.add(new Hair(1, CardLayout.HEADER, l.w - 2));
        final int left = Math.round(Math.max(PAD, (l.w - Body.content(b.in, b.out, b.arrow)) / 2f));
        final int inRight = left + (b.in == null ? 0 : b.in.w());
        placeRow(l, b, top, inRight, b.in == null ? left : inRight + 2 * MINI_SIDE_GAP + b.arrow, m);
        l.h = top + b.height + 5;
    }

    private static void placeRow(final Layout l, final Body b, final int top, final int inRight, final int outLeft,
        final ToIntFunction<String> m) {
        if (b.in != null) side(l, b.in, inRight - b.in.w(), top + (b.height - b.in.h()) / 2, m);
        if (b.in != null && b.out != null) {
            l.texts
                .add(new Text("->", inRight + MINI_SIDE_GAP, crisp(top + (b.height - 7 * 1.5f) / 2f), 1.5f, Hyb.MUTED));
        }
        if (b.out != null) side(l, b.out, outLeft, top + (b.height - b.out.h()) / 2, m);
    }

    private static void side(final Layout l, final Side s, final float x, final float y,
        final ToIntFunction<String> m) {
        final int n = s.shown()
            .size() + (s.more() > 0 ? 1 : 0);
        for (int i = 0; i < n; i++) {
            final float tx = x + (i % s.cols()) * (MINI + MINI_GAP), ty = y + (i / s.cols()) * (MINI + MINI_GAP);
            if (i < s.shown()
                .size()) {
                final Res r = s.shown()
                    .get(i);
                l.minis.add(new Mini(tx, ty, MINI, r.stack(), r.fluid()));
            } else {
                l.minis.add(new Mini(tx, ty, MINI, null, null));
                final String more = "+" + s.more();
                final int tw = m.applyAsInt(more);
                final float sc = tw <= MINI - 2 ? 1f : (MINI - 2f) / tw;
                l.texts.add(
                    new Text(more, crisp(tx + (MINI - tw * sc) / 2f), crisp(ty + (MINI - 7 * sc) / 2f), sc, Hyb.INK));
            }
        }
    }

    // endregion

    /** The "card gone" note along the foot of a card that is gone. */
    private static Layout note(final Layout l) {
        if (l.gone) {
            l.texts.add(new Text("Card gone", PAD + 2, l.h + 1, 1f, Hyb.RED_INK));
            l.h += NOTE_H;
        }
        return l;
    }

    /** A linked card's rows on a side: its flows, then the power drawn (or made) when no flow says so. */
    private static List<Row> rows(final Summary s, final boolean output) {
        final List<Row> rows = new ArrayList<>();
        final List<Summary.Rate> rates = output ? s.outputs() : s.inputs();
        boolean power = false;
        for (final Summary.Rate r : rates) {
            final boolean p = r.stack() == null && r.fluid() == null;
            power |= p;
            rows.add(new Row(output, 0, r.stack(), r.fluid(), p, r.perSecond(), r.label() == null ? "" : r.label()));
        }
        final double eu = output ? s.madeEuPerTick() : s.euPerTick();
        if (!power && eu > 0) rows.add(new Row(output, 0, null, null, true, eu * 20, output ? "Power made" : "Power"));
        return rows;
    }

    /**
     * Places a side's rows and its "+N more" under them; returns {height}. Rows and icons are added to the layout, in
     * order: resources number their ports by the shown ones, power rows have none.
     */
    private static int[] side(final Layout l, final List<Row> rows, final boolean output, final int more, final int top,
        final ToIntFunction<String> m) {
        int y = top, index = 0;
        for (final Row r : rows) {
            final Row at = new Row(output, y, r.stack(), r.fluid(), r.power(), r.perSecond(), r.name());
            l.rows.add(at);
            if (!r.power()) {
                final float ix = CardLayout.iconX(output), iy = y + CardLayout.ICON_Y;
                l.elems.add(
                    new HologramLayout.Elem(
                        HologramLayout.Kind.ICON,
                        ix,
                        iy,
                        CardLayout.ICON,
                        CardLayout.ICON,
                        0,
                        "",
                        1f,
                        r.stack(),
                        r.fluid(),
                        r.name()));
                l.ports.add(
                    new HologramLayout.Port(output, index++, ix + CardLayout.ICON / 2f, iy + CardLayout.ICON / 2f, 0));
            }
            y += CardLayout.ROW;
        }
        if (more > 0) {
            l.texts.add(new Text("+" + more + " more", CardLayout.railX(output) + 6, y + 3, 1f, Hyb.MUTED));
            y += 14;
        }
        return new int[] { y - top };
    }

    @Nullable
    private static ItemStack firstIcon(final Hologram h) {
        for (final Hologram.Recipe r : h.recipes) for (final ItemStack s : r.outputs) if (s != null) return s;
        for (final Hologram.Recipe r : h.recipes) for (final ItemStack s : r.inputs) if (s != null) return s;
        return null;
    }

    private static int count(final ItemStack[] a) {
        int n = 0;
        for (final ItemStack s : a) if (s != null) n++;
        return n;
    }

    private static Layout custom(final Hologram h, final boolean open, final int hintWidth,
        final ToIntFunction<String> m) {
        final String tier = h.tier == null || h.tier.isEmpty() ? ""
            : Hyb.tier(h.tier)
                .name();
        final String countText = h.count > 0 ? "×" + h.count : "";
        final String title = h.title == null ? "" : h.title.trim();
        final ItemStack first = firstIcon(h);
        boolean named = false;
        for (final Hologram.Recipe r : h.recipes) named |= r.name != null && !r.name.isBlank();
        final boolean full = open && !(first == null && !named && !title.isEmpty());
        final Layout l = new Layout(full);
        if (!full) {
            final boolean bare = title.isEmpty() && tier.isEmpty() && countText.isEmpty();
            final List<Body> rows = new ArrayList<>();
            int inW = 0, outW = 0, more = 0;
            for (final Hologram.Recipe r : h.recipes) {
                final List<Res> ins = new ArrayList<>(), outs = new ArrayList<>();
                for (final ItemStack s : r.inputs) add(ins, s, null);
                for (final ItemStack s : r.outputs) add(outs, s, null);
                final Body row = Body.of(ins, outs, m);
                if (row == null) continue;
                if (rows.size() == COMPACT_RECIPES) {
                    more++;
                    continue;
                }
                rows.add(row);
                if (row.in != null) inW = Math.max(inW, row.in.w());
                if (row.out != null) outW = Math.max(outW, row.out.w());
            }
            final int gap = inW > 0 && outW > 0 ? 2 * MINI_SIDE_GAP + rows.get(0).arrow : 0;
            final int content = inW + gap + outW;
            // No item in the header: one output says little when a hologram makes several.
            head(
                l,
                bare && rows.isEmpty() ? "Hologram" : title,
                null,
                tier,
                countText,
                true,
                true,
                content + 2 * PAD,
                m);
            if (rows.isEmpty()) return l;
            // No title, tier or count: no header row, the recipes start at the top.
            if (!bare) l.hairs.add(new Hair(1, CardLayout.HEADER, l.w - 2));
            final int inRight = Math.round((l.w - content) / 2f) + inW;
            int y = bare ? PAD : CardLayout.HEADER + 5;
            boolean firstRow = true;
            for (final Body row : rows) {
                if (!firstRow) {
                    l.hairs.add(new Hair(PAD, y + 3, l.w - 2 * PAD));
                    y += 7;
                }
                placeRow(l, row, y, inRight, inRight + gap, m);
                y += row.height;
                firstRow = false;
            }
            if (more > 0) {
                final String label = "+" + more + " more recipes";
                l.texts.add(new Text(label, crisp((l.w - m.applyAsInt(label)) / 2f), y + 3, 1f, Hyb.MUTED));
                y += 12;
            }
            l.h = y + 5;
            return l;
        }
        int inW = 0, outW = 0, captionW = 0;
        boolean paired = false;
        for (final Hologram.Recipe r : h.recipes) {
            final int ins = count(r.inputs), outs = count(r.outputs);
            inW = Math.max(inW, Math.min(COLS, ins) * CELL);
            outW = Math.max(outW, Math.min(COLS, outs) * CELL);
            paired |= ins > 0 && outs > 0;
            if (r.name != null) captionW = Math.max(captionW, m.applyAsInt(r.name.trim()));
        }
        final int content = paired ? inW + ARROW + outW : Math.max(inW, outW);
        head(
            l,
            title,
            null,
            tier,
            countText,
            true,
            true,
            Math.max(hintWidth, Math.max(content, captionW) + 2 * PAD),
            m);
        // No title, tier or count: no header row, the recipes start at the top.
        final boolean headed = !title.isEmpty() || !tier.isEmpty() || !countText.isEmpty();
        if (headed) l.hairs.add(new Hair(1, CardLayout.HEADER, l.w - 2));
        int y = headed ? CardLayout.HEADER + 5 : PAD;
        final int[] seen = new int[2];
        boolean any = false;
        for (int ri = 0; ri < h.recipes.size(); ri++) {
            final Hologram.Recipe r = h.recipes.get(ri);
            final boolean icons = count(r.inputs) + count(r.outputs) > 0;
            final String caption = r.name == null ? "" : fit(r.name.trim(), l.w - 2 * PAD, m);
            if (!icons && caption.isEmpty()) continue;
            final int top = y;
            if (any) {
                l.hairs.add(new Hair(PAD, y, l.w - 2 * PAD));
                y += 5;
            }
            any = true;
            if (!caption.isEmpty()) {
                l.texts.add(new Text(caption, crisp((l.w - m.applyAsInt(caption)) / 2f), y, 1f, Hyb.MUTED));
                y += 12;
            }
            if (icons) {
                y += recipe(l, r, ri, y, seen, inW, outW, content, m);
                l.bands.add(new HologramLayout.Band(ri, top, y));
            }
        }
        if (!any) {
            l.texts.add(new Text("empty", PAD + 2, y, 1f, Hyb.MUTED));
            y += 12;
        }
        l.h = y + PAD;
        return l;
    }

    /** A recipe's inputs, an arrow and its outputs as rows of tiles from {@code y}; returns its height. */
    private static int recipe(final Layout l, final Hologram.Recipe r, final int ri, final int y, final int[] seen,
        final int inW, final int outW, final int content, final ToIntFunction<String> m) {
        final int nIn = count(r.inputs), nOut = count(r.outputs);
        final int rows = Math.max(1, Math.max((nIn + COLS - 1) / COLS, (nOut + COLS - 1) / COLS));
        final float left = (l.w - content) / 2f;
        final boolean paired = nIn > 0 && nOut > 0;
        seen[0] = grid(l, r.inputs, false, seen[0], left, paired ? inW : content, y, ri);
        seen[1] = grid(l, r.outputs, true, seen[1], paired ? left + inW + ARROW : left, paired ? outW : content, y, ri);
        if (paired) {
            l.texts.add(
                new Text(
                    "->",
                    crisp(left + inW + (ARROW - m.applyAsInt("->") * 1.5f) / 2f),
                    crisp(y + (rows * CELL - 7 * 1.5f) / 2f),
                    1.5f,
                    Hyb.MUTED));
        }
        return rows * CELL + 2;
    }

    private static int grid(final Layout l, final ItemStack[] stacks, final boolean output, final int base,
        final float left, final float width, final int y, final int recipe) {
        final int n = count(stacks);
        int i = 0;
        for (final ItemStack s : stacks) {
            if (s == null) continue;
            final int row = i / COLS, inRow = Math.min(COLS, n - row * COLS);
            final float tx = left + (width - inRow * CELL) / 2f + (i % COLS) * CELL + 1, ty = y + row * CELL + 1;
            l.tiles.add(new Tile(tx, ty, s));
            final float ix = tx + (TILE - 16) / 2f, iy = ty + (TILE - 16) / 2f;
            l.elems.add(new HologramLayout.Elem(HologramLayout.Kind.ICON, ix, iy, 16, 16, 0, "", 1f, s, null, ""));
            l.ports.add(new HologramLayout.Port(output, base + i, ix + 8, iy + 8, recipe));
            i++;
        }
        return base + i;
    }

    // endregion

    // region drawing

    private static final Map<String, FluidStack> FLUIDS = new HashMap<>();

    @Nullable
    private static FluidStack fluid(@Nullable final String name) {
        if (name == null) return null;
        if (FLUIDS.containsKey(name)) return FLUIDS.get(name);
        final Fluid f = FluidRegistry.getFluid(name);
        final FluidStack s = f == null ? null : new FluidStack(f, 1000);
        FLUIDS.put(name, s);
        return s;
    }

    /** A colour with its alpha scaled by a share (0 to 1). */
    private static int alpha(final int argb, final float share) {
        return Math.round((argb >>> 24) * share) << 24 | argb & 0xFFFFFF;
    }

    /**
     * The card, as {@link CleanCardView} draws a plan's: {@code ringed} for the one looked at, {@code hover} the icon
     * the crosshair is on. The hologram's colour tints its frame and its hairlines and its opacity scales the surface;
     * a linked card with a problem has its frame in the problem's colour, one that is gone is dimmed. The caller sets
     * {@link Hyb#fadeOut} for the card as a whole.
     */
    public static void draw(final Layout l, final Hologram h, final boolean ringed, final Fmt.RateUnit unit,
        @Nullable final HologramLayout.Elem hover) {
        final float outer = Hyb.fadeOut;
        if (l.gone) Hyb.fadeOut = 1 - (1 - outer) * 0.7f;
        try {
            body(l, h, ringed, unit, hover);
        } finally {
            Hyb.fadeOut = outer;
        }
    }

    private static void body(final Layout l, final Hologram h, final boolean ringed, final Fmt.RateUnit unit,
        @Nullable final HologramLayout.Elem hover) {
        final int w = l.w, height = l.h;
        Hyb.dropShadow(0, 0, w, height);
        if (ringed) Hyb.ring(-2, -2, w + 4, height + 4, 2, 0xC0000000 | Hyb.LIT & 0xFFFFFF);
        final Summary s = h.isLinked() ? h.summary : null;
        final boolean tinted = h.color >= 0;
        final int tone = s != null && s.tone() != 0 ? 0xFF000000 | s.tone() : 0;
        final int edge = tone != 0 ? tone : tinted ? 0xFF000000 | HologramColors.frame(h.color) : CardPaint.EDGE;
        final int fill = tinted ? Hyb.mix(CardPaint.SURFACE, HologramColors.background(h.color) | 0xFF000000, 0.5f)
            : CardPaint.SURFACE;
        final int hair = tinted ? Hyb.mix(HologramColors.line(h.color) | 0xFF000000, CardPaint.SURFACE, 0.35f)
            : CardPaint.HAIR;
        final boolean own = !Hyb.batching();
        if (own) Hyb.beginBatch();
        Hyb.rect(1, 1, w - 2, height - 2, alpha(fill, HologramColors.clampOpacity(h.opacity) / 100f));
        Hyb.rect(1, 0, w - 2, 1, edge);
        Hyb.rect(1, height - 1, w - 2, 1, edge);
        Hyb.rect(0, 1, 1, height - 2, edge);
        Hyb.rect(w - 1, 1, 1, height - 2, edge);
        for (final Hair r : l.hairs) Hyb.rect(r.x(), r.y(), r.w(), 1, hair);
        if (own) Hyb.endBatch();
        if (l.chip != null) {
            final Hyb.Tier tier = Hyb.tier(l.chip.label());
            RecipeCard.chip(
                l.chip.x(),
                l.chip.y(),
                l.chip.w(),
                CardLayout.HEAD,
                tier,
                tier.name(),
                tier.underline(),
                false,
                true);
        }
        if (l.head != null && l.head.stack() != null) {
            Hyb.icon(l.head.stack(), null, l.head.x(), l.head.y(), l.head.size(), 0);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
        }
        for (final Row r : l.rows) {
            CardPaint.portTile(r.output(), r.y(), false);
            CardPaint.icon(r.stack(), fluid(r.fluid()), r.power(), r.output(), r.y(), 0);
            CardPaint.flowWords(r.perSecond(), r.power(), r.fluid() != null, r.name(), unit, r.output(), r.y());
        }
        if (l.well != null) {
            CardPaint.well(l.well);
            if (l.machine != null) {
                Hyb.iconShadow(l.machine, null, l.machineX, l.machineY, MACHINE);
                Hyb.item(l.machine, l.machineX, l.machineY, MACHINE, 0);
                GL11.glDisable(GL11.GL_LIGHTING);
                GL11.glDisable(GL11.GL_DEPTH_TEST);
            }
        }
        for (final Tile t : l.tiles) {
            CardPaint.tile(
                t.x(),
                t.y(),
                TILE,
                TILE,
                CardPaint.TILE,
                CardPaint.TILE_EDGE,
                CardPaint.TILE_HI,
                CardPaint.TILE_LO);
            Hyb.icon(t.stack(), null, t.x() + (TILE - 16) / 2f, t.y() + (TILE - 16) / 2f, 16, 0);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
        }
        for (final Mini t : l.minis) {
            CardPaint.tile(
                t.x(),
                t.y(),
                t.size(),
                t.size(),
                CardPaint.TILE,
                CardPaint.TILE_EDGE,
                CardPaint.TILE_HI,
                CardPaint.TILE_LO);
            if (t.stack() != null || t.fluid() != null) {
                Hyb.icon(
                    t.stack(),
                    fluid(t.fluid()),
                    t.x() + (t.size() - 16) / 2f,
                    t.y() + (t.size() - 16) / 2f,
                    16,
                    0);
                GL11.glDisable(GL11.GL_LIGHTING);
                GL11.glDisable(GL11.GL_DEPTH_TEST);
            }
        }
        for (final Text t : l.texts) Hyb.text(t.s(), t.x(), t.y(), t.scale(), t.color());
        if (hover != null) Hyb.rect(hover.x() - 1, hover.y() - 1, hover.w() + 2, hover.h() + 2, 0x30FFFFFF);
    }

    // endregion
}

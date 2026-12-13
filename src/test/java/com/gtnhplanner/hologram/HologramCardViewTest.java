package com.gtnhplanner.hologram;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.function.ToIntFunction;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.data.flowchart.Tasks;
import com.gtnhplanner.ui.card.CardLayout;
import com.gtnhplanner.ui.card.HoloCardView;

/** The card look's sizes and ports (HoloCardView.layout is pure: text is measured by the test's own function). */
class HologramCardViewTest {

    /** Six pixels a character. */
    private static final ToIntFunction<String> W = s -> s.length() * 6;

    private static Hologram linked(final String name, final boolean gone, final int moreIn) {
        final Summary.Rate in = new Summary.Rate(null, "water", "Water", 2);
        final Summary s = new Summary(
            name,
            null,
            "HV",
            null,
            "×4",
            List.of(in, in),
            List.of(in),
            moreIn,
            0,
            120,
            0,
            0,
            gone);
        final Hologram h = new Hologram(0, 1, 2, 3);
        h.link = new Tasks.Link("p", "n");
        h.summary = s;
        return h;
    }

    private static Hologram custom(final FakeItems items) {
        final Hologram h = new Hologram(0, 1, 2, 3);
        h.title = "Smelting";
        h.tier = "LV";
        h.count = 2;
        final Hologram.Recipe r = new Hologram.Recipe();
        r.name = "Ingots";
        r.inputs[0] = items.stack("ore");
        r.inputs[1] = items.stack("coal");
        r.outputs[0] = items.stack("ingot");
        h.recipes.add(r);
        return h;
    }

    @Test
    void linkedCompactIsTheHeaderAndOpenIsTheWholeCard() {
        final Hologram h = linked("Electric Blast Furnace", false, 0);
        final HoloCardView.Layout compact = HoloCardView.layout(h, false, false, W);
        final HoloCardView.Layout open = HoloCardView.layout(h, true, false, W);
        // Under the header it shows what goes in and what comes out, as icons only.
        assertTrue(compact.h > CardLayout.HEADER);
        assertEquals(2, compact.minis.size());
        assertTrue(compact.w >= HoloCardView.MIN_COMPACT && compact.w <= HoloCardView.W);
        assertEquals(HoloCardView.W, open.w);
        assertTrue(open.h > compact.h);
        assertNotNull(open.well);
        // Two inputs, the power drawn and an output as the card's rows; each resource has its icon, power none.
        assertEquals(4, open.rows.size());
        assertNotNull(open.port(false, 1));
        assertNull(open.port(false, 2));
        assertNotNull(open.port(true, 0));
        assertEquals(0, compact.rows.size());
    }

    @Test
    void longNamesAreShortenedNeverCut() {
        final Hologram h = linked(
            "A very long machine name that cannot possibly fit in the compact header at all",
            false,
            0);
        final HoloCardView.Layout compact = HoloCardView.layout(h, false, false, W);
        assertEquals(HoloCardView.MAX_COMPACT, compact.w);
        for (final var t : compact.texts) {
            assertTrue(W.applyAsInt(t.s()) * t.scale() <= compact.w, t.s());
        }
        assertEquals("abc...", HoloCardView.fit("abcdefghij", 6 * 6, W));
    }

    @Test
    void aVeryLongCustomTitleKeepsTheCompactCardNarrow() {
        final Hologram h = custom(new FakeItems());
        h.title = "1".repeat(60);
        final HoloCardView.Layout compact = HoloCardView.layout(h, false, false, W);
        assertEquals(HoloCardView.MAX_COMPACT, compact.w);
        HoloCardView.Text title = null;
        for (final HoloCardView.Text t : compact.texts) {
            if (t.s()
                .startsWith("1")) title = t;
        }
        assertNotNull(title);
        assertTrue(
            title.s()
                .endsWith("..."),
            title.s());
        assertTrue(title.x() + W.applyAsInt(title.s()) * title.scale() <= compact.w);
        assertEquals(HoloCardView.MAX_COMPACT, HoloCardView.layout(h, true, false, W).w);
    }

    @Test
    void moreRowsGrowTheCardAndGoneAddsANote() {
        final HoloCardView.Layout plain = HoloCardView.layout(linked("M", false, 0), true, false, W);
        final HoloCardView.Layout more = HoloCardView.layout(linked("M", false, 3), true, false, W);
        assertTrue(more.h >= plain.h);
        final HoloCardView.Layout gone = HoloCardView.layout(linked("M", true, 0), false, false, W);
        assertTrue(gone.gone);
        final HoloCardView.Layout goneOpen = HoloCardView.layout(linked("M", true, 0), true, false, W);
        assertTrue(gone.h >= CardLayout.HEADER + HoloCardView.NOTE_H);
        assertTrue(goneOpen.h > CardLayout.HEADER);
        final Hologram none = new Hologram(0, 1, 2, 3);
        none.link = new Tasks.Link("p", "n");
        final HoloCardView.Layout bare = HoloCardView.layout(none, true, false, W);
        assertEquals(CardLayout.HEADER, bare.h);
        assertFalse(bare.open);
    }

    @Test
    void customCardsListRecipesAndKeepPorts() {
        final FakeItems items = new FakeItems();
        final Hologram h = custom(items);
        final HoloCardView.Layout compact = HoloCardView.layout(h, false, false, W);
        final HoloCardView.Layout open = HoloCardView.layout(h, true, false, W);
        // Ore and coal in, an ingot out: three small tiles under the header.
        assertEquals(3, compact.minis.size());
        assertTrue(compact.h > CardLayout.HEADER);
        assertNotNull(compact.chip);
        assertTrue(open.w < HoloCardView.W);
        for (final var tile : open.tiles) {
            assertTrue(tile.x() >= 0 && tile.x() + 22 <= open.w);
            assertTrue(tile.y() >= 0 && tile.y() + 22 <= open.h);
            assertNotNull(open.portOf(open.iconAt(tile.x() + 11, tile.y() + 11)));
        }
        assertTrue(open.h > compact.h);
        assertEquals(3, open.tiles.size());
        assertEquals(
            2,
            open.ports.stream()
                .filter(p -> !p.output())
                .count());
        assertEquals(1, open.bands.size());
        assertEquals(
            0,
            open.recipeAt(
                open.bands.get(0)
                    .top() + 1));
        assertEquals(-1, open.recipeAt(1));
        // A title alone has no more to show open than shut.
        final Hologram plain = new Hologram(0, 1, 2, 3);
        plain.title = "Just a label";
        final HoloCardView.Layout label = HoloCardView.layout(plain, true, false, W);
        assertFalse(label.open);
        assertEquals(CardLayout.HEADER, label.h);
    }

    @Test
    void aCustomTitleIsCentredInTheSpaceTheChipsLeave() {
        final Hologram h = custom(new FakeItems());
        for (final boolean open : new boolean[] { false, true }) {
            final HoloCardView.Layout l = HoloCardView.layout(h, open, false, W);
            HoloCardView.Text title = null, count = null;
            for (final HoloCardView.Text t : l.texts) {
                if (t.s()
                    .equals("Smelting")) title = t;
                if (t.s()
                    .equals("×2")) count = t;
            }
            assertNotNull(title);
            assertNotNull(count);
            // The title's own width plus its left margin match the gap to the count (8 px) on its right, mirrored.
            final float left = title.x(),
                right = count.x() - 8 - (title.x() + W.applyAsInt("Smelting") * title.scale());
            // Shut, the first recipe icon takes the left (6 + 20 + 6); open, the card's own margin (8).
            final int edge = open ? 8 : 32;
            assertTrue(left >= edge, "open=" + open);
            assertEquals(left - edge, right, 1.0f, "open=" + open);
        }
    }

    private static Hologram wide(final int ins, final int outs) {
        final Hologram h = new Hologram(0, 1, 2, 3);
        h.title = "Many";
        final Hologram.Recipe r = new Hologram.Recipe();
        for (int i = 0; i < ins && i < r.inputs.length; i++) r.inputs[i] = new ItemStack((Item) null, 1, i);
        for (int i = 0; i < outs && i < r.outputs.length; i++) r.outputs[i] = new ItemStack((Item) null, 1, 100 + i);
        h.recipes.add(r);
        return h;
    }

    @Test
    void customHintWidensOnlyTheOpenCard() {
        final Hologram h = wide(2, 1);
        final String hint = "Aim at an icon for recipes and uses";
        final var open = HoloCardView.layout(h, true, false, W, hint);
        assertEquals(W.applyAsInt(hint) + 12, open.w);
        assertTrue(
            open.texts.stream()
                .anyMatch(t -> hint.equals(t.s())));
        assertEquals(HoloCardView.layout(h, false, false, W).w, HoloCardView.layout(h, false, false, W, hint).w);
    }

    @Test
    void compactRecipesAlignAcrossRowsAndSkipEmptyRecipes() {
        final Hologram h = wide(2, 1);
        h.recipes.add(new Hologram.Recipe());
        final var second = wide(1, 2).recipes.get(0);
        second.inputs[0] = second.inputs[1] = h.recipes.get(0).inputs[1];
        h.recipes.add(second);
        final var l = HoloCardView.layout(h, false, false, W);
        assertEquals(6, l.minis.size());
        assertEquals(
            2,
            l.minis.stream()
                .map(HoloCardView.Mini::y)
                .distinct()
                .count());
        assertEquals(
            l.minis.get(1)
                .x(),
            l.minis.get(3)
                .x());
        assertEquals(
            l.minis.get(2)
                .x(),
            l.minis.get(4)
                .x());
        final var arrows = l.texts.stream()
            .filter(t -> "->".equals(t.s()))
            .toList();
        assertEquals(2, arrows.size());
        assertEquals(
            arrows.get(0)
                .x(),
            arrows.get(1)
                .x());
        assertEquals(CardLayout.HEADER + 10 + 2 * HoloCardView.MINI + 7, l.h);
    }

    @Test
    void compactRecipesStopAtFourRows() {
        final Hologram h = wide(1, 1);
        for (int i = 1; i < 6; i++) h.recipes.addAll(wide(1, 1).recipes);
        final var l = HoloCardView.layout(h, false, false, W);
        assertEquals(8, l.minis.size());
        assertEquals(
            4,
            l.minis.stream()
                .map(HoloCardView.Mini::y)
                .distinct()
                .count());
        assertTrue(
            l.texts.stream()
                .anyMatch(t -> "+2 more recipes".equals(t.s())));
        assertEquals(bottom(l) + 12 + 5, l.h, 0.01f);
    }

    private static float bottom(final HoloCardView.Layout l) {
        float b = 0;
        for (final var m : l.minis) b = Math.max(b, m.y() + m.size());
        return b;
    }

    @Test
    void compactIconsWrapIntoRowsAndStayWithinTheOpenWidth() {
        final HoloCardView.Layout l = HoloCardView.layout(wide(9, 2), false, false, W);
        assertEquals(11, l.minis.size());
        assertTrue(l.w <= HoloCardView.W);
        float right = 0;
        for (final var m : l.minis) right = Math.max(right, m.x() + m.size());
        assertTrue(right <= l.w);
        // Nine inputs at four a row are three rows; the card is as tall as them.
        final int rows = 3;
        assertEquals(CardLayout.HEADER + 5 + rows * HoloCardView.MINI + (rows - 1) * HoloCardView.MINI_GAP + 5, l.h);
        assertEquals(bottom(l), l.h - 5, 0.01f);
        // Inputs left of the arrow, outputs right of it, the two outputs level (one row, centred on the body).
        assertTrue(
            l.texts.stream()
                .anyMatch(
                    t -> t.s()
                        .equals("->")));
        final var out = l.minis.get(9);
        assertTrue(
            out.x() > l.minis.get(0)
                .x() + 3 * HoloCardView.MINI);
        assertEquals(
            out.y(),
            l.minis.get(10)
                .y(),
            0.01f);
        assertTrue(
            out.y() > l.minis.get(0)
                .y());
    }

    @Test
    void compactIconsAreCappedAtThreeRowsWithAMoreTile() {
        final HoloCardView.Layout l = HoloCardView.layout(wide(16, 1), false, false, W);
        // Twelve tiles on the inputs' side (eleven resources and a "+5"), one output.
        assertEquals(13, l.minis.size());
        assertTrue(
            l.texts.stream()
                .anyMatch(
                    t -> t.s()
                        .equals("+5")));
        assertNull(
            l.minis.get(11)
                .stack());
        assertNotNull(
            l.minis.get(10)
                .stack());
    }

    @Test
    void anEmptySideIsLeftOutWithItsArrowAndNoIconsMeansHeaderOnly() {
        final HoloCardView.Layout src = HoloCardView.layout(wide(0, 3), false, false, W);
        assertEquals(3, src.minis.size());
        assertTrue(
            src.texts.stream()
                .noneMatch(
                    t -> t.s()
                        .equals("->")));
        final HoloCardView.Layout sink = HoloCardView.layout(wide(2, 0), false, false, W);
        assertEquals(2, sink.minis.size());
        final Hologram bare = new Hologram(0, 1, 2, 3);
        bare.title = "Only a title";
        final HoloCardView.Layout none = HoloCardView.layout(bare, false, false, W);
        assertEquals(CardLayout.HEADER, none.h);
        assertTrue(none.minis.isEmpty());
        // Power is left out: a linked card with only a fluid-less, item-less rate has no body.
        final Hologram power = linked("P", false, 0);
        power.summary = new Summary(
            "P",
            null,
            "HV",
            null,
            "×4",
            List.of(new Summary.Rate(null, null, "Power", 1)),
            List.of(),
            0,
            0,
            0,
            0,
            0,
            false);
        assertEquals(CardLayout.HEADER, HoloCardView.layout(power, false, false, W).h);
    }

    @Test
    void anIconUnderAPointIsFound() {
        final FakeItems items = new FakeItems();
        final HoloCardView.Layout open = HoloCardView.layout(custom(items), true, false, W);
        final var first = open.ports.get(0);
        final var icon = open.iconAt(first.x(), first.y());
        assertNotNull(icon);
        assertSame(icon, open.iconAt(icon.x() + 1, icon.y() + 1));
        assertNull(open.iconAt(-5, -5));
        assertEquals(first, open.portOf(icon));
    }

    @Test
    void hintAddsOneLineToAnOpenCardWithIcons() {
        final Hologram h = linked("M", false, 0);
        final HoloCardView.Layout plain = HoloCardView.layout(h, true, false, W);
        final HoloCardView.Layout hinted = HoloCardView.layout(h, true, false, W, "Aim at an icon: R recipes");
        assertEquals(plain.h + HoloCardView.HINT_H, hinted.h);
        assertEquals(plain.texts.size() + 1, hinted.texts.size());
        assertEquals(HoloCardView.layout(h, false, false, W).h, HoloCardView.layout(h, false, false, W, "x").h);
    }
}

package com.gtnhplanner.hologram;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.function.ToIntFunction;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.data.flowchart.Tasks;
import com.gtnhplanner.hologram.HologramLayout.Kind;
import com.gtnhplanner.hologram.HologramLayout.Mode;
import com.gtnhplanner.hologram.HologramLayout.Panel;
import com.gtnhplanner.ui.theme.Fmt;

class HologramLayoutTest {

    /** Six pixels a character. */
    private static final ToIntFunction<String> W = s -> s.length() * 6;

    private static Summary summary(final String name, final boolean gone, final int moreIn, final int moreOut) {
        final Summary.Rate r = new Summary.Rate(null, "water", "Water", 2);
        return new Summary(
            name,
            null,
            "HV",
            null,
            "x4",
            List.of(r, r, r),
            List.of(r),
            moreIn,
            moreOut,
            120,
            0,
            0,
            gone);
    }

    private static Hologram linked(final Summary s) {
        final Hologram h = new Hologram(0, 1, 2, 3);
        h.link = new Tasks.Link("p", "n");
        h.summary = s;
        return h;
    }

    private static long count(final Panel p, final Kind k) {
        return p.elems()
            .stream()
            .filter(e -> e.kind() == k)
            .count();
    }

    @Test
    void shortenKeepsWholeWords() {
        assertEquals("one two", HologramLayout.shorten("one two", 100, W));
        assertEquals("alpha..", HologramLayout.shorten("alpha beta gamma", 7 * 6, W));
        assertEquals("", HologramLayout.shorten("supercalifragilistic", 30, W));
        assertEquals("", HologramLayout.shorten(null, 30, W));
    }

    @Test
    void tagWidthIsCapped() {
        final Hologram h = new Hologram(0, 0, 0, 0);
        h.title = "a very long title that would run far past the cap of the tag for sure";
        final Panel p = HologramLayout.layout(h, Mode.COMPACT, Fmt.RateUnit.SECOND, false, W);
        assertEquals(HologramLayout.TAG_HEIGHT, p.height());
        for (final var e : p.elems()) if (e.kind() == Kind.TEXT) {
            assertTrue(W.applyAsInt(e.text()) <= HologramLayout.COMPACT_TITLE);
            assertTrue(e.x() + W.applyAsInt(e.text()) <= p.width());
            assertTrue(
                e.text()
                    .endsWith(".."));
            assertFalse(
                e.text()
                    .endsWith("sur.."));
        }
        // Under the cap the title is whole and the panel as wide as it needs.
        h.title = "A title of some length";
        final Panel mid = HologramLayout.layout(h, Mode.COMPACT, Fmt.RateUnit.SECOND, false, W);
        assertEquals(
            "A title of some length",
            mid.elems()
                .get(0)
                .text());
        assertEquals(HologramLayout.PAD * 2 + 22 * 6, mid.width());
        h.title = "Hi";
        assertEquals(
            HologramLayout.TAG_MIN,
            HologramLayout.layout(h, Mode.COMPACT, Fmt.RateUnit.SECOND, false, W)
                .width());
    }

    @Test
    void linkedTagHasChipAndDot() {
        final Panel p = HologramLayout
            .layout(linked(summary("Mixer", false, 0, 0)), Mode.COMPACT, Fmt.RateUnit.SECOND, false, W);
        assertEquals(1, count(p, Kind.TIER));
        assertEquals(1, count(p, Kind.DOT));
        final var dot = p.elems()
            .stream()
            .filter(e -> e.kind() == Kind.DOT)
            .findFirst()
            .get();
        assertEquals(HologramLayout.GREEN, dot.color());
        assertFalse(p.dim());
    }

    @Test
    void openCountsTheRest() {
        final Panel p = HologramLayout
            .layout(linked(summary("Mixer", false, 2, 5)), Mode.OPEN, Fmt.RateUnit.SECOND, false, W);
        final List<String> texts = p.elems()
            .stream()
            .filter(e -> e.kind() == Kind.TEXT)
            .map(HologramLayout.Elem::text)
            .toList();
        assertTrue(texts.contains("+2"));
        assertTrue(texts.contains("+5"));
        assertTrue(texts.contains("120 EU/t"));
        assertEquals(4, count(p, Kind.ICON));
        assertFalse(texts.contains("card gone"));
    }

    @Test
    void goneIsDimmedAndSaysSo() {
        final Panel p = HologramLayout
            .layout(linked(summary("Mixer", true, 0, 0)), Mode.OPEN, Fmt.RateUnit.SECOND, false, W);
        assertTrue(p.dim());
        assertTrue(
            p.elems()
                .stream()
                .anyMatch(e -> "card gone".equals(e.text())));
        // A plan that no longer exists counts as gone too, whatever the summary says.
        final Panel q = HologramLayout
            .layout(linked(summary("Mixer", false, 0, 0)), Mode.COMPACT, Fmt.RateUnit.SECOND, true, W);
        assertTrue(q.dim());
    }

    @Test
    void unknownSummaryAsksToOpenThePlan() {
        final Hologram h = linked(null);
        final Panel tag = HologramLayout.layout(h, Mode.COMPACT, Fmt.RateUnit.SECOND, false, W);
        assertTrue(
            tag.elems()
                .stream()
                .anyMatch(e -> "?".equals(e.text())));
        final Panel open = HologramLayout.layout(h, Mode.OPEN, Fmt.RateUnit.SECOND, false, W);
        assertTrue(
            open.elems()
                .stream()
                .anyMatch(e -> "open its plan".equals(e.text())));
    }

    @Test
    void customOpenHasTitleNamesAndHairlines() {
        final Hologram h = new Hologram(0, 0, 0, 0);
        h.title = "Line";
        for (int i = 0; i < 2; i++) {
            final Hologram.Recipe r = new Hologram.Recipe();
            r.name = "R" + i;
            h.recipes.add(r);
        }
        final Panel p = HologramLayout.layout(h, Mode.OPEN, Fmt.RateUnit.SECOND, false, W);
        assertEquals(1, count(p, Kind.HAIRLINE));
        assertTrue(
            p.elems()
                .stream()
                .anyMatch(e -> "Line".equals(e.text())));
        assertTrue(
            p.elems()
                .stream()
                .anyMatch(e -> "R1".equals(e.text())));
    }

    @Test
    void noIconMeansNoGap() {
        final Hologram h = new Hologram(0, 0, 0, 0);
        h.title = "Line";
        final Panel p = HologramLayout.layout(h, Mode.COMPACT, Fmt.RateUnit.SECOND, false, W);
        assertEquals(0, count(p, Kind.ICON));
        final var t = p.elems()
            .stream()
            .filter(e -> e.kind() == Kind.TEXT)
            .findFirst()
            .get();
        assertEquals(HologramLayout.PAD, t.x());
        // Linked, no stack: same.
        final Panel q = HologramLayout
            .layout(linked(summary("Mixer", false, 0, 0)), Mode.COMPACT, Fmt.RateUnit.SECOND, false, W);
        assertEquals(4, count(q, Kind.ICON));
        final var qt = q.elems()
            .stream()
            .filter(e -> e.kind() == Kind.TEXT)
            .findFirst()
            .get();
        assertEquals(HologramLayout.PAD, qt.x());
    }

    @Test
    void emptyRecipesDrawNothing() {
        final Hologram h = new Hologram(0, 0, 0, 0);
        h.title = "Line";
        h.recipes.add(new Hologram.Recipe());
        final Panel open = HologramLayout.layout(h, Mode.OPEN, Fmt.RateUnit.SECOND, false, W);
        assertEquals(HologramLayout.TAG_HEIGHT, open.height());
        assertEquals(1, count(open, Kind.TEXT));
        assertTrue(
            open.elems()
                .stream()
                .noneMatch(e -> "->".equals(e.text())));
        // A name alone still shows, with no arrow.
        h.recipes.get(0).name = "Mine";
        final Panel named = HologramLayout.layout(h, Mode.OPEN, Fmt.RateUnit.SECOND, false, W);
        assertTrue(
            named.elems()
                .stream()
                .anyMatch(e -> "Mine".equals(e.text())));
        assertTrue(
            named.elems()
                .stream()
                .noneMatch(e -> "->".equals(e.text())));
    }

    @Test
    void pickHitsTheFrontOfAPanel() {
        // Facing south-ish: yaw 0, pitch 0 puts the panel's normal on +z; a ray from -z... from +z toward -z hits it.
        final double[] hit = HologramPick.panelHit(0, 0, 5, 0, 0, -1, 0, 0, 0, 0, 0, 0.0125, 80, 18);
        assertNotNull(hit);
        assertEquals(5, hit[0], 1e-9);
        assertEquals(40, hit[1], 1e-6);
        assertEquals(9, hit[2], 1e-6);
        assertNull(HologramPick.panelHit(2, 0, 5, 0, 0, -1, 0, 0, 0, 0, 0, 0.0125, 80, 18));
    }

    @Test
    void customTagShowsCountAndTierBeforeTheTitle() {
        final Hologram h = new Hologram(0, 0, 0, 0);
        h.title = "Line";
        h.count = 4;
        h.tier = "HV";
        final Panel p = HologramLayout.layout(h, Mode.COMPACT, Fmt.RateUnit.SECOND, false, W);
        assertEquals(1, count(p, Kind.TIER));
        final var texts = p.elems()
            .stream()
            .filter(e -> e.kind() == Kind.TEXT)
            .toList();
        assertEquals(
            "×4",
            texts.get(0)
                .text());
        assertEquals(
            "Line",
            texts.get(1)
                .text());
        final var chip = p.elems()
            .stream()
            .filter(e -> e.kind() == Kind.TIER)
            .findFirst()
            .get();
        assertTrue(
            texts.get(0)
                .x() < chip.x());
        assertTrue(
            chip.x() + chip.w() <= texts.get(1)
                .x());
        // None set: as before.
        h.count = 0;
        h.tier = "";
        final Panel q = HologramLayout.layout(h, Mode.COMPACT, Fmt.RateUnit.SECOND, false, W);
        assertEquals(0, count(q, Kind.TIER));
        assertEquals(1, count(q, Kind.TEXT));
    }

    @Test
    void customOpenShowsCountAndTierBesideTheTitle() {
        final Hologram h = new Hologram(0, 0, 0, 0);
        h.title = "Line";
        h.count = 12;
        h.tier = "EV";
        final Hologram.Recipe r = new Hologram.Recipe();
        r.name = "R";
        h.recipes.add(r);
        final Panel p = HologramLayout.layout(h, Mode.OPEN, Fmt.RateUnit.SECOND, false, W);
        assertEquals(1, count(p, Kind.TIER));
        assertTrue(
            p.elems()
                .stream()
                .anyMatch(e -> "×12".equals(e.text())));
        for (final var e : p.elems()) assertTrue(e.x() >= 0 && e.x() + e.w() <= p.width());
    }

    @Test
    void customPortsNumberTheIconsAcrossRecipes() {
        final FakeItems items = new FakeItems();
        final Hologram h = new Hologram(0, 0, 0, 0);
        h.title = "T";
        for (int k = 0; k < 2; k++) {
            final Hologram.Recipe r = new Hologram.Recipe();
            r.inputs[0] = items.stack("i" + k);
            r.outputs[0] = items.stack("o" + k);
            r.outputs[3] = items.stack("p" + k);
            h.recipes.add(r);
        }
        final Panel p = HologramLayout.layout(h, Mode.OPEN, Fmt.RateUnit.SECOND, false, W);
        assertEquals(
            2,
            p.ports()
                .stream()
                .filter(x -> !x.output())
                .count());
        assertEquals(
            4,
            p.ports()
                .stream()
                .filter(HologramLayout.Port::output)
                .count());
        assertNotNull(p.port(true, 3));
        assertNotNull(p.port(false, 1));
        assertNull(p.port(false, 2));
        assertEquals(
            4,
            HologramLinks.resources(h, true)
                .size());
        // The compact view draws every icon, so every one has its port.
        final Panel tag = HologramLayout.layout(h, Mode.COMPACT, Fmt.RateUnit.SECOND, false, W);
        assertEquals(
            6,
            tag.ports()
                .size());
        assertNotNull(tag.port(true, 3));
        assertNotNull(tag.port(false, 1));
        assertNull(tag.port(false, 2));
    }

    @Test
    void customCompactHasARowPerRecipeAndNoNames() {
        final FakeItems items = new FakeItems();
        final Hologram h = new Hologram(0, 0, 0, 0);
        h.title = "Line";
        h.count = 4;
        h.tier = "HV";
        for (int k = 0; k < 3; k++) {
            final Hologram.Recipe r = new Hologram.Recipe();
            r.name = "Name" + k;
            if (k != 1) {
                r.inputs[0] = items.stack("i" + k);
                r.outputs[0] = items.stack("o" + k);
            }
            h.recipes.add(r);
        }
        final Panel p = HologramLayout.layout(h, Mode.COMPACT, Fmt.RateUnit.SECOND, false, W);
        assertEquals(4, count(p, Kind.ICON));
        assertEquals(1, count(p, Kind.HAIRLINE));
        assertEquals(1, count(p, Kind.TIER));
        assertTrue(
            p.elems()
                .stream()
                .noneMatch(
                    e -> e.text()
                        .startsWith("Name")));
        assertEquals(
            2,
            p.elems()
                .stream()
                .filter(e -> "->".equals(e.text()))
                .count());
        for (final var e : p.elems()) assertTrue(e.x() >= 0 && e.x() + e.w() <= p.width());
    }

    @Test
    void customCompactWithNoTitleShowsOnlyRows() {
        final FakeItems items = new FakeItems();
        final Hologram h = new Hologram(0, 0, 0, 0);
        final Hologram.Recipe r = new Hologram.Recipe();
        r.inputs[0] = items.stack("a");
        r.outputs[0] = items.stack("b");
        h.recipes.add(r);
        final Panel p = HologramLayout.layout(h, Mode.COMPACT, Fmt.RateUnit.SECOND, false, W);
        assertEquals(2, count(p, Kind.ICON));
        assertEquals(1, count(p, Kind.TEXT));
        assertEquals(HologramLayout.PAD + HologramLayout.CELL + 2 + HologramLayout.PAD - 1, p.height());
    }

    @Test
    void linkedCompactShowsIconsAndMore() {
        final Panel p = HologramLayout
            .layout(linked(summary("Mixer", false, 2, 5)), Mode.COMPACT, Fmt.RateUnit.SECOND, false, W);
        final List<String> texts = p.elems()
            .stream()
            .filter(e -> e.kind() == Kind.TEXT)
            .map(HologramLayout.Elem::text)
            .toList();
        assertTrue(texts.contains("+2"));
        assertTrue(texts.contains("+5"));
        assertTrue(texts.contains("Mixer"));
        assertFalse(texts.contains("120 EU/t"));
        assertEquals(4, count(p, Kind.ICON));
        assertEquals(1, count(p, Kind.DOT));
        assertEquals(
            3,
            p.ports()
                .stream()
                .filter(x -> !x.output())
                .count());
        assertEquals(
            1,
            p.ports()
                .stream()
                .filter(HologramLayout.Port::output)
                .count());
        for (final var e : p.elems()) assertTrue(e.x() >= 0 && e.x() + e.w() <= p.width());
    }

    private static Hologram grid(final int in, final int out) {
        final FakeItems items = new FakeItems();
        final Hologram h = new Hologram(0, 0, 0, 0);
        final Hologram.Recipe r = new Hologram.Recipe();
        for (int i = 0; i < in; i++) r.inputs[i] = items.stack("i" + i);
        for (int i = 0; i < out; i++) r.outputs[i] = items.stack("o" + i);
        h.recipes.add(r);
        return h;
    }

    private static List<HologramLayout.Port> side(final Panel p, final boolean output) {
        return p.ports()
            .stream()
            .filter(x -> x.output() == output)
            .toList();
    }

    @Test
    void manyIconsWrapFourToARowInBothViews() {
        for (final Mode mode : Mode.values()) for (final int[] n : new int[][] { { 16, 16 }, { 7, 1 }, { 1, 9 } }) {
            final Panel p = HologramLayout.layout(grid(n[0], n[1]), mode, Fmt.RateUnit.SECOND, false, W);
            assertEquals(
                n[0] + n[1],
                p.ports()
                    .size());
            // Never wider than four icons a side and the arrow.
            assertTrue(p.width() <= 2 * 4 * HologramLayout.CELL + 18 + 2 * HologramLayout.PAD, "" + p.width());
            final int rows = (Math.max(n[0], n[1]) + 3) / 4;
            assertEquals(HologramLayout.PAD + rows * HologramLayout.CELL + 2 + HologramLayout.PAD - 1, p.height());
            for (final boolean output : new boolean[] { false, true }) {
                final var ports = side(p, output);
                assertEquals(
                    Math.min(4, ports.size()),
                    ports.stream()
                        .map(HologramLayout.Port::y)
                        .filter(
                            y -> y == ports.get(0)
                                .y())
                        .count());
                for (int i = 0; i < ports.size(); i++) {
                    assertEquals(
                        i,
                        ports.get(i)
                            .index());
                    assertEquals(
                        ports.get(0)
                            .y() + i / 4 * HologramLayout.CELL,
                        ports.get(i)
                            .y(),
                        1e-4);
                    assertTrue(
                        ports.get(i)
                            .x() >= 0
                            && ports.get(i)
                                .x() <= p.width());
                }
            }
            // Every icon inside the panel.
            for (final var e : p.elems()) assertTrue(e.x() >= 0 && e.x() + e.w() <= p.width());
        }
    }

    @Test
    void shortLastRowIsCentredAndTheArrowSitsMidWay() {
        final Panel p = HologramLayout.layout(grid(7, 1), Mode.OPEN, Fmt.RateUnit.SECOND, false, W);
        final var ins = side(p, false);
        // Row 2 holds three icons, centred under the four of row 1: half a cell in.
        assertEquals(
            ins.get(0)
                .x() + HologramLayout.CELL / 2f,
            ins.get(4)
                .x(),
            1e-4);
        assertEquals(
            ins.get(1)
                .x(),
            ins.get(4)
                .x() + HologramLayout.CELL / 2f,
            1e-4);
        // The lone output is centred in its own column, level with the middle of two rows.
        final var out = side(p, true).get(0);
        assertEquals(
            ins.get(0)
                .y(),
            out.y(),
            1e-4);
        final var arrow = p.elems()
            .stream()
            .filter(e -> "->".equals(e.text()))
            .findFirst()
            .get();
        assertEquals(HologramLayout.PAD + HologramLayout.CELL - 4.5f, arrow.y(), 1e-3);
    }

    @Test
    void recipeBandsAndPortsKnowTheirRecipe() {
        final Hologram h = grid(5, 1);
        final Hologram g = grid(1, 1);
        h.recipes.add(g.recipes.get(0));
        h.title = "T";
        final Panel p = HologramLayout.layout(h, Mode.OPEN, Fmt.RateUnit.SECOND, false, W);
        assertEquals(
            0,
            p.port(false, 4)
                .recipe());
        assertEquals(
            1,
            p.port(false, 5)
                .recipe());
        assertEquals(
            1,
            p.recipeAt(
                p.port(false, 5)
                    .y()));
        assertEquals(
            0,
            p.recipeAt(
                p.port(false, 0)
                    .y()));
        assertEquals(-1, p.recipeAt(2));
        final var e = p.elems()
            .stream()
            .filter(x -> x.kind() == Kind.ICON)
            .findFirst()
            .get();
        assertSame(p.port(false, 0), p.portOf(e));
    }

    @Test
    void linkedPortsFollowTheShownFlows() {
        final Panel p = HologramLayout
            .layout(linked(summary("Mixer", false, 0, 0)), Mode.OPEN, Fmt.RateUnit.SECOND, false, W);
        assertEquals(
            3,
            p.ports()
                .stream()
                .filter(x -> !x.output())
                .count());
        assertEquals(
            1,
            p.ports()
                .stream()
                .filter(HologramLayout.Port::output)
                .count());
    }
}

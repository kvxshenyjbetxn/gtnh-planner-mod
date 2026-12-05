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

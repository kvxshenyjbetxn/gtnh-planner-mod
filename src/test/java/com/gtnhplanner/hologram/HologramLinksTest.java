package com.gtnhplanner.hologram;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.hologram.HologramLinks.Link;
import com.gtnhplanner.hologram.HologramLinks.Node;
import com.gtnhplanner.hologram.HologramLinks.Res;

class HologramLinksTest {

    private static Res item(final String n, final int damage) {
        return Res.ofItem(n, damage);
    }

    private static Node node(final String name, final int dim, final double x, final List<Res> in,
        final List<Res> out) {
        return new Node(name, dim, x, 64, 0, true, in, out);
    }

    @Test
    void matchesItemsByIdentityAndDamageWithWildcard() {
        assertTrue(item("a", 0).matches(item("a", 0)));
        assertFalse(item("a", 0).matches(item("a", 1)));
        assertTrue(item("a", HologramLinks.WILDCARD).matches(item("a", 7)));
        assertTrue(item("a", 7).matches(item("a", HologramLinks.WILDCARD)));
        assertFalse(item("a", 0).matches(item("b", 0)));
        assertTrue(
            Res.ofFluid("water")
                .matches(Res.ofFluid("water")));
        assertFalse(
            Res.ofFluid("water")
                .matches(Res.ofFluid("lava")));
        assertFalse(
            Res.ofFluid("water")
                .matches(item("water", 0)));
        assertFalse(item("water", 0).matches(Res.ofFluid("water")));
        assertFalse(new Res(null, 0, null).matches(new Res(null, 0, null)));
    }

    @Test
    void oneLinkPerOutputAndInputPair() {
        final Node a = node("a", 0, 0, List.of(), List.of(item("x", 0), Res.ofFluid("w")));
        final Node b = node("b", 0, 10, List.of(item("x", 0), item("x", 0), Res.ofFluid("w")), List.of());
        final List<Link> links = HologramLinks.compute(List.of(a, b));
        assertEquals(3, links.size());
        assertTrue(
            links.stream()
                .allMatch(l -> l.from() == a && l.to() == b));
        assertEquals(
            2,
            links.stream()
                .filter(l -> l.fromSlot() == 0)
                .count());
        assertEquals(
            1,
            links.stream()
                .filter(l -> l.fromSlot() == 1 && l.toSlot() == 2)
                .count());
    }

    @Test
    void neverToItselfOrAcrossDimensionsOrFar() {
        final Node a = node("a", 0, 0, List.of(item("x", 0)), List.of(item("x", 0)));
        assertTrue(
            HologramLinks.compute(List.of(a))
                .isEmpty());
        final Node nether = node("n", -1, 5, List.of(item("x", 0)), List.of());
        assertTrue(
            HologramLinks.compute(List.of(a, nether))
                .isEmpty());
        final Node near = node("c", 0, 47, List.of(item("x", 0)), List.of());
        final Node far = node("d", 0, 49, List.of(item("x", 0)), List.of());
        final List<Link> links = HologramLinks.compute(List.of(a, near, far));
        assertEquals(
            1,
            links.stream()
                .filter(l -> l.to() == near)
                .count());
        assertEquals(
            0,
            links.stream()
                .filter(l -> l.to() == far)
                .count());
    }

    @Test
    void neighbourCellsAreSearchedAndOptedOutNodesLeftOut() {
        final Node a = node("a", 0, 47.9, List.of(), List.of(item("x", 0)));
        final Node b = node("b", 0, 48.1, List.of(item("x", 0)), List.of());
        assertEquals(
            1,
            HologramLinks.compute(List.of(a, b))
                .size());
        final Node off = new Node("o", 0, 48.5, 64, 0, false, List.of(item("x", 0)), List.of());
        assertEquals(
            1,
            HologramLinks.compute(List.of(a, b, off))
                .size());
        final Node offOut = new Node("p", 0, 48.5, 64, 0, false, List.of(), List.of(item("x", 0)));
        assertEquals(
            1,
            HologramLinks.compute(List.of(a, b, offOut))
                .size());
    }

    @Test
    void capsTheLinks() {
        final List<Res> many = java.util.Collections.nCopies(64, item("x", 0));
        final Node a = node("a", 0, 0, List.of(), many);
        final Node b = node("b", 0, 1, many, List.of());
        assertEquals(
            HologramLinks.MAX_LINKS,
            HologramLinks.compute(List.of(a, b))
                .size());
    }

    @Test
    void hologramsWithShowLinksOffTakeNoPart() {
        final FakeItems items = new FakeItems();
        final Hologram h = new Hologram(0, 1, 2, 3);
        final Hologram.Recipe r = new Hologram.Recipe();
        r.outputs[0] = items.stack("o");
        h.recipes.add(r);
        assertNotNull(HologramLinks.nodeOf(h));
        h.showLinks = false;
        assertNull(HologramLinks.nodeOf(h));
        h.showLinks = true;
        h.recipes.clear();
        assertNull(HologramLinks.nodeOf(h));
    }

    @Test
    void linkedResourcesUseTheFullListsElseTheShownFlows() {
        final Summary.Rate shown = new Summary.Rate(null, "water", "Water", 2);
        final Summary.Rate power = new Summary.Rate(null, null, "EU", 2);
        final Summary old = new Summary(
            "m",
            null,
            "",
            null,
            "",
            List.of(shown, power),
            List.of(),
            0,
            0,
            0,
            0,
            0,
            false);
        assertEquals(
            1,
            HologramLinks.resources(old, false)
                .size());
        final Summary full = new Summary(
            "m",
            null,
            "",
            null,
            "",
            List.of(shown),
            List.of(),
            4,
            0,
            0,
            0,
            0,
            false,
            List.of(shown, new Summary.Rate(null, "lava", "", 0)),
            List.of());
        assertEquals(
            2,
            HologramLinks.resources(full, false)
                .size());
        assertTrue(
            HologramLinks.resources(full, false)
                .get(1)
                .matches(Res.ofFluid("lava")));
    }

    @Test
    void aLinkedHologramsRatesAreReadBySlotAndOldSavesFallBackToTheShownFlows() {
        final Summary.Rate lava = new Summary.Rate(null, "lava", "Lava", 3);
        final Summary.Rate water = new Summary.Rate(null, "water", "Water", 5);
        final Summary full = new Summary(
            "m",
            null,
            "",
            null,
            "",
            List.of(),
            List.of(lava),
            0,
            0,
            0,
            0,
            0,
            false,
            List.of(),
            List.of(water, new Summary.Rate(null, "lava", "", 0)));
        final Hologram h = new Hologram(0, 1, 2, 3);
        h.link = new com.gtnhplanner.data.flowchart.Tasks.Link("p", "n");
        h.summary = full;
        assertEquals(5, HologramLinks.rateOf(h, true, 0), 1e-9);
        // The second resource has no rate in the full list (an older save): the shown flow's is used.
        assertEquals(3, HologramLinks.rateOf(h, true, 1), 1e-9);
        assertEquals(-1, HologramLinks.rateOf(h, true, 2), 1e-9);
        assertEquals(-1, HologramLinks.rateOf(h, false, 0), 1e-9);
        assertEquals(-1, HologramLinks.rateOf(new Hologram(0, 1, 2, 4), true, 0), 1e-9, "a custom hologram has none");
        h.summary = full.withGone(true);
        assertEquals(-1, HologramLinks.rateOf(h, true, 0), 1e-9);
    }

    @Test
    void fullResourceListsSurviveNbtAndOldSavesStillRead() {
        final FakeItems items = new FakeItems();
        final Summary s = new Summary(
            "m",
            null,
            "",
            null,
            "",
            List.of(),
            List.of(),
            0,
            0,
            0,
            0,
            0,
            false,
            List.of(new Summary.Rate(items.stack("a"), null, "", 0), new Summary.Rate(null, "lava", "", 0)),
            List.of(new Summary.Rate(items.stack("b"), null, "", 0)));
        final var tag = HologramNbt.write(s, items);
        final Summary back = HologramNbt.readSummary(tag, items);
        assertEquals(
            2,
            back.allInputs()
                .size());
        assertEquals(
            "lava",
            back.allInputs()
                .get(1)
                .fluid());
        assertEquals(
            1,
            back.allOutputs()
                .size());
        tag.removeTag("AllIn");
        tag.removeTag("AllOut");
        final Summary old = HologramNbt.readSummary(tag, items);
        assertTrue(
            old.allInputs()
                .isEmpty());
        assertTrue(
            old.allOutputs()
                .isEmpty());
    }

    @Test
    void farHologramsLinkWhateverTheirDistanceFromAnyPlayer() {
        // Pairs are by distance between the two only: nothing here knows where anyone stands.
        final Node a = node("a", 0, 100000, List.of(), List.of(item("x", 0)));
        final Node b = node("b", 0, 100030, List.of(item("x", 0)), List.of());
        assertEquals(
            1,
            HologramLinks.compute(List.of(a, b))
                .size());
    }

    @Test
    void focusSelectsByIconThenRecipeThenWholeHologram() {
        final Node a = node("a", 0, 0, List.of(), List.of(item("x", 0), item("y", 0), item("z", 0)));
        final Node b = node("b", 0, 5, List.of(item("x", 0), item("y", 0)), List.of(item("w", 0)));
        final Node c = node("c", 0, 9, List.of(item("w", 0), item("z", 0)), List.of());
        final List<Link> links = HologramLinks.compute(List.of(a, b, c));
        assertEquals(4, links.size());
        // a's outputs 0 and 1 are recipe 0, output 2 recipe 1.
        final HologramLinks.RecipeOf recipes = (o, out, i) -> i >= 2 ? 1 : 0;
        long all = 0, recipe0 = 0, recipe1 = 0, icon = 0, other = 0;
        for (final Link l : links) {
            if (HologramLinks.selects(l, "a", null, -1, recipes)) all++;
            if (HologramLinks.selects(l, "a", null, 0, recipes)) recipe0++;
            if (HologramLinks.selects(l, "a", null, 1, recipes)) recipe1++;
            if (HologramLinks.selects(l, "a", new HologramLayout.Port(true, 1, 0, 0, 0), -1, recipes)) icon++;
            if (HologramLinks.selects(l, "elsewhere", null, -1, recipes)) other++;
        }
        assertEquals(3, all);
        assertEquals(2, recipe0);
        assertEquals(1, recipe1);
        assertEquals(1, icon);
        assertEquals(0, other);
        // An input icon of b picks b's links in, not an output of the same number.
        final HologramLayout.Port in0 = new HologramLayout.Port(false, 0, 0, 0, 0);
        assertEquals(
            1,
            links.stream()
                .filter(l -> HologramLinks.selects(l, "b", in0, -1, recipes))
                .count());
        // Looking at b with no icon: its two inputs and its output.
        assertEquals(
            3,
            links.stream()
                .filter(l -> HologramLinks.selects(l, "b", null, -1, recipes))
                .count());
    }

    @Test
    void ribbonMaths() {
        assertEquals(0.035, HologramLinks.ribbonHalfWidth(1), 1e-9);
        assertEquals(0.22, HologramLinks.ribbonHalfWidth(100), 1e-9);
        assertEquals(0, HologramLinks.arrowPositions(0, 3).length);
        assertEquals(4, HologramLinks.arrowPositions(3, 0).length);
        assertEquals(0, HologramLinks.arrowFade(0, 3), 1e-9);
        assertEquals(1, HologramLinks.arrowFade(1.5, 3), 1e-9);
        final double[] mid = HologramLinks.curvePoint(new double[] { 0, 0, 0 }, new double[] { 10, 0, 0 }, 0.5);
        assertEquals(5, mid[0], 1e-9);
        assertTrue(mid[1] > 0);
    }
}

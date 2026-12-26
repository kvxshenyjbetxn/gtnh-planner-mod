package com.gtnhplanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.data.flowchart.Drawer;
import com.gtnhplanner.data.flowchart.Drawer.Kind;
import com.gtnhplanner.data.flowchart.Drawer.Link;
import com.gtnhplanner.data.flowchart.Drawer.Rule;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Serializer;

/**
 * A buffer drawer's data ({@code docs/design/buffer-drawers.md}): how a product or a source becomes one when a port of
 * the other side is linked, how it goes back to the end it still is, and that a save keeps it.
 */
class BufferDrawerModelTest {

    private static final UUID MAKER = UUID.nameUUIDFromBytes("maker".getBytes()),
        USER = UUID.nameUUIDFromBytes("user".getBytes()), OTHER = UUID.nameUUIDFromBytes("other".getBytes());

    @Test
    void customNamesSurviveSaveAndClearToTheResourceOnEveryKind() {
        for (Kind kind : Kind.values()) {
            Drawer d = new Drawer(kind, "item:dust");
            if (kind == Kind.BUFFER) {
                d.addPort(new Link(MAKER, 0), false);
                d.addPort(new Link(USER, 0), true);
            }
            d.setLabel("Dust");
            d.rename("  West  ");
            Drawer back = Serializer.readDrawer(
                Serializer.GSON.toJsonTree(d, Drawer.class)
                    .getAsJsonObject());
            assertEquals(kind == Kind.BYPRODUCT ? Kind.PRODUCT : kind, back.getKind());
            assertEquals("West", back.getLabel());
            back.rename("   ");
            assertEquals("Dust", back.getLabel());
            assertFalse(back.hasCustomName());
            assertEquals("item:dust", back.getResourceKey());
        }
    }

    @Test
    void aProductGivenAnInputIsABufferAndBackAgain() {
        final Drawer d = new Drawer(Kind.PRODUCT, "item:dust");
        d.setTarget(Rule.EXACTLY, 12);
        d.addPort(new Link(MAKER, 0), false);
        assertEquals(Kind.PRODUCT, d.getKind());
        assertTrue(d.addPort(new Link(USER, 1), true));
        assertEquals(Kind.BUFFER, d.getKind());
        assertEquals(List.of(new Link(MAKER, 0)), d.getLinks());
        assertEquals(List.of(new Link(USER, 1)), d.getTakers());
        assertTrue(d.holds(USER, 1, true));
        assertTrue(d.holds(MAKER, 0, false));
        assertFalse(d.holds(USER, 1, false));
        assertEquals(Rule.EXACTLY, d.effectiveRule(), "a buffer keeps its rule");
        assertTrue(d.isAnchor());

        assertTrue(d.removePort(new Link(USER, 1), true));
        assertEquals(Kind.PRODUCT, d.getKind(), "no users left: a product again");
        assertEquals(Rule.EXACTLY, d.getRule());
    }

    @Test
    void aSourceGivenAnOutputIsABufferWhoseUsersWereItsLinks() {
        final Drawer d = new Drawer(Kind.SOURCE, "item:dust");
        d.addPort(new Link(USER, 0), true);
        d.addPort(new Link(MAKER, 2), false);
        assertEquals(Kind.BUFFER, d.getKind());
        assertEquals(List.of(new Link(MAKER, 2)), d.getLinks());
        assertEquals(List.of(new Link(USER, 0)), d.getTakers());

        d.removePort(new Link(MAKER, 2), false);
        assertEquals(Kind.SOURCE, d.getKind(), "no makers left: a source again");
        assertEquals(List.of(new Link(USER, 0)), d.getLinks());
        assertTrue(
            d.getTakers()
                .isEmpty());
    }

    @Test
    void trashTakesNoInput() {
        final Drawer d = new Drawer(Kind.TRASH, "item:dust");
        assertFalse(d.takesSide(true));
        assertFalse(d.addPort(new Link(USER, 0), true));
        assertEquals(Kind.TRASH, d.getKind());
    }

    @Test
    void aPortHasOneDrawerEachWay() {
        final Graph g = new Graph("t");
        final Drawer a = new Drawer(Kind.PRODUCT, "item:dust"), b = new Drawer(Kind.SOURCE, "item:dust");
        g.addDrawer(a);
        g.addDrawer(b);
        g.linkDrawerPort(a.getId(), new Link(MAKER, 0), false);
        g.linkDrawerPort(b.getId(), new Link(USER, 0), true);
        // The user now draws from a, which makes it a buffer; b lets go of it.
        g.linkDrawerPort(a.getId(), new Link(USER, 0), true);
        assertEquals(Kind.BUFFER, a.getKind());
        assertEquals(g.drawerAt(USER, 0, true), a);
        assertTrue(
            b.getLinks()
                .isEmpty());
        // Removing the user's card lets the buffer be a product again.
        a.removeLinksTo(USER);
        assertEquals(Kind.PRODUCT, a.getKind());
    }

    @Test
    void aSaveKeepsABuffer() {
        final Graph g = new Graph("t");
        final Drawer d = new Drawer(Kind.PRODUCT, "item:dust");
        d.setTarget(Rule.AT_MOST, 3);
        g.addDrawer(d);
        g.linkDrawerPort(d.getId(), new Link(MAKER, 0), false);
        g.linkDrawerPort(d.getId(), new Link(USER, 1), true);
        g.linkDrawerPort(d.getId(), new Link(OTHER, 0), true);
        final Graph back = Serializer.decode(Serializer.encode(g));
        final Drawer again = back.getDrawer(d.getId());
        assertEquals(Kind.BUFFER, again.getKind());
        assertEquals(List.of(new Link(MAKER, 0)), again.getLinks());
        assertEquals(List.of(new Link(USER, 1), new Link(OTHER, 0)), again.getTakers());
        assertEquals(Rule.AT_MOST, again.getRule());
        assertEquals(3, again.getRate(), 1e-9);
        assertFalse(again.weighted(false));
        assertFalse(again.weighted(true));
        assertEquals(0, again.getRetainedPercent());
    }

    @Test
    void resettingBothSidesPreservesWireRoutesAndTheTarget() {
        Drawer drawer = new Drawer(Kind.BUFFER, "item:dust");
        drawer.addPort(
            new Link(MAKER, 0).withWeight(0.0)
                .withWaypoints(List.of(new int[] { 15, 25 })),
            false);
        drawer.addPort(
            new Link(USER, 0).withWeight(3.0)
                .withWaypoints(List.of(new int[] { 35, 45 })),
            true);
        drawer.setRetainedPercent(25);
        drawer.setTarget(Rule.EXACTLY, 40);
        assertTrue(drawer.hasSplit());
        drawer.clearSplit();
        assertFalse(drawer.hasSplit());
        assertEquals(2, drawer.heldCount());
        assertNull(
            drawer.heldAt(0)
                .link()
                .weight());
        assertNull(
            drawer.heldAt(1)
                .link()
                .weight());
        assertEquals(
            15,
            drawer.heldAt(0)
                .link()
                .waypoints()
                .getFirst()[0]);
        assertEquals(
            35,
            drawer.heldAt(1)
                .link()
                .waypoints()
                .getFirst()[0]);
        assertEquals(Rule.EXACTLY, drawer.getRule());
        assertEquals(40, drawer.getRate());
    }

    @Test
    void weightsBelongToPortsOnTheirOwnSideAcrossSavesAndEdits() {
        final Graph g = new Graph("Split");
        final Drawer d = new Drawer(Kind.BUFFER, "item:dust");
        final Link both = new Link(MAKER, 0), next = new Link(OTHER, 0);
        d.addPort(both, false);
        d.addPort(both, true);
        assertFalse(
            d.sideOf(
                d.getLinks()
                    .get(0)));
        assertTrue(
            d.sideOf(
                d.getTakers()
                    .get(0)));
        d.addPort(next, true);
        d.setWeight(both, false, 3.5);
        d.setWeight(both, true, 0.0);
        d.setRetainedPercent(25);
        d.setWaypoints(both, true, List.of(new int[] { 15, 25 }));
        g.addDrawer(d);

        final Drawer copy = Serializer.decode(Serializer.encode(g))
            .getDrawer(d.getId());
        assertEquals(25, copy.getRetainedPercent());
        assertTrue(copy.weighted(false));
        assertTrue(copy.weighted(true));
        assertFalse(
            copy.sideOf(
                copy.getLinks()
                    .get(0)));
        assertTrue(
            copy.sideOf(
                copy.getTakers()
                    .get(0)));
        assertTrue(copy.isTaker(new Link(MAKER, 0)));
        assertEquals(
            3.5,
            copy.getLinks()
                .get(0)
                .weight());
        assertEquals(
            0.0,
            copy.getTakers()
                .get(0)
                .weight());
        assertNull(
            copy.getTakers()
                .get(1)
                .weight());
        assertFalse(copy.addPort(both.withWeight(2.0), true));
        copy.setWeight(both, true, 2.0);
        assertEquals(
            1,
            copy.getTakers()
                .get(0)
                .waypoints()
                .size());
        copy.removePort(both, true);
        copy.setWeight(both, true, 4.0);
        assertFalse(copy.weighted(true), "An edit to a deleted branch must not land on its neighbor");
        copy.addPort(both, true);
        assertNull(
            copy.getTakers()
                .get(1)
                .weight());
        copy.setWeight(next, true, 1.0);
        copy.removePort(both, false);
        assertEquals(Kind.SOURCE, copy.getKind());
        assertNull(
            copy.getLinks()
                .get(0)
                .weight());
        assertEquals(0, copy.getRetainedPercent());
    }

    @Test
    void invalidSharesInASaveDoNotCloseBranches() {
        final Drawer d = new Drawer(Kind.BUFFER, "item:dust");
        d.addPort(new Link(MAKER, 0), false);
        d.addPort(new Link(USER, 0), true);
        final var json = Serializer.GSON.toJsonTree(d, Drawer.class)
            .getAsJsonObject();
        json.addProperty("retainedPercent", 120);
        json.getAsJsonArray("links")
            .get(0)
            .getAsJsonObject()
            .addProperty("weight", -1);
        json.getAsJsonArray("takers")
            .get(0)
            .getAsJsonObject()
            .addProperty("weight", "NaN");
        final Drawer copy = Serializer.readDrawer(json);
        assertEquals(100, copy.getRetainedPercent());
        assertNull(
            copy.getLinks()
                .get(0)
                .weight());
        assertNull(
            copy.getTakers()
                .get(0)
                .weight());
        copy.setRetainedPercent(Double.NaN);
        assertEquals(0, copy.getRetainedPercent());
    }

    @Test
    void remappingMovesTheWholeWireEvenWhenItIsTheLastOnItsSide() {
        final Drawer d = new Drawer(Kind.BUFFER, "item:dust");
        d.addPort(
            new Link(MAKER, 1).withWaypoints(List.of(new int[] { 15, 25 }))
                .withWeight(3.0),
            false);
        d.addPort(new Link(USER, 0).withWeight(0.0), true);
        d.setRetainedPercent(20);
        d.remapPorts(MAKER, new int[0], new int[] { -1, 0 });
        assertEquals(Kind.BUFFER, d.getKind());
        assertEquals(20, d.getRetainedPercent());
        final Link moved = d.getLinks()
            .get(0);
        assertEquals(0, moved.portIndex());
        assertEquals(3.0, moved.weight());
        assertEquals(
            1,
            moved.waypoints()
                .size());
        d.remapPorts(USER, new int[] { -1 }, new int[0]);
        assertEquals(Kind.PRODUCT, d.getKind());
        assertNull(
            d.getLinks()
                .get(0)
                .weight());
        assertEquals(0, d.getRetainedPercent());
    }

    /** Cards for the delete tests, with the ids above. */
    private static Graph cards(final UUID... ids) {
        com.gtnhplanner.harness.GtnhFlowLoader.ensureDefaultMachineProfile();
        final Graph g = new Graph("t");
        for (final UUID id : ids) g.addNode(new com.gtnhplanner.data.flowchart.Node(id, 0, 0));
        return g;
    }

    private static List<String> wires(final Graph g) {
        final List<String> out = new java.util.ArrayList<>();
        for (final com.gtnhplanner.data.flowchart.Edge e : g.getEdges()) out.add(
            (e.sourceNodeId.equals(MAKER) ? "maker" : "?") + ":"
                + e.sourceOutputIndex
                + ">"
                + (e.targetNodeId.equals(USER) ? "user" : e.targetNodeId.equals(OTHER) ? "other" : "?")
                + ":"
                + e.targetInputIndex);
        java.util.Collections.sort(out);
        return out;
    }

    @Test
    void aDeletedBufferWiresItsOneMakerToEachUser() {
        final Graph g = cards(MAKER, USER, OTHER);
        final Drawer d = new Drawer(Kind.PRODUCT, "item:dust");
        g.addDrawer(d);
        g.linkDrawerPort(d.getId(), new Link(MAKER, 0), false);
        g.linkDrawerPort(d.getId(), new Link(USER, 1), true);
        g.linkDrawerPort(d.getId(), new Link(OTHER, 0), true);
        g.removeDrawerAndHeal(d.getId());
        assertTrue(
            g.getDrawers()
                .isEmpty());
        assertEquals(List.of("maker:0>other:0", "maker:0>user:1"), wires(g));
    }

    @Test
    void aDeletedJunctionIsAChoiceAndHealsNothing() {
        final UUID maker2 = UUID.nameUUIDFromBytes("maker2".getBytes());
        final Graph g = cards(MAKER, maker2, USER, OTHER);
        final Drawer d = new Drawer(Kind.PRODUCT, "item:dust");
        g.addDrawer(d);
        g.linkDrawerPort(d.getId(), new Link(MAKER, 0), false);
        g.linkDrawerPort(d.getId(), new Link(maker2, 0), false);
        g.linkDrawerPort(d.getId(), new Link(USER, 0), true);
        g.linkDrawerPort(d.getId(), new Link(OTHER, 0), true);
        g.removeDrawerAndHeal(d.getId());
        assertTrue(
            g.getEdges()
                .isEmpty());
    }

    @Test
    void aDeletedDrawerGivesTheRateItAskedForBackToItsPort() {
        final Graph g = cards(MAKER, USER);
        final Drawer product = new Drawer(Kind.PRODUCT, "item:dust"), source = new Drawer(Kind.SOURCE, "item:ore");
        product.setTarget(Rule.EXACTLY, 5000);
        source.setTarget(Rule.AT_LEAST, 3);
        g.addDrawer(product);
        g.addDrawer(source);
        g.linkDrawerPort(product.getId(), new Link(MAKER, 0), false);
        g.linkDrawerPort(source.getId(), new Link(USER, 1), true);
        g.removeDrawerAndHeal(product.getId());
        g.removeDrawerAndHeal(source.getId());
        assertEquals(java.util.Map.of(0, 5000.0), g.nodes.get(MAKER).targetOutputRates);
        assertEquals(java.util.Map.of(1, 3.0), g.nodes.get(USER).targetInputRates);
    }

    @Test
    void aCapOrAPinnedCardTakesNothingBack() {
        final Graph g = cards(MAKER, USER);
        final Drawer cap = new Drawer(Kind.PRODUCT, "item:dust"), set = new Drawer(Kind.PRODUCT, "item:dust");
        cap.setTarget(Rule.AT_MOST, 4);
        set.setTarget(Rule.EXACTLY, 4);
        g.addDrawer(cap);
        g.addDrawer(set);
        g.linkDrawerPort(cap.getId(), new Link(MAKER, 0), false);
        g.linkDrawerPort(set.getId(), new Link(USER, 0), false);
        g.nodes.get(USER)
            .setMachineCountFixed(true);
        g.removeDrawerAndHeal(cap.getId());
        g.removeDrawerAndHeal(set.getId());
        assertTrue(g.nodes.get(MAKER).targetOutputRates.isEmpty());
        assertTrue(g.nodes.get(USER).targetOutputRates.isEmpty());
    }
}

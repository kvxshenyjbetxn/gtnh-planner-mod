package com.gtnhplanner.ui.drawer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.data.flowchart.Drawer;
import com.gtnhplanner.data.flowchart.balancer.DrawerReadout;
import com.gtnhplanner.data.flowchart.balancer.External;
import com.gtnhplanner.data.flowchart.balancer.PortRef;
import com.gtnhplanner.ui.HoverScope;

class BufferSplitTest {

    private final UUID loop = UUID.randomUUID(), other = UUID.randomUUID();
    private final Drawer drawer = new Drawer(Drawer.Kind.BUFFER, "test");

    BufferSplitTest() {
        drawer.addPort(new Drawer.Link(loop, 0), false);
        drawer.addPort(new Drawer.Link(loop, 0), true);
        drawer.addPort(new Drawer.Link(other, 0), true);
    }

    private List<String> settings() {
        return drawer.held()
            .stream()
            .map(h -> DrawerModel.weightLabel(drawer, h))
            .toList();
    }

    @Test
    void splitButtonOnlyAppearsForBranchesOrSavedSettings() {
        assertTrue(DrawerModel.showSplit(drawer));
        assertFalse(DrawerModel.splitActive(drawer));
        drawer.setWeight(new Drawer.Link(loop, 0), true, 3.0);
        assertEquals("3:1", DrawerModel.ratio(drawer, true));
        assertEquals("", DrawerModel.ratio(drawer, false));
        drawer.setWeight(new Drawer.Link(other, 0), true, 0.0);
        assertEquals("3:0", DrawerModel.ratio(drawer, true));
        drawer.removePort(new Drawer.Link(other, 0), true);
        assertTrue(DrawerModel.showSplit(drawer));
        drawer.setWeight(new Drawer.Link(loop, 0), true, null);
        assertFalse(DrawerModel.showSplit(drawer));
        drawer.setRetainedPercent(25);
        assertTrue(DrawerModel.splitActive(drawer));
        assertTrue(DrawerModel.showSplit(drawer));
        assertFalse(DrawerModel.showSplit(new Drawer(Drawer.Kind.PRODUCT, "test")));
    }

    @Test
    void wheelUsesOneForUnsetWeightsAndBoundsTheRetention() {
        assertEquals(2, BufferSplit.step(null, false, 1));
        assertEquals(0, BufferSplit.step(null, false, -1));
        assertEquals(0, BufferSplit.step(0.0, false, -10));
        assertEquals(101.5, BufferSplit.step(1.5, false, 100));
        assertEquals(100, BufferSplit.step(95.0, true, 10));
        assertEquals(0, BufferSplit.step(1.0, true, -10));
    }

    @Test
    void zeroClosesABranchAndClearingRestoresAutoOnJustThatSide() {
        assertEquals(List.of("Auto", "Auto", "Auto"), settings());
        drawer.setWeight(new Drawer.Link(loop, 0), true, 0.0);
        assertEquals(List.of("Auto", "0", "1"), settings());
        drawer.setWeight(new Drawer.Link(loop, 0), false, 3.0);
        assertEquals(List.of("3", "0", "1"), settings());
        drawer.setWeight(new Drawer.Link(loop, 0), true, null);
        assertEquals(List.of("3", "Auto", "Auto"), settings());
    }

    @Test
    void actualRatesFollowThePortAndDirectionEvenWhenReadoutOrderDiffers() {
        List<External> ports = List.of(
            new External(new PortRef(other, 0, true), 10),
            new External(new PortRef(loop, 0, true), 30),
            new External(new PortRef(loop, 0, false), 40));
        DrawerReadout rates = new DrawerReadout(
            Map.of(drawer.getId(), 40.0),
            Set.of(),
            List.of(),
            Map.of(drawer.getId(), ports));
        assertEquals(
            List.of(40.0, 30.0, 10.0),
            drawer.held()
                .stream()
                .map(h -> DrawerModel.branchRate(drawer, h, rates))
                .toList());
    }

    @Test
    void hoveringOneTakerHighlightsOnlyItsWireAndPort() {
        Drawer.Link taker = drawer.getTakers()
            .get(0);
        HoverScope scope = HoverScope.ofLink(drawer, taker);
        assertTrue(scope.port(loop, false, 0, "test"));
        assertFalse(scope.port(loop, true, 0, "test"));
        assertTrue(scope.wire(null, drawer, taker, "test"));
        assertFalse(
            scope.wire(
                null,
                drawer,
                drawer.getLinks()
                    .get(0),
                "test"));
        assertFalse(
            scope.wire(
                null,
                drawer,
                drawer.getTakers()
                    .get(1),
                "test"));
    }
}

package com.gtnhplanner.data.flowchart;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.harness.GtnhFlowLoader;
import com.gtnhplanner.harness.TestIngredients;

class PortLayoutTest {

    @Test
    void removingADisplayPortDropsItsWireAndMovesLaterPortsWithTheirRatesAndDots() {
        GtnhFlowLoader.ensureDefaultMachineProfile();
        final Node n = new Node(UUID.randomUUID(), 0, 0);
        n.inputs.add(TestIngredients.port("reagent", 1));
        n.outputs.add(TestIngredients.port("product", 1));
        n.outputs.add(TestIngredients.port("byproduct", 1));
        final PortLayout was = new PortLayout(List.of("reagent"), List.of("product", "orb", "byproduct"));
        final var map = was.to(n);
        final var layouts = Map.of(n.id, map);
        assertEquals(-1, PortLayout.index(layouts, n.id, false, 1));
        assertEquals(1, PortLayout.index(layouts, n.id, false, 2));
        final Drawer d = new Drawer(Drawer.Kind.PRODUCT, "byproduct");
        d.addLink(new Drawer.Link(n.id, 2).withWaypoints(List.of(new int[] { 15, 35 })));
        d.remapPorts(layouts);
        assertEquals(
            1,
            d.getLinks()
                .get(0)
                .portIndex());
        assertArrayEquals(
            new int[] { 15, 35 },
            d.getLinks()
                .get(0)
                .waypoints()
                .get(0));
        n.targetOutputRates.put(1, 2.0);
        n.targetOutputRates.put(2, 8.0);
        map.move(n.targetOutputRates, false);
        assertEquals(Map.of(1, 8.0), n.targetOutputRates);
    }

    @Test
    void oldIndexesFollowAggregatedSlotsAndTheRecipesOwnIngredient() {
        GtnhFlowLoader.ensureDefaultMachineProfile();
        final Node n = new Node(UUID.randomUUID(), 0, 0);
        n.inputs.add(
            TestIngredients.choice(2, "oak", "birch")
                .withAlternative(new TestIngredients.TestIngredient("birch", 2)));
        final PortLayout was = PortLayout.aggregated(
            new ArrayList<>(List.of(TestIngredients.port("oak", 1), TestIngredients.port("oak", 1))),
            new ArrayList<>());
        assertEquals(List.of("oak"), was.inputs());
        assertEquals(
            0,
            was.to(n)
                .index(true, 0));
    }
}

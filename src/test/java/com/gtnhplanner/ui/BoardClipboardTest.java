package com.gtnhplanner.ui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.data.flowchart.BoardGroup;
import com.gtnhplanner.data.flowchart.Drawer;
import com.gtnhplanner.data.flowchart.Edge;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.MachineGroup;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.balancer.BalanceMode;
import com.gtnhplanner.data.flowchart.balancer.Balancer;
import com.gtnhplanner.harness.GtnhFlowLoader;
import com.gtnhplanner.harness.TestIngredients;

class BoardClipboardTest {

    // The game registry is absent headlessly. An unavailable power source still round-trips its card configuration.
    private static Node card(final Graph g, final String name) {
        final Node n = new Node(UUID.randomUUID(), 0, 0);
        n.powerSource = "test-source";
        n.machineName = name;
        g.addNode(n);
        return n;
    }

    @Test
    void fourPinnedMachinesFeedTheSameBufferedRateAfterEachPaste() {
        GtnhFlowLoader.ensureDefaultMachineProfile();
        final Graph source = new Graph("Original");
        final Node generator = card(source, "Generator"), consumer = card(source, "Consumer");
        generator.machineConfig.setMachineCount(4);
        generator.setMachineCountFixed(true);
        generator.setMachineCountExact(true);
        generator.machineConfig.inputConsumption.put(0, 0.5f);
        generator.machineConfig.outputProductivity.put(0, 1.5f);
        final Drawer buffer = new Drawer(Drawer.Kind.BUFFER, "energy");
        buffer.addPort(new Drawer.Link(generator.id, 0), false);
        buffer.addPort(new Drawer.Link(consumer.id, 0), true);
        source.addDrawer(buffer);
        final BoardClipboard clip = new BoardClipboard(source, List.of(generator.id, consumer.id, buffer.getId()));
        for (final Graph target : List.of(source, new Graph("Another plan"))) {
            final List<UUID> added = clip.paste(target, 400, 0);
            // The game rebuilds these ports from its registries. Supply the same recipe to the headless solver.
            for (final Node n : target.getNodes()) {
                if (!n.inputs.isEmpty()) continue;
                final boolean makes = n.machineName.equals("Generator");
                n.inputs.add(TestIngredients.port(makes ? "fuel" : "energy", makes ? 2 : 1));
                n.outputs.add(TestIngredients.port(makes ? "energy" : "product", 1));
                n.properties.put(GtnhFlowLoader.DURATION_TICKS, 20);
            }
            final var solved = Balancer.balance(target, BalanceMode.AUTO);
            for (final Node n : target.getNodes()) {
                final boolean makes = n.machineName.equals("Generator");
                assertEquals(
                    makes ? 4 : 6,
                    solved.nodeBalances()
                        .get(n.id)
                        .operations(),
                    1e-6);
                if (added.contains(n.id) && makes) {
                    assertTrue(n.isMachineCountExact());
                    assertEquals(0.5f, n.machineConfig.inputMultiplier(0));
                }
            }
        }
    }

    @Test
    void aBufferAndSharedMachineKeepTheirInternalReferencesInEitherPlan() {
        GtnhFlowLoader.ensureDefaultMachineProfile();
        final Graph source = new Graph("Source");
        final Node maker = card(source, "Maker"), user = card(source, "User");
        maker.machineConfig.setMachineCount(4);
        maker.setMachineCountFixed(true);
        maker.setMachineCountExact(true);
        maker.targetInputRates.put(0, 2.5);
        maker.targetOutputRates.put(1, 7.5);
        maker.machineConfig.inputConsumption.put(0, 0.5f);
        maker.machineConfig.outputProductivity.put(1, 1.5f);
        final MachineGroup pool = new MachineGroup();
        pool.addSection(user.id);
        pool.addSection(maker.id);
        pool.setMachineCapacity(3);
        pool.setPinned(true);
        pool.setExact(true);
        source.groups.put(pool.getId(), pool);
        final Drawer buffer = new Drawer(Drawer.Kind.BUFFER, "test");
        buffer.setLabel("Dust");
        buffer.rename("West");
        buffer.addPort(
            new Drawer.Link(maker.id, 0).withWeight(3.0)
                .withWaypoints(List.of(new int[] { 15, 25 })),
            false);
        buffer.addPort(
            new Drawer.Link(user.id, 0).withWeight(0.0)
                .withWaypoints(List.of(new int[] { 35, 45 })),
            true);
        buffer.setRetainedPercent(25);
        source.addDrawer(buffer);
        source.addEdge(new Edge(UUID.randomUUID(), maker.id, user.id, 2, 2));
        final BoardGroup inner = new BoardGroup(), outer = new BoardGroup();
        inner.setParent(outer.getId());
        maker.group = user.group = inner.getId();
        buffer.setGroup(outer.getId());
        source.boardGroups.put(inner.getId(), inner);
        source.boardGroups.put(outer.getId(), outer);
        final BoardClipboard clip = new BoardClipboard(source, List.of(user.id, buffer.getId()));
        maker.machineConfig.setMachineCount(1);
        buffer.setWeight(new Drawer.Link(user.id, 0), true, 1.0);
        buffer.setRetainedPercent(50);
        for (final Graph target : List.of(source, new Graph("Destination"))) {
            final List<UUID> placed = clip.paste(target, 100, 200);
            assertEquals(5, placed.size());
            final Drawer b = target.getDrawers()
                .stream()
                .filter(d -> placed.contains(d.getId()))
                .findFirst()
                .orElseThrow();
            final Drawer.Link in = b.getLinks()
                .get(0),
                out = b.getTakers()
                    .get(0);
            assertEquals(3.0, in.weight());
            assertEquals(0.0, out.weight());
            assertEquals(25, b.getRetainedPercent());
            assertEquals("West", b.getLabel());
            b.rename("");
            assertEquals("Dust", b.getLabel());
            assertArrayEquals(
                new int[] { 115, 225 },
                in.waypoints()
                    .get(0));
            assertArrayEquals(
                new int[] { 135, 245 },
                out.waypoints()
                    .get(0));
            final Node m = target.nodes.get(in.nodeId()), u = target.nodes.get(out.nodeId());
            assertTrue(placed.containsAll(List.of(m.id, u.id, m.group, b.getGroup())));
            assertNotEquals(maker.id, m.id);
            assertEquals(
                b.getGroup(),
                target.boardGroups.get(m.group)
                    .getParent());
            assertEquals(m.group, u.group);
            assertEquals(4, m.machineConfig.getMachineCount());
            assertTrue(m.isMachineCountExact());
            assertEquals(2.5, m.targetInputRates.get(0));
            assertEquals(7.5, m.targetOutputRates.get(1));
            assertEquals(0.5f, m.machineConfig.inputMultiplier(0));
            assertEquals(1.5f, m.machineConfig.outputMultiplier(1));
            assertTrue(
                target.getEdges()
                    .stream()
                    .anyMatch(e -> e.sourceNodeId.equals(m.id) && e.targetNodeId.equals(u.id)));
            final MachineGroup p = (MachineGroup) target.getGroups()
                .stream()
                .filter(
                    g -> g.getNodeIds()
                        .contains(m.id))
                .findFirst()
                .orElseThrow();
            assertEquals(List.of(u.id, m.id), p.getSections());
            assertEquals(3, p.getMachineCapacity());
            assertTrue(p.isExact());
        }
        final Graph partial = new Graph("Partial");
        new BoardClipboard(source, List.of(maker.id, buffer.getId())).paste(partial, 0, 0);
        assertTrue(partial.groups.isEmpty());
        assertTrue(partial.boardGroups.isEmpty());
        final Drawer product = partial.getDrawers()
            .iterator()
            .next();
        assertTrue(
            product.getTakers()
                .isEmpty());
        assertEquals(Drawer.Kind.PRODUCT, product.getKind());
        assertEquals(0, product.getRetainedPercent());
        assertNull(
            product.getLinks()
                .get(0)
                .weight());
        assertNull(
            partial.getNodes()
                .iterator()
                .next().group);
        assertFalse(partial.nodes.containsKey(maker.id));
    }
}

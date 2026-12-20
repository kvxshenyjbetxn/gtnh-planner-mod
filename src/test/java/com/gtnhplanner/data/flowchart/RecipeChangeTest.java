package com.gtnhplanner.data.flowchart;

import static com.gtnhplanner.harness.TestIngredients.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.harness.GtnhFlowLoader;

class RecipeChangeTest {

    private static Node card() {
        GtnhFlowLoader.ensureDefaultMachineProfile();
        Node n = new Node(UUID.randomUUID(), 50, 80);
        n.machineName = "Press";
        return n;
    }

    @Test
    void duplicateEndpointsNeverCollapseAndPreviewIsReadOnly() {
        Graph g = new Graph("Replace");
        Node old = card(), next = card(), outside = card();
        old.inputs.addAll(List.of(port("a", 1), port("a", 2), port("b", 1)));
        old.outputs.add(port("a", 1));
        next.inputs.addAll(List.of(port("b", 1), port("a", 1)));
        next.outputs.addAll(List.of(port("b", 1), port("a", 1)));
        old.machineConfig.inputConsumption.put(0, .5f);
        old.machineConfig.outputProductivity.put(0, 1.5f);
        old.targetInputRates.put(2, 4d);
        PinRule.set(old, PinRule.EXACT, 4);
        g.addNode(old);
        g.addNode(outside);
        Edge lost = new Edge(UUID.randomUUID(), outside.id, old.id, 0, 1);
        Edge kept = new Edge(UUID.randomUUID(), old.id, outside.id, 0, 0);
        kept.waypoints = List.of(new int[] { 5, 15 });
        g.addEdge(kept);
        g.addEdge(lost);
        Drawer buffer = new Drawer(Drawer.Kind.BUFFER, "a");
        buffer.addPort(new Drawer.Link(old.id, 0).withWaypoints(List.of(new int[] { 15, 25 })), true);
        buffer.addPort(new Drawer.Link(old.id, 0), false);
        g.addDrawer(buffer);
        UndoHistory history = new UndoHistory();
        String before = history.beginEdit(g);
        RecipeChange proposal = new RecipeChange(g, old, next);
        assertEquals(before, history.beginEdit(g));
        assertEquals(
            1,
            proposal.losses()
                .size());
        assertTrue(
            proposal.losses()
                .getFirst()
                .contains("In 2"));
        assertTrue(proposal.current(g));
        proposal.apply();
        assertTrue(history.commitEdit(before, g));
        assertFalse(proposal.current(g));
        assertSame(next, g.nodes.get(old.id));
        assertEquals(PinRule.EXACT, PinRule.of(next));
        assertEquals(4, next.machineConfig.getMachineCount());
        assertEquals(.5f, next.machineConfig.inputMultiplier(1));
        assertEquals(1.5f, next.machineConfig.outputMultiplier(1));
        assertEquals(4d, next.targetInputRates.get(0));
        assertFalse(g.edges.containsKey(lost.id));
        assertEquals(1, kept.sourceOutputIndex);
        assertArrayEquals(new int[] { 5, 15 }, kept.waypoints.getFirst());
        assertEquals(
            1,
            buffer.getLinks()
                .getFirst()
                .portIndex());
        assertEquals(
            1,
            buffer.getTakers()
                .getFirst()
                .portIndex());
        assertArrayEquals(
            new int[] { 15, 25 },
            buffer.getTakers()
                .getFirst()
                .waypoints()
                .getFirst());
        Graph reverted = history.undo(g);
        assertEquals(2, reverted.edges.size());
        assertEquals(50, reverted.nodes.get(old.id).x);
        assertEquals(1, history.redo(reverted).edges.size());
    }

    @Test
    void followsThePickedIngredientAndRejectsStalePreviews() {
        for (boolean keep : List.of(true, false)) {
            Graph g = new Graph("Choices");
            Node old = card(), next = card();
            old.inputs.add(choice(1, "a", "b"));
            old.pickInput(0, "b");
            old.targetInputRates.put(0, 3d);
            next.inputs.add(keep ? port("b", 1) : choice(1, "a", "c"));
            g.addNode(old);
            Drawer source = new Drawer(Drawer.Kind.SOURCE, "b");
            source.addPort(new Drawer.Link(old.id, 0), true);
            g.addDrawer(source);
            RecipeChange change = new RecipeChange(g, old, next);
            assertEquals(
                keep,
                change.losses()
                    .isEmpty());
            change.apply();
            assertEquals(
                keep,
                !source.getLinks()
                    .isEmpty());
            assertEquals(keep, !next.targetInputRates.isEmpty());
            RecipeChange stale = new RecipeChange(g, next, card());
            g.touch();
            assertThrows(IllegalStateException.class, stale::apply);
        }
    }
}

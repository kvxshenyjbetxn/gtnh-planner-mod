package com.gtnhplanner.data.flowchart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

import java.lang.reflect.Field;
import java.util.Deque;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PlanRestoreTest {

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void failedDecodeLeavesTheSameSnapshotAvailable(final boolean redo) throws ReflectiveOperationException {
        final Plan plan = editedPlan(redo);
        final Graph current = plan.getGraphs()
            .get(1);
        final UndoHistory history = plan.history(current);
        // Damage just the pending snapshot so the real decoder fails on either stack.
        final Field field = UndoHistory.class.getDeclaredField(redo ? "redoStack" : "undoStack");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        final Deque<String> snapshots = (Deque<String>) field.get(history);
        final String intact = snapshots.pop();
        snapshots.push("damaged snapshot");
        assertThrows(RuntimeException.class, () -> plan.restoreHistory(current, redo, () -> fail("unexpected save")));
        assertEquals("damaged snapshot", snapshots.pop());
        snapshots.push(intact);
        assertRetry(plan, current, redo);
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void failedAdoptionRestoresTheSlotAndCanBeRetried(final boolean redo) {
        final Plan plan = editedPlan(redo);
        final Graph current = plan.getGraphs()
            .get(1);
        assertThrows(IllegalStateException.class, () -> plan.restoreHistory(current, redo, () -> {
            final Graph candidate = plan.getGraphs()
                .get(1);
            assertNotSame(current, candidate);
            assertEquals(current.slot(), candidate.slot());
            assertCamera(candidate);
            throw new IllegalStateException("Could not prepare save");
        }));
        assertRetry(plan, current, redo);
    }

    private static Plan editedPlan(final boolean redo) {
        final Plan plan = new Plan();
        final Graph graph = new Graph("Before");
        plan.getGraphs()
            .add(new Graph("Other tab"));
        plan.getGraphs()
            .add(graph);
        plan.setActiveIndex(1);
        final UndoHistory history = plan.history(graph);
        final String before = history.beginEdit(graph);
        graph.setName("After");
        history.commitEdit(before, graph);
        final Graph current = redo ? plan.restoreHistory(graph, false, () -> {}) : graph;
        current.setZoom(0.75f);
        current.setPanX(-20f);
        current.setPanY(38f);
        return plan;
    }

    private static void assertRetry(final Plan plan, final Graph current, final boolean redo) {
        final UndoHistory history = plan.history(current);
        assertEquals(1, plan.getActiveIndex());
        assertSame(
            current,
            plan.getGraphs()
                .get(1));
        assertEquals(redo ? "Before" : "After", current.getName());
        assertCamera(current);
        assertEquals(!redo, history.canUndo());
        assertEquals(redo, history.canRedo());

        final Graph restored = plan.restoreHistory(current, redo, () -> {});
        assertSame(
            restored,
            plan.getGraphs()
                .get(1));
        assertSame(history, plan.history(restored));
        assertEquals(current.slot(), restored.slot());
        assertEquals(redo ? "After" : "Before", restored.getName());
        assertCamera(restored);
        assertEquals(redo, history.canUndo());
        assertEquals(!redo, history.canRedo());
        assertEquals(
            "Other tab",
            plan.getGraphs()
                .get(0)
                .getName());
    }

    private static void assertCamera(final Graph graph) {
        assertEquals(0.75f, graph.getZoom());
        assertEquals(-20f, graph.getPanX());
        assertEquals(38f, graph.getPanY());
    }
}

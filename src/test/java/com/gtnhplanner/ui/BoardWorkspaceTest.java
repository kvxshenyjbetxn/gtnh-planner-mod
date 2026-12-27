package com.gtnhplanner.ui;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.data.flowchart.BoardCamera;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.UndoHistories;
import com.gtnhplanner.data.flowchart.balancer.BalanceMode;
import com.gtnhplanner.data.flowchart.balancer.SolveInput;
import com.gtnhplanner.harness.GtnhFlowLoader;

class BoardWorkspaceTest {

    private static final class View implements BoardWorkspace.View {

        final boolean detached;
        Runnable end;

        View(boolean detached) {
            this.detached = detached;
        }

        @Override
        public boolean detached() {
            return detached;
        }

        @Override
        public boolean finishSpin(boolean now) {
            if (!now) return false;
            end.run();
            end = null;
            return true;
        }
    }

    @Test
    void twoViewsShareOneSolveButHaveIndependentCameras() throws InterruptedException {
        Graph graph = GtnhFlowLoader.load("light_fuel")
            .graph();
        graph.setZoom(0.7f);
        var second = new BoardCamera.Local(graph);
        second.setZoom(0.24f);
        graph.setPanX(second.getPanX() + 30);
        assertEquals(0.7f, graph.getZoom());
        assertEquals(graph.getPanX() - 30, second.getPanX());
        try (var workspace = new BoardWorkspace()) {
            var a = new View(false);
            var b = new View(true);
            workspace.attach(a);
            var solver = workspace.solver();
            workspace.attach(b);
            assertFalse(workspace.primary(b));
            assertTrue(solver.request(graph.solveVersion(), () -> SolveInput.of(graph, BalanceMode.AUTO, null)));
            assertFalse(
                workspace.solver()
                    .request(graph.solveVersion(), () -> fail("duplicate snapshot")));
            workspace.detach(a);
            assertTrue(workspace.primary(b));
            assertSame(solver, workspace.solver());
            assertTrue(solver.awaitIdle(30000));
            var result = workspace.latest(graph);
            assertNotNull(result);
            assertNull(result.error());
            assertTrue(workspace.announce(result));
            assertFalse(workspace.announce(result));
            graph.touch();
            assertNull(workspace.latest(graph));
            workspace.detach(b);
            assertNull(workspace.solver());
        }
    }

    @Test
    void aSecondViewFinishesTheFirstWheelBurstBeforeStartingItsUndoEntry() {
        var histories = new UndoHistories();
        Graph graph = GtnhFlowLoader.load("light_fuel")
            .graph();
        var undo = histories.of(graph);
        String initial = graph.getName();
        try (var workspace = new BoardWorkspace()) {
            var a = new View(false);
            var b = new View(true);
            workspace.attach(a);
            workspace.attach(b);
            workspace.spin(a);
            String first = undo.beginEdit(graph);
            a.end = () -> undo.commitEdit(first, graph);
            graph.setName("first");
            workspace.spin(a);
            graph.setName("second");
            assertFalse(undo.canUndo());
            workspace.spin(b);
            String next = undo.beginEdit(graph);
            b.end = () -> undo.commitEdit(next, graph);
            graph.setName("third");
            workspace.detach(b);
            Graph restored = undo.undo(graph);
            assertEquals("second", restored.getName());
            assertEquals(
                initial,
                undo.undo(restored)
                    .getName());
            assertFalse(undo.canUndo());
        }
    }
}

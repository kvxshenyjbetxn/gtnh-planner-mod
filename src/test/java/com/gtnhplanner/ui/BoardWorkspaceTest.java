package com.gtnhplanner.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gtnhplanner.data.flowchart.BoardCamera;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Plan;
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
    void aPreviewIsRolledBackExactlyOnceBeforeAnotherEditAndOnClose() {
        try (var workspace = new BoardWorkspace()) {
            var main = new View(false);
            var other = new View(true);
            workspace.attach(main);
            workspace.attach(other);
            int[] rollbacks = { 0 };
            workspace.beginMove(main, () -> rollbacks[0]++);
            workspace.endMove(other);
            workspace.spin(other);
            assertEquals(1, rollbacks[0]);
            other.end = () -> {};
            workspace.beginMove(other, () -> rollbacks[0]++);
            workspace.detach(other);
            assertEquals(2, rollbacks[0]);
            workspace.beginMove(main, () -> rollbacks[0]++);
            workspace.endMove(main);
            workspace.settle();
            assertEquals(2, rollbacks[0]);
        }
    }

    @Test
    void savingDuringASplitCancelsThePreviewAndIgnoresTheLateRelease(@TempDir Path dir) {
        GtnhFlowLoader.ensureDefaultMachineProfile();
        PlannerSettings.useFile(
            dir.resolve("settings.properties")
                .toFile());
        Plan.enterSandbox();
        try {
            BoardSession second = new BoardSession();
            second.setDetached(true);
            try {
                var bearers = List.of(
                    new BoardSession.SpareBearer("a", null, true, 0, "", "", null, null, "", 1, false, List.of()),
                    new BoardSession.SpareBearer("b", null, true, 0, "", "", null, null, "", 1, false, List.of()));
                var line = new BoardSession.SpareLine("split", false, bearers, new double[] { 0.5, 0.5 });
                var bar = new SpareBar();
                assertTrue(bar.press(second, line, new SpareBar.Hit(SpareBar.Kind.FILL, 0), 100, 0, 100));
                assertArrayEquals(new double[] { 1, 0 }, second.spareShares(line));
                BoardSession.discardPreview();
                assertFalse(bar.dragging());
                bar.release(second);
                assertFalse(second.graph().spareShares.containsKey(line.key()));
                assertArrayEquals(line.solvedShares(), second.spareShares(line));
            } finally {
                second.close();
            }
        } finally {
            Plan.leaveSandbox();
            PlannerSettings.useFile(null);
        }
    }

    @Test
    void movingABoardOutAndBackPreservesItsViewWithoutMovingTheOtherBoard(@TempDir Path dir) {
        GtnhFlowLoader.ensureDefaultMachineProfile();
        PlannerSettings.useFile(
            dir.resolve("settings.properties")
                .toFile());
        Plan.enterSandbox();
        try {
            BoardSession moved = new BoardSession();
            BoardSession extra = new BoardSession();
            extra.setDetached(true);
            try {
                Graph graph = moved.graph();
                graph.setZoom(0.8f);
                moved.setDetached(true);
                assertEquals(
                    0.8f,
                    moved.camera()
                        .getZoom());
                moved.camera()
                    .setZoom(0.4f);
                moved.camera()
                    .setPanX(56);
                extra.camera()
                    .setZoom(0.6f);
                assertEquals(0.8f, graph.getZoom());
                moved.setDetached(true);
                assertEquals(
                    0.4f,
                    moved.camera()
                        .getZoom());
                moved.setDetached(false);
                assertSame(graph, moved.camera());
                assertEquals(0.4f, graph.getZoom());
                assertEquals(56, graph.getPanX());
                assertEquals(
                    0.6f,
                    extra.camera()
                        .getZoom());
                assertTrue(extra.detached());
            } finally {
                extra.close();
                moved.close();
            }
        } finally {
            Plan.leaveSandbox();
            PlannerSettings.useFile(null);
        }
    }

    @Test
    void aRecipeReturningAfterUndoCannotEditTheReplacementPlan(@TempDir Path dir) {
        GtnhFlowLoader.ensureDefaultMachineProfile();
        PlannerSettings.useFile(
            dir.resolve("settings.properties")
                .toFile());
        PlannerSettings.setSoundIndex(0);
        Plan.enterSandbox();
        try {
            BoardSession main = new BoardSession();
            BoardSession second = new BoardSession();
            second.setDetached(true);
            try {
                Graph original = main.graph();
                assertSame(original, second.graph());
                second.camera()
                    .setZoom(0.42f);
                main.editLayout(() -> original.setName("Edited"));
                second.close(); // NEI has covered this view.
                main.undo();
                assertNotSame(original, main.graph());
                second.reopen();
                assertFalse(second.active());
                second.editLayout(() -> fail("A stale callback ran"));
                // The stale lookup must be rejected before touching a recipe handler.
                assertNull(second.addRecipe(null, 0));
                assertSame(main.graph(), second.graph());
                assertEquals(
                    0.42f,
                    second.camera()
                        .getZoom());
                assertTrue(main.canRedo());
                main.close();
                second.redo();
                assertEquals(
                    "Edited",
                    second.graph()
                        .getName());
            } finally {
                second.close();
                main.close();
            }
        } finally {
            Plan.leaveSandbox();
            PlannerSettings.useFile(null);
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
            var moved = new View(true);
            workspace.attach(moved);
            assertTrue(workspace.primary(b));
            assertFalse(workspace.primary(moved));
            workspace.detach(b);
            assertTrue(workspace.primary(moved));
            assertSame(solver, workspace.solver());
            assertTrue(solver.awaitIdle(30000));
            var result = workspace.latest(graph);
            assertNotNull(result);
            assertNull(result.error());
            assertTrue(workspace.announce(result));
            assertFalse(workspace.announce(result));
            assertFalse(workspace.started(graph, false));
            assertTrue(workspace.started(graph, true));
            assertFalse(workspace.started(graph, true));
            graph.touch();
            assertNull(workspace.latest(graph));
            workspace.detach(moved);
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

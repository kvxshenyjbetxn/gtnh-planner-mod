package com.gtnhplanner.ui.canvas;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.gtnhplanner.api.PlanAPI;
import com.gtnhplanner.data.flowchart.BoardGroup;
import com.gtnhplanner.data.flowchart.Drawer;
import com.gtnhplanner.data.flowchart.Edge;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Plan;
import com.gtnhplanner.data.flowchart.Serializer;
import com.gtnhplanner.harness.GtnhFlowLoader;
import com.gtnhplanner.layout.arrange.Point;
import com.gtnhplanner.ui.BoardSession;
import com.gtnhplanner.ui.PlannerSettings;

class ArrangeGlideTest {

    @TempDir
    Path dir;
    private BoardSession session;
    private BoardCanvas canvas;
    private final BoardGroup group = new BoardGroup();
    private final Drawer drawer = new Drawer(Drawer.Kind.PRODUCT, "fluid:water");
    private final UUID maker = UUID.randomUUID(), user = UUID.randomUUID(), wire = UUID.randomUUID();

    @BeforeEach
    void openBoard() throws Exception {
        GtnhFlowLoader.ensureDefaultMachineProfile();
        settingsFile(
            dir.resolve("settings.properties")
                .toFile());
        PlannerSettings.setSoundIndex(0);
        Plan.enterSandbox();
        final var constructor = BoardSession.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        session = constructor.newInstance();
        canvas = new BoardCanvas(session, null);
        final Graph graph = session.graph();
        graph.boardGroups.put(group.getId(), group);
        group.setX(0);
        group.setY(0);
        final Node a = new Node(maker, 20, 40), b = new Node(user, 900, 20);
        a.machineName = "Maker";
        b.machineName = "User";
        graph.addNode(a);
        graph.addNode(b);
        a.group = group.getId();
        drawer.setGroup(group.getId());
        drawer.setX(380);
        drawer.setY(40);
        graph.addDrawer(drawer);
        drawer.addLink(new Drawer.Link(maker, 0).withWaypoints(List.of(new int[] { 355, 65 })));
        final Edge edge = new Edge(wire, maker, user, 0, 0);
        edge.waypoints = List.of(new int[] { 705, 85 });
        graph.addEdge(edge);
    }

    private static void settingsFile(final File file) throws Exception {
        final var useFile = PlannerSettings.class.getDeclaredMethod("useFile", File.class);
        useFile.setAccessible(true);
        useFile.invoke(null, file);
    }

    private void closeBoard() throws Exception {
        final var close = BoardSession.class.getDeclaredMethod("close");
        close.setAccessible(true);
        close.invoke(session);
    }

    @AfterEach
    void releaseBoard() throws Exception {
        if (session != null && BoardSession.current() == session) closeBoard();
        Plan.leaveSandbox();
        settingsFile(null);
    }

    private void arrange() {
        canvas.applyArrange(
            Map.of(
                group.getId()
                    .toString(),
                new Point(200, 100),
                user.toString(),
                new Point(1200, 20)),
            1000);
        canvas.stepArrangeGlide(1125);
        assertEquals(195, canvas.shownX(maker, session.graph().nodes.get(maker).x));
        assertLayout(session.graph(), true);
    }

    private void assertLayout(final Graph graph, final boolean arranged) {
        final int dx = arranged ? 200 : 0, dy = arranged ? 100 : 0;
        assertEquals(
            dx,
            graph.boardGroups.get(group.getId())
                .getX());
        assertEquals(
            dy,
            graph.boardGroups.get(group.getId())
                .getY());
        assertEquals(20 + dx, graph.nodes.get(maker).x);
        assertEquals(40 + dy, graph.nodes.get(maker).y);
        assertEquals(group.getId(), graph.nodes.get(maker).group);
        assertEquals(arranged ? 1200 : 900, graph.nodes.get(user).x);
        final Drawer d = graph.getDrawer(drawer.getId());
        assertEquals(group.getId(), d.getGroup());
        assertEquals(380 + dx, d.getX());
        assertEquals(40 + dy, d.getY());
        final Drawer.Link leg = d.getLinks()
            .getFirst();
        assertEquals(maker, leg.nodeId());
        assertEquals(0, leg.portIndex());
        assertArrayEquals(
            new int[] { 355 + dx, 65 + dy },
            leg.waypoints()
                .getFirst());
        final Edge e = graph.edges.get(wire);
        assertEquals(maker, e.sourceNodeId);
        assertEquals(user, e.targetNodeId);
        if (arranged) assertTrue(e.waypoints.isEmpty());
        else assertArrayEquals(new int[] { 705, 85 }, e.waypoints.getFirst());
    }

    @Test
    void disablingMovementMidArrangeShowsTheDestinationAndKeepsUndo() {
        arrange();
        PlannerSettings.setAnimateMovement(false);
        canvas.stepArrangeGlide(1126);
        assertEquals(220, canvas.shownX(maker, 220));
        assertEquals(140, canvas.shownY(maker, 140));
        assertLayout(session.graph(), true);
        session.undo();
        assertLayout(session.graph(), false);
        session.redo();
        assertLayout(session.graph(), true);
    }

    @Test
    void undoMidGlideThenRedo() {
        arrange();
        session.undo();
        canvas.stepArrangeGlide(1400);
        assertLayout(session.graph(), false);
        assertFalse(session.canUndo());
        session.redo();
        assertLayout(session.graph(), true);
        assertFalse(session.canRedo());
    }

    @Test
    void displayedRoutesFollowTheirEndsAndInternalDots() {
        arrange();
        final UUID box = drawer.getId();
        final ArrangeGlide glide = new ArrangeGlide(
            0,
            0,
            Map.of(maker, new int[] { 20, 40 }, box, new int[] { 380, 40 }, user, new int[] { 900, 20 }),
            Map.of(maker, new int[] { 220, 140 }, box, new int[] { 580, 140 }, user, new int[] { 1200, 20 }));
        final Drawer.Link link = drawer.getLinks()
            .getFirst();
        final WireLayer.Wire internal = new WireLayer.Wire(
            UUID.randomUUID(),
            WireLayer.Kind.LINK,
            null,
            drawer,
            link,
            0,
            1,
            1,
            List.of(new int[] { 540, 145 }, new int[] { 580, 145 }),
            "",
            link.waypoints());
        final WireLayer.Wire external = new WireLayer.Wire(
            wire,
            WireLayer.Kind.EDGE,
            session.graph().edges.get(wire),
            null,
            null,
            0,
            1,
            1,
            List.of(new int[] { 540, 145 }, new int[] { 1200, 25 }),
            "",
            List.of());
        final WireLayer layer = new WireLayer(session);
        final List<WireLayer.Wire> committed = List.of(internal, external);
        final List<WireLayer.Wire> drawn = layer.forDisplay(committed, glide, false);
        assertArrayEquals(
            new int[] { 340, 45 },
            drawn.get(0)
                .path()
                .getFirst());
        assertArrayEquals(
            new int[] { 380, 45 },
            drawn.get(0)
                .path()
                .getLast());
        assertArrayEquals(
            new int[] { 355, 65 },
            drawn.get(0)
                .stops()
                .getFirst());
        assertArrayEquals(
            new int[] { 900, 25 },
            drawn.get(1)
                .path()
                .getLast());
        assertTrue(
            drawn.get(1)
                .stops()
                .isEmpty());
        assertArrayEquals(
            new int[] { 540, 145 },
            internal.path()
                .getFirst());
        assertArrayEquals(
            new int[] { 555, 165 },
            link.waypoints()
                .getFirst());
        assertSame(committed, layer.forDisplay(committed, null, false));
    }

    @Test
    void switchingAwayAndBackEndsTheGlideEvenBetweenFrames() {
        final Graph other = Serializer.decode(Serializer.encode(session.graph()));
        Plan.getInstance()
            .getGraphs()
            .add(other);
        arrange();
        session.switchSlot(1);
        assertLayout(other, false);
        assertEquals(20, canvas.shownX(maker, other.nodes.get(maker).x));
        session.switchSlot(0);
        canvas.stepArrangeGlide(1130);
        assertLayout(session.graph(), true);
        assertEquals(220, canvas.shownX(maker, session.graph().nodes.get(maker).x));
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void closeAndReloadDuringTheGlide(final boolean undo) throws Exception {
        arrange();
        if (undo) session.undo();
        closeBoard();
        final Path save = dir.resolve("plans.dat");
        final var saveLocal = PlanAPI.class.getDeclaredMethod("saveLocal", File.class, Plan.class);
        saveLocal.setAccessible(true);
        assertTrue((boolean) saveLocal.invoke(null, save.toFile(), Plan.getInstance()));
        assertLayout(
            Serializer.decodePlan(Files.readString(save))
                .getGraphs()
                .getFirst(),
            !undo);
        assertEquals(undo ? 20 : 220, canvas.shownX(maker, session.graph().nodes.get(maker).x));
    }
}

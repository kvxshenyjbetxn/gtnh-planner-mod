package com.gtnhplanner.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gtnhplanner.data.flowchart.BoardGroup;
import com.gtnhplanner.data.flowchart.Drawer;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Note;
import com.gtnhplanner.data.flowchart.PinRule;
import com.gtnhplanner.data.flowchart.UndoHistory;
import com.gtnhplanner.data.flowchart.balancer.BalanceMode;
import com.gtnhplanner.data.flowchart.balancer.Balancer;
import com.gtnhplanner.harness.ForgeTest;
import com.gtnhplanner.harness.GtnhFlowLoader;

class BlueprintsTest {

    @Test
    void restartAndInsertTwoIndependentLines(@TempDir Path dir) {
        ForgeTest.fixture(Generator.class, java.util.function.Consumer.class)
            .accept(dir);
    }

    public static class Generator implements java.util.function.Consumer<Path> {

        public void accept(Path dir) {
            try {
                exercise(dir);
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        }

        void exercise(Path dir) throws IOException {
            GtnhFlowLoader.ensureDefaultMachineProfile();
            Graph g = new Graph("Donor");
            BoardGroup group = new BoardGroup();
            g.boardGroups.put(group.getId(), group);
            Node generator = Node.power("lftr", Map.of("fuel", "LFTR Fuel 3"), 10, 10);
            PinRule.set(generator, PinRule.EXACT, 4);
            generator.group = group.getId();
            g.addNode(generator);
            Node recipe = new Node(UUID.randomUUID(), 500, 10);
            recipe.machineName = "Custom";
            recipe.powerSource = "test-source";
            recipe.machineConfig.inputConsumption.put(0, 0.5f);
            recipe.machineConfig.outputProductivity.put(0, 1.5f);
            recipe.group = group.getId();
            g.addNode(recipe);
            Drawer buffer = new Drawer(Drawer.Kind.BUFFER, "power:eu");
            buffer.addPort(new Drawer.Link(generator.id, 0).withWaypoints(List.of(new int[] { 35, 45 })), false);
            buffer.addPort(new Drawer.Link(recipe.id, 0), true);
            buffer.setWeight(new Drawer.Link(generator.id, 0), false, 3.0);
            buffer.setWeight(new Drawer.Link(recipe.id, 0), true, 1.0);
            buffer.setRetainedPercent(25);
            buffer.setGroup(group.getId());
            g.addDrawer(buffer);
            Note note = new Note();
            note.getText()
                .add("Local");
            g.notes.put(note.getId(), note);
            Blueprints shelf = new Blueprints(dir);
            shelf.save("A / B", new BoardClipboard(g, List.of(group.getId())));
            shelf.save("Note", new BoardClipboard(g, List.of(note.getId())));
            Blueprints reopened = new Blueprints(dir);
            assertEquals(
                List.of("A / B", "Note"),
                reopened.list()
                    .stream()
                    .map(Blueprints.Entry::name)
                    .toList());
            BoardClipboard copy = reopened.load(
                reopened.list()
                    .getFirst());
            Graph target = new Graph("Destination");
            UndoHistory history = new UndoHistory();
            for (int i = 0; i < 2; i++) {
                String before = history.beginEdit(target);
                int[] origin = copy.clearOrigin(target, 0, 0);
                assertEquals(i == 0, origin[1] == 0);
                copy.paste(target, origin[0], origin[1]);
                assertTrue(history.commitEdit(before, target));
            }
            assertEquals(4, target.nodes.size());
            assertEquals(2, target.boardGroups.size());
            assertTrue(target.notes.isEmpty());
            for (Drawer d : target.getDrawers()) {
                assertEquals(25, d.getRetainedPercent());
                assertEquals(
                    3.0,
                    d.getLinks()
                        .getFirst()
                        .weight());
                assertEquals(
                    1.0,
                    d.getTakers()
                        .getFirst()
                        .weight());
                assertEquals(
                    2,
                    d.held()
                        .size());
                assertEquals(
                    1,
                    d.getLinks()
                        .getFirst()
                        .waypoints()
                        .size());
                Node made = target.nodes.get(
                    d.getLinks()
                        .getFirst()
                        .nodeId());
                Node consumes = target.nodes.get(
                    d.getTakers()
                        .getFirst()
                        .nodeId());
                assertEquals(d.getGroup(), made.group);
                assertEquals(made.group, consumes.group);
                assertEquals(PinRule.EXACT, PinRule.of(made));
                assertEquals(4, made.machineConfig.getMachineCount());
                assertEquals(
                    10485760d,
                    made.outputs.getFirst()
                        .amount());
                assertEquals(.5f, consumes.machineConfig.inputMultiplier(0));
                assertEquals(1.5f, consumes.machineConfig.outputMultiplier(0));
            }
            Graph one = history.undo(target);
            assertEquals(2, one.nodes.size());
            assertEquals(
                25,
                one.getDrawers()
                    .iterator()
                    .next()
                    .getRetainedPercent());
            assertTrue(history.undo(one).nodes.isEmpty());
            final Node first = target.nodes.get(
                target.drawers.get(target.drawers.firstKey())
                    .getLinks()
                    .getFirst()
                    .nodeId());
            PinRule.set(first, PinRule.EXACT, 2);
            assertEquals(4, generator.machineConfig.getMachineCount());
            assertEquals(
                1,
                target.getNodes()
                    .stream()
                    .filter(n -> n.machineConfig.getMachineCount() == 4)
                    .count());
            final Graph fresh = reopened.load(
                reopened.list()
                    .getFirst())
                .template("Again");
            assertTrue(
                fresh.getNodes()
                    .stream()
                    .anyMatch(n -> n.machineConfig.getMachineCount() == 4));
            final var answer = Balancer.balance(fresh, BalanceMode.AUTO);
            final UUID id = fresh.drawers.get(fresh.drawers.firstKey())
                .getLinks()
                .getFirst()
                .nodeId();
            assertEquals(
                4,
                answer.nodeBalances()
                    .get(id)
                    .operations(),
                1e-6);
        }
    }
}

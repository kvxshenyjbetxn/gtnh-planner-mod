package com.gtnhplanner.data.flowchart;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gtnhplanner.harness.GtnhFlowLoader;

class PlanStorageTest {

    private static final String LOCAL = "local/Factory", REMOTE = "remote/factory";
    private static final String CLOUD_ID = "account:factory";

    @Test
    void planNhHasItsOwnMarkerBesideAnAlreadyMigratedWorld() throws IOException {
        final Plan own = new Plan();
        own.getGraphs()
            .add(new Graph("Existing"));
        own.getImportedWorldSaves()
            .add(LOCAL);
        write("gtnhplanner/plans.dat", Serializer.encodePlan(own));
        write("saves/NEI/" + LOCAL + "/gtnhplanner/plans.dat", Serializer.encodePlan(own));
        write(
            "saves/NEI/" + LOCAL + "/plannh/plannh.dat",
            "{\"schemaVersion\":2,\"graphs\":[{\"schemaVersion\":2,\"nodes\":[],\"edges\":[],\"groups\":[],\"notes\":[],\"name\":\"New\"}]}");
        final Plan first = load(LOCAL).plan();
        assertEquals(
            List.of("Existing", "New"),
            first.getGraphs()
                .stream()
                .map(Graph::getName)
                .toList());
        write("gtnhplanner/plans.dat", Serializer.encodePlan(first));
        assertFalse(load(LOCAL).migrated());
    }

    @Test
    void discoveredPlanNhAppendsOnceAndPreservesTheSource() throws IOException {
        final Plan own = new Plan();
        own.getGraphs()
            .add(new Graph("Existing"));
        write("gtnhplanner/plans.dat", Serializer.encodePlan(own));
        final String slot = "{\"schemaVersion\":2,\"nodes\":[],\"edges\":[],\"groups\":[],\"notes\":[],\"name\":\"One\"}";
        final String data = "{\"schemaVersion\":2,\"graphs\":[" + slot + ",false," + slot.replace("One", "Two") + "]}";
        final Path source = write("plannh/plannh.dat", data);
        final Plan first = load(LOCAL).plan();
        assertEquals(
            1,
            first.getDiscoveredPlans()
                .getFirst()
                .report()
                .entries()
                .size());
        write("gtnhplanner/plans.dat", Serializer.encodePlan(first));
        final Plan reopened = load(LOCAL).plan();
        assertEquals(
            List.of("Existing", "One", "Two"),
            reopened.getGraphs()
                .stream()
                .map(Graph::getName)
                .toList());
        assertTrue(
            reopened.getDiscoveredPlans()
                .isEmpty());
        assertEquals(data, Files.readString(source));
    }

    @TempDir
    Path gameDir;

    @Test
    void aMalformedSlotLeavesTheSharedLibraryWritable() throws IOException {
        final Plan library = new Plan();
        final Graph first = graph("Before", 1), last = graph("After", 3);
        library.getGraphs()
            .addAll(List.of(first, new Graph("Broken"), last));
        library.setActiveIndex(2);
        final var tree = Serializer.planTree(library);
        tree.getAsJsonArray("graphs")
            .get(1)
            .getAsJsonObject()
            .remove("data");
        write("gtnhplanner/plans.dat", tree.toString());

        final Plan loaded = load(LOCAL).plan();
        assertFalse(loaded.isSaveBlocked());
        assertEquals(2, loaded.getActiveIndex());
        assertEquals(
            first.nodes.keySet(),
            loaded.getGraphs()
                .getFirst().nodes.keySet());
        assertTrue(
            loaded.getGraphs()
                .get(1)
                .hasRecoveryData());
        assertEquals(
            last.nodes.keySet(),
            loaded.getGraphs()
                .getLast().nodes.keySet());
    }

    @Test
    void migratesOldWorldAndServerFilesIntoOneLibrary() throws IOException {
        final String local = "local/Test World", remote = "remote/test.server";
        final Plan first = new Plan();
        final Graph localGraph = graph("Factory", 10);
        localGraph.setOpen(false);
        first.getGraphs()
            .add(localGraph);
        write("saves/NEI/" + local + "/gtnhplanner/plans.dat", Serializer.encodePlan(first));
        final Plan second = new Plan();
        second.getGraphs()
            .add(graph("Factory", 20));
        final String oldServer = Serializer.encodePlan(second);
        final Path old = write("saves/NEI/" + remote + "/plannh/plannh.dat", oldServer);

        final PlanStorage.Load initial = load(local);
        final Plan plan = initial.plan();
        assertTrue(initial.migrated());
        assertEquals(
            List.of("Factory", "Factory"),
            plan.getGraphs()
                .stream()
                .map(Graph::getName)
                .toList());
        assertFalse(
            plan.getGraphs()
                .getFirst()
                .isOpen());
        assertEquals(1, plan.getActiveIndex());
        assertArrayEquals(new int[] { 0, 10, 64, 0 }, node(plan, 0).worldLinks.getFirst());
        assertTrue(node(plan, 1).worldLinks.isEmpty());
        write("gtnhplanner/plans.dat", Serializer.encodePlan(plan));

        final PlanStorage.Load switched = load(remote);
        assertFalse(switched.migrated());
        final Plan same = switched.plan();
        assertEquals(
            2,
            same.getGraphs()
                .size());
        assertTrue(node(same, 0).worldLinks.isEmpty());
        assertArrayEquals(new int[] { 0, 20, 64, 0 }, node(same, 1).worldLinks.getFirst());
        node(same, 0).worldLinks.add(new int[] { 0, 30, 64, 0 });
        same.getGraphs()
            .getFirst()
            .setName("Edited on the server");
        write("gtnhplanner/plans.dat", Serializer.encodePlan(same));

        final Plan back = load(local).plan();
        assertEquals(
            "Edited on the server",
            back.getGraphs()
                .getFirst()
                .getName());
        assertArrayEquals(new int[] { 0, 10, 64, 0 }, node(back, 0).worldLinks.getFirst());
        assertArrayEquals(
            new int[] { 0, 30, 64, 0 },
            node(back, 0).elsewhere.get(remote)
                .getFirst());
        final Node shared = Serializer.decode(
            Serializer.encodeShared(
                back.getGraphs()
                    .getFirst()))
            .getNodes()
            .iterator()
            .next();
        assertTrue(shared.worldLinks.isEmpty());
        assertTrue(shared.elsewhere.isEmpty());
        assertEquals(oldServer, Files.readString(old));
    }

    @Test
    void aDamagedSharedFileBlocksWrites() throws IOException {
        write("gtnhplanner/plans.dat", "{broken");
        assertTrue(
            load("local/world").plan()
                .isSaveBlocked());
    }

    @Test
    void identicalCloudCopiesMergePlacementsAndKeepOldIds() throws IOException {
        final Graph local = cloudCopy(10);
        local.setLocalId("local-board");
        local.setOpen(false);
        final Graph remote = cloudCopy(20);
        remote.setLocalId("server-board");
        remote.setPanX(40);
        worldSave(LOCAL, local);
        worldSave(REMOTE, remote);

        final Plan plan = load(LOCAL).plan();
        assertEquals(
            1,
            plan.getGraphs()
                .size());
        final Graph merged = plan.getGraphs()
            .getFirst();
        assertTrue(merged.isOpen());
        final String card = node(plan, 0).id.toString();
        assertSame(merged, plan.resolveLink(new Tasks.Link("server-board", card), null));
        assertSame(merged, plan.resolveLink(new Tasks.Link("local-board", card), null));
        assertArrayEquals(new int[] { 0, 10, 64, 0 }, node(plan, 0).worldLinks.getFirst());
        write("gtnhplanner/plans.dat", Serializer.encodePlan(plan));

        final PlanStorage.Load switched = load(REMOTE);
        assertFalse(switched.migrated());
        assertArrayEquals(new int[] { 0, 20, 64, 0 }, node(switched.plan(), 0).worldLinks.getFirst());
        assertSame(
            switched.plan()
                .getGraphs()
                .getFirst(),
            switched.plan()
                .resolveLink(new Tasks.Link("server-board", card), null));
    }

    @Test
    void independentlyEditedCopiesGetStableIdsAndResolveOldLinksByWorld() throws IOException {
        final Graph local = cloudCopy(10);
        final Graph remote = cloudCopy(20);
        remote.setDescription("Edited remotely");
        worldSave(LOCAL, local);
        final Graph taskBoard = new Graph("Server tasks");
        worldSave(REMOTE, remote, taskBoard);

        final Plan plan = load(LOCAL).plan();
        assertEquals(
            3,
            plan.getGraphs()
                .size());
        final Graph first = plan.getGraphs()
            .get(0),
            second = plan.getGraphs()
                .get(1);
        assertNotEquals(first.planId(), second.planId());
        assertNotEquals(CLOUD_ID, first.planId());
        assertNotEquals(CLOUD_ID, second.planId());
        final Tasks.Link old = new Tasks.Link(CLOUD_ID, node(plan, 0).id.toString());
        assertSame(first, plan.resolveWorldLink(old));
        assertSame(
            second,
            plan.resolveLink(
                old,
                plan.getGraphs()
                    .get(2)));
        assertNull(plan.resolveLink(old, null));
        write("gtnhplanner/plans.dat", Serializer.encodePlan(plan));

        final PlanStorage.Load switched = load(REMOTE);
        assertFalse(switched.migrated());
        assertEquals(
            second.planId(),
            switched.plan()
                .resolveWorldLink(old)
                .planId());
        final Tasks.Link fresh = new Tasks.Link(first.planId(), old.node());
        assertEquals(
            first.planId(),
            switched.plan()
                .resolveWorldLink(fresh)
                .planId());
    }

    @Test
    void collapsesDuplicateCopiesAlreadyInTheSharedLibrary() throws IOException {
        final Plan saved = new Plan();
        saved.getGraphs()
            .addAll(List.of(cloudCopy(10), cloudCopy(10)));
        saved.setPlacementWorld(LOCAL);
        saved.restoreActiveIndex(1);
        write("gtnhplanner/plans.dat", Serializer.encodePlan(saved));

        final PlanStorage.Load loaded = load(LOCAL);
        assertTrue(loaded.migrated());
        assertEquals(
            1,
            loaded.plan()
                .getGraphs()
                .size());
        assertEquals(
            0,
            loaded.plan()
                .getActiveIndex());
        assertEquals(1, node(loaded.plan(), 0).worldLinks.size());
    }

    @Test
    void identicalTaskTextDoesNotMergeBoardsLinkedToDifferentLocalVersions() throws IOException {
        final Graph local = cloudCopy(10), remote = cloudCopy(20);
        remote.setDescription("Different recipe settings");
        final Tasks.Link link = new Tasks.Link(
            CLOUD_ID,
            local.getNodes()
                .iterator()
                .next().id.toString());
        final Tasks.Task task = new Tasks.Task(
            "check",
            "Check the recipe",
            null,
            Tasks.Status.TODO,
            "a0",
            List.of(),
            List.of(link),
            null,
            null,
            null);
        final Graph first = new Graph("Tasks"), second = new Graph("Tasks");
        first.setCloudKey("account:tasks");
        second.setCloudKey("account:tasks");
        first.tasks.add(task);
        second.tasks.add(task);
        worldSave(LOCAL, local, first);
        worldSave(REMOTE, remote, second);

        final Plan plan = load(LOCAL).plan();
        assertEquals(
            4,
            plan.getGraphs()
                .size());
        assertSame(
            plan.getGraphs()
                .get(0),
            plan.resolveLink(
                link,
                plan.getGraphs()
                    .get(1)));
        assertSame(
            plan.getGraphs()
                .get(2),
            plan.resolveLink(
                link,
                plan.getGraphs()
                    .get(3)));
    }

    private void worldSave(final String path, final Graph... graphs) throws IOException {
        final Plan plan = new Plan();
        plan.getGraphs()
            .addAll(List.of(graphs));
        write("saves/NEI/" + path + "/gtnhplanner/plans.dat", Serializer.encodePlan(plan));
    }

    private static Graph cloudCopy(final int placement) {
        final Graph graph = graph("Factory", placement);
        graph.setCloudKey(CLOUD_ID);
        return graph;
    }

    private PlanStorage.Load load(final String path) {
        return PlanStorage.load(gameDir.toFile(), path, path, (name, folder) -> name);
    }

    private Path write(final String name, final String contents) throws IOException {
        final Path file = gameDir.resolve(name);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, contents);
    }

    private static Graph graph(final String name, final int x) {
        final Graph graph = GtnhFlowLoader.load("mk1")
            .graph();
        graph.setName(name);
        graph.getNodes()
            .iterator()
            .next().worldLinks.add(new int[] { 0, x, 64, 0 });
        return graph;
    }

    private static Node node(final Plan plan, final int index) {
        return plan.getGraphs()
            .get(index)
            .getNodes()
            .iterator()
            .next();
    }
}

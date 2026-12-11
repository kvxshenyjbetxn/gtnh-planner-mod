package com.gtnhplanner.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Plan;
import com.gtnhplanner.data.flowchart.Serializer;

class PlanSaveTest {

    @TempDir
    Path dir;

    @Test
    void savingHealthyEditsKeepsTheDamagedSlotOnDiskAndInTheBackup() throws IOException {
        final Path save = dir.resolve("plans.dat");
        final Plan source = Serializer.decodePlan("{}");
        source.getGraphs()
            .addAll(List.of(new Graph("First"), new Graph("Damaged"), new Graph("Last")));
        final JsonObject library = Serializer.planTree(source);
        final JsonObject damaged = library.getAsJsonArray("graphs")
            .get(1)
            .getAsJsonObject();
        damaged.add("data", new JsonParser().parse("{\"unknown\":[2,null],\"missing\":null}"));
        Files.writeString(save, library.toString());

        final Plan loaded = Serializer.decodePlan(Files.readString(save));
        loaded.setActiveIndex(2);
        loaded.getGraphs()
            .get(2)
            .setName("Last edited");
        loaded.getGraphs()
            .get(1)
            .setDescription("Recovery in progress");
        assertTrue(PlanAPI.saveLocal(save.toFile(), loaded));
        final String saved = Files.readString(save);
        final Plan back = Serializer.decodePlan(saved);
        assertEquals(
            List.of("First", "Damaged", "Last edited"),
            back.getGraphs()
                .stream()
                .map(Graph::getName)
                .toList());
        assertEquals(2, back.getActiveIndex());
        assertTrue(
            back.getGraphs()
                .get(1)
                .hasRecoveryData());
        assertEquals(
            "Recovery in progress",
            back.getGraphs()
                .get(1)
                .getDescription());
        final String original = new JsonParser().parse(saved)
            .getAsJsonObject()
            .getAsJsonArray("graphs")
            .get(1)
            .getAsJsonObject()
            .get("originalSlot")
            .getAsString();
        assertEquals(damaged, new JsonParser().parse(original));

        back.removeSlot(0);
        assertTrue(PlanAPI.saveLocal(save.toFile(), back));
        try (var files = Files.list(dir.resolve("backups"))) {
            final Path beforeDelete = files.filter(
                p -> p.getFileName()
                    .toString()
                    .endsWith("-before-delete.dat"))
                .findFirst()
                .orElseThrow();
            assertEquals(saved, Files.readString(beforeDelete));
        }
    }

    @Test
    void aFailedWriteKeepsTheSnapshotAndCanBeRetried() throws IOException {
        final Path folder = Files.createFile(dir.resolve("gtnhplanner"));
        final Path save = folder.resolve("plans.dat");
        final Plan plan = Serializer.decodePlan("{}");
        plan.getGraphs()
            .add(new Graph("Waiting to save"));

        assertFalse(PlanAPI.saveLocal(save.toFile(), plan));
        assertTrue(PlanAPI.saveFailed());
        plan.getGraphs()
            .getFirst()
            .setName("Changed since the snapshot");
        Files.delete(folder);

        assertTrue(PlanAPI.writePending());
        assertFalse(PlanAPI.saveFailed());
        assertEquals(
            "Waiting to save",
            Serializer.decodePlan(Files.readString(save))
                .getGraphs()
                .getFirst()
                .getName());
    }
}

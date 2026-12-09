package com.gtnhplanner.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Plan;
import com.gtnhplanner.data.flowchart.Serializer;

class PlanSaveTest {

    @TempDir
    Path dir;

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

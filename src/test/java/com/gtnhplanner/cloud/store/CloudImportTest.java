package com.gtnhplanner.cloud.store;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtnhplanner.cloud.map.TestGame;
import com.gtnhplanner.cloud.sync.LiveOp;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Plan;
import com.gtnhplanner.data.flowchart.Serializer;

/** The one-time import of plans cached by the old cloud mode. */
class CloudImportTest {

    @TempDir
    File dir;

    private static JsonObject json(final String text) {
        return new JsonParser().parse(text)
            .getAsJsonObject();
    }

    private static void write(final File f, final String text) throws IOException {
        f.getParentFile()
            .mkdirs();
        Files.writeString(f.toPath(), text, StandardCharsets.UTF_8);
    }

    private static String plan(final String name) {
        return "{\"schemaVersion\":1,\"id\":\"p\",\"name\":\"" + name + "\",\"recipes\":[],\"nodes\":[],\"edges\":[]}";
    }

    /** A cached doc under account {@code acct}: its confirmed plan and, when given, a rename still waiting. */
    private void doc(final String acct, final String key, final String name, final String waitingRename,
        final String pins) throws IOException {
        final File d = new File(dir, "gtnhplanner/cloud/" + acct + "/docs/" + key.replace(':', '_'));
        write(
            d.toPath()
                .resolve("plan.json")
                .toFile(),
            "{\"key\":\"" + key + "\",\"seq\":4,\"plan\":" + plan(name) + "}");
        if (waitingRename != null) {
            final JsonObject f = new JsonObject();
            f.addProperty("name", waitingRename);
            write(
                new File(d, "pending.json"),
                "{\"key\":\"" + key
                    + "\",\"batches\":[{\"cid\":\"c1\",\"base\":4,\"ops\":"
                    + LiveOp.toJson(List.of(LiveOp.meta(f, null)))
                    + "}]}");
        }
        if (pins != null) write(new File(d, "pins.json"), "{\"ids\":" + pins + "}");
    }

    private static Plan localPlan(final Graph... graphs) {
        final Plan p = Serializer.decodePlan("{\"graphs\":[]}");
        p.getGraphs()
            .addAll(List.of(graphs));
        return p;
    }

    private static Graph named(final Plan p, final String key) {
        return p.getGraphs()
            .stream()
            .filter(g -> key.equals(g.getCloudKey()))
            .findFirst()
            .orElseThrow();
    }

    @Test
    void importsCachedPlansWithTheirWaitingEditsAndReplacesTheSameKeyOnce() throws IOException {
        doc("acct", "u1:alpha", "Alpha", "Alpha renamed", "[\"11111111-1111-1111-1111-111111111111\"]");
        doc("acct", "u1:beta", "Beta", null, null);
        write(
            new File(dir, "gtnhplanner/cloud/acct/device.json"),
            "{\"order\":[\"u1:beta\",\"u1:alpha\"],\"open\":[\"u1:alpha\"],\"lastOpen\":{\"u1:beta\":555},"
                + "\"active\":\"u1:alpha\"}");
        final File cacheFile = new File(dir, "gtnhplanner/cloud/acct/docs/u1_alpha/plan.json");
        final String cacheBefore = Files.readString(cacheFile.toPath());

        // The world holds an older copy of alpha (its cloud key kept by the old migration) and a plan of its own.
        final Graph old = new Graph("Alpha old");
        old.setCloudKey("u1:alpha");
        final Plan plan = localPlan(old, new Graph("Mine"));
        final File marker = new File(dir, "world/gtnhplanner/" + CloudImport.MARKER);
        final AtomicInteger backups = new AtomicInteger();

        assertTrue(CloudImport.run(plan, dir, marker, new TestGame(), () -> backups.incrementAndGet() > 0, () -> true));

        assertEquals(1, backups.get());
        assertTrue(marker.isFile());
        assertEquals(
            3,
            plan.getGraphs()
                .size());
        // Replaced in place, with the rename that was still waiting applied.
        assertEquals(
            "Alpha renamed",
            plan.getGraphs()
                .get(0)
                .getName());
        assertEquals(
            "u1:alpha",
            plan.getGraphs()
                .get(0)
                .getCloudKey());
        assertEquals(
            "Mine",
            plan.getGraphs()
                .get(1)
                .getName());
        final Graph beta = named(plan, "u1:beta");
        assertEquals("Beta", beta.getName());
        assertTrue(beta.isPlan("u1:beta"));
        final Graph alpha = named(plan, "u1:alpha");
        assertTrue(alpha.isOpen());
        assertEquals(555, beta.getLastOpen());
        assertEquals(1, alpha.pinList.size());
        assertEquals(
            alpha,
            plan.getGraphs()
                .get(plan.getActiveIndex()));
        // The cache is left as it was.
        assertEquals(cacheBefore, Files.readString(cacheFile.toPath()));

        // The second time (this world has the marker) nothing happens.
        assertFalse(
            CloudImport.run(plan, dir, marker, new TestGame(), () -> backups.incrementAndGet() > 0, () -> true));
        assertEquals(1, backups.get());
        assertEquals(
            3,
            plan.getGraphs()
                .size());
    }

    @Test
    void anEmptyStarterSlotMakesWayAndEveryWorldGetsThePlansOnce() throws IOException {
        doc("acct", "u1:alpha", "Alpha", null, null);
        final Plan first = localPlan(new Graph("Slot 1"));
        assertTrue(
            CloudImport
                .run(first, dir, new File(dir, "w1/" + CloudImport.MARKER), new TestGame(), () -> true, () -> true));
        assertEquals(
            1,
            first.getGraphs()
                .size());
        assertEquals(
            "Alpha",
            first.getGraphs()
                .get(0)
                .getName());
        assertTrue(
            first.getGraphs()
                .get(0)
                .isOpen());
        // Another world has its own marker, so it gets them too.
        final Plan second = localPlan(new Graph("Slot 1"));
        assertTrue(
            CloudImport
                .run(second, dir, new File(dir, "w2/" + CloudImport.MARKER), new TestGame(), () -> true, () -> true));
        assertEquals(
            "Alpha",
            second.getGraphs()
                .get(0)
                .getName());
    }

    @Test
    void aFailedSaveLeavesTheImportEligibleForRetry() throws IOException {
        doc("acct", "u1:alpha", "Alpha", null, null);
        final File marker = new File(dir, CloudImport.MARKER);
        assertTrue(CloudImport.run(localPlan(), dir, marker, new TestGame(), () -> true, () -> false));
        assertFalse(marker.exists());
        assertTrue(CloudImport.run(localPlan(), dir, marker, new TestGame(), () -> true, () -> true));
        assertTrue(marker.isFile());
    }

    @Test
    void doesNothingAndMarksNothingWithoutACacheOrWhenNoneOfItReads() throws IOException {
        final Plan plan = localPlan(new Graph("Slot 1"));
        final File marker = new File(dir, "w/" + CloudImport.MARKER);
        assertFalse(CloudImport.run(plan, dir, marker, new TestGame(), () -> true, () -> true));
        assertFalse(marker.exists());
        // A doc that is not a plan is skipped, the others still come over.
        write(new File(dir, "gtnhplanner/cloud/acct/docs/u1_bad/plan.json"), "{\"key\":\"u1:bad\",\"seq\":1}");
        assertFalse(CloudImport.run(plan, dir, marker, new TestGame(), () -> true, () -> true));
        assertFalse(marker.exists());
        doc("acct", "u1:good", "Good", null, null);
        assertTrue(CloudImport.run(plan, dir, marker, new TestGame(), () -> true, () -> true));
        assertEquals(
            "Good",
            plan.getGraphs()
                .get(0)
                .getName());
    }
}

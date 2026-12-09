package com.gtnhplanner.cloud.store;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.gtnhplanner.GtnhPlanner;
import com.gtnhplanner.cloud.map.CloudGame;
import com.gtnhplanner.cloud.map.CloudPlans;
import com.gtnhplanner.cloud.sync.LiveState;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Plan;

/**
 * The one-time, offline import of plans made while signed in to the old cloud mode. Those plans lived only in the cache
 * under {@code <game dir>/gtnhplanner/cloud/<account>/}. Every cached document (its last confirmed plan with
 * the edits still waiting on top) becomes a plan in the library, a plan
 * with the same cloud key replaced by the cache's newer copy, the rest added. A marker file beside the save says it is
 * done. The cache is never changed or deleted.
 */
public final class CloudImport {

    /** The marker's name, beside {@code plans.dat}. */
    public static final String MARKER = "cloud-imported.txt";

    private CloudImport() {}

    /** A doc of the cache as a board, with what the device kept of it. */
    private record Found(long seq, Graph graph, List<String> pins) {}

    /**
     * Brings the cached plans into {@code plan} unless this save has been through it. Does nothing, and marks nothing,
     * when there is no cache or none of it reads. Otherwise backs the save up (through {@code backUp}), merges, and
     * writes the marker once the merged library has been saved.
     *
     * @param marker the marker file beside the library
     * @return whether {@code plan} changed
     */
    public static boolean run(final Plan plan, final File mcDataDir, final File marker, final CloudGame game,
        final BooleanSupplier backUp, final BooleanSupplier save) {
        if (marker.exists()) return false;
        final Map<String, Found> found = new LinkedHashMap<>();
        final Set<String> open = new HashSet<>();
        final Map<String, Long> lastOpen = new LinkedHashMap<>();
        final List<String> order = new ArrayList<>();
        String active = null;
        for (final File account : CloudCacheReader.accounts(mcDataDir)) {
            final CloudCacheReader cache = new CloudCacheReader(account);
            for (final CloudCacheReader.Doc doc : cache.docs()) {
                try {
                    final Graph g = graphOf(cache, doc, game);
                    final Found had = found.get(doc.key());
                    if (had == null || doc.seq() > had.seq())
                        found.put(doc.key(), new Found(doc.seq(), g, cache.pins(doc.key())));
                } catch (final RuntimeException | StackOverflowError e) {
                    GtnhPlanner.LOG
                        .warn("Could not read the cached plan {}; it is left out of the import", doc.key(), e);
                }
            }
            final JsonObject device = cache.device();
            for (final JsonElement e : array(device, "order")) order.add(e.getAsString());
            for (final JsonElement e : array(device, "open")) open.add(e.getAsString());
            if (device.get("lastOpen") instanceof JsonObject times)
                for (final Map.Entry<String, JsonElement> e : times.entrySet()) try {
                    lastOpen.merge(
                        e.getKey(),
                        e.getValue()
                            .getAsLong(),
                        Math::max);
                } catch (final RuntimeException ignored) {}
            if (active == null && device.has("active")) active = device.get("active")
                .getAsString();
        }
        // An old cache must not replace a board after its world copies have been reconciled.
        for (final Graph g : plan.getGraphs()) if (g.isReconciledCloudCopy()) found.remove(g.getCloudKey());
        if (found.isEmpty()) return false;

        backUp.getAsBoolean();
        final List<Graph> graphs = plan.getGraphs();
        final boolean wasEmpty = graphs.size() == 1 && isBlank(graphs.get(0));
        final List<String> keys = new ArrayList<>();
        for (final String k : order) if (found.containsKey(k) && !keys.contains(k)) keys.add(k);
        for (final String k : found.keySet()) if (!keys.contains(k)) keys.add(k);
        for (final String key : keys) {
            final Found f = found.get(key);
            final Graph g = f.graph();
            g.setCloudKey(key);
            int at = -1;
            for (int i = 0; i < graphs.size(); i++) if (key.equals(
                graphs.get(i)
                    .getCloudKey()))
                at = i;
            if (at >= 0) g.takeDeviceStateOf(graphs.get(at));
            if (open.contains(key)) g.setOpen(true);
            final Long when = lastOpen.get(key);
            if (when != null && when > g.getLastOpen()) g.setLastOpen(when);
            if (!f.pins()
                .isEmpty()) {
                g.pinList.clear();
                for (final String id : f.pins()) try {
                    g.pinList.add(UUID.fromString(id));
                } catch (final IllegalArgumentException ignored) {}
            }
            if (at >= 0) graphs.set(at, g);
            else graphs.add(g);
        }
        if (wasEmpty) graphs.remove(0);
        // Open on the plan the device had open, else the first with a tab.
        int index = -1;
        for (int i = 0; i < graphs.size(); i++) {
            final Graph g = graphs.get(i);
            if (active != null && active.equals(g.getCloudKey())) index = i;
            else if (index < 0 && wasEmpty && g.isOpen()) index = i;
        }
        if (index >= 0) plan.setActiveIndex(index);
        else if (plan.getActiveIndex() < 0 || plan.getActiveIndex() >= graphs.size()) plan.setActiveIndex(0);
        if (graphs.stream()
            .noneMatch(Graph::isOpen))
            graphs.get(plan.getActiveIndex())
                .setOpen(true);
        if (save.getAsBoolean()) {
            mark(marker, found.size());
            GtnhPlanner.LOG.info("Brought {} plans from the old cloud copy into the library", found.size());
        }
        return true;
    }

    /** A doc's last confirmed plan with its waiting edits applied, read as a board. */
    private static Graph graphOf(final CloudCacheReader cache, final CloudCacheReader.Doc doc, final CloudGame game) {
        final JsonObject saved = new JsonObject();
        saved.addProperty("seq", doc.seq());
        saved.add("confirmed", doc.plan());
        final JsonArray batches = new JsonArray();
        for (final CloudCacheReader.Batch b : cache.pending(doc.key())) {
            final JsonObject o = new JsonObject();
            o.addProperty("cid", b.cid());
            o.add("ops", b.ops());
            o.add("inverse", new JsonArray());
            batches.add(o);
        }
        saved.add("pending", batches);
        LiveState state = LiveState.restore(saved);
        if (state == null) {
            GtnhPlanner.LOG.warn("The waiting edits of {} did not read; it is imported as last confirmed", doc.key());
            state = new LiveState(doc.seq(), doc.plan());
        }
        return CloudPlans.read(state.view(), game)
            .graph();
    }

    private static boolean isBlank(final Graph g) {
        return "Slot 1".equals(g.getName()) && g.getCloudKey() == null
            && g.getLocalId() == null
            && g.getUnreadable() == null
            && g.nodes.isEmpty()
            && g.getDrawers()
                .isEmpty()
            && g.notes.isEmpty()
            && g.tasks.isEmpty()
            && g.groups.isEmpty()
            && g.boardGroups.isEmpty()
            && g.getDescription()
                .isEmpty()
            && g.getIcon() == null;
    }

    private static JsonArray array(final JsonObject o, final String name) {
        return o.get(name) instanceof JsonArray a ? a : new JsonArray();
    }

    private static void mark(final File marker, final int plans) {
        try {
            marker.getParentFile()
                .mkdirs();
            Files.writeString(
                marker.toPath(),
                "Plans from the old cloud copy were brought into the library (" + plans + ").\n",
                StandardCharsets.UTF_8);
        } catch (final IOException e) {
            GtnhPlanner.LOG.warn("Could not write {}; the import will run again next time", marker, e);
        }
    }
}

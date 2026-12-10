package com.gtnhplanner.data.flowchart;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** Reconciles copies of the same cloud document after older world libraries are brought together. */
final class LegacyCloudPlans {

    private LegacyCloudPlans() {}

    static boolean merge(final Plan library) {
        final List<Graph> graphs = library.getGraphs();
        Graph active = library.getActiveIndex() >= 0 && library.getActiveIndex() < graphs.size()
            ? graphs.get(library.getActiveIndex())
            : null;
        final Map<String, List<Graph>> byCloud = new LinkedHashMap<>();
        for (final Graph graph : graphs) if (graph.getCloudKey() != null) {
            byCloud.computeIfAbsent(graph.getCloudKey(), key -> new ArrayList<>())
                .add(graph);
        }
        boolean changed = false;
        boolean merged;
        do {
            merged = false;
            for (final List<Graph> copies : byCloud.values()) {
                for (int i = 0; i < copies.size(); i++) {
                    final Graph keep = copies.get(i);
                    for (int j = i + 1; j < copies.size();) {
                        final Graph other = copies.get(j);
                        if (sameBoard(library, keep, other)) {
                            mergePlacements(keep, other);
                            if (active == other) active = keep;
                            graphs.remove(other);
                            copies.remove(j);
                            merged = true;
                        } else j++;
                    }
                }
            }
            changed |= merged;
        } while (merged);
        for (final List<Graph> copies : byCloud.values()) {
            if (copies.size() < 2) continue;
            for (final Graph copy : copies) if (copy.cloudCopy != Graph.CloudCopy.SEPARATE) {
                if (copy.getLocalId() != null) copy.formerLocalIds.add(copy.getLocalId());
                copy.setLocalId(
                    UUID.randomUUID()
                        .toString());
                copy.cloudCopy = Graph.CloudCopy.SEPARATE;
                copy.invalidateSavedEncoding();
                changed = true;
            }
        }
        if (changed && active != null) library.restoreActiveIndex(graphs.indexOf(active));
        return changed;
    }

    private static boolean sameBoard(final Plan library, final Graph first, final Graph second) {
        if (first.cloudCopy == Graph.CloudCopy.SEPARATE && second.cloudCopy == Graph.CloudCopy.SEPARATE
            || first.getUnreadable() != null
            || second.getUnreadable() != null) return false;
        if (!Objects.equals(first.getIcon(), second.getIcon()) || !first.getDescription()
            .equals(second.getDescription()) || !content(first).equals(content(second))) return false;
        // The same task JSON can refer to different copies when read in different worlds.
        for (final Tasks.Task task : first.tasks)
            for (final Tasks.Link link : task.links()) if (!sameTarget(library, first, second, link)) return false;
        for (final Tasks.Item item : first.taskItems)
            if (item.link() != null && !sameTarget(library, first, second, item.link())) return false;
        return true;
    }

    private static boolean sameTarget(final Plan library, final Graph first, final Graph second,
        final Tasks.Link link) {
        if (link.plan()
            .isEmpty()) return true;
        final Graph a = library.resolveLink(link, first);
        final Graph b = library.resolveLink(link, second);
        if (a == null && b == null) return !library.hasPlanId(link.plan());
        return a == b || a == first && b == second;
    }

    private static JsonObject content(final Graph graph) {
        final JsonObject body = Serializer.toJson(graph);
        body.remove("zoom");
        body.remove("panX");
        body.remove("panY");
        final JsonArray nodes = body.getAsJsonArray("nodes");
        nodes.forEach(value -> {
            final JsonObject node = value.getAsJsonObject();
            node.remove("worldLinks");
            node.remove("otherWorldLinks");
        });
        return body;
    }

    private static void mergePlacements(final Graph keep, final Graph other) {
        for (final Node source : other.nodes.values()) {
            final Node target = keep.nodes.get(source.id);
            addPlacements(target.worldLinks, source.worldLinks);
            source.elsewhere.forEach(
                (world,
                    links) -> addPlacements(target.elsewhere.computeIfAbsent(world, key -> new ArrayList<>()), links));
        }
        keep.legacyWorlds.addAll(other.legacyWorlds);
        keep.formerLocalIds.addAll(other.formerLocalIds);
        if (other.getLocalId() != null && !other.getLocalId()
            .equals(keep.getLocalId())) {
            keep.formerLocalIds.add(other.getLocalId());
        }
        keep.setOpen(keep.isOpen() || other.isOpen());
        keep.setLastOpen(Math.max(keep.getLastOpen(), other.getLastOpen()));
        keep.setEditedAt(Math.max(keep.getEditedAt(), other.getEditedAt()));
        if (keep.cloudCopy == Graph.CloudCopy.ORIGINAL) keep.cloudCopy = Graph.CloudCopy.MERGED;
        keep.invalidateSavedEncoding();
    }

    private static void addPlacements(final List<int[]> target, final List<int[]> source) {
        for (final int[] link : source) {
            // The destination may already hold a placement on this block from an archived copy of that world.
            if (target.stream()
                .noneMatch(at -> Arrays.equals(link, 0, 4, at, 0, 4))) target.add(link);
        }
    }
}

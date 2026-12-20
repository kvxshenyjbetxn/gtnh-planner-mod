package com.gtnhplanner.data.flowchart;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import com.gtnhplanner.GtnhPlanner;
import com.gtnhplanner.cloud.store.CloudImport;
import com.gtnhplanner.importer.PlanNhImport;

/** Reads the shared library and merges older saves into it. Source files are kept in place. */
final class PlanStorage {

    private static final String PLANS = "gtnhplanner/plans.dat";
    private static final String LEGACY = "plannh/plannh.dat";
    private static final String PLAN_NH = "plannh:";

    private PlanStorage() {}

    record Load(Plan plan, boolean migrated) {}

    static Load load(final File gameDir, final String world, @Nullable final String neiPath,
        final BiFunction<String, File, String> worldKey) {
        final File shared = new File(gameDir, PLANS);
        final Plan library;
        if (shared.exists()) {
            library = read(shared);
            if (library == null) {
                final Plan blocked = new Plan();
                blocked.setSaveBlocked(true);
                return new Load(blocked, false);
            }
        } else {
            library = new Plan();
        }
        library.usePlacementWorld(world);

        final File legacy = new File(gameDir, LEGACY);
        final Map<String, File> sources = new LinkedHashMap<>();
        if (legacy.isFile()) sources.put(PLAN_NH, legacy);
        sources.putAll(worldSaves(new File(gameDir, "saves/NEI"), neiPath));
        boolean migrated = false;
        for (final Map.Entry<String, File> source : sources.entrySet()) {
            final String key = source.getKey();
            if (library.getImportedWorldSaves()
                .contains(key)) continue;
            final String path = key.startsWith(PLAN_NH) ? key.substring(PLAN_NH.length()) : key;
            final File file = source.getValue();
            final Plan old;
            if (file.getName()
                .equals("plannh.dat")) {
                final PlanNhImport.Batch batch;
                try {
                    batch = PlanNhImport.read(Files.readString(file.toPath(), StandardCharsets.UTF_8), true);
                } catch (IOException | RuntimeException | LinkageError ex) {
                    GtnhPlanner.LOG.warn("Could not import {}", file, ex);
                    continue;
                }
                if (batch != null) {
                    old = new Plan();
                    old.getGraphs()
                        .addAll(batch.graphs());
                    library.getDiscoveredPlans()
                        .add(batch);
                } else {
                    // Pre-rename native saves may already have been migrated to the shared library.
                    if (library.getImportedWorldSaves()
                        .contains(path) || path.isEmpty() && shared.exists()
                        || sources.containsKey(path)) continue;
                    old = read(file);
                    if (old != null) library.getImportedWorldSaves()
                        .add(path);
                }
            } else old = read(file);
            if (old == null) continue;
            final File oldWorldFolder = new File(
                file.getParentFile()
                    .getParentFile(),
                "gtnhplanner");
            // Unqualified placements in a legacy save belong to that save's world.
            final String sourceWorld = worldKey.apply(path, oldWorldFolder);
            old.setPlacementWorld(sourceWorld);
            if (!sourceWorld.isEmpty()) for (final Graph graph : old.getGraphs()) graph.legacyWorlds.add(sourceWorld);
            old.usePlacementWorld(world);
            final int start = library.getGraphs()
                .size();
            library.getGraphs()
                .addAll(old.getGraphs());
            if (start == 0) {
                library.restoreActiveIndex(old.getActiveIndex());
                library.setSnapToGrid(old.isSnapToGrid());
                library.setSummary(old.getSummary());
            }
            if (new File(oldWorldFolder, CloudImport.MARKER).isFile()) library.setCloudImportComplete(true);
            library.getImportedWorldSaves()
                .add(key);
            migrated = true;
        }
        migrated |= LegacyCloudPlans.merge(library);
        if (migrated) library.selectOpenTab();
        return new Load(library, migrated);
    }

    private static Map<String, File> worldSaves(final File directory, @Nullable final String current) {
        final Map<String, File> sources = new LinkedHashMap<>();
        if (!directory.isDirectory()) return sources;
        final Path root = directory.toPath();
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile)
                .filter(file -> file.endsWith(PLANS) || file.endsWith(LEGACY))
                .sorted(
                    Comparator.comparing((Path file) -> !worldPath(root, file).equals(current))
                        .thenComparing(
                            file -> root.relativize(file)
                                .toString()))
                .forEach(
                    file -> sources.put((file.endsWith(LEGACY) ? PLAN_NH : "") + worldPath(root, file), file.toFile()));
        } catch (final IOException | java.io.UncheckedIOException e) {
            GtnhPlanner.LOG.warn("Could not scan old world plan saves under {}", directory, e);
        }
        return sources;
    }

    private static String worldPath(final Path root, final Path file) {
        return root.relativize(
            file.getParent()
                .getParent())
            .toString()
            .replace(File.separatorChar, '/');
    }

    @Nullable
    private static Plan read(final File file) {
        try {
            return Serializer.decodePlan(Files.readString(file.toPath(), StandardCharsets.UTF_8));
        } catch (final IOException | RuntimeException e) {
            GtnhPlanner.LOG.warn("Could not read the plans at {}", file, e);
            return null;
        }
    }
}

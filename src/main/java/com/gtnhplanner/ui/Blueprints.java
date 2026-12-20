package com.gtnhplanner.ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Serializer;

/** Each blueprint is a versioned, detached graph. Names are display text, never paths. */
final class Blueprints {

    record Entry(String name, Path path) {}

    // The pack's Gson predates record support.
    private static final class Saved {

        int version;
        String name, graph;
    }

    private final Path folder;

    Blueprints(Path folder) {
        this.folder = folder;
    }

    void save(String name, BoardClipboard selection) throws IOException {
        if (name.isBlank()) return;
        final Saved saved = new Saved();
        saved.version = 1;
        saved.name = name;
        saved.graph = Serializer.encode(selection.template(name));
        Files.createDirectories(folder);
        final Path temp = Files.createTempFile(folder, "blueprint-", ".tmp");
        try {
            Files.writeString(temp, Serializer.GSON.toJson(saved));
            Files.move(temp, folder.resolve(UUID.randomUUID() + ".json"));
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    List<Entry> list() throws IOException {
        final List<Entry> entries = new ArrayList<>();
        if (!Files.isDirectory(folder)) return entries;
        try (var files = Files.newDirectoryStream(folder, "*.json")) {
            for (Path file : files) {
                try {
                    entries.add(new Entry(read(file).name, file));
                } catch (IOException | RuntimeException broken) {
                    com.gtnhplanner.GtnhPlanner.LOG.warn("Cannot read blueprint {}", file, broken);
                }
            }
        }
        entries.sort(Comparator.comparing(Entry::name, String.CASE_INSENSITIVE_ORDER));
        return entries;
    }

    private Saved read(Path file) throws IOException {
        final Saved saved = Serializer.GSON.fromJson(Files.readString(file), Saved.class);
        if (saved == null || saved.version != 1 || saved.name == null || saved.graph == null)
            throw new IOException("Unknown blueprint format");
        return saved;
    }

    BoardClipboard load(Entry entry) throws IOException {
        final Graph graph = Serializer.decode(read(entry.path).graph);
        final BoardClipboard copy = BoardClipboard.all(graph);
        if (copy.empty() || graph.nodes.values()
            .stream()
            .anyMatch(n -> !n.isPower() && com.gtnhplanner.nei.RecipeRefs.of(n.recipeId) == null))
            throw new IOException("Unavailable blueprint recipe");
        return copy;
    }
}

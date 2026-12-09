package com.gtnhplanner.hologram;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.gtnhplanner.GtnhPlanner;
import com.gtnhplanner.api.PlanAPI;
import com.gtnhplanner.cloud.map.PlanIds;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Plan;
import com.gtnhplanner.ui.world.PlanSnapshot;

/**
 * Every hologram of the world being played, in {@code holograms.dat} beside its plans. Client thread only. Never throws
 * on a file that cannot be read or written: it logs and carries on with what it has.
 */
public final class HologramStore {

    static final int FORMAT = 1;

    private static final HologramStore INSTANCE = new HologramStore(PlanAPI::getHologramFile, HologramNbt.GAME);

    public static HologramStore get() {
        return INSTANCE;
    }

    private final Supplier<File> file;
    private final HologramNbt.Items items;
    /** Per dimension, by {@link Hologram#key(int, int, int, int)} with the dimension left out. */
    private final Map<Integer, Map<Long, Hologram>> byDim = new HashMap<>();
    private boolean loaded;
    /** The file the holograms were read from; a world folder that changes after (NEI names it late) reads again. */
    @Nullable
    private File loadedFrom;
    private int version;
    private int count, linkedCount;

    public HologramStore(final Supplier<File> file, final HologramNbt.Items items) {
        this.file = file;
        this.items = items;
    }

    // region lookup

    /** Bumped on every change, for what caches what it draws. */
    public int version() {
        return version;
    }

    @Nullable
    public Hologram at(final int dim, final int x, final int y, final int z) {
        ensure();
        final Map<Long, Hologram> m = byDim.get(dim);
        return m == null ? null : m.get(Hologram.key(0, x, y, z));
    }

    /** The holograms of a dimension; do not change the collection. */
    public Collection<Hologram> inDim(final int dim) {
        ensure();
        final Map<Long, Hologram> m = byDim.get(dim);
        return m == null ? Collections.emptyList() : Collections.unmodifiableCollection(m.values());
    }

    public int size() {
        ensure();
        return count;
    }

    /** The holograms linked to a card of the plan with this id (its {@link Graph#planId()} or an id it had). */
    public List<Hologram> linkedTo(final String planId) {
        ensure();
        final List<Hologram> out = new ArrayList<>();
        if (linkedCount == 0 || planId == null || planId.isEmpty()) return out;
        for (final Map<Long, Hologram> m : byDim.values()) for (final Hologram h : m.values()) {
            if (h.link != null && planId.equals(h.link.plan())) out.add(h);
        }
        return out;
    }

    // endregion

    // region edit

    /**
     * Keeps a hologram, replacing any on its block. False, and nothing kept, when that would pass the limits (4096 a
     * world, 64 a chunk).
     */
    public boolean put(final Hologram h) {
        return put(h, true);
    }

    private boolean put(final Hologram h, final boolean save) {
        ensure();
        h.clamp();
        final Map<Long, Hologram> m = byDim.computeIfAbsent(h.dim, d -> new LinkedHashMap<>());
        final long k = Hologram.key(0, h.x, h.y, h.z);
        final Hologram old = m.get(k);
        if (old == null) {
            if (count >= Hologram.MAX_PER_WORLD) return false;
            int inChunk = 0;
            for (final Hologram o : m.values()) if ((o.x >> 4) == (h.x >> 4) && (o.z >> 4) == (h.z >> 4)) inChunk++;
            if (inChunk >= Hologram.MAX_PER_CHUNK) return false;
        }
        m.put(k, h);
        recount();
        if (save) changed();
        return true;
    }

    /**
     * Keeps each of these whose block has no hologram yet (and that fits the limits), saving once; how many were kept.
     */
    public int addAbsent(final Collection<Hologram> all) {
        ensure();
        int kept = 0;
        for (final Hologram h : all) {
            final Map<Long, Hologram> m = byDim.get(h.dim);
            if (m != null && m.containsKey(Hologram.key(0, h.x, h.y, h.z))) continue;
            if (put(h, false)) kept++;
        }
        if (kept > 0) changed();
        return kept;
    }

    /**
     * Like {@link #addAbsent}, but a custom hologram already on a block is replaced (keeping its colour, opacity, tier,
     * count and lines setting); a linked one stays. Saves once; {kept as new, replaced}.
     */
    public int[] addOrReplaceCustom(final Collection<Hologram> all) {
        ensure();
        int added = 0, replaced = 0;
        for (final Hologram h : all) {
            final Map<Long, Hologram> m = byDim.get(h.dim);
            final Hologram old = m == null ? null : m.get(Hologram.key(0, h.x, h.y, h.z));
            if (old == null) {
                if (put(h, false)) added++;
            } else if (!old.isLinked()) {
                h.color = old.color;
                h.opacity = old.opacity;
                h.tier = old.tier;
                h.count = old.count;
                h.showLinks = old.showLinks;
                if (put(h, false)) replaced++;
            }
        }
        if (added + replaced > 0) changed();
        return new int[] { added, replaced };
    }

    public void remove(final Hologram h) {
        ensure();
        final Map<Long, Hologram> m = byDim.get(h.dim);
        if (m == null) return;
        if (m.remove(Hologram.key(0, h.x, h.y, h.z)) == null) return;
        recount();
        changed();
    }

    /** A hologram was edited in place: saves. */
    public void changed() {
        version++;
        recount();
        save();
    }

    private void recount() {
        int n = 0, l = 0;
        for (final Map<Long, Hologram> m : byDim.values()) for (final Hologram h : m.values()) {
            n++;
            if (h.link != null) l++;
        }
        count = n;
        linkedCount = l;
    }

    // endregion

    // region summaries

    /**
     * The holograms linked to this plan take their summary from the snapshot's card, or are marked gone when the
     * plan no longer has the card. Written only when something differs.
     */
    public void refreshSummaries(final Graph graph, final PlanSnapshot snapshot) {
        if (!loaded || linkedCount == 0 || graph == null || snapshot == null) return;
        final Plan library = Plan.loaded();
        boolean any = false;
        for (final Map<Long, Hologram> m : byDim.values()) for (final Hologram h : m.values()) {
            final com.gtnhplanner.data.flowchart.Tasks.Link link = h.link;
            if (link == null || link.plan()
                .isEmpty()) continue;
            if (library != null && library.getGraphs()
                .contains(graph)) {
                if (library.resolveWorldLink(link) != graph) continue;
            } else if (!graph.isPlan(link.plan())) continue;
            final java.util.UUID node = PlanIds.uuid(link.node());
            final PlanSnapshot.Card card = snapshot.cardOf(node);
            Summary next;
            if (card != null) next = Summary.of(card);
            else if (!graph.nodes.containsKey(node) && h.summary != null) next = h.summary.withGone(true);
            else continue;
            if (!next.sameAs(h.summary)) {
                h.summary = next;
                any = true;
            }
        }
        if (any) changed();
    }

    // endregion

    // region file

    private void ensure() {
        if (!loaded || !java.util.Objects.equals(loadedFrom, file.get())) load();
    }

    /** Lets go of what is held, for the next world; the next ask loads that world's. */
    public void unload() {
        byDim.clear();
        loaded = false;
        count = 0;
        linkedCount = 0;
        version++;
    }

    /** Reads this world's holograms (the file, else its backup); none when neither reads. */
    public void load() {
        byDim.clear();
        loaded = true;
        count = 0;
        linkedCount = 0;
        version++;
        try {
            final File main = file.get();
            loadedFrom = main;
            List<Hologram> read = read(main);
            if (read == null) read = read(new File(main.getParentFile(), main.getName() + ".bak"));
            if (read != null) {
                for (final Hologram h : read) {
                    final Map<Long, Hologram> m = byDim.computeIfAbsent(h.dim, d -> new LinkedHashMap<>());
                    m.put(Hologram.key(0, h.x, h.y, h.z), h);
                }
                recount();
            }
        } catch (final RuntimeException | LinkageError e) {
            GtnhPlanner.LOG.error("Could not load the holograms", e);
        }
    }

    /** The file's holograms, or null when it is missing or does not read. */
    @Nullable
    private List<Hologram> read(final File f) {
        if (!f.isFile()) return null;
        try (java.io.InputStream in = Files.newInputStream(f.toPath())) {
            final NBTTagCompound root = CompressedStreamTools.readCompressed(in);
            if (root.getInteger("Format") != FORMAT) throw new IOException("Unsupported Format");
            final NBTTagList list = root.getTagList("Holograms", 10);
            final List<Hologram> out = new ArrayList<>();
            for (int i = 0; i < Math.min(Hologram.MAX_PER_WORLD, list.tagCount()); i++) {
                final Hologram h = HologramNbt.read(list.getCompoundTagAt(i), items);
                if (h != null) out.add(h);
            }
            return out;
        } catch (final IOException | RuntimeException e) {
            GtnhPlanner.LOG.warn("Could not read the holograms in {}", f, e);
            return null;
        }
    }

    private void save() {
        try {
            final NBTTagCompound root = new NBTTagCompound();
            root.setInteger("Format", FORMAT);
            final NBTTagList list = new NBTTagList();
            for (final Map<Long, Hologram> m : byDim.values()) for (final Hologram h : m.values()) {
                list.appendTag(HologramNbt.write(h, items));
            }
            root.setTag("Holograms", list);
            final File target = loadedFrom;
            if (target == null) return;
            final Path t = target.toPath();
            Files.createDirectories(t.getParent());
            final Path temp = Files.createTempFile(t.getParent(), target.getName() + ".", ".tmp");
            try {
                try (java.io.OutputStream out = Files.newOutputStream(temp)) {
                    CompressedStreamTools.writeCompressed(root, out);
                }
                // The backup is the last good file: a main file that no longer reads never replaces it.
                if (Files.isRegularFile(t) && read(target) != null)
                    Files.copy(t, t.resolveSibling(target.getName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
                try {
                    Files.move(temp, t, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (final AtomicMoveNotSupportedException e) {
                    Files.move(temp, t, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (final IOException | RuntimeException | LinkageError e) {
            GtnhPlanner.LOG.error("Could not save the holograms", e);
        }
    }

    // endregion
}

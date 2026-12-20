package com.gtnhplanner.data.flowchart;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import com.gtnhplanner.api.PlanAPI;
import com.gtnhplanner.cloud.map.PlanIds;
import com.gtnhplanner.cloud.map.game.GameCloud;
import com.gtnhplanner.cloud.store.CloudImport;

import codechicken.nei.NEIClientConfig;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class Plan {

    @Nullable
    private static Plan INSTANCE;

    private transient final List<Graph> graphs = new ArrayList<>();
    private int activeIndex = 0;
    private boolean snapToGrid;

    @Getter
    @Setter
    private Summary summary = new Summary();

    /** The slots' undo histories; transient, so a loaded plan starts with none. */
    private final transient UndoHistories histories = new UndoHistories();

    private String placementWorld = "";
    private final Set<String> importedWorldSaves = new HashSet<>();
    private boolean cloudImportComplete;
    private transient boolean saveBlocked;
    private final transient List<com.gtnhplanner.importer.PlanNhImport.Batch> discoveredPlans = new ArrayList<>();
    @Nullable
    private transient String placementPath;

    Plan() {}

    /**
     * Opens a slot: it becomes the active one, with a tab. The one it replaces was open until now, and is stamped so.
     */
    public void setActiveIndex(final int index) {
        final long now = System.currentTimeMillis();
        if (activeIndex >= 0 && activeIndex < graphs.size()) graphs.get(activeIndex)
            .setLastOpen(now);
        activeIndex = index;
        if (index >= 0 && index < graphs.size()) {
            graphs.get(index)
                .setLastOpen(now);
            graphs.get(index)
                .setOpen(true);
        }
    }

    /**
     * Closes a slot's tab; the plan stays. If it was the active one, the most recently open of the others takes over.
     * Closing the only open tab leaves none open; the active index stays on that plan, which the board keeps.
     */
    public void closeSlot(final int index) {
        if (index < 0 || index >= graphs.size()) return;
        if (index == activeIndex) {
            final int next = mostRecentOpenExcept(index);
            if (next >= 0) setActiveIndex(next);
        }
        graphs.get(index)
            .setOpen(false);
    }

    /** Whether any plan has a tab; when none does the planner shows the library instead of a board. */
    public boolean hasOpenTab() {
        for (final Graph g : graphs) if (g.isOpen()) return true;
        return false;
    }

    /**
     * Removes a slot for good; the most recently open of the others takes over. With no other tab open, another slot
     * becomes the active one without getting a tab. The last slot stays.
     */
    public void removeSlot(final int index) {
        if (graphs.size() <= 1 || index < 0 || index >= graphs.size()) return;
        if (index == activeIndex) {
            final int next = mostRecentOpenExcept(index);
            if (next >= 0) setActiveIndex(next);
            else activeIndex = index == 0 ? 1 : 0;
        }
        graphs.remove(index);
        if (activeIndex > index) activeIndex--;
    }

    private int mostRecentOpenExcept(final int index) {
        for (final int i : byRecency()) if (i != index && graphs.get(i)
            .isOpen()) return i;
        return -1;
    }

    /** The slots with a tab, in tab order. */
    public List<Integer> openSlots() {
        final List<Integer> out = new ArrayList<>();
        for (int i = 0; i < graphs.size(); i++) if (graphs.get(i)
            .isOpen()) out.add(i);
        return out;
    }

    /**
     * Puts the open plans' tabs in a new order: {@code order} lists the open slots (as {@link #openSlots()} does) in
     * the order they should now run. The plans move among the places the open ones held, so a closed plan keeps its
     * own place and the active plan stays active. Anything that is not a permutation of the open slots changes nothing.
     *
     * @return whether the order changed
     */
    public boolean reorderOpen(final List<Integer> order) {
        final List<Integer> open = openSlots();
        if (order.size() != open.size() || !new java.util.HashSet<>(order).equals(new java.util.HashSet<>(open))
            || order.equals(open)) return false;
        final List<Graph> before = new ArrayList<>(graphs);
        final Graph active = activeIndex >= 0 && activeIndex < before.size() ? before.get(activeIndex) : null;
        for (int k = 0; k < open.size(); k++) graphs.set(open.get(k), before.get(order.get(k)));
        if (active != null) activeIndex = graphs.indexOf(active);
        return true;
    }

    /** The slots' indices, most recently open first: the active one, then by when each was last open. */
    public List<Integer> byRecency() {
        final List<Integer> order = new ArrayList<>();
        for (int i = 0; i < graphs.size(); i++) order.add(i);
        order.sort((a, b) -> {
            if (a.equals(b)) return 0;
            if (a == activeIndex || b == activeIndex) return a == activeIndex ? -1 : 1;
            return Long.compare(
                graphs.get(b)
                    .getLastOpen(),
                graphs.get(a)
                    .getLastOpen());
        });
        return order;
    }

    /** The orders the Library lists plans in. */
    public enum Sort {

        LAST_OPENED("Last opened"),
        LAST_EDITED("Last edited"),
        NAME("Name"),
        NEWEST("Newest"),
        TIER("Highest tier"),
        POWER("Highest power"),
        LOW_POWER("Lowest power"),
        MACHINES("Most machines");

        public final String label;

        Sort(final String label) {
            this.label = label;
        }
    }

    /**
     * The slots' indices in {@code sort} order. Last opened is {@link #byRecency}; the others keep that order among
     * equals: last edited newest first; tier, power and machines as the website sorts them, a plan with no stats last
     * (a plan never edited counts from when it was last open), name A to Z ignoring
     * case, newest made first (a plan with no made time last).
     */
    public List<Integer> ordered(final Sort sort) {
        final List<Integer> order = byRecency();
        switch (sort) {
            case LAST_EDITED -> order.sort(
                (a, b) -> Long.compare(
                    graphs.get(b)
                        .lastEdited(),
                    graphs.get(a)
                        .lastEdited()));
            case NAME -> order.sort(
                (a, b) -> graphs.get(a)
                    .getName()
                    .compareToIgnoreCase(
                        graphs.get(b)
                            .getName()));
            case NEWEST -> order.sort(
                (a, b) -> Long.compare(
                    graphs.get(b)
                        .getCreatedAt(),
                    graphs.get(a)
                        .getCreatedAt()));
            case TIER -> order.sort(
                (a, b) -> Integer.compare(
                    PlanStats.tierOf(
                        graphs.get(b)
                            .getStats()),
                    PlanStats.tierOf(
                        graphs.get(a)
                            .getStats())));
            case POWER -> order.sort(
                (a, b) -> Double.compare(
                    PlanStats.powerOf(
                        graphs.get(b)
                            .getStats()),
                    PlanStats.powerOf(
                        graphs.get(a)
                            .getStats())));
            case LOW_POWER -> order.sort(
                (a, b) -> Double.compare(
                    PlanStats.lowPowerOf(
                        graphs.get(a)
                            .getStats()),
                    PlanStats.lowPowerOf(
                        graphs.get(b)
                            .getStats())));
            case MACHINES -> order.sort(
                (a, b) -> Integer.compare(
                    PlanStats.machinesOf(
                        graphs.get(b)
                            .getStats()),
                    PlanStats.machinesOf(
                        graphs.get(a)
                            .getStats())));
            default -> {}
        }
        return order;
    }

    /** The undo history of the slot {@code graph} is; it survives undo and redo swapping the graph. */
    public UndoHistory history(final Graph graph) {
        return histories.of(graph);
    }

    /** Restores the active slot and its camera, keeping the old graph if preparing its save fails. */
    public Graph restoreHistory(final Graph current, final boolean redo, final Runnable save) {
        final int index = activeIndex;
        if (graphs.get(index) != current) throw new IllegalStateException("The active plan changed");
        return history(current).restore(current, redo, restored -> {
            restored.setZoom(current.getZoom());
            restored.setPanX(current.getPanX());
            restored.setPanY(current.getPanY());
            graphs.set(index, restored);
            try {
                save.run();
            } catch (final RuntimeException | Error e) {
                graphs.set(index, current);
                throw e;
            }
        });
    }

    public static Plan getInstance() {
        if (INSTANCE == null) {
            INSTANCE = loadPlan();
        }
        INSTANCE.refreshPlacementWorld();
        return INSTANCE;
    }

    /**
     * The plans if they are loaded, without loading them: for code that runs in the world (the minimap, world links),
     * which must not be what loads them, since that can happen while NEI is still loading its recipes.
     */
    @Nullable
    public static Plan loaded() {
        if (INSTANCE != null) INSTANCE.refreshPlacementWorld();
        return INSTANCE;
    }

    /** The active graph if the plans are loaded, without loading or re-reading anything; null otherwise. */
    @Nullable
    public static Graph loadedActiveGraph() {
        final Plan plan = loaded();
        if (plan == null || plan.activeIndex < 0 || plan.activeIndex >= plan.graphs.size()) return null;
        return plan.graphs.get(plan.activeIndex);
    }

    public static Graph getActiveGraph() {
        Plan plan = getInstance();
        if (plan.graphs.isEmpty()) {
            plan.graphs.add(new Graph("Slot 1"));
        }
        if (plan.activeIndex < 0 || plan.activeIndex >= plan.graphs.size()) {
            plan.activeIndex = 0;
        }
        plan.reread(plan.activeIndex);
        return plan.graphs.get(plan.activeIndex);
    }

    /** A slot that could not be read at load, read again (NEI has its recipes by the time a slot is opened). */
    private void reread(final int index) {
        final Graph g = graphs.get(index);
        if (g.getUnreadable() == null || !g.nodes.isEmpty()) return;
        try {
            final Graph read = Serializer.decode(g.getUnreadable());
            read.setName(g.getName());
            read.takeSlotOf(g);
            read.setEditedAt(g.getEditedAt());
            read.switchPlacementWorld(g.unreadableWorld == null ? placementWorld : g.unreadableWorld, placementWorld);
            graphs.set(index, read);
            com.gtnhplanner.GtnhPlanner.LOG.info("Slot '{}' read on a second try", g.getName());
        } catch (final RuntimeException e) {
            com.gtnhplanner.GtnhPlanner.LOG
                .error("Slot '{}' still cannot be read; its data stays kept", g.getName(), e);
        }
    }

    private static Plan loadPlan() {
        final File mcDir;
        try {
            final net.minecraft.client.Minecraft client = net.minecraft.client.Minecraft.getMinecraft();
            mcDir = client == null ? null : client.mcDataDir;
        } catch (final LinkageError e) {
            // Standalone graph calculations also use the transient summary.
            return new Plan();
        }
        if (mcDir == null) return new Plan();
        final String path = NEIClientConfig.getWorldPath();
        final PlanStorage.Load loaded = PlanStorage.load(mcDir, GameCloud.worldKey(), path, GameCloud::worldKey);
        final Plan plan = loaded.plan();
        plan.placementPath = path == null ? "" : path;
        if (loaded.migrated()) PlanAPI.saveLocal(plan);
        if (plan.graphs.isEmpty()) plan.graphs.add(new Graph("Slot 1"));
        // Plans made in the old cloud mode may live only in its cache.
        try {
            if (!plan.cloudImportComplete && !plan.saveBlocked) CloudImport.run(
                plan,
                mcDir,
                PlanAPI.getCloudImportMarker(),
                new GameCloud(),
                () -> PlanAPI.backUpNow("-before-cloud-import"),
                () -> {
                    plan.cloudImportComplete = true;
                    return PlanAPI.saveLocal(plan);
                });
        } catch (final RuntimeException | LinkageError e) {
            com.gtnhplanner.GtnhPlanner.LOG.error("Could not bring over the old cloud plans", e);
        }
        try {
            com.gtnhplanner.hologram.HologramStore.get()
                .load();
        } catch (final RuntimeException | LinkageError e) {
            com.gtnhplanner.GtnhPlanner.LOG.error("Could not load the holograms", e);
        }
        return plan;
    }

    void usePlacementWorld(final String world) {
        if (placementWorld.equals(world)) return;
        for (final Graph graph : graphs) graph.switchPlacementWorld(placementWorld, world);
        placementWorld = world;
    }

    /** NEI can name the world after the board first loads. */
    private void refreshPlacementWorld() {
        if (placementPath == null || sandboxed()) return;
        final String path = NEIClientConfig.getWorldPath();
        if (path == null || path.isEmpty() || path.equals(placementPath)) return;
        final String world = GameCloud.worldKey();
        if (!placementWorld.equals(world)) {
            usePlacementWorld(world);
            for (final Graph graph : graphs) histories.forget(graph);
        }
        placementPath = path;
    }

    void restoreActiveIndex(final int index) {
        activeIndex = index;
    }

    void selectOpenTab() {
        final int open = mostRecentOpenExcept(-1);
        if (open >= 0) activeIndex = open;
    }

    /** Resolves old task links using their board's original world when a cloud key names multiple copies. */
    @Nullable
    public Graph resolveLink(final Tasks.Link link, @Nullable final Graph holder) {
        return resolveLink(link, holder, null);
    }

    /** Resolves a hologram link using the world where the hologram was placed. */
    @Nullable
    public Graph resolveWorldLink(final Tasks.Link link) {
        return resolveLink(link, null, placementWorld);
    }

    public boolean hasPlanId(final String id) {
        return graphs.stream()
            .anyMatch(graph -> graph.isPlan(id));
    }

    @Nullable
    private Graph resolveLink(final Tasks.Link link, @Nullable final Graph holder, @Nullable final String world) {
        if (link.plan()
            .isEmpty()) return holder;
        final List<Graph> matches = graphs.stream()
            .filter(graph -> graph.isPlan(link.plan()))
            .toList();
        if (matches.size() <= 1) return matches.isEmpty() ? null : matches.getFirst();
        if (holder != null && matches.contains(holder)) return holder;
        final List<Graph> fromWorld = matches.stream()
            .filter(
                graph -> world != null ? graph.legacyWorlds.contains(world)
                    : holder != null && graph.legacyWorlds.stream()
                        .anyMatch(holder.legacyWorlds::contains))
            .toList();
        if (fromWorld.size() == 1) return fromWorld.getFirst();
        final var node = PlanIds.uuid(link.node());
        final List<Graph> candidates = fromWorld.isEmpty() ? matches : fromWorld;
        if (world != null && fromWorld.isEmpty()) {
            // An already migrated save may lack source metadata. A unique placement still identifies its board.
            final List<Graph> placed = candidates.stream()
                .filter(graph -> {
                    final Node card = graph.nodes.get(node);
                    return card != null && !card.worldLinks.isEmpty();
                })
                .toList();
            if (placed.size() == 1) return placed.getFirst();
        }
        final List<Graph> withCard = candidates.stream()
            .filter(graph -> graph.nodes.containsKey(node))
            .toList();
        return withCard.size() == 1 ? withCard.getFirst() : null;
    }

    public static void unloadPlan() {
        leaveSandbox();
        release();
    }

    /** Set when the plans were to be loaded afresh while the tour stood in for them: done once it ends. */
    private static boolean reloadAfterTour;

    /**
     * Saves and releases the plans in hand for a fresh load. During the tour, this waits until it ends.
     */
    public static void reload() {
        if (aside != null) {
            reloadAfterTour = true;
            return;
        }
        release();
    }

    private static void release() {
        if (INSTANCE != null && (INSTANCE.saveBlocked || PlanAPI.saveNow())) INSTANCE = null;
    }

    /** The player's plans, the tour's sandbox aside: the ones in hand, or null when none are loaded. */
    @Nullable
    public static Plan player() {
        return aside != null ? aside : INSTANCE;
    }

    // region The tour's sandbox

    /** The player's plans, kept aside while the tour works in plans of its own; null otherwise. */
    @Nullable
    private static Plan aside;

    /** Whether the tour's plans stand in for the player's: nothing is saved meanwhile. */
    public static boolean sandboxed() {
        return aside != null;
    }

    /** Puts the player's plans aside and stands in plans of the tour's own: one empty plan, never saved. */
    public static void enterSandbox() {
        if (aside != null) return;
        aside = getInstance();
        INSTANCE = new Plan();
        INSTANCE.graphs.add(new Graph("Plan 1"));
    }

    /** The tour's plans as they were at some point, decoded again (the tour going back). */
    public static void replaceSandbox(final Plan plan) {
        if (aside != null) INSTANCE = plan;
    }

    /** Puts the player's plans back as they were. */
    public static void leaveSandbox() {
        if (aside == null) return;
        INSTANCE = aside;
        aside = null;
        if (reloadAfterTour) {
            reloadAfterTour = false;
            reload();
        }
    }

    // endregion
}

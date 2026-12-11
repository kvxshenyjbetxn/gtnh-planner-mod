package com.gtnhplanner.ui;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.gtnhplanner.data.flowchart.BoardGroup;
import com.gtnhplanner.data.flowchart.Drawer;
import com.gtnhplanner.data.flowchart.Edge;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Group;
import com.gtnhplanner.data.flowchart.Groups;
import com.gtnhplanner.data.flowchart.MachineGroup;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Note;
import com.gtnhplanner.data.flowchart.Waypoints;
import com.gtnhplanner.nei.RecipeRefs;

import codechicken.nei.recipe.Recipe;
import codechicken.nei.recipe.RecipeHandlerRef;

/** Detached contents of one board selection. Source ids describe relationships only within the clipboard. */
final class BoardClipboard {

    private record Card(Recipe.RecipeId recipe, String power, Map<String, String> powerSettings, String name,
        String profile, Map<String, Object> settings, boolean fixed, boolean exact, Map<Integer, String> picks,
        Map<Integer, Double> inputRates, Map<Integer, Double> outputRates, Map<Integer, Float> consumption,
        Map<Integer, Float> productivity, int x, int y, UUID group) {

        Card(final Node n) {
            this(
                n.recipeId,
                n.powerSource,
                new HashMap<>(n.powerSettings),
                n.machineName,
                n.machineConfig.profileId,
                new HashMap<>(n.machineConfig.settings),
                n.isMachineCountFixed(),
                n.isMachineCountExact(),
                new HashMap<>(n.inputPicks),
                new HashMap<>(n.targetInputRates),
                new HashMap<>(n.targetOutputRates),
                new HashMap<>(n.machineConfig.inputConsumption),
                new HashMap<>(n.machineConfig.outputProductivity),
                n.x,
                n.y,
                n.group);
        }

        Node place(final int x, final int y) {
            final Node n;
            if (power != null) n = Node.power(power, powerSettings, x, y);
            else {
                final RecipeHandlerRef ref = RecipeRefs.of(recipe);
                if (ref == null) return null;
                n = new Node(ref.handler, ref.recipeIndex, x, y);
            }
            n.machineName = name;
            n.machineConfig.profileId = profile;
            n.machineConfig.settings.clear();
            n.machineConfig.settings.putAll(settings);
            n.setMachineCountFixed(fixed);
            n.setMachineCountExact(exact);
            n.inputPicks.putAll(picks);
            n.applyPicks();
            if (!n.isPower()) Node.afterRefresh.accept(n);
            n.machineConfig.inputConsumption.clear();
            n.machineConfig.inputConsumption.putAll(consumption);
            n.machineConfig.outputProductivity.clear();
            n.machineConfig.outputProductivity.putAll(productivity);
            n.targetInputRates.putAll(inputRates);
            n.targetOutputRates.putAll(outputRates);
            return n;
        }
    }

    private record Pool(String name, List<UUID> sections, int capacity, boolean pinned, boolean exact) {}

    private final Map<UUID, Card> cards = new LinkedHashMap<>();
    private final List<Drawer> drawers = new ArrayList<>();
    private final List<Edge> edges = new ArrayList<>();
    private final List<Note> notes = new ArrayList<>();
    private final Map<UUID, BoardGroup> groups = new LinkedHashMap<>();
    private final List<Pool> pools = new ArrayList<>();
    private int left = Integer.MAX_VALUE, top = Integer.MAX_VALUE;

    BoardClipboard(final Graph g, final Collection<UUID> selection) {
        final Set<UUID> ids = new LinkedHashSet<>(selection);
        for (final UUID id : selection) if (g.boardGroups.containsKey(id)) ids.addAll(Groups.descendants(g, id));
        for (final Group group : g.getGroups()) {
            if (!(group instanceof final MachineGroup pool) || !pool.isShared()) continue;
            final List<UUID> sections = pool.getSections();
            // The canvas draws every section on one selectable host.
            if (ids.contains(sections.get(0))) ids.addAll(sections);
            if (ids.containsAll(sections)) pools.add(new Pool(pool.getHeader(), List.copyOf(sections),
                pool.getMachineCapacity(), pool.isPinned(), pool.isExact()));
        }
        // Selecting all members also copies their frame. Resolve nested frames from the inside out.
        boolean added;
        do {
            added = false;
            for (final UUID id : g.boardGroups.keySet()) {
                if (ids.contains(id)) continue;
                final List<UUID> children = Groups.children(g, id);
                if (!children.isEmpty() && ids.containsAll(children)) added |= ids.add(id);
            }
        } while (added);
        for (final UUID id : ids) {
            if (g.nodes.containsKey(id)) {
                final Node n = g.nodes.get(id);
                cards.put(id, new Card(n));
                include(n.x, n.y);
            } else if (g.drawers.containsKey(id)) {
                final Drawer source = g.drawers.get(id);
                final Drawer d = drawer(source);
                for (final Drawer.Held h : source.held()) {
                    final Drawer.Link link = h.link();
                    if (ids.contains(link.nodeId()))
                        d.addPort(link.withWaypoints(Waypoints.shifted(link.waypoints(), 0, 0)), h.input());
                }
                drawers.add(d);
                include(d.getX(), d.getY());
            } else if (g.notes.containsKey(id)) {
                final Note source = g.notes.get(id);
                final Note n = source.copy();
                n.setGroup(source.getGroup());
                notes.add(n);
                include(n.getX(), n.getY());
            } else if (g.boardGroups.containsKey(id)) {
                final BoardGroup group = g.boardGroups.get(id).copy();
                groups.put(id, group);
                include(group.getX(), group.getY());
            }
        }
        for (final Edge e : g.getEdges()) if (cards.containsKey(e.sourceNodeId) && cards.containsKey(e.targetNodeId)) {
            final Edge wire = new Edge(e.id, e.sourceNodeId, e.targetNodeId, e.sourceOutputIndex, e.targetInputIndex);
            wire.waypoints = Waypoints.shifted(e.waypoints, 0, 0);
            edges.add(wire);
        }
    }

    private static Drawer drawer(final Drawer from) {
        final Drawer d = new Drawer(from.getKind(), from.getResourceKey());
        d.setLabel(from.getLabel());
        d.setTarget(from.getRule(), from.getRate());
        d.setGroup(from.getGroup());
        d.setX(from.getX());
        d.setY(from.getY());
        return d;
    }

    private void include(final int x, final int y) {
        left = Math.min(left, x);
        top = Math.min(top, y);
    }

    boolean empty() {
        return left == Integer.MAX_VALUE;
    }

    List<UUID> paste(final Graph target, final int x, final int y) {
        final int dx = x - left, dy = y - top;
        final Map<UUID, UUID> groupIds = new HashMap<>(), nodeIds = new HashMap<>();
        final List<UUID> placed = new ArrayList<>();
        for (final var entry : groups.entrySet()) {
            final BoardGroup group = entry.getValue()
                .copy();
            groupIds.put(entry.getKey(), group.getId());
            group.setX(BoardSession.snap(group.getX() + dx));
            group.setY(BoardSession.snap(group.getY() + dy));
            target.boardGroups.put(group.getId(), group);
            placed.add(group.getId());
        }
        for (final UUID id : groupIds.values()) {
            final BoardGroup group = target.boardGroups.get(id);
            group.setParent(groupIds.get(group.getParent()));
        }
        for (final var entry : cards.entrySet()) {
            final Card c = entry.getValue();
            final Node n = c.place(BoardSession.snap(c.x + dx), BoardSession.snap(c.y + dy));
            if (n == null) continue;
            n.group = groupIds.get(c.group);
            target.addNode(n);
            nodeIds.put(entry.getKey(), n.id);
            placed.add(n.id);
        }
        for (final Edge e : edges) {
            final UUID from = nodeIds.get(e.sourceNodeId), to = nodeIds.get(e.targetNodeId);
            if (from == null || to == null) continue;
            final Edge wire = new Edge(UUID.randomUUID(), from, to, e.sourceOutputIndex, e.targetInputIndex);
            wire.waypoints = Waypoints.shifted(e.waypoints, BoardSession.snap(dx), BoardSession.snap(dy));
            target.addEdge(wire);
        }
        for (final Drawer source : drawers) {
            final Drawer d = drawer(source);
            d.setX(BoardSession.snap(d.getX() + dx));
            d.setY(BoardSession.snap(d.getY() + dy));
            d.setGroup(groupIds.get(d.getGroup()));
            for (final Drawer.Held h : source.held()) {
                final Drawer.Link link = h.link();
                final UUID id = nodeIds.get(link.nodeId());
                if (id != null) d.addPort(
                    new Drawer.Link(id, link.portIndex()).withWaypoints(
                        Waypoints.shifted(link.waypoints(), BoardSession.snap(dx), BoardSession.snap(dy))),
                    h.input());
            }
            target.addDrawer(d);
            placed.add(d.getId());
        }
        for (final Note source : notes) {
            final Note n = source.copy();
            n.setX(BoardSession.snap(n.getX() + dx));
            n.setY(BoardSession.snap(n.getY() + dy));
            n.setGroup(groupIds.get(source.getGroup()));
            target.notes.put(n.getId(), n);
            placed.add(n.getId());
        }
        for (final Pool p : pools) {
            if (!nodeIds.keySet()
                .containsAll(p.sections)) continue;
            final MachineGroup m = new MachineGroup();
            for (final UUID section : p.sections) m.addSection(nodeIds.get(section));
            m.setHeader(p.name);
            m.setMachineCapacity(p.capacity);
            m.setPinned(p.pinned);
            m.setExact(p.exact);
            target.groups.put(m.getId(), m);
        }
        return placed;
    }
}

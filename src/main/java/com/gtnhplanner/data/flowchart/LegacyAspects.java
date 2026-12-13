package com.gtnhplanner.data.flowchart;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.gtnhplanner.power.CustomRate;

/** Older drawers and custom rates saved ARI's bare item id. Only their surviving links can identify the aspect. */
final class LegacyAspects {

    private static final String ITEM = "item:aspectrecipeindex:aspect:";

    private LegacyAspects() {}

    static void restore(Graph graph) {
        final Map<UUID, Group> old = new HashMap<>();
        for (Node node : graph.getNodes()) {
            if (CustomRate.is(node) && node.powerSettings.getOrDefault(CustomRate.RESOURCE, "")
                .startsWith(ITEM)) old.put(node.id, new Group());
        }
        for (Drawer drawer : graph.getDrawers()) if (drawer.getResourceKey()
            .startsWith(ITEM)) old.put(drawer.getId(), new Group());
        if (old.isEmpty()) return;

        for (Edge edge : graph.getEdges()) {
            final Group from = old.get(edge.sourceNodeId), to = old.get(edge.targetNodeId);
            if (from != null && to != null) from.join(to);
            else if (from != null) from.add(graph.nodes.get(edge.targetNodeId), true, edge.targetInputIndex);
            else if (to != null) to.add(graph.nodes.get(edge.sourceNodeId), false, edge.sourceOutputIndex);
        }
        for (Drawer drawer : graph.getDrawers()) {
            final Group group = old.get(drawer.getId());
            for (Drawer.Held held : drawer.held()) {
                final Drawer.Link link = held.link();
                final Group other = old.get(link.nodeId());
                if (group != null && other != null) group.join(other);
                else if (group != null) group.add(graph.nodes.get(link.nodeId()), held.input(), link.portIndex());
                else if (other != null) other.add(drawer.getResourceKey());
            }
        }

        final Set<UUID> disconnect = new HashSet<>();
        old.forEach((id, group) -> {
            final String key = group.root().key;
            if (key == null || key.isEmpty()) disconnect.add(id);
            final Node node = graph.nodes.get(id);
            if (node != null) {
                if (disconnect.contains(id)) CustomRate.release(node);
                else CustomRate.hold(node, key, CustomRate.supply(node));
                node.refresh();
            } else if (!disconnect.contains(id)) {
                final Drawer drawer = graph.getDrawer(id);
                drawer.setResourceKey(key);
                drawer.setLabel("");
            }
        });
        if (disconnect.isEmpty()) return;
        for (Edge edge : new ArrayList<>(graph.getEdges()))
            if (disconnect.contains(edge.sourceNodeId) || disconnect.contains(edge.targetNodeId))
                graph.removeEdge(edge.id);
        for (Drawer drawer : graph.getDrawers())
            for (Drawer.Held held : drawer.held()) if (disconnect.contains(drawer.getId()) || disconnect.contains(
                held.link()
                    .nodeId()))
                drawer.removePort(held.link(), held.input());
    }

    // A custom rate can be wired through a buffer. All holders on a wire must agree
    // before any one of them changes. Null is undecided, an empty key is a conflict.
    private static final class Group {

        private Group parent = this;
        private String key;

        Group root() {
            Group g = this;
            while (g != g.parent) {
                g.parent = g.parent.parent;
                g = g.parent;
            }
            return g;
        }

        void join(Group other) {
            final Group a = root(), b = other.root();
            if (a == b) return;
            b.parent = a;
            if (b.key != null) a.add(b.key);
        }

        void add(Node node, boolean input, int index) {
            final var ports = node == null ? null : input ? node.inputs : node.outputs;
            add(
                ports != null && index >= 0 && index < ports.size() ? ports.get(index)
                    .key() : "");
        }

        void add(String aspect) {
            final Group g = root();
            if (!aspect.startsWith("aspect:") || g.key != null && !g.key.equals(aspect)) g.key = "";
            else g.key = aspect;
        }
    }
}

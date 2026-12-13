package com.gtnhplanner.data.flowchart;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.gtnhplanner.data.properties.AspectItems;
import com.gtnhplanner.power.CustomRate;

/** Older drawers and custom rates saved ARI's bare item id. Only their surviving links can identify the aspect. */
final class LegacyAspects {

    private static final String ITEM = "item:aspectrecipeindex:aspect:";

    private LegacyAspects() {}

    static void restore(Graph graph) {
        final Map<UUID, Group> old = new HashMap<>();
        for (Node node : graph.getNodes()) {
            if (CustomRate.is(node)) collect(old, node.id, node.powerSettings.getOrDefault(CustomRate.RESOURCE, ""));
        }
        for (Drawer drawer : graph.getDrawers()) collect(old, drawer.getId(), drawer.getResourceKey());
        if (!old.isEmpty()) migrate(graph, old);
        // Old links can be inconsistent even when each saved index still exists.
        for (Edge edge : new ArrayList<>(graph.getEdges())) {
            if (!compatible(graph, edge)) graph.removeEdge(edge.id);
        }
        for (Drawer drawer : graph.getDrawers()) {
            for (Drawer.Held held : drawer.held()) {
                final Drawer.Link link = held.link();
                if (mismatch(
                    drawer.getResourceKey(),
                    key(graph.nodes.get(link.nodeId()), held.input(), link.portIndex())))
                    drawer.removePort(link, held.input());
            }
        }
    }

    static boolean compatible(Graph graph, Edge edge) {
        return !mismatch(
            key(graph.nodes.get(edge.sourceNodeId), false, edge.sourceOutputIndex),
            key(graph.nodes.get(edge.targetNodeId), true, edge.targetInputIndex));
    }

    private static boolean mismatch(String from, String to) {
        return (from.startsWith("aspect:") || to.startsWith("aspect:")) && !from.equals(to);
    }

    private static String key(Node node, boolean input, int index) {
        // The optional display mod can be absent. A saved custom rate still identifies its only port.
        if (node != null && index == 0 && CustomRate.is(node) && input != CustomRate.supply(node)) {
            final String held = CustomRate.resource(node);
            if (held != null && held.startsWith("aspect:")) return held;
        }
        final var ports = node == null ? null : input ? node.inputs : node.outputs;
        if (ports == null || index < 0 || index >= ports.size()) return "";
        final Object v = ports.get(index)
            .getValue();
        return v instanceof net.minecraft.item.ItemStack stack ? java.util.Objects.toString(AspectItems.key(stack), "")
            : "";
    }

    private static void migrate(Graph graph, Map<UUID, Group> old) {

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
            final Group source = group.root();
            // A tagged pre-channel line with no recipe to narrow it down used plain ARI essentia.
            final String key = source.key == null && source.tag != null ? AspectItems.Channel.ESSENTIA.key(source.tag)
                : source.key;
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

    private static void collect(Map<UUID, Group> old, UUID id, String key) {
        if (key.startsWith(ITEM) || AspectItems.legacy(key)) {
            final Group g = new Group();
            if (AspectItems.legacy(key)) g.tag = AspectItems.tag(key);
            old.put(id, g);
        }
    }

    // A custom rate can be wired through a buffer. All holders on a wire must agree
    // before any one of them changes. Null is undecided, an empty key is a conflict.
    private static final class Group {

        private Group parent = this;
        private String key, tag;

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
            if (a.tag == null) a.tag = b.tag;
            if (b.tag != null && !b.tag.equals(a.tag)
                || a.key != null && !a.key.isEmpty() && a.tag != null && !a.tag.equals(AspectItems.tag(a.key)))
                a.key = "";
            if (b.key != null) a.add(b.key);
        }

        void add(Node node, boolean input, int index) {
            add(LegacyAspects.key(node, input, index));
        }

        void add(String aspect) {
            final Group g = root();
            if (!aspect.startsWith("aspect:") || g.tag != null && !g.tag.equals(AspectItems.tag(aspect))
                || g.key != null && !g.key.equals(aspect)) g.key = "";
            else g.key = aspect;
        }
    }
}

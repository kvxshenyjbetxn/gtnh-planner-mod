package com.gtnhplanner.data.flowchart;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import net.minecraft.item.Item;

import com.gtnhplanner.nei.RecipeRefs;

/** GuideNH's Mermaid element, with one optional NEI canvas per recipe and the public plan code. */
public final class GuidePage {

    private final Graph graph;
    private final StringBuilder out = new StringBuilder();
    private final Set<UUID> drawn = new HashSet<>();

    GuidePage(Graph graph) {
        this.graph = graph;
    }

    public static String markdown(Graph graph) {
        final StringBuilder page = new StringBuilder("<Mermaid>\n---\nlayout: elk\ncopyValue: ")
            .append(Serializer.encodeShared(graph))
            .append("\n---\n")
            .append(Serializer.toMermaid(graph));
        for (Node n : graph.getNodes()) {
            if (n.recipeId == null) continue;
            try {
                page.append(embed(n));
            } catch (RuntimeException | LinkageError unavailable) {
                // The diagram and copyable plan remain usable without this optional handler.
            }
        }
        return page.append("</Mermaid>\n")
            .toString();
    }

    String diagram() {
        out.append("flowchart LR\n");
        members(null);
        for (Edge e : graph.getEdges()) {
            final Node from = graph.nodes.get(e.sourceNodeId);
            if (from != null && graph.nodes.containsKey(e.targetNodeId))
                arrow(from.id, e.targetNodeId, resource(from.outputs, e.sourceOutputIndex, "Connection"));
        }
        for (Drawer d : graph.getDrawers()) for (Drawer.Held end : d.held()) {
            final Node n = graph.nodes.get(
                end.link()
                    .nodeId());
            if (n == null) continue;
            final String name = resource(
                end.input() ? n.inputs : n.outputs,
                end.link()
                    .portIndex(),
                d.getResourceKey());
            if (end.input()) arrow(d.getId(), n.id, name);
            else arrow(n.id, d.getId(), name);
        }
        return out.toString();
    }

    private void members(UUID parent) {
        for (BoardGroup g : graph.boardGroups.values()) if (Objects.equals(g.getParent(), parent)) {
            group(g.getId(), g.getName());
            members(g.getId());
            out.append("end\n");
        }
        for (Group g : graph.getGroups()) if (g instanceof MachineGroup m && m.isShared()) {
            final Node host = graph.nodes.get(
                m.getSections()
                    .getFirst());
            if (host == null || !Objects.equals(host.group, parent)) continue;
            group(g.getId(), g.getHeader() + (m.getMachineCapacity() > 0 ? " × " + m.getMachineCapacity() : ""));
            for (UUID section : m.getSections()) {
                final Node n = graph.nodes.get(section);
                if (n != null) card(n);
            }
            out.append("end\n");
        }
        for (Node n : graph.getNodes()) if (Objects.equals(n.group, parent)) card(n);
        for (Note n : graph.getNotes())
            if (Objects.equals(n.getGroup(), parent)) box(n.getId(), String.join("\n", n.getText()));
        for (Drawer d : graph.getDrawers()) if (Objects.equals(d.getGroup(), parent)) {
            final String label = d.getLabel() == null || d.getLabel()
                .isBlank() ? d.getResourceKey() : d.getLabel();
            box(
                d.getId(),
                d.getKind() + " " + label + (d.getRate() > 0 ? "\n" + d.getRule() + " " + d.getRate() + "/s" : ""));
        }
    }

    private void card(Node n) {
        if (!drawn.add(n.id)) return;
        String title = n.machineName;
        if (title != null && title.startsWith("item:")) title = com.gtnhplanner.ui.Resources.name(title);
        if (n.isMachineCountFixed()) title += " · " + PinRule.of(n).label + " " + n.machineConfig.getMachineCount();
        if (!n.outputs.isEmpty()) title += "\n" + n.outputs.getFirst()
            .getDisplayName();
        box(n.id, title);
    }

    private static String resource(List<Port<?>> ports, int index, String fallback) {
        return index >= 0 && index < ports.size() ? ports.get(index)
            .getDisplayName() : fallback;
    }

    private void group(UUID key, String title) {
        out.append("subgraph ");
        box(key, title);
    }

    private void box(UUID key, String title) {
        out.append(id(key))
            .append("[\"")
            .append(label(title))
            .append("\"]\n");
    }

    private void arrow(UUID from, UUID to, String resource) {
        out.append(id(from))
            .append(" -->|")
            .append(label(resource))
            .append("| ")
            .append(id(to))
            .append('\n');
    }

    static String id(UUID key) {
        return "n" + key.toString()
            .replace("-", "");
    }

    // Operators and comments are special even inside quoted GuideNH labels.
    private static String label(String text) {
        if (text == null || text.isBlank()) return "?";
        return text.replaceAll("§[0-9a-fk-orA-FK-OR]", "")
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace('"', '’')
            .replace('`', '’')
            .replace('|', '/')
            .replace('[', '(')
            .replace(']', ')')
            .replace('{', '(')
            .replace('}', ')')
            .replaceAll("%%|--|==|~~|::|-\\.", " ")
            .replaceAll("\\R", "<br/>");
    }

    private static String embed(Node n) {
        final var ref = RecipeRefs.of(n.recipeId);
        final var stack = n.recipeId.getResult();
        if (ref == null || ref.recipeIndex < 0 || stack == null || stack.getItem() == null) return "";
        String key = Item.itemRegistry.getNameForObject(stack.getItem());
        if (key == null) return "";
        if (stack.getItemDamage() != 0 || stack.hasTagCompound()) key += ":" + stack.getItemDamage();
        if (stack.hasTagCompound()) key += ":" + stack.getTagCompound();
        String handler = ref.handler.getOverlayIdentifier();
        if (handler == null || handler.isBlank()) handler = ref.handler.getHandlerId();
        final boolean named = handler == null || handler.isBlank();
        if (named) handler = ref.handler.getRecipeName();
        if (handler == null || handler.isBlank()) return "";
        return "\n<NodeContent id=\"" + id(n.id)
            + "\">\n\n<RecipeFor id=\""
            + attribute(key)
            + "\" "
            + (named ? "handlerName" : "handlerId")
            + "=\""
            + attribute(handler)
            + "\" recipeIndex=\""
            + ref.recipeIndex
            + "\" fallbackText=\"Recipe unavailable\" />\n</NodeContent>\n";
    }

    private static String attribute(String s) {
        return s.replace("&", "&amp;")
            .replace("\"", "&quot;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\r", "&#13;")
            .replace("\n", "&#10;");
    }
}

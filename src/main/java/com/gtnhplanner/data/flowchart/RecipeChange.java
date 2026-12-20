package com.gtnhplanner.data.flowchart;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** An NEI selection staged on a detached card. Nothing on the board changes until apply. */
public final class RecipeChange {

    private final Graph graph;
    private final long version;
    private final Node before, after;
    private final PortLayout.Remap move;
    private final List<String> losses = new ArrayList<>();

    public RecipeChange(Graph graph, Node before, Node after) {
        this.graph = graph;
        this.version = graph.version();
        this.before = before;
        this.after = after;
        after.id = before.id;
        after.x = before.x;
        after.y = before.y;
        after.group = before.group;
        after.keepWiredRates = before.keepWiredRates;
        after.worldLinks.addAll(before.worldLinks);
        after.elsewhere.putAll(before.elsewhere);
        final boolean same = Objects.equals(before.machineConfig.profileId, after.machineConfig.profileId)
            && Objects.equals(before.machineName, after.machineName);
        if (!same) losses.add(before.machineName + " → " + after.machineName);
        before.machineConfig.settings.forEach((key, value) -> {
            if ("machines".equals(key)) return;
            if (same && !"recipe_heat".equals(key) && !"duration_ticks".equals(key))
                after.machineConfig.settings.put(key, value);
            else if (!Objects.equals(value, after.machineConfig.settings.get(key))) losses.add(key + " = " + value);
        });
        after.machineConfig.setMachineCount(before.machineConfig.getMachineCount());
        PinRule.set(after, PinRule.of(before));
        if (after.recipeId != null) after.refresh();
        final int[] inputs = match(before.inputs, after.inputs);
        // Prefer a direct match, then set an unused alternative to the actual item the old card consumed.
        final boolean[] taken = new boolean[after.inputs.size()];
        for (int at : inputs) if (at >= 0) taken[at] = true;
        for (int i = 0; i < inputs.length; i++) {
            if (inputs[i] >= 0) continue;
            final Port<?> old = before.inputs.get(i);
            for (int j = 0; j < taken.length; j++) {
                if (taken[j]) continue;
                final Port<?> next = after.inputs.get(j);
                final Object choice = next.alternative(old.key());
                if (choice == null || !PortLayout.key(old, old.getValue())
                    .equals(PortLayout.key(next, choice))) continue;
                if (!after.pickInput(j, old.key())) continue;
                inputs[i] = j;
                taken[j] = true;
                break;
            }
            if (inputs[i] < 0 && before.inputPicks.containsKey(i)) losses.add("Ingredient " + old.getDisplayName());
        }
        after.applyPicks();
        // A picked ingredient can change the containers returned by the recipe.
        move = new PortLayout.Remap(inputs, match(before.outputs, after.outputs));
        carry(before.targetInputRates, after.targetInputRates, true, "Rate");
        carry(before.targetOutputRates, after.targetOutputRates, false, "Rate");
        carry(before.inputChances, after.inputChances, true, "Chance");
        carry(before.outputChances, after.outputChances, false, "Chance");
        carry(before.machineConfig.inputConsumption, after.machineConfig.inputConsumption, true, "Multiplier");
        carry(before.machineConfig.outputProductivity, after.machineConfig.outputProductivity, false, "Multiplier");
        after.applyChances();
        for (Edge edge : graph.getEdges()) {
            if (before.id.equals(edge.sourceNodeId))
                check(false, edge.sourceOutputIndex, "Wire to " + name(graph.nodes.get(edge.targetNodeId)));
            if (before.id.equals(edge.targetNodeId))
                check(true, edge.targetInputIndex, "Wire from " + name(graph.nodes.get(edge.sourceNodeId)));
        }
        for (Drawer drawer : graph.getDrawers()) for (Drawer.Held held : drawer.held()) {
            if (before.id.equals(
                held.link()
                    .nodeId()))
                check(
                    held.input(),
                    held.link()
                        .portIndex(),
                    "Drawer " + (drawer.getLabel() == null || drawer.getLabel()
                        .isBlank() ? drawer.getResourceKey() : drawer.getLabel()));
        }
    }

    private static String name(Node n) {
        return n == null ? "?" : n.machineName + " (" + n.x + ", " + n.y + ")";
    }

    private void check(boolean input, int i, String what) {
        if (move.index(input, i) >= 0) return;
        final List<Port<?>> ports = input ? before.inputs : before.outputs;
        losses.add(
            (input ? "In " : "Out ") + (i + 1)
                + " "
                + (i >= 0 && i < ports.size() ? ports.get(i)
                    .getDisplayName() : "?")
                + " — "
                + what);
    }

    private <T> void carry(Map<Integer, T> was, Map<Integer, T> now, boolean input, String label) {
        was.forEach((index, value) -> {
            final int at = move.index(input, index);
            if (at >= 0) now.put(at, value);
            else check(input, index, label + " " + value);
        });
    }

    /** The nth occurrence maps to the nth occurrence on the same side. Never reuse a new endpoint. */
    private static int[] match(List<Port<?>> was, List<Port<?>> now) {
        final int[] to = new int[was.size()];
        Arrays.fill(to, -1);
        final boolean[] taken = new boolean[now.size()];
        for (int i = 0; i < was.size(); i++) {
            final String key = PortLayout.key(
                was.get(i),
                was.get(i)
                    .getValue());
            for (int j = 0; j < now.size(); j++) {
                if (taken[j] || key.isEmpty()
                    || !key.equals(
                        PortLayout.key(
                            now.get(j),
                            now.get(j)
                                .getValue())))
                    continue;
                to[i] = j;
                taken[j] = true;
                break;
            }
        }
        return to;
    }

    public List<String> losses() {
        return List.copyOf(losses);
    }

    public boolean current(Graph active) {
        return graph == active && version == graph.version() && graph.nodes.get(before.id) == before;
    }

    public void apply() {
        if (!current(graph)) throw new IllegalStateException("The original recipe changed");
        graph.addNode(after);
        for (Edge e : new ArrayList<>(graph.getEdges())) {
            if (before.id.equals(e.sourceNodeId)) e.sourceOutputIndex = move.index(false, e.sourceOutputIndex);
            if (before.id.equals(e.targetNodeId)) e.targetInputIndex = move.index(true, e.targetInputIndex);
            if (e.sourceOutputIndex < 0 || e.targetInputIndex < 0) graph.removeEdge(e.id);
        }
        final var layouts = Map.of(before.id, move);
        for (Drawer d : graph.getDrawers()) d.remapPorts(layouts);
    }
}

package com.gtnhplanner.data.flowchart;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.gtnhplanner.data.properties.AspectItems;

/** The original recipe resources behind saved port indexes, before individual ingredient picks. */
public record PortLayout(List<String> inputs, List<String> outputs) {

    public static PortLayout aggregated(final List<Port<?>> inputs, final List<Port<?>> outputs) {
        Node.deduplicate(inputs, false);
        Node.deduplicate(outputs, true);
        return new PortLayout(keys(inputs), keys(outputs));
    }

    static PortLayout of(final Node node) {
        return new PortLayout(keys(node.inputs), keys(node.outputs));
    }

    void followOutputs(final Graph graph, final Node node) {
        final List<String> now = keys(node.outputs);
        if (outputs.equals(now)) return;
        final int[] unchanged = new int[node.inputs.size()];
        for (int i = 0; i < unchanged.length; i++) unchanged[i] = i;
        final Remap move = new Remap(unchanged, indexes(outputs, now));
        move.move(node.targetOutputRates, false);
        move.move(node.outputChances, false);
        move.move(node.machineConfig.outputProductivity, false);
        for (final Edge edge : new ArrayList<>(graph.getEdges())) {
            if (!node.id.equals(edge.sourceNodeId)) continue;
            final int at = move.index(false, edge.sourceOutputIndex);
            if (at < 0) graph.removeEdge(edge.id);
            else edge.sourceOutputIndex = at;
        }
        final Map<UUID, Remap> layouts = Map.of(node.id, move);
        for (final Drawer drawer : graph.getDrawers()) drawer.remapPorts(layouts);
        graph.touch();
    }

    static String key(final Port<?> p) {
        return key(p, p.own());
    }

    static String key(Port<?> p, Object value) {
        final String key = p.keyOf(value);
        if (key.startsWith("aspect:") || key.startsWith(com.gtnhplanner.data.properties.ReagentItems.PREFIX))
            return key;
        if (value instanceof net.minecraft.item.ItemStack s && s.hasTagCompound()) return key + s.getTagCompound();
        if (value instanceof net.minecraftforge.fluids.FluidStack s && s.tag != null) return key + s.tag;
        return key;
    }

    private static List<String> keys(final List<Port<?>> ports) {
        final List<String> keys = new ArrayList<>();
        for (final Port<?> p : ports) keys.add(key(p));
        return keys;
    }

    static PortLayout read(final JsonObject obj) {
        return new PortLayout(readKeys(obj.getAsJsonArray("inputs")), readKeys(obj.getAsJsonArray("outputs")));
    }

    private static List<String> readKeys(final JsonArray ports) {
        final List<String> keys = new ArrayList<>();
        for (final JsonElement port : ports) {
            final JsonElement key = port.getAsJsonObject()
                .get("key");
            keys.add(key == null ? null : key.getAsString());
        }
        return keys;
    }

    /** Restore the saved ingredient even if it was the default on the original rotating NEI page. */
    void restorePicks(final Node n) {
        final Remap move = to(n);
        move.move(n.inputPicks, true);
        if (n.rotatingInputs()) for (int i = 0; i < inputs.size(); i++) {
            final int at = move.index(true, i);
            if (at < 0 || n.inputPicks.containsKey(at)) continue;
            final Port<?> port = n.inputs.get(at);
            final String old = inputs.get(i);
            if (key(port).equals(old)) continue;
            for (final Object alt : port.getAlternatives()) {
                if (key(port, alt).equals(old)) {
                    n.inputPicks.put(at, port.keyOf(alt));
                    break;
                }
            }
        }
        n.applyPicks();
    }

    Remap to(final Node n) {
        final List<String> now = keys(n.inputs);
        final int[] moved = indexes(inputs, now);
        // Exact matches take priority. Only accept a unique alternative in both directions.
        if (n.rotatingInputs()) {
            final Map<String, Integer> alternatives = new HashMap<>();
            for (int j = 0; j < now.size(); j++) {
                if (inputs.contains(now.get(j))) continue;
                final Port<?> port = n.inputs.get(j);
                for (final Object alt : port.getAlternatives()) alternatives.merge(key(port, alt), j, (a, b) -> -1);
            }
            final int[] matches = new int[now.size()];
            for (int i = 0; i < moved.length; i++) {
                if (moved[i] < 0) moved[i] = alternatives.getOrDefault(inputs.get(i), -1);
                if (moved[i] >= 0) matches[moved[i]]++;
            }
            for (int i = 0; i < moved.length; i++) if (moved[i] >= 0 && matches[moved[i]] > 1) moved[i] = -1;
        }
        // Older keyed saves kept the first token's NBT even for a combined cost. Its tag
        // identifies the old input only if the recipe still has just one aspect.
        int single = -1;
        for (int i = 0; i < now.size(); i++) {
            if (!now.get(i)
                .startsWith("aspect:")) continue;
            if (single >= 0) {
                single = -1;
                break;
            }
            single = i;
        }
        if (single >= 0 && !inputs.contains(now.get(single))
            && n.inputs.get(single)
                .own() instanceof net.minecraft.item.ItemStack stack) {
            final String old = AspectItems.legacyItemKey(stack);
            final int at = inputs.indexOf(old);
            if (at >= 0 && at == inputs.lastIndexOf(old)) moved[at] = single;
        }
        return new Remap(moved, indexes(outputs, keys(n.outputs)));
    }

    private static int[] indexes(final List<String> old, final List<String> now) {
        final int[] moved = new int[old.size()];
        for (int i = 0; i < old.size(); i++) {
            final String key = old.get(i);
            // Preview 4 keyed each aspect but did not yet distinguish delivery channels.
            if (AspectItems.legacy(key)) {
                moved[i] = -1;
                for (int j = 0; j < now.size(); j++) {
                    if (!now.get(j)
                        .startsWith("aspect:")
                        || !AspectItems.tag(key)
                            .equals(AspectItems.tag(now.get(j))))
                        continue;
                    if (moved[i] >= 0) {
                        moved[i] = -1;
                        break;
                    }
                    moved[i] = j;
                }
                continue;
            }
            final int at = now.indexOf(key);
            moved[i] = key != null && at == now.lastIndexOf(key) ? at : -1;
        }
        return moved;
    }

    record Remap(int[] inputs, int[] outputs) {

        int index(final boolean input, final int old) {
            final int[] side = input ? inputs : outputs;
            return old >= 0 && old < side.length ? side[old] : -1;
        }

        <V> void move(final Map<Integer, V> values, final boolean input) {
            final Map<Integer, V> old = new HashMap<>(values);
            values.clear();
            old.forEach((i, value) -> {
                final int at = index(input, i);
                if (at >= 0) values.put(at, value);
            });
        }
    }

    static int index(final Map<UUID, Remap> layouts, final UUID node, final boolean input, final int old) {
        final Remap map = layouts.get(node);
        return map == null ? old : map.index(input, old);
    }
}

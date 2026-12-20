package com.gtnhplanner.importer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import net.minecraft.nbt.NBTTagCompound;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.gtnhplanner.data.SettingDef;
import com.gtnhplanner.data.flowchart.BoardGroup;
import com.gtnhplanner.data.flowchart.Edge;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Groups;
import com.gtnhplanner.data.flowchart.MachineGroup;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Note;
import com.gtnhplanner.data.flowchart.PinRule;
import com.gtnhplanner.data.flowchart.Serializer;
import com.gtnhplanner.nei.RecipeRefs;
import com.gtnhplanner.ui.card.CardDefaults;
import com.gtnhplanner.ui.card.CardModel;
import com.gtnhplanner.ui.gt.GtMachines;

import codechicken.nei.recipe.Recipe;
import codechicken.nei.recipe.StackInfo;
import codechicken.nei.util.NBTJson;

/** Stages PlanNH v0–2 graphs, whether copied individually or in a library. Never edits the open plan. */
public final class PlanNhImport {

    public record Batch(List<Graph> graphs, ImportReport report) {}

    private final Function<JsonObject, Node> recipes;
    private final ImportReport report = new ImportReport();
    private final List<Graph> graphs = new ArrayList<>();
    private final Map<UUID, String> labels = new HashMap<>();
    private Graph graph;

    PlanNhImport(Function<JsonObject, Node> recipes) {
        this.recipes = recipes;
    }

    private static Node recipe(JsonObject raw) {
        final var id = Recipe.RecipeId.of(raw);
        final var ref = RecipeRefs.of(id);
        if (ref == null) {
            final Node missing = new Node(UUID.randomUUID(), 0, 0);
            missing.recipeId = id;
            return missing;
        }
        final Node node = new Node(ref.handler, ref.recipeIndex, 0, 0);
        node.recipeId = id;
        CardDefaults.apply(node);
        return node;
    }

    /** Null leaves native saves and website plans to their own readers. */
    public static Batch read(String text, boolean allowLibrary) {
        final String code = text.trim();
        if (!code.startsWith("{") && !code.startsWith("H4sI")) return null;
        final JsonObject root;
        try {
            root = code.startsWith("{") ? Serializer.GSON.fromJson(code, JsonObject.class)
                : Serializer.decodeTree(code);
        } catch (RuntimeException ex) {
            return null;
        }
        return new PlanNhImport(PlanNhImport::recipe).convert(root, allowLibrary);
    }

    Batch convert(JsonObject root, boolean allowLibrary) {
        if (root == null) return null;
        if (root.has("graphs")) {
            if (!allowLibrary) return null;
            boolean identified = root.has("schemaVersion");
            if (identified) version(root);
            int index = 0;
            for (JsonElement slot : root.getAsJsonArray("graphs")) {
                String name = "Slot " + (++index);
                try {
                    final JsonObject envelope = slot.isJsonObject() ? slot.getAsJsonObject() : null;
                    final boolean wrapped = envelope != null && envelope.has("data");
                    if (wrapped && envelope.has("name")) name = envelope.get("name")
                        .getAsString();
                    final JsonElement value = wrapped ? envelope.get("data") : slot;
                    final JsonObject body = value.isJsonObject() ? value.getAsJsonObject()
                        : Serializer.decodeTree(value.getAsString());
                    if (!looksLike(body) && !identified) continue;
                    identified = true;
                    readGraph(body, wrapped && envelope.has("name") ? name : null);
                } catch (RuntimeException | LinkageError failure) {
                    report.add(ImportReport.Kind.DROPPED, name, "Unreadable PlanNH slot");
                }
            }
            if (!identified) return null;
        } else {
            if (!looksLike(root)) return null;
            readGraph(root, null);
        }
        if (graphs.isEmpty()) throw new FfImportException("No readable PlanNH plans");
        int cards = 0, wires = 0, notes = 0;
        for (Graph g : graphs) {
            cards += g.nodes.size();
            wires += g.edges.size();
            notes += g.notes.size();
        }
        report.setCounts(cards, wires, 0, notes);
        return new Batch(List.copyOf(graphs), report);
    }

    private static boolean looksLike(JsonObject body) {
        if (body == null || !body.has("nodes") || !body.has("edges") || !body.has("groups")) return false;
        for (JsonElement elem : body.getAsJsonArray("nodes")) {
            final JsonObject node = elem.getAsJsonObject();
            if (node.has("machine")) return false;
            if (node.has("machineName") || node.has("machineConfig")) return true;
        }
        return body.has("schemaVersion") || body.has("snapToGrid")
            || body.has("showCoveredArrows")
            || body.getAsJsonArray("groups")
                .size() > 0 && body.getAsJsonArray("groups")
                    .get(0)
                    .getAsJsonObject()
                    .has("children");
    }

    private static void version(JsonObject root) {
        if (!root.has("schemaVersion")) return;
        final JsonElement v = root.get("schemaVersion");
        if (!(v.isJsonPrimitive() && v.getAsJsonPrimitive()
            .isNumber() && v.getAsDouble() == v.getAsInt() && v.getAsInt() >= 0 && v.getAsInt() <= 2))
            throw new FfImportException("Unsupported PlanNH version " + v);
    }

    private void readGraph(JsonObject body, String name) {
        version(body);
        graph = new Graph(
            name == null ? body.get("name")
                .getAsString() : name);
        labels.clear();
        if (body.has("zoom")) graph.setZoom(
            body.get("zoom")
                .getAsFloat());
        if (body.has("panX")) graph.setPanX(
            body.get("panX")
                .getAsFloat());
        if (body.has("panY")) graph.setPanY(
            body.get("panY")
                .getAsFloat());
        for (String kind : List.of("nodes", "notes", "groups")) {
            for (JsonElement elem : body.getAsJsonArray(kind)) member(elem.getAsJsonObject(), null, kind);
        }
        for (JsonElement elem : body.getAsJsonArray("edges")) wire(elem.getAsJsonObject());
        if (body.has("drawers")) for (JsonElement e : body.getAsJsonArray("drawers")) {
            final JsonObject drawer = e.getAsJsonObject();
            lost(word(drawer, "label", word(drawer, "name", "Drawer")), "Unsupported drawer " + drawer);
        }
        Groups.sanitize(graph);
        graphs.add(graph);
    }

    private void member(JsonObject raw, UUID parent, String kind) {
        final UUID id = UUID.fromString(
            raw.get("id")
                .getAsString());
        // PlanNH's GroupAreaWidget starts below the header. Board positions here are absolute.
        final BoardGroup frame = parent == null ? null : graph.boardGroups.get(parent);
        final int x = raw.get("x")
            .getAsInt() + (frame == null ? 0 : frame.getX());
        final int y = raw.get("y")
            .getAsInt() + (frame == null ? 0 : frame.getY() + BoardGroup.STRIP);
        final String title = word(raw, "header", "");
        if (labels.put(id, title) != null) throw new FfImportException("Repeated PlanNH card id");
        if (kind.equals("nodes") || kind.equals("node")) {
            final String machine = raw.get("machineName")
                .getAsString();
            final String label = (title.isBlank() ? machine : title + " (" + machine + ")") + " at " + x + ", " + y;
            labels.put(id, label);
            final JsonObject recipe = raw.getAsJsonObject("recipeId");
            if (recipe == null) throw new FfImportException("Missing PlanNH recipe on " + label);
            final Node node = recipes.apply(recipe);
            node.id = id;
            node.group = parent;
            node.x = x;
            node.y = y;
            if (node.machineName == null || node.machineName.isBlank()) node.machineName = machine;
            if (node.inputs.isEmpty() && node.outputs.isEmpty())
                lost(label, "Recipe unavailable " + word(recipe, "handlerName", machine));
            configure(node, raw, label);
            graph.addNode(node);
        } else if (kind.equals("notes") || kind.equals("note")) {
            final Note note = new Note(id);
            note.setX(x);
            note.setY(y);
            note.setGroup(parent);
            note.setHeader(title);
            if (raw.has("text")) for (JsonElement line : raw.getAsJsonArray("text")) note.getText()
                .add(line.getAsString());
            graph.notes.put(id, note);
        } else if (kind.equals("groups") || kind.equals("group") || kind.equals("machine_group")) {
            final BoardGroup group = new BoardGroup(id);
            group.setParent(parent);
            group.setName(title);
            group.setX(x);
            group.setY(y);
            if (raw.has("width")) group.setWidth(
                Math.max(
                    BoardGroup.MIN_W,
                    raw.get("width")
                        .getAsInt()));
            if (raw.has("height")) group.setHeight(
                Math.max(
                    BoardGroup.MIN_H,
                    raw.get("height")
                        .getAsInt()));
            graph.boardGroups.put(id, group);
            final MachineGroup pool = new MachineGroup();
            for (var child : object(raw, "children").entrySet()) {
                final JsonObject entry = child.getValue()
                    .getAsJsonObject();
                member(
                    entry,
                    id,
                    entry.get("type")
                        .getAsString());
                if ("node".equals(word(entry, "type", ""))) pool.addSection(
                    UUID.fromString(
                        entry.get("id")
                            .getAsString()));
            }
            if ("machine_group".equals(word(raw, "type", ""))) {
                pool.setHeader(title);
                if (raw.has("machineCapacity")) pool.setMachineCapacity(
                    raw.get("machineCapacity")
                        .getAsInt());
                if (pool.isShared()) graph.groups.put(pool.getId(), pool);
                else lost(title, "Machine pool capacity " + pool.getMachineCapacity());
            }
        } else lost(title, "Unknown member " + kind);
    }

    private void configure(Node node, JsonObject raw, String label) {
        final JsonObject cfg = object(raw, "machineConfig");
        final String profile = word(cfg, "profileId", "");
        final JsonObject profiles = object(cfg, "profileConfigs");
        final JsonObject edits = cfg.has("profileConfigs") ? object(profiles, profile) : cfg;
        for (var other : profiles.entrySet()) if (!profile.equals(other.getKey()) && !other.getValue()
            .toString()
            .equals("{}")) lost(label, "Inactive profile " + other.getKey() + " " + other.getValue());
        if (!profile.isEmpty() && !profile.equals(node.machineConfig.profileId))
            lost(label, "Profile " + profile + " replaced by " + node.machineConfig.profileId);
        for (var setting : object(edits, "settings").entrySet()) {
            final String key = setting.getKey();
            final JsonElement value = setting.getValue();
            final SettingDef<?> def = node.machineConfig.getProfile()
                .settings()
                .stream()
                .filter(d -> d.key.equals(key))
                .findFirst()
                .orElse(null);
            if (def == null || !valid(def, value)) lost(label, key + " = " + value);
            else node.machineConfig.settings.put(
                key,
                value.getAsJsonPrimitive()
                    .isNumber() ? value.getAsInt()
                        : value.getAsJsonPrimitive()
                            .isBoolean() ? value.getAsBoolean() : value.getAsString());
        }
        if (CardModel.GT_PROFILE.equals(node.machineConfig.profileId)) chooseMachine(node, label);
        for (var choice : object(raw, "inputConfigurations").entrySet()) {
            try {
                final int index = Integer.parseInt(choice.getKey());
                final String key = CardDefaults
                    .itemKey(StackInfo.loadFromNBT((NBTTagCompound) NBTJson.toNbt(choice.getValue())));
                if (node.inputs.get(index)
                    .alternative(key) != null) {
                    node.inputPicks.put(index, key);
                    continue;
                }
            } catch (RuntimeException | LinkageError ignored) {}
            lost(label, "Ingredient " + choice);
        }
        node.applyPicks();
        Node.afterRefresh.accept(node);
        values(edits, "inputChance", node.inputChances, node.inputs.size(), label);
        values(edits, "outputChance", node.outputChances, node.outputs.size(), label);
        node.applyChances();
        final String target = word(cfg, "targetKind", "NONE");
        if ("FIXED_COPIES".equals(target)) {
            final int count = object(cfg, "copies").get("copies")
                .getAsInt();
            PinRule.set(node, PinRule.EXACT, (double) count * node.machineConfig.getMachineCount());
        } else if ("TARGET_RATE".equals(target)) {
            final JsonObject rates = object(cfg, "rates");
            values(rates.has("rates") ? rates : cfg, "rates", node.targetOutputRates, node.outputs.size(), label);
        } else if (!"NONE".equals(target)) lost(label, "Target " + target);
    }

    /** PlanNH saves the tab title, not an item key. Match its hatch settings to an actual NEI catalyst. */
    private void chooseMachine(Node node, String label) {
        final boolean multi = node.machineConfig.getBoolean("gt_multiblock");
        final String voltage = node.machineConfig.getString("voltage");
        for (var machine : CardModel.catalystsOf(node)) {
            final var kind = GtMachines.of(machine);
            if (kind == null || kind.steam() || multi != kind.multiblock()) continue;
            if (multi || kind.tier() >= 0 && kind.tier() < CardDefaults.TIERS.length
                && CardDefaults.TIERS[kind.tier()].equals(voltage)) {
                node.machineName = CardDefaults.itemKey(machine);
                return;
            }
        }
        lost(
            label,
            "No matching " + voltage + (multi ? " multiblock" : " single block") + ", using " + node.machineName);
    }

    private static boolean valid(SettingDef<?> def, JsonElement value) {
        if (!value.isJsonPrimitive()) return false;
        final var v = value.getAsJsonPrimitive();
        if (def.type == Integer.class) return v.isNumber() && v.getAsInt() == v.getAsDouble()
            && v.getAsInt() >= def.minInt
            && v.getAsInt() <= def.maxInt;
        if (def.type == Boolean.class) return v.isBoolean();
        return v.isString() && def.options != null && def.options.contains(v.getAsString());
    }

    private void values(JsonObject source, String key, Map<Integer, Double> into, int size, String label) {
        for (var entry : object(source, key).entrySet()) {
            final int index = Integer.parseInt(entry.getKey());
            final double value = entry.getValue()
                .getAsDouble();
            if (index >= 0 && index < size
                && Double.isFinite(value)
                && ("rates".equals(key) ? value > 0 : value >= 0 && value <= 10000)) into.put(index, value);
            else lost(label, key + " " + entry);
        }
    }

    private void wire(JsonObject e) {
        final UUID from = UUID.fromString(
            e.get("sourceNodeId")
                .getAsString()),
            to = UUID.fromString(
                e.get("targetNodeId")
                    .getAsString());
        final Node a = graph.nodes.get(from), b = graph.nodes.get(to);
        final int out = port(e.get("sourceOutputIndex")), in = port(e.get("targetInputIndex"));
        if (a == null || b == null
            || out < 0
            || in < 0
            || out >= a.outputs.size()
            || in >= b.inputs.size()
            || e.has("inactive") && e.get("inactive")
                .getAsBoolean()
            || !a.outputs.get(out)
                .canConnect(b.inputs.get(in))) {
            lost(
                labels.getOrDefault(from, from.toString()),
                "Wire " + out + " to " + labels.getOrDefault(to, to.toString()) + " input " + in);
        } else {
            if (a.targetOutputRates.containsKey(out)) a.keepWiredRates = true;
            graph.addEdge(new Edge(UUID.randomUUID(), from, to, out, in));
        }
    }

    private static int port(JsonElement value) {
        return value.isJsonObject() ? value.getAsJsonObject()
            .get("left")
            .getAsInt() : value.getAsInt();
    }

    private void lost(String card, String what) {
        report.add(ImportReport.Kind.DROPPED, graph.getName() + " / " + card, what);
    }

    private static String word(JsonObject obj, String key, String fallback) {
        return obj.has(key) ? obj.get(key)
            .getAsString() : fallback;
    }

    private static JsonObject object(JsonObject obj, String key) {
        return obj.has(key) ? obj.getAsJsonObject(key) : new JsonObject();
    }
}

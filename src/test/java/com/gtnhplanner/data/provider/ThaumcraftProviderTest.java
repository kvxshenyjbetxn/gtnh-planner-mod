package com.gtnhplanner.data.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;
import com.gtnewhorizons.aspectrecipeindex.nei.InfusionRecipeHandler;
import com.gtnewhorizons.aspectrecipeindex.nei.ResearchInfo;
import com.gtnewhorizons.aspectrecipeindex.nei.arcaneworkbench.ShapedArcaneRecipeHandler;
import com.gtnhplanner.api.RecipePropertyAPI;
import com.gtnhplanner.data.flowchart.Drawer;
import com.gtnhplanner.data.flowchart.Edge;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Port;
import com.gtnhplanner.data.flowchart.Serializer;
import com.gtnhplanner.data.flowchart.balancer.Balancer;
import com.gtnhplanner.data.flowchart.balancer.SolveInput;
import com.gtnhplanner.data.properties.AspectFixture;
import com.gtnhplanner.data.properties.AspectItems;
import com.gtnhplanner.harness.ForgeTest;
import com.gtnhplanner.harness.ForgeWorld;
import com.gtnhplanner.harness.GtnhFlowLoader;
import com.gtnhplanner.importer.FfImport;
import com.gtnhplanner.importer.NodeMaker;
import com.gtnhplanner.importer.RecipeIndex;
import com.gtnhplanner.importer.game.GameNodeMaker;
import com.gtnhplanner.library.PlanExport;
import com.gtnhplanner.nei.RecipeRefs;
import com.gtnhplanner.power.CustomRate;
import com.gtnhplanner.ui.Resources;

import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.Recipe;
import codechicken.nei.recipe.RecipeHandlerRef;
import codechicken.nei.recipe.TemplateRecipeHandler;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.aspects.AspectList;
import thaumcraft.api.research.ResearchItem;

class ThaumcraftProviderTest {

    @Test
    void allChannelPairingsAndCompoundAspectsSurviveReload() {
        ForgeTest.run(Channels.class);
    }

    @Test
    void unavailableDisplayItemKeepsSavedCustomEndpoints() {
        ForgeTest.runIsolated(AbsentDisplay.class);
    }

    public static class AbsentDisplay implements Runnable {

        @Override
        public void run() {
            GtnhFlowLoader.ensureDefaultMachineProfile();
            final Graph graph = new Graph("absent");
            final String key = AspectItems.Channel.NETWORK.key("ignis");
            final Node request = Channels.rate(key, CustomRate.REQUEST);
            graph.addNode(request);
            final Drawer source = new Drawer(Drawer.Kind.SOURCE, key);
            source.addLink(new Drawer.Link(request.id, 0));
            graph.addDrawer(source);
            assertTrue(request.inputs.isEmpty());
            final Graph restored = Serializer.decode(Serializer.encode(graph));
            assertEquals(
                1,
                restored.getDrawer(source.getId())
                    .getLinks()
                    .size());
            assertEquals(key, CustomRate.resource(restored.nodes.get(request.id)));
        }
    }

    public static class Channels implements Runnable {

        @Override
        public void run() {
            GtnhFlowLoader.ensureDefaultMachineProfile();
            AspectFixture.register();
            final Graph g = new Graph("channels");
            final ForgeWorld world = new ForgeWorld();
            final GameNodeMaker maker = new GameNodeMaker();
            for (AspectItems.Channel channel : AspectItems.Channel.values()) {
                final String key = channel.key("ignis");
                final var res = world.resource(key);
                assertEquals(key, maker.resourceKey(res.kind(), res.id()));
                final Node out = rate(key, CustomRate.SUPPLY);
                final Node in = rate(key, CustomRate.REQUEST);
                g.addNode(out);
                g.addNode(in);
                g.addEdge(new Edge(UUID.randomUUID(), out.id, in.id, 0, 0));
            }
            final Graph network = new Graph("network");
            final String networkKey = AspectItems.Channel.NETWORK.key("ignis");
            final Node request = rate(networkKey, CustomRate.REQUEST);
            network.addNode(request);
            request.targetInputRates.put(0, 12.0);
            final Drawer supply = new Drawer(Drawer.Kind.SOURCE, networkKey);
            supply.addLink(new Drawer.Link(request.id, 0));
            supply.setTarget(Drawer.Rule.EXACTLY, 12);
            network.addDrawer(supply);
            final var project = PlanExport.project(network, "network", world);
            final var legacy = FfImport.importFromText(
                project.toString()
                    .replace("network_vis:ignis", "ignis")
                    .replace("network_vis%3Aignis", "ignis"),
                r -> RecipeIndex.Lookup.none("unused"),
                maker)
                .graph();
            final Drawer oldSource = legacy.getDrawers()
                .iterator()
                .next();
            assertEquals("aspect:essentia:ignis", oldSource.getResourceKey());
            assertEquals(12, oldSource.getRate());
            assertEquals(
                "aspect:essentia:ignis",
                CustomRate.resource(
                    legacy.nodes.get(
                        oldSource.getLinks()
                            .getFirst()
                            .nodeId())));
            final var restored = FfImport
                .importFromText(project.toString(), r -> RecipeIndex.Lookup.none("unused"), maker)
                .graph();
            assertEquals(1, restored.nodes.size());
            final Drawer drawer = restored.getDrawers()
                .iterator()
                .next();
            assertEquals(networkKey, drawer.getResourceKey());
            assertEquals(12, drawer.getRate());
            assertEquals(
                12.0,
                restored.nodes.get(
                    drawer.getLinks()
                        .getFirst()
                        .nodeId()).targetInputRates.get(0));
            assertEquals(
                networkKey,
                restored.nodes.get(
                    drawer.getLinks()
                        .getFirst()
                        .nodeId()).inputs.getFirst()
                            .key());
            assertTrue(
                PlanExport.resourceLosses(network, world)
                    .isEmpty());
            final Drawer loose = new Drawer(Drawer.Kind.SOURCE, networkKey);
            loose.setTarget(Drawer.Rule.EXACTLY, 7);
            network.addDrawer(loose);
            final String losses = PlanExport.resourceLosses(network, world)
                .toString();
            assertTrue(losses.contains(networkKey) && losses.contains("7.0/s"), losses);
            final Graph old = Serializer.fromJson(
                new com.google.gson.JsonParser().parse(
                    Serializer.toJson(network)
                        .toString()
                        .replace(networkKey, "aspect:ignis"))
                    .getAsJsonObject());
            assertEquals(
                "aspect:essentia:ignis",
                old.getDrawer(loose.getId())
                    .getResourceKey());
            assertEquals("aspect:essentia:ignis", CustomRate.resource(old.nodes.get(request.id)));
            assertEquals(
                1,
                old.getDrawer(supply.getId())
                    .getLinks()
                    .size());
            final Rows rows = new Rows();
            final Rows.Infusion altar = new Rows.Infusion();
            altar.new Row(Aspect.FIRE, Aspect.LIGHT);
            final Node compound = rows.read(altar, 0);
            g.addNode(compound);
            for (Graph plan : List.of(g, Serializer.decode(Serializer.encode(g)))) {
                assertEquals(
                    Map.of("aspect:essentia:ignis", 8, "aspect:essentia:lux", 8),
                    Rows.costs(plan.nodes.get(compound.id)));
                assertEquals(3, plan.edges.size());
                final var sources = plan.getNodes()
                    .stream()
                    .filter(CustomRate::is)
                    .filter(CustomRate::supply)
                    .toList();
                final var sinks = plan.getNodes()
                    .stream()
                    .filter(CustomRate::is)
                    .filter(n -> !CustomRate.supply(n))
                    .toList();
                assertEquals(3, sources.size());
                assertEquals(3, sinks.size());
                for (Node out : sources) for (Node in : sinks) {
                    final boolean same = CustomRate.resource(out)
                        .equals(CustomRate.resource(in));
                    assertEquals(same, com.gtnhplanner.power.Holders.canTake(out, CustomRate.resource(in), true));
                    assertEquals(
                        same,
                        out.outputs.getFirst()
                            .canConnect(in.inputs.getFirst()));
                    assertEquals(
                        same,
                        Resources.key(out.outputs.getFirst())
                            .equals(Resources.key(in.inputs.getFirst())));
                }
                final Node source = sources.getFirst();
                final Node wrong = sinks.stream()
                    .filter(
                        n -> !CustomRate.resource(n)
                            .equals(CustomRate.resource(source)))
                    .findFirst()
                    .orElseThrow();
                plan.addEdge(new Edge(UUID.randomUUID(), source.id, wrong.id, 0, 0));
                assertEquals(
                    3,
                    SolveInput.of(plan)
                        .edges()
                        .size());
                assertEquals(3, Serializer.decode(Serializer.encode(plan)).edges.size());
                assertEquals(
                    3,
                    SolveInput.of(plan)
                        .machines()
                        .stream()
                        .filter(
                            m -> !m.id()
                                .equals(compound.id))
                        .flatMap(
                            m -> m.outputs()
                                .stream())
                        .map(SolveInput.PortIn::resource)
                        .distinct()
                        .count());
            }
        }

        private static Node rate(String key, String mode) {
            return Node.power(CustomRate.ID, Map.of(CustomRate.RESOURCE, key, CustomRate.MODE, mode), 0, 0);
        }
    }

    @Test
    void selectedVisAndInfusionInputsSurviveRefreshAndReload() {
        ForgeTest.run(Rows.class);
    }

    @Test
    void onlySingleAspectCostsInheritOldPinsAndMultipliers() {
        ForgeTest.run(Migration.class);
    }

    @Test
    void legacySuppliesAndDrawersNeedOneSharedAspect() {
        ForgeTest.run(LegacySupplies.class);
    }

    public static class LegacySupplies implements Runnable {

        @Override
        public void run() {
            new Rows().legacySupplies();
        }
    }

    @Test
    void sharedPlanRestoresSeparateAspectRatesWireAndDrawer() {
        ForgeTest.run(SharedPlan.class);
    }

    public static class SharedPlan implements Runnable, NodeMaker {

        private final GameNodeMaker game = new GameNodeMaker();

        @Override
        public void run() {
            new Rows().sharedPlan(this);
        }

        // Replace only the NEI search and machine picker. Rebuild fresh ports from the cached row.
        @Override
        public Node make(RecipeIndex.GameRecipe recipe, Machine machine) {
            return new Rows().read((TemplateRecipeHandler) recipe.handler(), recipe.index());
        }

        @Override
        public void applySettings(Node node, Map<String, Object> settings) {}

        @Override
        public PortInfo describe(Port<?> port) {
            return game.describe(port);
        }

        @Override
        public Node makeCustomRate(Map<String, String> settings) {
            return game.makeCustomRate(settings);
        }

        @Override
        public String resourceKey(String kind, String id) {
            return game.resourceKey(kind, id);
        }
    }

    public static class Migration implements Runnable {

        @Override
        public void run() {
            new Rows().migration();
        }
    }

    public static class Rows implements Runnable {

        private final ThaumcraftProvider provider = new ThaumcraftProvider() {

            @Override
            boolean researched(String key) {
                return !"LOCKED".equals(key);
            }
        };

        private static class Worktable extends ShapedArcaneRecipeHandler {

            @Override
            public void loadTransferRects() {}

            class Row extends ArcaneShapedCachedRecipe {

                Row(int scale) {
                    this(
                        scale,
                        new AspectList().add(Aspect.AIR, scale)
                            .add(Aspect.EARTH, 8 * scale)
                            .add(Aspect.FIRE, 6 * scale));
                }

                Row(int scale, AspectList costs) {
                    super(1, 1, new Object[] { new ItemStack(Items.stick) }, new ItemStack(Items.brick), true, costs);
                    if (scale == 3) prereqs.add(new ResearchInfo(new ResearchItem("LOCKED", "test"), false));
                }
            }
        }

        private static class Infusion extends InfusionRecipeHandler {

            @Override
            public void loadTransferRects() {}

            class Row extends InfusionCachedRecipe {

                Row(Aspect... costs) {
                    super(0, true);
                    ingredients.add(new PositionedStack(new ItemStack(Items.stick), 0, 0));
                    result = new PositionedStack(new ItemStack(Items.iron_ingot), 0, 0);
                    aspects = new AspectList();
                    for (Aspect a : costs) aspects.add(a, 8);
                    addAspectsToIngredients();
                    addIfValid();
                }
            }
        }

        private void sharedPlan(NodeMaker maker) {
            GtnhFlowLoader.ensureDefaultMachineProfile();
            AspectFixture.register();
            final Infusion altar = new Infusion();
            altar.new Row(Aspect.AIR, Aspect.EARTH, Aspect.FIRE, Aspect.WATER);
            final Node node = read(altar, 0);
            final var keys = node.inputs.stream()
                .map(Port::key)
                .toList();
            node.targetInputRates.put(keys.indexOf("aspect:essentia:aer"), 2.0);
            node.targetInputRates.put(keys.indexOf("aspect:essentia:terra"), 3.0);
            final Graph graph = new Graph("aspects");
            graph.addNode(node);
            final Node fire = Node
                .power(CustomRate.ID, Map.of(CustomRate.RESOURCE, "aspect:essentia:ignis", CustomRate.RATE, "8"), 0, 0);
            graph.addNode(fire);
            graph.addEdge(new Edge(UUID.randomUUID(), fire.id, node.id, 0, keys.indexOf("aspect:essentia:ignis")));
            final Drawer drawer = new Drawer(Drawer.Kind.SOURCE, "aspect:essentia:aqua");
            drawer.addLink(new Drawer.Link(node.id, keys.indexOf("aspect:essentia:aqua")));
            graph.addDrawer(drawer);
            final ForgeWorld world = new ForgeWorld();
            for (final String key : keys) {
                final var res = world.resource(key);
                assertEquals(key, maker.resourceKey(res.kind(), res.id()));
            }
            final var saved = PlanExport.project(graph, "aspects", world);
            final var recipe = new RecipeIndex.GameRecipe(altar, 0, "infusion", List.of(), List.of(), null, null, null);
            final String bad = saved.toString()
                .replace("aspect:essentia:ignis", "aspect:network_vis:ignis");
            final var rejected = FfImport.importFromText(bad, r -> RecipeIndex.Lookup.exact(recipe), maker);
            assertTrue(rejected.graph().edges.isEmpty());
            assertTrue(
                rejected.report()
                    .entries(com.gtnhplanner.importer.ImportReport.Kind.DROPPED)
                    .stream()
                    .anyMatch(
                        e -> e.message()
                            .contains("network_vis:ignis")));
            final Graph loaded = FfImport.importFromText(saved.toString(), r -> RecipeIndex.Lookup.exact(recipe), maker)
                .graph();
            assertEquals(1, loaded.edges.size());
            final Edge wire = loaded.getEdges()
                .iterator()
                .next();
            final Node card = loaded.nodes.get(wire.targetNodeId);
            assertEquals(
                "aspect:essentia:ignis",
                card.inputs.get(wire.targetInputIndex)
                    .key());
            assertEquals(
                "aspect:essentia:ignis",
                loaded.nodes.get(wire.sourceNodeId).outputs.get(wire.sourceOutputIndex)
                    .key());
            assertEquals(
                Map.of("aspect:essentia:aer", 2.0, "aspect:essentia:terra", 3.0),
                card.targetInputRates.entrySet()
                    .stream()
                    .collect(
                        Collectors.toMap(
                            e -> card.inputs.get(e.getKey())
                                .key(),
                            Map.Entry::getValue)));
            assertEquals(
                1,
                loaded.getDrawers()
                    .size());
            final Drawer restored = loaded.getDrawers()
                .iterator()
                .next();
            assertEquals("aspect:essentia:aqua", restored.getResourceKey());
            assertEquals(List.of(new Drawer.Link(card.id, keys.indexOf("aspect:essentia:aqua"))), restored.getLinks());
        }

        private void legacySupplies() {
            GtnhFlowLoader.ensureDefaultMachineProfile();
            AspectFixture.register();
            final Infusion altar = new Infusion();
            altar.new Row(Aspect.FIRE);
            altar.new Row(Aspect.AIR);
            final String bare = "item:aspectrecipeindex:aspect:1";
            for (String via : List.of("wire", "drawer", "buffer")) {
                for (boolean conflict : List.of(false, true)) {
                    final Graph graph = new Graph("old aspects");
                    final Node supply = Node
                        .power(CustomRate.ID, Map.of(CustomRate.RESOURCE, bare, CustomRate.RATE, "8"), 0, 0);
                    final Drawer drawer = new Drawer(Drawer.Kind.SOURCE, bare);
                    if (!via.equals("drawer")) graph.addNode(supply);
                    if (via.equals("buffer")) drawer.addPort(new Drawer.Link(supply.id, 0), false);
                    for (Node target : List.of(read(altar, 0), read(altar, conflict ? 1 : 0))) {
                        graph.addNode(target);
                        if (via.equals("wire")) graph.addEdge(new Edge(UUID.randomUUID(), supply.id, target.id, 0, 1));
                        else drawer.addPort(new Drawer.Link(target.id, 1), true);
                    }
                    if (!via.equals("wire")) graph.addDrawer(drawer);
                    final JsonObject saved = Serializer.toJson(graph);
                    for (final var elem : saved.getAsJsonArray("nodes")) {
                        final var data = elem.getAsJsonObject();
                        if (data.has("power")) continue;
                        final Node original = graph.nodes.get(
                            UUID.fromString(
                                data.get("id")
                                    .getAsString()));
                        final ItemStack token = (ItemStack) original.inputs.get(1)
                            .getValue();
                        data.getAsJsonArray("inputs")
                            .get(1)
                            .getAsJsonObject()
                            .addProperty("key", bare + token.getTagCompound());
                    }
                    for (boolean keyed : List.of(true, false)) {
                        if (!keyed) for (final var elem : saved.getAsJsonArray("nodes")) elem.getAsJsonObject()
                            .remove("genericSlots");
                        final Graph loaded = Serializer.fromJson(saved);
                        for (Graph plan : List.of(loaded, Serializer.decode(Serializer.encode(loaded)))) {
                            assertEquals(!conflict && via.equals("wire") ? 2 : 0, plan.edges.size());
                            if (!via.equals("drawer")) {
                                final Node source = plan.nodes.get(supply.id);
                                assertEquals(8.0, CustomRate.rate(source));
                                assertEquals(
                                    conflict ? List.of() : List.of("aspect:essentia:ignis"),
                                    source.outputs.stream()
                                        .map(Port::key)
                                        .toList());
                            }
                            if (!via.equals("wire")) {
                                final Drawer restored = plan.getDrawer(drawer.getId());
                                assertEquals(
                                    conflict ? 0 : via.equals("buffer") ? 3 : 2,
                                    restored.held()
                                        .size());
                                if (!conflict) assertEquals("aspect:essentia:ignis", restored.getResourceKey());
                            }
                        }
                    }
                }
            }
        }

        private void migration() {
            GtnhFlowLoader.ensureDefaultMachineProfile();
            AspectFixture.register();
            final Worktable table = new Worktable();
            table.new Row(1, new AspectList().add(Aspect.FIRE, 6));
            final Node work = read(table, 0);
            assertEquals(
                "aspect:stored_vis:ignis",
                work.inputs.get(1)
                    .key());
            work.targetInputRates.put(1, 6.0);
            final JsonObject beforeChannels = Serializer.nodeToJson(work);
            beforeChannels.getAsJsonArray("inputs")
                .get(1)
                .getAsJsonObject()
                .addProperty("key", "aspect:ignis");
            assertEquals(Map.of(1, 6.0), Serializer.jsonToNode(beforeChannels).targetInputRates);
            beforeChannels.remove("genericSlots");
            assertEquals(Map.of(1, 6.0), Serializer.jsonToNode(beforeChannels).targetInputRates);
            final Infusion altar = new Infusion();
            altar.new Row(Aspect.FIRE);
            altar.new Row(Aspect.FIRE, Aspect.AIR);
            for (int i = 0; i < 2; i++) {
                final Node node = read(altar, i);
                node.targetInputRates.put(1, 12.0);
                node.machineConfig.inputConsumption.put(1, 0.5f);
                if (node.inputs.size() > 2) node.inputs.remove(2);
                final JsonObject saved = Serializer.nodeToJson(node);
                final var inputs = saved.getAsJsonArray("inputs");
                final ItemStack first = (ItemStack) node.inputs.get(1)
                    .getValue();
                inputs.get(1)
                    .getAsJsonObject()
                    .addProperty("key", "item:aspectrecipeindex:aspect:1" + first.getTagCompound());
                for (boolean keyed : List.of(true, false)) {
                    if (!keyed) saved.remove("genericSlots");
                    final Node loaded = Serializer.jsonToNode(saved);
                    assertEquals(i == 0 ? Map.of(1, 12.0) : Map.of(), loaded.targetInputRates);
                    assertEquals(i == 0 ? Map.of(1, 0.5f) : Map.of(), loaded.machineConfig.inputConsumption);
                }
            }
        }

        @Override
        public void run() {
            GtnhFlowLoader.ensureDefaultMachineProfile();
            AspectFixture.register();
            final Worktable table = new Worktable();
            table.new Row(1);
            table.new Row(2);
            table.new Row(3);
            assertFalse(provider.canCraft(table, 2));
            for (int scale = 1; scale <= 2; scale++) {
                final Node node = read(table, scale - 1);
                final Graph workbench = new Graph("ritual stone");
                workbench.addNode(node);
                final Node reopened = Serializer.decode(Serializer.encode(workbench)).nodes.get(node.id);
                assertEquals(costs(node), costs(reopened));
                assertEquals(1, reopened.outputs.size());
                assertEquals(15 * scale, node.properties.get(ThaumcraftProvider.TOTAL_VIS));
                assertEquals(
                    Map.of(
                        "aspect:stored_vis:aer",
                        scale,
                        "aspect:stored_vis:terra",
                        8 * scale,
                        "aspect:stored_vis:ignis",
                        6 * scale),
                    costs(node));
                assertEquals(1, node.outputs.size());
                assertEquals(
                    "item:minecraft:brick:0",
                    node.outputs.get(0)
                        .key());
            }
            final Infusion altar = new Infusion();
            altar.new Row(Aspect.AIR, Aspect.EARTH, Aspect.FIRE, Aspect.WATER, Aspect.ORDER, Aspect.ENTROPY);
            final Node node = read(altar, 0);
            final Node old = new Node(UUID.randomUUID(), 0, 0);
            old.machineName = "old infusion";
            old.recipeId = node.recipeId;
            old.targetInputRates.put(1, 48.0);
            assertTrue(Serializer.jsonToNode(Serializer.nodeToJson(old)).targetInputRates.isEmpty());
            assertEquals(48, node.properties.get(ThaumcraftProvider.TOTAL_VIS));
            assertEquals(0, node.properties.get(ThaumcraftProvider.NUM_COMPONENTS));
            final Graph graph = new Graph("iron");
            graph.addNode(node);
            final int ignis = node.inputs.stream()
                .map(Port::key)
                .toList()
                .indexOf("aspect:essentia:ignis");
            node.machineConfig.setMachineCount(1);
            node.setMachineCountFixed(true);
            node.setMachineCountExact(true);
            final Node fire = Node
                .power(CustomRate.ID, Map.of(CustomRate.RESOURCE, "aspect:essentia:ignis", CustomRate.RATE, "8"), 0, 0);
            graph.addNode(fire);
            final Edge wire = new Edge(UUID.randomUUID(), fire.id, node.id, 0, ignis);
            graph.addEdge(wire);
            for (Graph plan : List.of(graph, Serializer.decode(Serializer.encode(graph)))) {
                final Node card = plan.nodes.get(node.id);
                assertEquals(
                    Map.of(
                        "aspect:essentia:aer",
                        8,
                        "aspect:essentia:terra",
                        8,
                        "aspect:essentia:ignis",
                        8,
                        "aspect:essentia:aqua",
                        8,
                        "aspect:essentia:ordo",
                        8,
                        "aspect:essentia:perditio",
                        8),
                    costs(card));
                final SolveInput input = SolveInput.of(plan);
                final var machine = input.machines()
                    .stream()
                    .filter(
                        m -> m.id()
                            .equals(node.id))
                    .findFirst()
                    .orElseThrow();
                assertEquals(
                    7,
                    machine.inputs()
                        .stream()
                        .map(SolveInput.PortIn::resource)
                        .distinct()
                        .count());
                final Port<?> supply = plan.nodes.get(fire.id).outputs.get(0);
                assertTrue(
                    card.inputs.get(plan.edges.get(wire.id).targetInputIndex)
                        .canConnect(supply));
                assertEquals(
                    1,
                    card.inputs.stream()
                        .filter(p -> p.canConnect(supply))
                        .count());
                final var solution = assertInstanceOf(
                    Balancer.Answer.Solved.class,
                    Balancer.solveWithAlternatives(input)).solution();
                assertTrue(solution.edgeFlowsPerSecond.get(wire.id) > 0);
                assertEquals(
                    5,
                    solution.terminalInputs.stream()
                        .filter(
                            e -> card.inputs.get(
                                e.port()
                                    .portIndex())
                                .key()
                                .startsWith("aspect:"))
                        .count());
                assertEquals(1, solution.terminalOutputs.size());
            }
        }

        private Node read(TemplateRecipeHandler handler, int index) {
            assertTrue(provider.canCraft(handler, index));
            RecipePropertyAPI.registerExtractor(handler.getClass(), provider);
            final Node node = new Node(UUID.randomUUID(), 0, 0);
            node.machineName = "test";
            node.recipeId = Recipe.RecipeId.of(
                null,
                handler.getClass()
                    .getName() + index
                    + node.id,
                List.of());
            RecipeRefs.addFallback(id -> id.equals(node.recipeId) ? RecipeHandlerRef.of(handler, index) : null);
            node.initExtractor();
            node.refresh();
            return node;
        }

        private static Map<String, Integer> costs(Node node) {
            return node.inputs.stream()
                .filter(
                    p -> Resources.key(p)
                        .startsWith("aspect:"))
                .collect(Collectors.toMap(Resources::key, Port::getAmount));
        }

    }
}

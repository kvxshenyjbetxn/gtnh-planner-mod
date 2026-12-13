package com.gtnhplanner.data.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.junit.jupiter.api.Test;

import com.gtnewhorizons.aspectrecipeindex.ModItems;
import com.gtnewhorizons.aspectrecipeindex.common.items.ItemAspect;
import com.gtnewhorizons.aspectrecipeindex.nei.InfusionRecipeHandler;
import com.gtnewhorizons.aspectrecipeindex.nei.ResearchInfo;
import com.gtnewhorizons.aspectrecipeindex.nei.arcaneworkbench.ShapedArcaneRecipeHandler;
import com.gtnhplanner.api.RecipePropertyAPI;
import com.gtnhplanner.data.flowchart.Edge;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Port;
import com.gtnhplanner.data.flowchart.Serializer;
import com.gtnhplanner.data.flowchart.balancer.Balancer;
import com.gtnhplanner.data.flowchart.balancer.SolveInput;
import com.gtnhplanner.harness.ForgeTest;
import com.gtnhplanner.harness.GtnhFlowLoader;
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
    void selectedVisAndInfusionInputsSurviveRefreshAndReload() {
        ForgeTest.run(Rows.class);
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
                    super(
                        1,
                        1,
                        new Object[] { new ItemStack(Items.stick) },
                        new ItemStack(Items.brick),
                        true,
                        new AspectList().add(Aspect.AIR, scale)
                            .add(Aspect.EARTH, 8 * scale)
                            .add(Aspect.FIRE, 6 * scale));
                    if (scale == 3) prereqs.add(new ResearchInfo(new ResearchItem("LOCKED", "test"), false));
                }
            }
        }

        private static class Infusion extends InfusionRecipeHandler {

            @Override
            public void loadTransferRects() {}

            class Row extends InfusionCachedRecipe {

                Row() {
                    super(0, true);
                    ingredients.add(new PositionedStack(new ItemStack(Items.stick), 0, 0));
                    result = new PositionedStack(new ItemStack(Items.iron_ingot), 0, 0);
                    aspects = new AspectList();
                    for (Aspect a : List
                        .of(Aspect.AIR, Aspect.EARTH, Aspect.FIRE, Aspect.WATER, Aspect.ORDER, Aspect.ENTROPY))
                        aspects.add(a, 8);
                    addAspectsToIngredients();
                    addIfValid();
                }
            }
        }

        @Override
        public void run() {
            GtnhFlowLoader.ensureDefaultMachineProfile();
            registerAspectItem();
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
                    Map.of("aspect:aer", scale, "aspect:terra", 8 * scale, "aspect:ignis", 6 * scale),
                    costs(node));
                assertEquals(1, node.outputs.size());
                assertEquals(
                    "item:minecraft:brick:0",
                    node.outputs.get(0)
                        .key());
            }
            final Infusion altar = new Infusion();
            altar.new Row();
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
                .indexOf("aspect:ignis");
            node.machineConfig.setMachineCount(1);
            node.setMachineCountFixed(true);
            node.setMachineCountExact(true);
            final Node fire = Node
                .power(CustomRate.ID, Map.of(CustomRate.RESOURCE, "aspect:ignis", CustomRate.RATE, "8"), 0, 0);
            graph.addNode(fire);
            final Edge wire = new Edge(UUID.randomUUID(), fire.id, node.id, 0, ignis);
            graph.addEdge(wire);
            for (Graph plan : List.of(graph, Serializer.decode(Serializer.encode(graph)))) {
                final Node card = plan.nodes.get(node.id);
                assertEquals(
                    Map.of(
                        "aspect:aer",
                        8,
                        "aspect:terra",
                        8,
                        "aspect:ignis",
                        8,
                        "aspect:aqua",
                        8,
                        "aspect:ordo",
                        8,
                        "aspect:perditio",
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
                    .getName() + index,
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

        private static void registerAspectItem() {
            // ARI normally asks the current player whether they have discovered the aspect.
            ModItems.itemAspect = new ItemAspect() {

                @Override
                public String getItemStackDisplayName(ItemStack stack) {
                    return ItemAspect.getAspect(stack)
                        .getName();
                }
            };
            // With no active mod container Forge would prefix every name with minecraft.
            try {
                final var add = Item.itemRegistry.getClass()
                    .getDeclaredMethod("add", int.class, String.class, Object.class, BitSet.class);
                add.setAccessible(true);
                add.invoke(Item.itemRegistry, 10000, "aspectrecipeindex:aspect", ModItems.itemAspect, new BitSet());
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        }
    }
}

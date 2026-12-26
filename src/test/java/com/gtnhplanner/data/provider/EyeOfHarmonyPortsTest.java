package com.gtnhplanner.data.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.api.RecipePropertyAPI;
import com.gtnhplanner.data.MachineProfile;
import com.gtnhplanner.data.MachineProfileRegistry;
import com.gtnhplanner.data.flowchart.Drawer;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Serializer;
import com.gtnhplanner.data.flowchart.balancer.SolveInput;
import com.gtnhplanner.data.properties.PropertyProvider;
import com.gtnhplanner.data.properties.RecipeProperty;
import com.gtnhplanner.harness.ForgeTest;
import com.gtnhplanner.harness.ForgeWorld;
import com.gtnhplanner.harness.GtnhFlowLoader;
import com.gtnhplanner.library.PlanExport;
import com.gtnhplanner.nei.RecipeRefs;

import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.IRecipeHandler;
import codechicken.nei.recipe.Recipe;
import codechicken.nei.recipe.RecipeHandlerRef;
import codechicken.nei.recipe.TemplateRecipeHandler;

class EyeOfHarmonyPortsTest {

    @Test
    void fullOutputListKeepsRatesAndConnectionsAfterReordering() {
        ForgeTest.run(Page.class);
    }

    public static class Page extends TemplateRecipeHandler implements Runnable, PropertyProvider {

        private boolean reordered;

        public String getGuiTexture() {
            return "";
        }

        public String getRecipeName() {
            return "Eye test";
        }

        public List<PositionedStack> getIngredientStacks(int index) {
            return List.of();
        }

        public void register() {}

        @Override
        public Map<RecipeProperty<?>, Object> extract(Node node, IRecipeHandler handler, int index) {
            final Map<RecipeProperty<?>, Object> props = new HashMap<>();
            final FluidStack hydrogen = new FluidStack(FluidRegistry.WATER, 1);
            final FluidStack helium = new FluidStack(FluidRegistry.LAVA, 1);
            EyeOfHarmonyPorts.start(node, new ItemStack(Items.paper), hydrogen, 6_000_000_000L, helium, 6_000_000_000L);
            EyeOfHarmonyPorts.cycle(props, 400, 100_000, 100_000);
            final var last = EyeOfHarmonyPorts.fluid(helium, 4_000_000_000L, 0.75f);
            if (reordered) node.outputs.add(last);
            for (int meta = 0; meta < 50; meta++)
                node.outputs.add(EyeOfHarmonyPorts.item(new ItemStack(Items.dye, 1, meta), 1_500_000_000L, 0.75f));
            node.outputs.add(EyeOfHarmonyPorts.item(new ItemStack(Items.dye), 1_500_000_000L, 0.75f));
            if (!reordered) node.outputs.add(last);
            assertEquals(1, helium.amount);
            return props;
        }

        @Override
        public void run() {
            GtnhFlowLoader.ensureDefaultMachineProfile();
            RecipePropertyAPI.registerExtractor(getClass(), this);
            MachineProfileRegistry.register(
                new MachineProfile(
                    EyeOfHarmonyPorts.PROFILE,
                    "Eye",
                    List.of(),
                    (s, ctx) -> EyeOfHarmonyPorts.effect(
                        ctx.getOrDefault(RecipePropertyAPI.DURATION_TICKS, 1),
                        ctx.getOrDefault(GTKeys.TOTAL_EU, 0L))));
            final Graph graph = new Graph("Eye");
            final Node node = new Node(UUID.randomUUID(), 0, 0);
            node.machineName = "Eye";
            node.recipeId = Recipe.RecipeId.of(null, "Eye test", List.of());
            RecipeRefs.addFallback(id -> id.equals(node.recipeId) ? RecipeHandlerRef.of(this, 0) : null);
            node.initExtractor();
            node.refresh();
            graph.addNode(node);
            assertEquals(51, node.outputs.size());
            final Drawer product = new Drawer(
                Drawer.Kind.PRODUCT,
                node.outputs.get(50)
                    .key());
            product.addLink(new Drawer.Link(node.id, 50));
            graph.addDrawer(product);
            node.targetOutputRates.put(50, 2.5);
            final String saved = Serializer.encode(graph);
            reordered = true;
            final Graph back = Serializer.decode(saved);
            final Node loaded = back.nodes.get(node.id);
            assertEquals(Map.of(0, 2.5), loaded.targetOutputRates);
            assertEquals(
                List.of(new Drawer.Link(node.id, 0)),
                back.getDrawers()
                    .iterator()
                    .next()
                    .getLinks());
            final var machine = SolveInput.of(back)
                .machines()
                .get(0);
            assertEquals(400, machine.durationTicks());
            assertEquals(100, machine.energyPerTick());
            assertEquals(
                3,
                machine.inputs()
                    .size());
            assertEquals(
                0,
                machine.inputs()
                    .get(0)
                    .amount());
            assertEquals(
                6_000_000_000L,
                machine.inputs()
                    .get(1)
                    .amount());
            assertEquals(
                6_000_000_000L,
                machine.inputs()
                    .get(2)
                    .amount());
            assertEquals(
                4_000_000_000L,
                machine.outputs()
                    .get(0)
                    .amount());
            assertEquals(
                3_000_000_000L,
                machine.outputs()
                    .get(1)
                    .amount());
            assertEquals(
                0.75f,
                machine.outputs()
                    .get(1)
                    .chance());
            final var recipe = PlanExport.card(loaded, "eye", new ForgeWorld(), 1)
                .recipe();
            assertFalse(
                recipe.getAsJsonArray("inputs")
                    .get(0)
                    .getAsJsonObject()
                    .get("consumed")
                    .getAsBoolean());
            assertEquals(
                4_000_000_000L,
                recipe.getAsJsonArray("outputs")
                    .get(0)
                    .getAsJsonObject()
                    .get("amount")
                    .getAsLong());
        }
    }
}

package com.gtnhplanner.data.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.PortLayout;
import com.gtnhplanner.data.flowchart.balancer.SolveInput;
import com.gtnhplanner.harness.ForgeTest;
import com.gtnhplanner.harness.GtnhFlowLoader;
import com.gtnhplanner.importer.FfIds;
import com.gtnhplanner.importer.game.GameIds;
import com.gtnhplanner.nei.RecipeRefs;

import WayofTime.alchemicalWizardry.client.nei.NEIAlchemyRecipeHandler;
import WayofTime.alchemicalWizardry.client.nei.NEIAltarRecipeHandler;
import WayofTime.alchemicalWizardry.client.nei.NEICalcinatorHandler;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.Recipe;

class BloodMagicProviderTest {

    @Test
    void profilesAndCalcinationPorts() {
        ForgeTest.run(Recipes.class);
    }

    /** Two rows with the same orb list, independent of which reagents the pack registers at startup. */
    public static class CalcinatorPage extends NEICalcinatorHandler {

        @Override
        public void loadCraftingRecipes(final ItemStack result) {
            arecipes.add(new CachedRecipe() {

                @Override
                public PositionedStack getResult() {
                    return new PositionedStack(result, 0, 0);
                }
            });
        }
    }

    public static class Recipes implements Runnable {

        @Override
        public void run() {
            GtnhFlowLoader.ensureDefaultMachineProfile();
            final BloodMagicProvider provider = new BloodMagicProvider();
            final String page = new CalcinatorPage().getOverlayIdentifier();
            RecipeRefs.byResult(page, CalcinatorPage::new);
            // Only the source varies. Avoid hashing an orb stack, which requires NEI's in-game NBT transformer.
            final List<ItemStack> orbs = List.of();
            final var first = Recipe.RecipeId.of(new ItemStack(Items.redstone), page, orbs);
            final var second = Recipe.RecipeId.of(new ItemStack(Items.glowstone_dust), page, orbs);
            assertFalse(RecipeRefs.same(first, second));
            for (final var id : List.of(first, second, first)) {
                final var ref = RecipeRefs.of(id);
                assertEquals(
                    id.getResult()
                        .getItem(),
                    ref.handler.getResultStack(ref.recipeIndex).item.getItem());
            }
            assertEquals("bloodmagic:altar", provider.getProfileId(new NEIAltarRecipeHandler(), 0));
            assertEquals("bloodmagic:alchemy", provider.getProfileId(new NEIAlchemyRecipeHandler(), 0));
            assertEquals("bloodmagic:calcinator", provider.getProfileId(new NEICalcinatorHandler(), 0));
            final var table = BloodMagicProvider.alchemy(500);
            assertEquals(100, table.duration());
            assertEquals(
                "LP",
                table.draw()
                    .unit());
            assertEquals(
                5,
                table.draw()
                    .perTick());
            final var calcinator = BloodMagicProvider.calcinator();
            assertEquals(200, calcinator.duration());
            assertEquals(
                2000,
                calcinator.draw()
                    .perCraft());
            assertEquals(
                10,
                calcinator.draw()
                    .perTick());
            final Graph graph = new Graph("Calcination");
            final Node node = new Node(UUID.randomUUID(), 0, 0);
            graph.addNode(node);
            final ItemStack ingredient = new ItemStack(Items.redstone);
            BloodMagicProvider.addCalcination(node, ingredient, "orbisTerrae", 1000);
            final PositionedStack orb = new PositionedStack(new ItemStack(Items.diamond), 0, 0);
            provider.retain(node, orb);
            assertTrue(FreeInputs.nonConsuming(node, false, 1));
            assertFalse(FreeInputs.nonConsuming(node, false, 0));
            assertFalse(FreeInputs.nonConsuming(node, true, 1));
            assertEquals(1, orb.item.stackSize);
            assertEquals(1, ingredient.stackSize);
            final var reagent = node.outputs.get(0);
            assertFalse(reagent.canConnect(node.inputs.get(0)));
            assertTrue(reagent.canConnect(reagent));
            assertEquals("bloodmagic:reagent:orbisterrae", reagent.key());
            assertEquals(
                List.of(reagent.key()),
                PortLayout.aggregated(node.inputs, node.outputs)
                    .outputs());
            assertEquals(reagent.key(), FfIds.toKey("item", GameIds.itemId((ItemStack) reagent.getValue())));
            final var machine = SolveInput.of(graph)
                .machines()
                .get(0);
            assertEquals(
                1,
                machine.inputs()
                    .get(0)
                    .amount());
            assertEquals(
                0,
                machine.inputs()
                    .get(1)
                    .amount());
            assertEquals(
                1000,
                machine.outputs()
                    .get(0)
                    .amount());
            assertNotEquals(
                machine.inputs()
                    .get(0)
                    .resource(),
                machine.outputs()
                    .get(0)
                    .resource());
        }
    }
}

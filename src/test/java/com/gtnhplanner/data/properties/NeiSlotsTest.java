package com.gtnhplanner.data.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.api.RecipePropertyAPI;
import com.gtnhplanner.data.flowchart.Drawer;
import com.gtnhplanner.data.flowchart.Edge;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Port;
import com.gtnhplanner.data.flowchart.Serializer;
import com.gtnhplanner.harness.ForgeTest;
import com.gtnhplanner.harness.GtnhFlowLoader;
import com.gtnhplanner.nei.RecipeRefs;

import codechicken.nei.PositionedStack;
import codechicken.nei.api.IStackStringifyHandler;
import codechicken.nei.recipe.IRecipeHandler;
import codechicken.nei.recipe.Recipe;
import codechicken.nei.recipe.RecipeHandlerRef;
import codechicken.nei.recipe.StackInfo;
import codechicken.nei.recipe.TemplateRecipeHandler;

class NeiSlotsTest {

    @Test
    void displayTagsCountsChancesAndFilledContainers() {
        ForgeTest.run(Displays.class);
    }

    @Test
    void anOldDisplayLosesAmbiguousAttachmentsAndKeepsTheNeighbor() {
        ForgeTest.run(Reload.class);
    }

    public static class Reload extends TemplateRecipeHandler implements Runnable {

        @Override
        public String getGuiTexture() {
            return "";
        }

        @Override
        public String getRecipeName() {
            return "test";
        }

        @Override
        public List<PositionedStack> getIngredientStacks(int index) {
            return List.of(
                new PositionedStack(new ItemStack(Items.paper), 0, 0),
                new PositionedStack(new ItemStack(Items.diamond), 0, 0));
        }

        @Override
        public PositionedStack getResultStack(int index) {
            return new PositionedStack(new ItemStack(Items.gold_ingot), 0, 0);
        }

        @Override
        public List<PositionedStack> getOtherStacks(int index) {
            return List.of(
                new PositionedStack(new ItemStack(Items.coal), 0, 0),
                new PositionedStack(new ItemStack(Items.ender_pearl), 0, 0),
                new PositionedStack(new ItemStack(Items.blaze_rod), 0, 0));
        }

        @Override
        public void run() {
            GtnhFlowLoader.ensureDefaultMachineProfile();
            RecipePropertyAPI.registerExtractor(getClass(), new PropertyProvider() {

                public void register() {}

                @Override
                public SlotRole otherSlot(Node node, IRecipeHandler handler, int index, PositionedStack slot) {
                    // Consumed extra vs. retained orb and catalyst.
                    return slot.item.getItem() == Items.coal ? SlotRole.INPUT : SlotRole.DISPLAY;
                }
            });
            final Graph graph = new Graph("old slots");
            final Node node = new Node(UUID.randomUUID(), 0, 0);
            node.machineName = "test";
            node.recipeId = Recipe.RecipeId.of(null, "test", List.of());
            RecipeRefs.addFallback(id -> id.equals(node.recipeId) ? RecipeHandlerRef.of(this, 0) : null);
            node.initExtractor();
            node.refresh();
            assertEquals(
                List.of("item:minecraft:paper:0", "item:minecraft:diamond:0", "item:minecraft:coal:0"),
                node.inputs.stream()
                    .map(Port::key)
                    .toList());
            assertEquals(1, node.outputs.size());
            graph.addNode(node);
            final Node source = new Node(UUID.randomUUID(), 0, 0);
            source.machineName = "source";
            graph.addNode(source);
            for (int i = 0; i < 2; i++) {
                graph.addEdge(new Edge(UUID.randomUUID(), source.id, node.id, i, i));
                node.targetInputRates.put(i, 2.0 + i);
                final Drawer drawer = new Drawer(
                    Drawer.Kind.SOURCE,
                    node.inputs.get(i)
                        .key());
                drawer.addLink(new Drawer.Link(node.id, i));
                graph.addDrawer(drawer);
            }
            final String saved = Serializer.encode(graph);
            final Displays display = new Displays();
            display.tag.setString("neiFluidName", "water");
            display.tag.setLong("Count", 250);
            StackInfo.stackStringifyHandlers.add(display);
            try {
                final Graph loaded = Serializer.decode(saved);
                final Node now = loaded.nodes.get(node.id);
                assertEquals(
                    "fluid:water",
                    now.inputs.get(0)
                        .key());
                assertEquals(Map.of(1, 3.0), now.targetInputRates);
                assertEquals(1, loaded.edges.size());
                assertEquals(
                    1,
                    loaded.getEdges()
                        .iterator()
                        .next().targetInputIndex);
                for (Drawer drawer : loaded.getDrawers()) {
                    assertEquals(
                        drawer.getResourceKey()
                            .contains("paper") ? List.of() : List.of(new Drawer.Link(node.id, 1)),
                        drawer.getLinks());
                }
            } finally {
                StackInfo.stackStringifyHandlers.remove(display);
            }
        }
    }

    public static class Displays implements Runnable, IStackStringifyHandler {

        private final NBTTagCompound tag = new NBTTagCompound();

        @Override
        public NBTTagCompound convertItemStackToNBT(ItemStack stack, boolean saveStackSize) {
            return stack.getItem() == Items.paper ? tag : null;
        }

        @Override
        public FluidStack getFluid(ItemStack stack) {
            return new FluidStack(FluidRegistry.WATER, 1000);
        }

        @Override
        public void run() {
            StackInfo.stackStringifyHandlers.add(this);
            try {
                for (String marker : List.of("gtFluidName", "neiFluidName")) {
                    tag.setString(marker, "water");
                    tag.setInteger("Count", 250);
                    check(250, 10000);
                    check(250, 5000);
                    tag.setLong("Count", 250);
                    check(250, 5000);
                    tag.setLong("Count", 3000000000L);
                    check(3000000000L, 10000);
                    tag.removeTag(marker);
                }
                final List<Port<?>> ports = new ArrayList<>();
                NeiSlots.add(ports, new PositionedStack(new ItemStack(Items.water_bucket), 0, 0));
                assertSame(
                    RecipePropertyAPI.ITEM,
                    ports.get(0)
                        .getType());
                assertEquals(
                    1,
                    ports.get(0)
                        .amount());
            } finally {
                StackInfo.stackStringifyHandlers.remove(this);
            }
        }

        private void check(long litres, int chance) {
            final List<Port<?>> ports = new ArrayList<>();
            final PositionedStack slot = new PositionedStack(new ItemStack(Items.paper), 0, 0);
            slot.setChance(chance);
            NeiSlots.add(ports, slot);
            assertEquals(1, ports.size());
            final Port<?> port = ports.get(0);
            assertSame(RecipePropertyAPI.FLUID, port.getType(), tag.toString());
            assertEquals("fluid:water", port.key());
            assertEquals(litres, port.amount());
            assertEquals(litres * chance / 10000.0, port.amount() * port.getChance());
        }
    }
}

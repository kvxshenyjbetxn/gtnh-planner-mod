package com.gtnhplanner.data.flowchart;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.data.properties.ResourceProperty;
import com.gtnhplanner.harness.GtnhFlowLoader;
import com.gtnhplanner.harness.TestIngredients;

class CraftingReturnsTest {

    // Test items use Forge's normal Item.setContainerItem contract without a running game or registry.
    private final Item bucket = new Item(), bottle = new Item();
    private final Item water = new Item().setContainerItem(bucket), juice = new Item().setContainerItem(bottle);
    private final Item product = new Item(), dry = new Item();
    private final ResourceProperty<ItemStack> items = ResourceProperty.builder("grid", new ItemStack(product))
        .amountExtractor(s -> s.stackSize)
        .amountUpdater((s, n) -> s.stackSize = n)
        .connectionChecker((a, b) -> a.isItemEqual(b) && ItemStack.areItemStackTagsEqual(a, b))
        .keyExtractor(s -> Integer.toString(System.identityHashCode(s.getItem())))
        .copier(ItemStack::copy)
        .build();

    private Node grid(final List<CraftingReturns.Square> squares, final int shownBuckets) {
        GtnhFlowLoader.ensureDefaultMachineProfile();
        final Node n = new Node(UUID.randomUUID(), 0, 0);
        for (final var square : squares) {
            final var input = new Port<>(
                items,
                square.original()
                    .copy(),
                1f);
            input.setAlternatives(square.choices());
            n.inputs.add(input);
        }
        Node.deduplicate(n.inputs, false);
        n.outputs.add(new Port<>(items, new ItemStack(product), 1f));
        if (shownBuckets > 0) n.outputs.add(new Port<>(items, new ItemStack(bucket, shownBuckets), 1f));
        n.properties.put(CraftingReturns.GRID, new CraftingReturns(squares, items));
        n.applyPicks();
        return n;
    }

    private CraftingReturns.Square square(final Item item, final int count, final Item... choices) {
        final ItemStack own = new ItemStack(item, count);
        final List<ItemStack> alternatives = new ArrayList<>();
        alternatives.add(own);
        for (final Item alternative : choices) alternatives.add(new ItemStack(alternative));
        return new CraftingReturns.Square(own, alternatives);
    }

    @Test
    void bucketsCountPerSquareAndAlreadyDisplayedReturnsCountOnce() {
        final var single = grid(List.of(square(water, 1)), 0);
        assertEquals(
            1,
            single.outputs.get(1)
                .getAmount());
        assertSame(
            bucket,
            ((ItemStack) single.outputs.get(1)
                .getValue()).getItem());
        final var recipe = List.of(square(water, 2), square(water, 1));
        for (final int listed : new int[] { 0, 1, 3, 4 }) {
            final Node n = grid(recipe, listed);
            n.applyPicks();
            assertEquals(2, n.outputs.size());
            assertEquals(
                Math.max(3, listed),
                n.outputs.get(1)
                    .getAmount());
        }
    }

    @Test
    void pickingAnIngredientMovesSurvivingReturnsWithWiresPinsAndDrawerDots() {
        final Node n = grid(List.of(square(water, 1, dry), square(juice, 1)), 0);
        final Graph graph = new Graph();
        graph.addNode(n);
        final Node sink = new Node(UUID.randomUUID(), 0, 0);
        sink.inputs.add(TestIngredients.port("bottle", 1));
        graph.addNode(sink);
        final Edge wire = new Edge(UUID.randomUUID(), n.id, sink.id, 2, 0);
        graph.addEdge(wire);
        final Drawer d = new Drawer(Drawer.Kind.PRODUCT, "bottle");
        d.addLink(new Drawer.Link(n.id, 2).withWaypoints(List.of(new int[] { 15, 35 })));
        graph.addDrawer(d);
        n.targetOutputRates.put(1, 2.0);
        n.targetOutputRates.put(2, 3.0);
        assertTrue(graph.pickInput(n, 0, items.key(new ItemStack(dry))));
        assertEquals(2, n.outputs.size());
        assertSame(
            bottle,
            ((ItemStack) n.outputs.get(1)
                .getValue()).getItem());
        assertEquals(Map.of(1, 3.0), n.targetOutputRates);
        assertEquals(1, wire.sourceOutputIndex);
        assertEquals(
            1,
            d.getLinks()
                .getFirst()
                .portIndex());
        assertArrayEquals(
            new int[] { 15, 35 },
            d.getLinks()
                .getFirst()
                .waypoints()
                .getFirst());
        assertTrue(graph.pickInput(n, 0, null));
        assertEquals(3, n.outputs.size());
        assertSame(
            bucket,
            ((ItemStack) n.outputs.get(1)
                .getValue()).getItem());
        assertEquals(2, wire.sourceOutputIndex);
    }

    @Test
    void changingToAnotherFilledContainerChangesItsReturn() {
        final Node n = grid(List.of(square(water, 2, juice)), 0);
        assertTrue(n.pickInput(0, items.key(new ItemStack(juice))));
        assertEquals(2, n.outputs.size());
        assertSame(
            bottle,
            ((ItemStack) n.outputs.get(1)
                .getValue()).getItem());
        assertEquals(
            2,
            n.outputs.get(1)
                .getAmount());
    }
}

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
        return new CraftingReturns.Square(0, own, alternatives);
    }

    @Test
    void acceptsNineAlignedSquaresOnceAndRejectsMalformedCoordinates() {
        final boolean[] taken = new boolean[9];
        for (int i = 0; i < 9; i++) {
            final int x = 25 + i % 3 * 18, y = 6 + i / 3 * 18;
            assertEquals(i, CraftingReturns.cell(x, y, taken));
            assertEquals(-1, CraftingReturns.cell(x, y, taken));
        }
        for (int x : new int[] { 7, 24, 26, 62, 79 }) assertEquals(-1, CraftingReturns.cell(x, 6, new boolean[9]));
        for (int y : new int[] { -12, 5, 7, 43, 60 }) assertEquals(-1, CraftingReturns.cell(25, y, new boolean[9]));
    }

    @Test
    void reloadAndCopyKeepTheContainerWhenNeiRotatesItsDefault() {
        final Node saved = grid(List.of(square(juice, 1, water, dry)), 0);
        final PortLayout layout = PortLayout.of(saved);
        final Node loaded = grid(List.of(square(water, 1, dry, juice)), 0);
        layout.restorePicks(loaded);
        assertEquals(
            saved.inputs.get(0)
                .key(),
            loaded.inputs.get(0)
                .key());
        assertEquals(
            saved.outputs.get(1)
                .key(),
            loaded.outputs.get(1)
                .key());
        assertEquals(
            1,
            layout.to(loaded)
                .index(false, 1));
        assertEquals(
            0,
            layout.to(loaded)
                .index(true, 0));
        final Node copy = grid(List.of(square(dry, 1, water, juice)), 0);
        copy.inputPicks.putAll(saved.picksForCopy());
        copy.applyPicks();
        assertEquals(
            saved.outputs.get(1)
                .key(),
            copy.outputs.get(1)
                .key());
        assertTrue(saved.pickInput(0, items.key(new ItemStack(dry))));
        loaded.inputPicks.putAll(saved.inputPicks);
        layout.restorePicks(loaded);
        assertEquals(1, loaded.outputs.size());
    }

    @Test
    void rotatingSlotsNeverStealAnExactMatchOrGuessAnAmbiguousOne() {
        final Node both = grid(List.of(square(water, 1, juice), square(dry, 1, juice)), 0);
        final PortLayout ambiguous = PortLayout.of(grid(List.of(square(juice, 1, water, dry)), 0));
        assertEquals(
            -1,
            ambiguous.to(both)
                .index(true, 0));
        final Node one = grid(List.of(square(water, 1, dry, juice)), 0);
        assertEquals(
            -1,
            PortLayout.of(both)
                .to(one)
                .index(true, 1));
        assertEquals(
            0,
            PortLayout.of(both)
                .to(one)
                .index(true, 0));
        final Node merged = grid(List.of(square(juice, 1, water, dry)), 0);
        assertArrayEquals(
            new int[] { -1, -1 },
            PortLayout.of(both)
                .to(merged)
                .inputs());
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
    void crafterQueuesStacksOnceEvenWhenThePageDeclaresTheReturn() {
        final var n = grid(List.of(square(water, 1, dry), square(juice, 1)), 1);
        final var ctx = new com.gtnhplanner.data.RecipeContext(n.properties);
        assertEquals(2, CraftingReturns.returnStacks(ctx));
        assertTrue(n.pickInput(0, items.key(new ItemStack(dry))));
        assertEquals(1, CraftingReturns.returnStacks(ctx));
        final var merged = grid(List.of(square(water, 1), square(water, 1)), 0);
        assertEquals(1, CraftingReturns.returnStacks(new com.gtnhplanner.data.RecipeContext(merged.properties)));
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

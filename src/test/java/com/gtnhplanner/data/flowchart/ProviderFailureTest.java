package com.gtnhplanner.data.flowchart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.data.properties.PropertyProvider;
import com.gtnhplanner.data.properties.RecipeProperty;
import com.gtnhplanner.harness.GtnhFlowLoader;
import com.gtnhplanner.harness.TestIngredients;

import codechicken.nei.recipe.IRecipeHandler;

class ProviderFailureTest {

    private static final IRecipeHandler HANDLER = (IRecipeHandler) Proxy.newProxyInstance(
        IRecipeHandler.class.getClassLoader(),
        new Class<?>[] { IRecipeHandler.class },
        (proxy, method, args) -> null);

    @Test
    void continuesPastRejectedBrokenAndIncompatibleProviders() {
        final PropertyProvider missing = new PropertyProvider() {

            @Override
            public void register() {}

            @Override
            public boolean canCraft(final IRecipeHandler handler, final int index) {
                throw new NoClassDefFoundError();
            }
        };
        final PropertyProvider broken = new PropertyProvider() {

            @Override
            public void register() {}

            @Override
            public boolean canCraft(final IRecipeHandler handler, final int index) {
                throw new IllegalStateException();
            }
        };
        final PropertyProvider selected = new PropertyProvider() {

            @Override
            public void register() {}

            @Override
            public boolean canCraft(final IRecipeHandler handler, final int index) {
                return index == 3;
            }
        };
        final var candidates = List.of(missing, broken, selected);
        assertEquals(2, PropertyProvider.firstCraftable(candidates, HANDLER, 3));
        assertEquals(-1, PropertyProvider.firstCraftable(candidates, HANDLER, 4));
    }

    @Test
    void partialExtractionLeavesTheLivePortsPropertiesPinsAndWireIntact() {
        final var chart = GtnhFlowLoader.parse(
            "failure",
            "- {m: maker, dur: 1, I: {ore: 1}, O: {dust: 1}}\n" + "- {m: press, dur: 2, I: {dust: 1}, O: {plate: 1}}");
        final Node live = chart.machine(1);
        final var input = live.inputs.getFirst();
        final var output = live.outputs.getFirst();
        final var properties = Map.copyOf(live.properties);
        final var wires = List.copyOf(
            chart.graph()
                .getEdges());
        assertFalse(wires.isEmpty());
        live.targetOutputRates.put(0, 3.0);
        final List<PortLayout> captured = new ArrayList<>();
        live.captureLegacySlots = captured::add;
        final PortLayout layout = new PortLayout(List.of(), List.of("sheet"));
        final PropertyProvider provider = new PropertyProvider() {

            @Override
            public void register() {}

            @Override
            public Map<RecipeProperty<?>, Object> extract(final Node staging, final IRecipeHandler handler,
                final int index) {
                staging.inputs.add(TestIngredients.port("broken input", 2));
                staging.outputs.add(TestIngredients.port("broken output", 3));
                staging.properties.put(GtnhFlowLoader.DURATION_TICKS, 4);
                staging.genericSlots = true;
                staging.captureLegacySlots.accept(layout);
                assertSame(input, live.inputs.getFirst());
                assertEquals(properties, live.properties);
                throw new NoSuchMethodError("optional provider version");
            }
        };
        assertFalse(live.readProvider(provider, HANDLER, 2));
        assertFalse(live.genericSlots);
        assertTrue(captured.isEmpty());
        assertSame(input, live.inputs.getFirst());
        assertSame(output, live.outputs.getFirst());
        assertEquals(properties, live.properties);
        assertEquals(Map.of(0, 3.0), live.targetOutputRates);
        assertEquals(
            wires,
            List.copyOf(
                chart.graph()
                    .getEdges()));

        final PropertyProvider working = new PropertyProvider() {

            @Override
            public void register() {}

            @Override
            public Map<RecipeProperty<?>, Object> extract(final Node staging, final IRecipeHandler handler,
                final int index) {
                staging.outputs.add(TestIngredients.port("sheet", 2));
                staging.genericSlots = true;
                staging.captureLegacySlots.accept(layout);
                return Map.of(GtnhFlowLoader.DURATION_TICKS, 5);
            }
        };
        assertTrue(live.readProvider(working, HANDLER, 2));
        assertTrue(live.genericSlots);
        assertEquals(List.of(layout), captured);
        assertTrue(live.inputs.isEmpty());
        assertEquals(
            "sheet",
            live.outputs.getFirst()
                .key());
        assertEquals(5, live.properties.get(GtnhFlowLoader.DURATION_TICKS));
    }
}

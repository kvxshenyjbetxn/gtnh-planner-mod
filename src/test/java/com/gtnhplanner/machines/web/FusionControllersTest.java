package com.gtnhplanner.machines.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class FusionControllersTest {

    private static Web.Recipe helium(final double startup) {
        final Web.Recipe recipe = MapRecipes.recipe("gt.recipe.fusionreactor", 1920, 16, 0);
        recipe.metadata.addProperty("fusionStartupEu", startup);
        final Web.Resource plasma = new Web.Resource();
        plasma.kind = "fluid";
        plasma.id = "plasma.helium";
        plasma.amount = 125;
        recipe.outputs = List.of(plasma);
        return recipe;
    }

    private static NodeMath.Result run(final Web.Recipe recipe, final String id) {
        final Web.Node node = MapRecipes.node(id, "EV", Map.of());
        node.hatchAmps = 1.0;
        return NodeMath.compute(recipe, node);
    }

    @Test
    void heliumUsesTheSelectedControllerEvenWithSavedEvHatches() {
        final Web.Recipe recipe = helium(60_000_000);
        assertEquals(
            156.25,
            run(recipe, "fusion-control-computer-mk-i").outputsPerSecond()
                .getFirst());
        assertEquals(
            40_000,
            run(recipe, "fusiontech-mk-v").outputsPerSecond()
                .getFirst());
        assertEquals(
            12_800_000,
            run(recipe, "compact-fusion-computer-mk-v").outputsPerSecond()
                .getFirst());
        assertEquals(
            40_000,
            run(recipe, "FusionTech MK V").outputsPerSecond()
                .getFirst());
        assertEquals(
            Fusion.machine("compact-fusion-computer-mk-i"),
            Fusion.machine("Compact Fusion Computer MK-I Prototype"));
    }

    @Test
    void allTenControllersRespectTheirStartupLimit() {
        final String[] marks = { "i", "ii", "iii", "iv", "v" };
        final long[] limits = { 160_000_000L, 320_000_000L, 640_000_000L, 5_120_000_000L, 20_480_000_000L };
        assertEquals(
            10,
            RecipeRules.machineHandlers(helium(1))
                .size());
        for (int i = 0; i < marks.length; i++) {
            final String regular = (i < 3 ? "fusion-control-computer-mk-" : "fusiontech-mk-") + marks[i];
            for (final String id : List.of(regular, "compact-fusion-computer-mk-" + marks[i])) {
                final Fusion.Machine controller = Fusion.machine(id);
                assertEquals(i + 1, controller.mark(), id);
                assertEquals(!id.equals(regular), controller.compact(), id);
                final Web.Recipe allowed = helium(limits[i]), tooHigh = helium(limits[i] + 1);
                assertTrue(
                    RecipeRules.machineHandlers(allowed)
                        .stream()
                        .anyMatch(h -> id.equals(h.id)),
                    id);
                assertFalse(run(allowed, id).stalled(), id);
                assertTrue(run(tooHigh, id).stalled(), id);
                if (i < 4) assertFalse(
                    RecipeRules.machineHandlers(tooHigh)
                        .stream()
                        .anyMatch(h -> id.equals(h.id)),
                    id);
            }
        }
    }
}

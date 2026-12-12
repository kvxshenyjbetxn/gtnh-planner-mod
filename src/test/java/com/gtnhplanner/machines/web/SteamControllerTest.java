package com.gtnhplanner.machines.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class SteamControllerTest {

    @Test
    void stockProcessorsAcceptLvAndRefuseMvOnEitherPressureBuild() {
        final Map<String, String> controllers = Map.of(
            "gt.recipe.macerator",
            "steam-grinder",
            "gt.recipe.compressor",
            "steam-squasher",
            "gt.recipe.centrifuge",
            "steam-separator",
            "gt.recipe.orewasher",
            "steam-purifier",
            "gt.recipe.hammer",
            "steam-presser",
            "gt.recipe.multimixer",
            "steam-blender",
            "gt.recipe.alloysmelter",
            "steam-fuser",
            "smelting",
            "steam-hearth");
        for (final var entry : controllers.entrySet()) for (final String pressure : List.of("normal", "high")) {
            final Web.Node node = MapRecipes.node(entry.getValue(), "IV", Map.of("steamPressure", pressure));
            final Web.Recipe low = MapRecipes.recipe(entry.getKey(), 32, 200, 0);
            final Web.Resource product = new Web.Resource();
            product.amount = 1;
            low.outputs = List.of(product);
            final NodeMath.Result running = NodeMath.compute(low, node);
            assertFalse(running.stalled(), entry.getValue());
            assertTrue(
                running.outputsPerSecond()
                    .get(0) > 0);
            assertTrue(
                PowerReport.steam(low, node)
                    .drawSteamPerTick() > 0);

            final Web.Recipe high = MapRecipes.recipe(entry.getKey(), 120, 200, 0);
            high.outputs = List.of(product);
            final NodeMath.Result stopped = NodeMath.compute(high, node);
            assertTrue(stopped.stalled(), entry.getValue());
            assertTrue(
                stopped.stall()
                    .contains("LV (32 EU/t)"));
            assertEquals(0, stopped.operationsPerSecond());
            assertEquals(List.of(0.0), stopped.outputsPerSecond());
            assertNull(PowerReport.steam(high, node));
        }
        assertNull(PowerReport.steamStall("Steam Water Pump", 8));
        assertNotNull(PowerReport.steamStall("Steam Water Pump", 9));
    }
}

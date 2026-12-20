package com.gtnhplanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.data.MachineProfile;
import com.gtnhplanner.data.MachineProfileRegistry;
import com.gtnhplanner.data.Settings;
import com.gtnhplanner.data.effect.EffectResult;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.PinRule;
import com.gtnhplanner.data.flowchart.balancer.Balancer;
import com.gtnhplanner.data.flowchart.balancer.SolveInput;
import com.gtnhplanner.data.provider.AE2Provider.TileMolecularAssembler;
import com.gtnhplanner.harness.GtnhFlowLoader;
import com.gtnhplanner.harness.TestIngredients;
import com.gtnhplanner.machines.CommonRecipes;

class CommonRecipesTest {

    @Test
    void assemblerKeepsFractionalPowerAndCapsAcceleration() {
        assertEquals(
            10,
            TileMolecularAssembler.run(0)
                .duration());
        assertEquals(
            100,
            TileMolecularAssembler.run(0)
                .draw()
                .perCraft());
        final var accelerated = TileMolecularAssembler.run(4);
        assertEquals(4, accelerated.duration());
        assertEquals(
            62.5,
            accelerated.draw()
                .perTick());
        assertEquals(
            250,
            accelerated.draw()
                .perCraft());
        assertEquals(
            2,
            TileMolecularAssembler.run(6)
                .duration());
    }

    @Test
    void savedHostWithDefaultUpgradesResetsOtherSharedSections() {
        GtnhFlowLoader.ensureDefaultMachineProfile();
        final var host = new Node(UUID.randomUUID(), 0, 0).machineConfig;
        final var section = new Node(UUID.randomUUID(), 0, 0).machineConfig;
        host.profileId = "enderio:crafter";
        host.settings.remove("crafter_capacitor");
        section.settings.put("crafter_capacitor", "Octadic");
        section.settings.put("duration_ticks", 70);
        section.setMachineCount(3);
        section.shareMachineFrom(host);
        assertEquals(host.profileId, section.profileId);
        assertEquals("Basic", section.settings.getOrDefault("crafter_capacitor", "Basic"));
        assertEquals(70, section.getInt("duration_ticks"));
        assertEquals(3, section.getMachineCount());
        host.settings.put("crafter_capacitor", "Double-Layer");
        section.shareMachineFrom(host);
        assertEquals("Double-Layer", section.getString("crafter_capacitor"));
    }

    @Test
    void crafterWaitsPastTheCapacitorDelayAndChargesOnce() {
        for (final String cap : new String[] { "Basic", "Double-Layer", "Octadic" }) {
            final int ticks = cap.equals("Basic") ? 21 : cap.equals("Double-Layer") ? 11 : 3;
            final EffectResult effect = CommonRecipes.crafter(cap, 4000, 0);
            assertEquals(ticks, effect.duration());
            assertEquals(
                "RF",
                effect.draw()
                    .unit());
            assertEquals(
                4000,
                effect.draw()
                    .perTick() * ticks,
                1e-8);
            assertEquals(0, effect.energy());
        }
        assertEquals(
            200,
            CommonRecipes.crafter("Basic", 200, 0)
                .draw()
                .perCraft());
    }

    @Test
    void crafterEmptiesOneStackOfReturnsPerExtraCycleWithoutChargingAgain() {
        for (int stacks = 0; stacks <= 2; stacks++) {
            final var effect = CommonRecipes.crafter("Basic", 4000, stacks);
            assertEquals(21 * (stacks + 1), effect.duration());
            assertEquals(
                4000.0 / effect.duration(),
                effect.draw()
                    .perTick(),
                1e-9);
        }
    }

    @Test
    void steamIsPerBatchAndSolvedRatesScaleWithOvens() {
        GtnhFlowLoader.ensureDefaultMachineProfile();
        MachineProfileRegistry.register(
            new MachineProfile(
                "test:oven",
                "Steam Oven",
                java.util.List.of(Settings.STEAM_OVEN_BATCH.def()),
                (s, ctx) -> CommonRecipes.oven(MachineProfile.getInt(s, Settings.STEAM_OVEN_BATCH.key(), 1))));
        final Graph g = new Graph();
        final Node n = new Node(UUID.randomUUID(), 0, 0);
        n.machineName = "Steam Oven";
        n.inputs.add(TestIngredients.port("sand", 1));
        n.outputs.add(TestIngredients.port("glass", 1));
        g.addNode(n);
        n.machineConfig.profileId = "test:oven";
        n.machineConfig.settings.put(Settings.TICK_MODIFIER.key(), 150);
        for (int count : new int[] { 1, 2 }) for (int size : new int[] { 0, 1, 5, 9, 10 }) {
            PinRule.set(n, PinRule.EXACT, count);
            n.machineConfig.setInt(Settings.STEAM_OVEN_BATCH.key(), size);
            final var effect = n.machineConfig.computeEffect(n.properties);
            final var line = Balancer.solve(SolveInput.of(g))
                .nodeBalances()
                .get(n.id);
            final double rate = count * Math.max(1, Math.min(size, 9)) * 0.078125;
            assertEquals(256, effect.duration());
            assertEquals(
                8000,
                effect.draw()
                    .perCraft());
            assertEquals(
                625 * count,
                effect.draw()
                    .perTick() * 20
                    * line.operations(),
                1e-7);
            assertEquals(rate, line.inputPerSecond(0), 1e-7);
            assertEquals(rate, line.outputPerSecond(0), 1e-7);
        }
    }

    @Test
    void hardModeAndSupplyTierAreSeparateFromArcYield() {
        assertFalse(CommonRecipes.arcBonus("tile.oreCoal", "item.coal"));
        assertFalse(CommonRecipes.arcBonus("item.dustIron", "item.ingotIron"));
        for (String key : new String[] { "Ore", "Raw", "moon", "mars", "SHARD" })
            assertTrue(CommonRecipes.arcBonus("tile." + key, "item.ingotIron"));
        final var basic = CommonRecipes.electric(false, true, 2, true);
        assertEquals(130, basic.duration());
        assertEquals(
            60,
            basic.draw()
                .perTick());
        assertEquals(1, basic.outputMultiplier(0));
        final var arc = CommonRecipes.electric(true, true, 1, true);
        assertEquals(100, arc.duration());
        assertEquals(
            90,
            arc.draw()
                .perTick());
        assertEquals(2, arc.outputMultiplier(0));
        final var tierTwo = CommonRecipes.electric(true, true, 2, false);
        assertEquals(66, tierTwo.duration());
        assertEquals(1, tierTwo.outputMultiplier(0));
        assertEquals(
            5940,
            tierTwo.draw()
                .perCraft());
        assertEquals(0, tierTwo.energy());
        assertEquals(
            45,
            CommonRecipes.electric(false, false, 1, false)
                .draw()
                .perTick());
        assertEquals(
            60,
            CommonRecipes.electric(true, false, 1, false)
                .draw()
                .perTick());
    }

    @Test
    void cinderLogSpeedResetsAtTwoHundredAndOnlyEligibleProductsMultiply() {
        assertEquals(
            200,
            CommonRecipes.cinder(-1, true)
                .duration());
        assertEquals(
            200,
            CommonRecipes.cinder(1, true)
                .duration());
        assertEquals(
            40,
            CommonRecipes.cinder(10, true)
                .duration());
        assertEquals(
            34,
            CommonRecipes.cinder(12, true)
                .duration());
        assertEquals(
            133.55555555556,
            CommonRecipes.cinder(3, true)
                .duration(),
            1e-7);
        assertEquals(
            1.5,
            CommonRecipes.cinder(15, true)
                .outputMultiplier(0));
        assertEquals(
            2.6,
            CommonRecipes.cinder(27, true)
                .outputMultiplier(0));
        for (int logs = 0; logs <= 26; logs++) {
            final var ordinary = CommonRecipes.cinder(logs, false);
            assertEquals(
                ordinary.duration(),
                CommonRecipes.cinder(logs, true)
                    .duration());
            assertEquals(1, ordinary.outputMultiplier(0));
            assertEquals(1, ordinary.inputMultiplier(0));
        }
    }
}

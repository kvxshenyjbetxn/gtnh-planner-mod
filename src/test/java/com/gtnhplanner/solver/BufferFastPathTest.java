package com.gtnhplanner.solver;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.data.flowchart.balancer.Balancer;
import com.gtnhplanner.data.flowchart.balancer.BufferModels;
import com.gtnhplanner.data.flowchart.balancer.SolveInput;

class BufferFastPathTest {

    private static void compare(SolveInput input, Balancer.Cache cache) {
        var pairs = BufferModels.solve(input, false);
        var automatic = Balancer.solveWithAlternatives(input, cache, () -> false);
        assertInstanceOf(Balancer.Answer.Solved.class, automatic);
        var diff = SolverCorpus.differences(SolverCorpus.digest(pairs), SolverCorpus.digest(automatic));
        assertTrue(diff.isEmpty(), diff::toString);
    }

    @Test
    void tinyBuffersAndAlternativeAllocationsKeepPairs() {
        for (int n : new int[] { 1, 2, 4 }) {
            var small = BufferFlowBench.fanout(n, n, true);
            assertFalse(BufferModels.compact(small));
            compare(small, null);
        }
        var choice = BufferFlowBench.fanout(8, 8, false);
        assertFalse(BufferModels.compact(choice));
        compare(choice, null);
    }

    @Test
    void shortageAndSurplusFallBackEvenWithAllCountsPinned() {
        for (int n : new int[] { 7, 9 }) {
            var fixed = BufferFlowBench.fanout(10, n, true);
            assertFalse(BufferModels.compact(fixed));
            compare(fixed, null);
        }
    }

    @Test
    void aLastUnpinnedMakerHasOnlyOneFeasibleRate() {
        var fixed = BufferFlowBench.fanout(8, 8, true);
        var machines = new ArrayList<>(fixed.machines());
        machines.set(
            0,
            BufferFlowBench.fanout(8, 8, false)
                .machines()
                .get(0));
        var input = new SolveInput(fixed.mode(), null, machines, List.of(), List.of(), fixed.drawers(), Map.of());
        assertTrue(BufferModels.compact(input));
        compare(input, null);
        // Another path at the same port leaves a choice between that path and the buffer.
        var edge = new SolveInput.EdgeIn(
            new UUID(2, 2),
            machines.get(0)
                .id(),
            0,
            machines.get(8)
                .id(),
            0);
        var wired = new SolveInput(fixed.mode(), null, machines, List.of(edge), List.of(), fixed.drawers(), Map.of());
        assertFalse(BufferModels.compact(wired));
        compare(wired, null);
    }

    @Test
    void unrelatedLargeRatesCannotEraseOnlyOneSideAtMerge() {
        var both = SolverCorpus.tile(BufferFlowBench.fanout(8, 8, true), 2);
        Map<UUID, Double> pins = new java.util.HashMap<>();
        for (int i = 0; i < 8; i++) pins.put(
            both.machines()
                .get(i)
                .id(),
            i == 0 ? 8.0 : 0.0);
        for (int i = 16; i < 32; i++) pins.put(
            both.machines()
                .get(i)
                .id(),
            2e11);
        compare(new SolveInput(both.mode(), null, both.machines(), List.of(), List.of(), both.drawers(), pins), null);
    }

    @Test
    void weightedAndRetainingBuffersKeepPairFlowsBesideACachedCompactIsland() {
        var dense = BufferFlowBench.fanout(8, 8, true);
        var both = SolverCorpus.tile(dense, 2);
        var cache = new Balancer.Cache();
        compare(both, cache);
        var d = dense.drawers()
            .getFirst();
        var takers = new ArrayList<>(d.takers());
        takers.set(
            0,
            takers.get(0)
                .withWeight(3.0));
        for (int percent : new int[] { 0, 25 }) {
            var configured = new SolveInput.DrawerIn(
                d.id(),
                d.label(),
                d.kind(),
                d.rule(),
                d.rate(),
                d.links(),
                percent == 0 ? takers : d.takers(),
                percent);
            var input = new SolveInput(
                dense.mode(),
                null,
                dense.machines(),
                List.of(),
                List.of(),
                List.of(configured),
                Map.of());
            assertFalse(BufferModels.compact(input));
            compare(
                new SolveInput(
                    both.mode(),
                    null,
                    both.machines(),
                    List.of(),
                    List.of(),
                    List.of(
                        configured,
                        both.drawers()
                            .get(1)),
                    Map.of()),
                cache);
        }
    }

    @Test
    void cachedMixedIslandsReassembleUsingTheirOwnFlowIds() {
        var dense = BufferFlowBench.fanout(8, 8, true);
        assertTrue(BufferModels.compact(dense));
        var both = SolverCorpus.tile(dense, 2);
        var machines = new ArrayList<>(both.machines());
        var variable = BufferFlowBench.fanout(8, 8, false);
        for (int i = 0; i < 8; i++) machines.set(
            i,
            variable.machines()
                .get(i));
        var mixed = new SolveInput(dense.mode(), null, machines, List.of(), List.of(), both.drawers(), Map.of());
        var cache = new Balancer.Cache();
        compare(both, cache);
        compare(mixed, cache);
        compare(both, cache);
    }
}

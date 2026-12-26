package com.gtnhplanner.solver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.data.flowchart.Drawer;
import com.gtnhplanner.data.flowchart.balancer.BalanceMode;
import com.gtnhplanner.data.flowchart.balancer.Balancer;
import com.gtnhplanner.data.flowchart.balancer.BufferModels;
import com.gtnhplanner.data.flowchart.balancer.SolveInput;

class BufferFastPathTest {

    private static final UUID BUFFER = new UUID(0, 1);

    static SolveInput fanout(int sources, int sinks, boolean pinMakers) {
        List<SolveInput.Machine> machines = new ArrayList<>();
        List<Drawer.Link> makers = new ArrayList<>(), takers = new ArrayList<>();
        List<SolveInput.PortIn> port = List.of(new SolveInput.PortIn(1, 1, 1, 0, "Dust", false));
        for (int i = 0; i < sources + sinks; i++) {
            UUID id = new UUID(1, i);
            boolean maker = i < sources;
            machines.add(
                new SolveInput.Machine(
                    id,
                    "Machine " + i,
                    20,
                    0,
                    1,
                    maker ? List.of() : port,
                    maker ? port : List.of(),
                    !maker || pinMakers,
                    1,
                    Map.of(),
                    Map.of()));
            (maker ? makers : takers).add(new Drawer.Link(id, 0));
        }
        SolveInput.DrawerIn drawer = new SolveInput.DrawerIn(
            BUFFER,
            "Dust",
            Drawer.Kind.BUFFER,
            Drawer.Rule.ANY,
            0,
            makers,
            takers);
        return new SolveInput(BalanceMode.AUTO, null, machines, List.of(), List.of(), List.of(drawer), Map.of());
    }

    /** Same trade and least-flow cost, but changing the indices of tie weights can change which machine runs. */
    @Test
    void interchangeableMakersExposeTheTieBreakDifference() {
        SolveInput input = fanout(3, 1, false);
        for (boolean legs : new boolean[] { false, true }) {
            var answer = BufferModels.solve(input, legs);
            var view = assertInstanceOf(Balancer.Answer.Solved.class, answer).solution();
            assertEquals(0, view.openGates);
            assertEquals(1, view.totalInternalFlow, 1e-6);
            assertEquals(1, view.drawers.rate(BUFFER), 1e-6);
            int selected = legs ? 1 : 2;
            for (int i = 0; i < 3; i++) {
                double expected = i == selected ? 1 : 0;
                assertEquals(expected, view.extentsPerSecond.get(new UUID(1, i)), 1e-6);
                assertEquals(
                    expected,
                    view.drawers.ports()
                        .get(BUFFER)
                        .get(i)
                        .ratePerSecond(),
                    1e-6);
            }
        }
    }

    /** Even a stale drawer cannot turn excess A into missing B, or connect an unmatched resource. */
    @Test
    void mixedLinksConserveEachResourceSeparately() {
        var oneA = new SolveInput.PortIn(1, 1, 1, 0, "A", false);
        var twoA = new SolveInput.PortIn(2, 1, 1, 0, "A", false);
        var oneB = new SolveInput.PortIn(1, 1, 1, 1, "B", false);
        var twoB = new SolveInput.PortIn(2, 1, 1, 1, "B", false);
        var orphan = new SolveInput.PortIn(1, 1, 1, 2, "C", false);
        UUID from = new UUID(1, 0), to = new UUID(1, 1);
        var maker = new SolveInput.Machine(
            from,
            "Maker",
            20,
            0,
            1,
            List.of(),
            List.of(twoA, oneB, orphan),
            true,
            1,
            Map.of(),
            Map.of());
        var user = new SolveInput.Machine(
            to,
            "User",
            20,
            0,
            1,
            List.of(twoB, oneA),
            List.of(),
            true,
            1,
            Map.of(),
            Map.of());
        var drawer = new SolveInput.DrawerIn(
            BUFFER,
            "Mixed",
            Drawer.Kind.BUFFER,
            Drawer.Rule.ANY,
            0,
            List.of(new Drawer.Link(from, 0), new Drawer.Link(from, 1), new Drawer.Link(from, 2)),
            List.of(new Drawer.Link(to, 0), new Drawer.Link(to, 1), new Drawer.Link(to, 9)));
        var input = new SolveInput(
            BalanceMode.AUTO,
            null,
            List.of(maker, user),
            List.of(),
            List.of(),
            List.of(drawer),
            Map.of());
        var pairs = BufferModels.solve(input, false);
        var legs = BufferModels.solve(input, true);
        var view = assertInstanceOf(Balancer.Answer.Solved.class, legs).solution();
        assertEquals(2, view.drawers.rate(BUFFER), 1e-6);
        assertEquals(
            0,
            view.drawers.ports()
                .get(BUFFER)
                .get(2)
                .ratePerSecond(),
            1e-6);
        BufferParityTest.compare("mixed-links", input, pairs, legs);
    }

    private static void compare(SolveInput input, Balancer.Cache cache) {
        var pairs = BufferModels.solve(input, false);
        var automatic = Balancer.solveWithAlternatives(input, cache, () -> false);
        assertInstanceOf(Balancer.Answer.Solved.class, automatic);
        BufferParityTest.compareProduction("automatic", pairs, automatic);
    }

    @Test
    void tinyBuffersAndAlternativeAllocationsKeepPairs() {
        for (int n : new int[] { 1, 2, 4 }) {
            var small = fanout(n, n, true);
            assertFalse(BufferModels.compact(small));
            compare(small, null);
        }
        var choice = fanout(8, 8, false);
        assertFalse(BufferModels.compact(choice));
        compare(choice, null);
    }

    @Test
    void shortageAndSurplusFallBackEvenWithAllCountsPinned() {
        for (int n : new int[] { 7, 9 }) {
            var fixed = fanout(10, n, true);
            assertFalse(BufferModels.compact(fixed));
            compare(fixed, null);
        }
    }

    @Test
    void aLastUnpinnedMakerHasOnlyOneFeasibleRate() {
        var fixed = fanout(8, 8, true);
        var machines = new ArrayList<>(fixed.machines());
        machines.set(
            0,
            fanout(8, 8, false).machines()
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
        var both = SolverCorpus.tile(fanout(8, 8, true), 2);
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
        var dense = fanout(8, 8, true);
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
        var dense = fanout(8, 8, true);
        assertTrue(BufferModels.compact(dense));
        var both = SolverCorpus.tile(dense, 2);
        var machines = new ArrayList<>(both.machines());
        var variable = fanout(8, 8, false);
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

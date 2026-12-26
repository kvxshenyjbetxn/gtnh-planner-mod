package com.gtnhplanner.solver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import com.google.gson.Gson;
import com.gtnhplanner.data.flowchart.Drawer;
import com.gtnhplanner.data.flowchart.balancer.BalanceMode;
import com.gtnhplanner.data.flowchart.balancer.Balancer;
import com.gtnhplanner.data.flowchart.balancer.PortRef;
import com.gtnhplanner.data.flowchart.balancer.SolutionView;
import com.gtnhplanner.data.flowchart.balancer.SolveInput;
import com.gtnhplanner.data.flowchart.balancer.UpToReason;
import com.gtnhplanner.dev.SolveInputJson;

/** The same shared vectors split a fixed supply among users and a fixed demand among makers. */
class WeightedBufferTest {

    private static final UUID BUFFER = new UUID(0, 1), FIXED = new UUID(0, 2);
    private static final double EPS = 1e-6;

    private static final class Vector {

        String name;
        int available;
        Double[] weights;
        int[] caps;
        double retainedPercent, retained;
        double[] expected;
    }

    private static UUID branch(int index) {
        return new UUID(1, index);
    }

    /** One second per craft, one item per machine. A zero count pin blocks without disconnecting the port. */
    private static SolveInput.Machine machine(UUID id, boolean input, int pin) {
        var port = List.of(new SolveInput.PortIn(1, 1, 1, 0, "Dust", false));
        return new SolveInput.Machine(
            id,
            "Machine " + id,
            20,
            0,
            1,
            input ? port : List.of(),
            input ? List.of() : port,
            pin >= 0,
            Math.max(0, pin),
            Map.of(),
            Map.of());
    }

    private static SolveInput plan(boolean downstream, int available, Double[] weights, int[] caps, boolean upTo,
        double retainedPercent) {
        List<SolveInput.Machine> machines = new ArrayList<>();
        List<SolveInput.PoolIn> pools = new ArrayList<>();
        List<Drawer.Link> branches = new ArrayList<>();
        List<Drawer.Link> fixed = List.of(new Drawer.Link(FIXED, 0));
        // The upstream case asks for the deliverable amount and caps combined production at the gross amount.
        int demand = (int) Math.round(available * (1 - retainedPercent / 100));
        machines.add(machine(FIXED, !downstream, downstream ? available : demand));
        for (int i = 0; i < weights.length; i++) {
            int cap = caps == null ? -1 : caps[i];
            machines.add(machine(branch(i), downstream, cap == 0 ? 0 : -1));
            if (cap > 0) pools.add(new SolveInput.PoolIn(List.of(branch(i)), cap, false, upTo));
            branches.add(new Drawer.Link(branch(i), 0).withWeight(weights[i]));
        }
        if (!downstream) pools.add(
            new SolveInput.PoolIn(
                branches.stream()
                    .map(Drawer.Link::nodeId)
                    .toList(),
                available));
        var buffer = new SolveInput.DrawerIn(
            BUFFER,
            "Dust",
            Drawer.Kind.BUFFER,
            Drawer.Rule.ANY,
            0,
            downstream ? fixed : branches,
            downstream ? branches : fixed,
            retainedPercent);
        return new SolveInput(BalanceMode.AUTO, null, machines, List.of(), pools, List.of(buffer), Map.of());
    }

    private static SolutionView solve(SolveInput input, Balancer.Cache cache) {
        return assertInstanceOf(Balancer.Answer.Solved.class, Balancer.solveWithAlternatives(input, cache, () -> false))
            .solution();
    }

    private static void check(SolutionView view, boolean downstream, double retained, double... expected) {
        assertEquals(
            expected.length + 1,
            view.drawers.ports()
                .get(BUFFER)
                .size(),
            "include idle branches");
        double net = Arrays.stream(expected)
            .sum();
        assertEquals(net, view.drawers.rate(BUFFER), EPS, "throughput");
        assertEquals(retained, view.drawers.retainedRate(BUFFER), EPS, "retained");
        assertEquals(
            net + (downstream ? retained : 0),
            view.drawers.portRate(BUFFER, new PortRef(FIXED, 0, !downstream)),
            EPS,
            "single port");
        for (int i = 0; i < expected.length; i++) {
            double gross = expected[i];
            if (!downstream && net > 0) gross *= (net + retained) / net;
            assertEquals(
                gross,
                view.drawers.portRate(BUFFER, new PortRef(branch(i), 0, downstream)),
                EPS,
                "branch " + i);
            assertEquals(gross, view.extentsPerSecond.get(branch(i)), EPS, "branch machine " + i);
        }
    }

    @TestFactory
    List<DynamicTest> sharedVectors() throws IOException {
        Vector[] vectors;
        try (var in = new InputStreamReader(
            getClass().getResourceAsStream("/weighted-buffers.json"),
            StandardCharsets.UTF_8)) {
            vectors = new Gson().fromJson(in, Vector[].class);
        }
        List<DynamicTest> tests = new ArrayList<>();
        for (boolean downstream : List.of(true, false)) for (Vector v : vectors) {
            tests.add(DynamicTest.dynamicTest((downstream ? "outputs " : "inputs ") + v.name, () -> {
                SolveInput input = plan(downstream, v.available, v.weights, v.caps, false, v.retainedPercent);
                check(solve(input, null), downstream, v.retained, v.expected);
                SolveInput back = SolveInputJson.read(SolveInputJson.write(input));
                assertEquals(input, back);
                check(solve(back, null), downstream, v.retained, v.expected);
            }));
        }
        return tests;
    }

    @Test
    void cachedPlanFollowsBlockingReopeningAndWeightOnlyEdits() {
        for (boolean downstream : List.of(true, false)) {
            var cache = new Balancer.Cache();
            var weights = new Double[] { 3.0, 1.0 };
            SolveInput open = plan(downstream, 40, weights, null, false, 0);
            SolveInput blocked = plan(downstream, 40, weights, new int[] { 40, 0 }, false, 0);
            check(solve(open, cache), downstream, 0, 30, 10);
            check(solve(blocked, cache), downstream, 0, 40, 0);
            check(solve(open, cache), downstream, 0, 30, 10);
            SolveInput edited = plan(downstream, 40, new Double[] { 5.0, 3.0 }, null, false, 0);
            assertNotEquals(open, edited);
            check(solve(edited, cache), downstream, 0, 25, 15);
        }
    }

    @Test
    void unsetBranchGetsOneShareWhileExplicitZeroClosesIt() {
        var cache = new Balancer.Cache();
        SolveInput unset = plan(true, 40, new Double[] { 3.0, null }, null, false, 0);
        SolveInput zero = plan(true, 40, new Double[] { 3.0, 0.0 }, null, false, 0);
        assertNotEquals(unset, zero);
        check(solve(unset, cache), true, 0, 30, 10);
        check(solve(zero, cache), true, 0, 40, 0);
    }

    @Test
    void chainedSplitsFollowSupplyOrDemandInEitherDrawerOrder() {
        for (boolean downstream : new boolean[] { true, false }) {
            for (int extra : new int[] { 0, 6 }) checkChain(downstream, extra);
        }
    }

    private static void checkChain(boolean downstream, int extra) {
        SolveInput base = plan(downstream, 40, new Double[] { 3.0, 1.0 }, null, false, 0);
        var machines = new ArrayList<>(base.machines());
        var port = downstream ? machines.get(1)
            .inputs()
            : machines.get(1)
                .outputs();
        machines.set(1, new SolveInput.Machine(branch(0), "Relay", 20, 0, 1, port, port, false, 0, Map.of(), Map.of()));
        machines.add(machine(branch(2), downstream, -1));
        machines.add(machine(branch(3), downstream, -1));
        List<Drawer.Link> feed = new ArrayList<>();
        feed.add(new Drawer.Link(branch(0), 0));
        if (extra > 0) {
            // The second drawer already has a positive budget before the relay starts.
            machines.add(machine(branch(4), !downstream, extra));
            feed.add(new Drawer.Link(branch(4), 0));
        }
        var shares = List
            .of(new Drawer.Link(branch(2), 0).withWeight(2.0), new Drawer.Link(branch(3), 0).withWeight(1.0));
        var first = base.drawers()
            .get(0);
        var second = new SolveInput.DrawerIn(
            new UUID(0, 3),
            "Relay buffer",
            Drawer.Kind.BUFFER,
            Drawer.Rule.ANY,
            0,
            downstream ? feed : shares,
            downstream ? shares : feed);
        for (var order : List.of(List.of(first, second), List.of(second, first))) {
            var view = solve(
                new SolveInput(BalanceMode.AUTO, null, machines, List.of(), List.of(), order, Map.of()),
                null);
            check(view, downstream, 0, 30, 10);
            assertEquals((30 + extra) * 2 / 3.0, view.extentsPerSecond.get(branch(2)), EPS);
            assertEquals((30 + extra) / 3.0, view.extentsPerSecond.get(branch(3)), EPS);
        }
    }

    @Test
    void retainedShareExcludesDirectWireAtTheSamePort() {
        SolveInput base = plan(true, 60, new Double[] { 3.0, 1.0 }, null, false, 25);
        var machines = new ArrayList<>(base.machines());
        machines.add(machine(branch(2), true, 20));
        var direct = new SolveInput.EdgeIn(new UUID(0, 4), FIXED, 0, branch(2), 0);
        var view = solve(
            new SolveInput(BalanceMode.AUTO, null, machines, List.of(direct), List.of(), base.drawers(), Map.of()),
            null);
        check(view, true, 10, 22.5, 7.5);
    }

    @Test
    void anUnavailableWeightedPortStillConfiguresItsSide() {
        SolveInput base = plan(true, 40, new Double[] { null, null, 3.0 }, null, false, 0);
        var machines = new ArrayList<>(base.machines());
        machines.set(
            3,
            new SolveInput.Machine(
                branch(2),
                "Disabled",
                20,
                0,
                1,
                List.of(new SolveInput.PortIn(0, 1, 1, 0, "Dust", false)),
                List.of(),
                false,
                0,
                Map.of(),
                Map.of()));
        var view = solve(
            new SolveInput(BalanceMode.AUTO, null, machines, List.of(), List.of(), base.drawers(), Map.of()),
            null);
        check(view, true, 0, 20, 20);
    }

    @Test
    void upToExpansionIgnoresClosedBranchesAndIncludesRetainedSupply() {
        for (boolean closed : new boolean[] { true, false }) {
            var base = plan(
                true,
                40,
                new Double[] { 1.0, closed ? 0.0 : 1.0 },
                new int[] { 40, 40 },
                true,
                closed ? 0 : 25);
            var machines = new ArrayList<>(base.machines());
            machines.set(0, machine(FIXED, false, -1));
            var pools = new ArrayList<>(base.pools());
            pools.add(new SolveInput.PoolIn(List.of(FIXED), 40, false, true));
            var view = solve(
                new SolveInput(base.mode(), null, machines, List.of(), pools, base.drawers(), Map.of()),
                null);
            var maker = view.upTo()
                .stream()
                .filter(
                    r -> r.node()
                        .equals(FIXED))
                .findFirst()
                .orElseThrow();
            assertEquals(closed ? UpToReason.FULL : UpToReason.BOTTLENECK, maker.reason());
            if (!closed) assertEquals(80 / 0.75, maker.wants(), EPS);
        }
    }

    @Test
    void upToUsersRespectTheSplitAndRedistributeAtCapacity() {
        check(solve(plan(true, 40, new Double[] { 3.0, 1.0 }, new int[] { 40, 40 }, true, 0), null), true, 0, 30, 10);
        check(
            solve(plan(true, 40, new Double[] { 2.0, 3.0, 5.0 }, new int[] { 40, 40, 10 }, true, 0), null),
            true,
            0,
            12,
            18,
            10);
    }
}

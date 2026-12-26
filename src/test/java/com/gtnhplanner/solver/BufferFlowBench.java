package com.gtnhplanner.solver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.parallel.Isolated;

import com.gtnhplanner.data.flowchart.Drawer;
import com.gtnhplanner.data.flowchart.balancer.BalanceMode;
import com.gtnhplanner.data.flowchart.balancer.Balancer;
import com.gtnhplanner.data.flowchart.balancer.BufferModels;
import com.gtnhplanner.data.flowchart.balancer.Handles;
import com.gtnhplanner.data.flowchart.balancer.SolveContext;
import com.gtnhplanner.data.flowchart.balancer.SolveInput;
import com.gtnhplanner.data.flowchart.balancer.SolveResult;
import com.gtnhplanner.data.flowchart.balancer.Solver;

/** Run with -Pbench=buffers --tests '*BufferFlowBench*'. See docs/design/buffer-drawers.md. */
@Tag("bench")
@Isolated
@Execution(ExecutionMode.SAME_THREAD)
class BufferFlowBench {

    private static final UUID BUFFER = new UUID(0, 1);
    private static final int WARMUPS = 2;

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

    private record Sample(long build, long solve, long endToEnd, Balancer.Answer answer) {}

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

    /** Time one fresh gate-free LP in two parts, then separately time AUTO including canonicalisation and readout. */
    private static Sample sample(SolveInput input, int n, boolean legs) {
        long start = System.nanoTime();
        SolveContext ctx = BufferModels.context(input, legs);
        Handles model = Solver.baseModel(ctx);
        Solver.closeGatesOutside(ctx, model, Set.of());
        Solver.flowObjective(ctx, model);
        long built = System.nanoTime();
        SolveResult result = Solver.run(ctx, model, "buffer benchmark");
        long solved = System.nanoTime();
        assertFalse(
            result.isRejected(),
            () -> result.rejection()
                .describe());
        assertEquals(n, result.point().internalFlow, 1e-6);
        int flows = legs ? 2 * n : n * n;
        assertEquals(flows, model.flowVars().length);
        assertEquals(
            4 * n + flows,
            model.model()
                .countVariables());
        assertEquals(
            2 * n + (legs ? 1 : 0),
            model.model()
                .countExpressions());
        model.model()
            .dispose();

        long auto = System.nanoTime();
        Balancer.Answer answer = legs ? Balancer.solveWithAlternatives(input) : BufferModels.solve(input, false);
        long elapsed = System.nanoTime() - auto;
        var view = assertInstanceOf(Balancer.Answer.Solved.class, answer).solution();
        assertEquals(n, view.totalInternalFlow, 1e-6);
        assertEquals(n, view.drawers.rate(BUFFER), 1e-6);
        var ports = view.drawers.ports()
            .get(BUFFER);
        assertEquals(2 * n, ports.size());
        for (var port : ports) assertEquals(1, port.ratePerSecond(), 1e-6);
        return new Sample(built - start, solved - built, elapsed, answer);
    }

    private static double median(long[] times) {
        Arrays.sort(times);
        return (times[(times.length - 1) / 2] + times[times.length / 2]) / 2e6;
    }

    @Test
    void compareBuffers() {
        int runs = Integer.getInteger("gtnhplanner.bench.runs", 7);
        if (runs < 1) throw new IllegalArgumentException("Need at least one measured run");
        System.out.printf(
            "[buffers] %s, Java %s, %d warmups and %d runs%n",
            System.getProperty("os.name"),
            System.getProperty("java.runtime.version"),
            WARMUPS,
            runs);
        for (int n : new int[] { 1, 2, 4, 8, 12, 20, 100 }) {
            // Pin every port to one unit/s. Only the hidden pairing is free to vary.
            SolveInput input = fanout(n, n, true);
            Sample[][] results = new Sample[2][runs];
            for (int i = -WARMUPS; i < runs; i++) {
                for (int j = 0; j < 2; j++) {
                    int index = (i + j) & 1;
                    boolean legs = index == 1;
                    Sample s = sample(input, n, legs);
                    if (i >= 0) results[index][i] = s;
                }
            }
            for (int k = 0; k < 2; k++) {
                Sample[] samples = results[k];
                int flows = k == 0 ? n * n : 2 * n;
                System.out.printf(
                    Locale.ROOT,
                    "[buffers] %dx%d %s flows=%d vars=%d rows=%d median ms build=%.3f solve=%.3f AUTO=%.3f%n",
                    n,
                    n,
                    k == 0 ? "pairs" : "legs (AUTO uses production selection)",
                    flows,
                    4 * n + flows,
                    2 * n + k,
                    median(
                        Arrays.stream(samples)
                            .mapToLong(Sample::build)
                            .toArray()),
                    median(
                        Arrays.stream(samples)
                            .mapToLong(Sample::solve)
                            .toArray()),
                    median(
                        Arrays.stream(samples)
                            .mapToLong(Sample::endToEnd)
                            .toArray()));
            }
            BufferParityTest.compare("fanout-" + n, input, results[0][0].answer, results[1][0].answer);
        }
    }
}

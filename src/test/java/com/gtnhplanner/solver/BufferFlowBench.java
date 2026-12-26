package com.gtnhplanner.solver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.parallel.Isolated;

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

    private static final int WARMUPS = 2;

    private record Sample(long build, long solve, long endToEnd, Balancer.Answer answer) {}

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
        UUID buffer = input.drawers()
            .getFirst()
            .id();
        assertEquals(n, view.drawers.rate(buffer), 1e-6);
        var ports = view.drawers.ports()
            .get(buffer);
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
            SolveInput input = BufferFastPathTest.fanout(n, n, true);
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
            assertEquals(n >= 8, BufferModels.compact(input), "production model for " + n);
            BufferParityTest.compareProduction("fanout-" + n, results[0][0].answer, results[1][0].answer);
        }
    }
}

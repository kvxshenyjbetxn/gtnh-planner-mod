package com.gtnhplanner.data.flowchart.balancer;

import java.util.List;
import java.util.Set;

/** Test access for the two buffer formulations. Island workers must see the same setting as their caller. */
public final class BufferModels {

    private BufferModels() {}

    public static Balancer.Answer solve(SolveInput input, boolean legs) {
        return Balancer.solveIslands(input, null, () -> false, legs ? Balancer.Buffers.LEGS : Balancer.Buffers.PAIRS);
    }

    public static boolean compact(SolveInput input) {
        return !Balancer.solvePiece(input, () -> false, Balancer.Buffers.AUTO)
            .ctx().model.bufferBalances.isEmpty();
    }

    public static SolveContext context(SolveInput input, boolean legs) {
        BalanceMode mode = input.mode();
        return new SolveContext(
            input,
            mode.heuristics(),
            () -> false,
            input.extentPins(),
            mode.pins(),
            mode == BalanceMode.AUTO,
            Profiler.disabled(),
            legs ? BufferFastPath.ids(input) : Set.of());
    }

    public static List<SolveInput> islands(SolveInput input) {
        return Islands.of(input);
    }
}

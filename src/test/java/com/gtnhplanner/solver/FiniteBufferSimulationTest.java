package com.gtnhplanner.solver;

import static com.gtnhplanner.solver.FiniteBufferSimulator.TICKS_PER_SECOND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.data.flowchart.balancer.BalanceMode;
import com.gtnhplanner.data.flowchart.balancer.Balancer;
import com.gtnhplanner.data.flowchart.balancer.SolutionView;
import com.gtnhplanner.data.flowchart.balancer.SolveInput;
import com.gtnhplanner.data.flowchart.balancer.SolveInput.EdgeIn;
import com.gtnhplanner.data.flowchart.balancer.SolveInput.Machine;
import com.gtnhplanner.data.flowchart.balancer.SolveInput.PortIn;
import com.gtnhplanner.solver.FiniteBufferSimulator.Crafts;
import com.gtnhplanner.solver.FiniteBufferSimulator.Hopper;

class FiniteBufferSimulationTest {

    private static final int WINDOW_SECONDS = 120;
    private static final double RELATIVE_TOLERANCE = 0.01;

    private static SolutionView solve(SolveInput input) {
        return assertInstanceOf(Balancer.Answer.Solved.class, Balancer.solveWithAlternatives(input)).solution();
    }

    private record Rate(String name, LongSupplier counter, double expected) {}

    /** Compare consecutive windows with each other and the prediction. A stall must be exactly zero. */
    private static void measure(FiniteBufferSimulator line, String scenario, Rate... rates) {
        line.run(60 * TICKS_PER_SECOND);
        long[][] samples = new long[3][rates.length];
        for (int i = 0; i < samples.length; i++) {
            if (i > 0) line.run(WINDOW_SECONDS * TICKS_PER_SECOND);
            for (int j = 0; j < rates.length; j++) samples[i][j] = rates[j].counter.getAsLong();
        }
        for (int j = 0; j < rates.length; j++) {
            Rate rate = rates[j];
            assertTrue(Double.isFinite(rate.expected), scenario + " invalid prediction for " + rate.name);
            double first = (samples[1][j] - samples[0][j]) / (double) WINDOW_SECONDS;
            double second = (samples[2][j] - samples[1][j]) / (double) WINDOW_SECONDS;
            double tolerance = RELATIVE_TOLERANCE * rate.expected;
            String report = scenario + ", "
                + rate.name
                + "/s "
                + first
                + " then "
                + second
                + ", expected "
                + rate.expected
                + " +/- "
                + tolerance;
            assertEquals(first, second, tolerance, "Did not converge. " + report);
            assertEquals(rate.expected, first, tolerance, report);
            assertEquals(rate.expected, second, tolerance, report);
            System.out.println("[finite buffer] " + (rate.expected == 0 ? "Stalled" : "Converged") + ", " + report);
        }
    }

    private static Machine machine(SolveInput input, UUID id) {
        return input.machines()
            .stream()
            .filter(
                m -> m.id()
                    .equals(id))
            .findFirst()
            .orElseThrow();
    }

    @Test
    void wholeTurbineCraftsSustainTheBoilersSteamRate() {
        SolveInput input = BufferDrawerTest.input();
        Machine boiler = machine(input, BufferDrawerTest.BOILER);
        Machine turbine = machine(input, BufferDrawerTest.TURBINE);
        FiniteBufferSimulator line = new FiniteBufferSimulator();
        line.hopper(
            boiler.inputs()
                .get(0),
            1,
            0).refill = true;
        Hopper steam = line.hopper(
            boiler.outputs()
                .get(0),
            16,
            0);
        line.install(boiler, 1);
        Crafts turbines = line.install(turbine, 3);

        // Tick 0 starts the boiler. Its first batch arrives at tick 20, the next at tick 40.
        line.run(20);
        assertEquals(0, steam.produced);
        line.run(1);
        assertEquals(2, steam.stock);
        assertEquals(8, line.held(steam));
        line.run(20);
        assertEquals(2, turbines.completed);
        assertEquals(0, steam.stock);
        assertEquals(12, line.held(steam));
        line.run(20);
        assertEquals(5, turbines.completed);

        // The buffer asks for at least 20/s. Only 10/s is available, enough for alternating batches of 2 and 3.
        SolutionView answer = solve(input);
        measure(
            line,
            "Boiler chain",
            new Rate("steam", () -> steam.consumed, answer.drawers.rate(BufferDrawerTest.BUFFER_B)),
            new Rate("turbine crafts", () -> turbines.completed, answer.extentsPerSecond.get(turbine.id())));
    }

    // One empty cell -> one full cell -> one empty cell and one product. Two seeds keep both machines busy.
    private static final PortIn EMPTY = new PortIn(1, 1, 1, 0, "Empty cell", false);
    private static final PortIn FULL = new PortIn(1, 1, 1, 1, "Full cell", false);
    private static final PortIn PRODUCT = new PortIn(1, 1, 1, 2, "Product", false);
    private static final Machine FILL = new Machine(
        new UUID(0, 1),
        "Fill",
        20,
        0,
        1,
        List.of(EMPTY),
        List.of(FULL),
        true,
        1,
        Map.of(),
        Map.of());
    private static final Machine EMPTY_CELL = new Machine(
        new UUID(0, 2),
        "Empty",
        20,
        0,
        1,
        List.of(FULL),
        List.of(EMPTY, PRODUCT),
        false,
        1,
        Map.of(),
        Map.of());
    private static final EdgeIn OUT = new EdgeIn(new UUID(0, 3), FILL.id(), 0, EMPTY_CELL.id(), 0);
    private static final EdgeIn BACK = new EdgeIn(new UUID(0, 4), EMPTY_CELL.id(), 0, FILL.id(), 0);

    private static final class Loop {

        final FiniteBufferSimulator line = new FiniteBufferSimulator();
        final Hopper full = line.hopper(FULL, 2, 0);
        final Hopper product = line.hopper(PRODUCT, 2, 0);
        final Hopper empty;

        Loop(int seeds) {
            empty = line.hopper(EMPTY, 2, seeds);
            product.drain = true;
            line.install(FILL, 1);
            line.install(EMPTY_CELL, 1);
        }

        void checkOpen(String scenario) {
            SolutionView answer = solve(
                new SolveInput(
                    BalanceMode.AUTO,
                    null,
                    List.of(FILL, EMPTY_CELL),
                    List.of(OUT, BACK),
                    List.of(),
                    List.of(),
                    Map.of()));
            measure(
                line,
                scenario,
                new Rate("full cells", () -> full.consumed, answer.edgeFlowsPerSecond.get(OUT.id())),
                new Rate("empty cells", () -> empty.consumed, answer.edgeFlowsPerSecond.get(BACK.id())),
                new Rate("products", () -> product.withdrawn, answer.extentsPerSecond.get(EMPTY_CELL.id())));
        }
    }

    @Test
    void primedLoopSustainsBothSolvedFlows() {
        new Loop(2).checkOpen("Primed loop");
    }

    @Test
    void withoutSeedCellsNeitherMachineCanStart() {
        Loop loop = new Loop(0);
        measure(loop.line, "No seed cells", new Rate("products", () -> loop.product.withdrawn, 0));
        assertEquals(0, loop.full.produced);
        assertEquals(0, loop.empty.produced);
    }

    @Test
    void fullOutletStopsBothMachinesUntilReopened() {
        Loop loop = new Loop(2);
        loop.product.drain = false;
        measure(
            loop.line,
            "Product hopper full",
            new Rate("products", () -> loop.product.produced, 0),
            new Rate("full cells", () -> loop.full.produced, 0));
        assertEquals(2, loop.product.stock);
        assertEquals(2, loop.empty.produced, "The blocked craft cannot return its cell early");
        assertEquals(1, loop.line.held(loop.full));
        assertEquals(1, loop.full.stock);

        loop.product.drain = true;
        loop.checkOpen("Reopened outlet");
    }
}

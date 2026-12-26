package com.gtnhplanner.solver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.parallel.Isolated;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.gtnhplanner.data.flowchart.balancer.Balancer;
import com.gtnhplanner.data.flowchart.balancer.BufferModels;
import com.gtnhplanner.data.flowchart.balancer.External;
import com.gtnhplanner.data.flowchart.balancer.PortRef;
import com.gtnhplanner.data.flowchart.balancer.SolutionView;
import com.gtnhplanner.data.flowchart.balancer.SolveContext;
import com.gtnhplanner.data.flowchart.balancer.SolveInput;
import com.gtnhplanner.data.flowchart.balancer.Solver;
import com.gtnhplanner.harness.GtnhFlowLoader;

/** Same snapshot, different hidden buffer variables. Compare everything exposed by either solution. */
@Tag("bench")
@Isolated
@Execution(ExecutionMode.SAME_THREAD)
class BufferParityTest {

    @TestFactory
    List<DynamicTest> corpus() {
        GtnhFlowLoader.ensureDefaultMachineProfile();
        List<SolverCorpus.Case> cases = new ArrayList<>(SolverCorpus.cases(4, 10));
        cases.addAll(SolverCorpus.upToCases());
        List<DynamicTest> tests = new ArrayList<>();
        for (SolverCorpus.Case c : cases) tests.add(DynamicTest.dynamicTest(c.name(), () -> {
            SolveInput input = c.input();
            Balancer.Answer pairs = BufferModels.solve(input, false);
            Balancer.Answer legs = BufferModels.solve(input, true);
            compareProduction(c.name(), pairs, Balancer.solveWithAlternatives(input));
            compare(c.name(), input, pairs, legs);
        }));
        return tests;
    }

    static void compareProduction(String name, Balancer.Answer pairs, Balancer.Answer automatic) {
        var differences = SolverCorpus.differences(SolverCorpus.digest(pairs), SolverCorpus.digest(automatic));
        assertTrue(differences.isEmpty(), () -> name + " production differences " + differences);
    }

    static void compare(String name, SolveInput input, Balancer.Answer pairs, Balancer.Answer legs) {
        List<SolveInput> islands = BufferModels.islands(input);
        assertEquals(pairs.getClass(), legs.getClass(), name);
        if (pairs instanceof Balancer.Answer.Solved a && legs instanceof Balancer.Answer.Solved b) {
            for (SolveInput island : islands) {
                List<Trade> left = trades(island, a.solution(), false);
                List<Trade> right = trades(island, b.solution(), true);
                assertEquals(left.size(), right.size(), name);
                for (int i = 0; i < left.size(); i++) {
                    Trade x = left.get(i), y = right.get(i);
                    assertEquals(x.buying, y.buying, name);
                    assertEquals(x.steps, y.steps, name);
                    assertEquals(x.ports, y.ports, name);
                    assertEquals(x.cost, y.cost, 1e-6 * Math.max(1, x.cost), name);
                }
            }
        }
        // Includes internal cost, external trades, alternatives, drawer targets, shortfalls, banked spill and
        // per-leg rates in link order. The digest omits timing and references no hidden edge ids.
        JsonElement before = SolverCorpus.digest(pairs), after = SolverCorpus.digest(legs);
        switch (name) {
            case "buffer-drawers", "up to: buffer-drawers, every count Up to" -> {
                checkTie(input, before, BufferDrawerTest.BUFFER_A, 0, 1, 11);
                checkTie(input, after, BufferDrawerTest.BUFFER_A, 0, 12, 0);
            }
            case "up to: idle noise", "up to: idle noise beside a lone card" -> {
                UUID benzene = UUID.fromString("93559441-e3a2-3a20-88a8-cd73a1bb433e");
                checkTie(input, before, benzene, 1, 0, 312.0 / 7);
                checkTie(input, after, benzene, 1, 312.0 / 7, 0);
            }
        }
        List<String> differences = SolverCorpus.differences(before, after);
        assertTrue(differences.isEmpty(), () -> name + " pairs / legs " + differences);
    }

    /**
     * Pin the two known alternative allocations. Leave the linked port identities, all trades and objectives,
     * the drawer totals and every other machine in the comparison. Only the two machines' derived readings vary.
     */
    private static void checkTie(SolveInput input, JsonElement digest, UUID drawer, int start, double... rates) {
        JsonObject solution = digest.getAsJsonObject()
            .getAsJsonObject("solution");
        var ports = solution.getAsJsonObject("drawers")
            .getAsJsonObject("ports")
            .getAsJsonArray(drawer.toString());
        Set<String> affected = new HashSet<>(), idle = new HashSet<>();
        Map<PortRef, Double> terminals = new HashMap<>();
        for (int i = 0; i < rates.length; i++) {
            JsonObject port = ports.get(start + i)
                .getAsJsonObject();
            assertEquals(
                rates[i],
                port.remove("ratePerSecond")
                    .getAsDouble(),
                1e-6);
            JsonObject ref = port.getAsJsonObject("port");
            String id = ref.get("nodeId")
                .getAsString();
            var machine = input.machines()
                .stream()
                .filter(
                    m -> m.id()
                        .toString()
                        .equals(id))
                .findFirst()
                .orElseThrow();
            boolean inputSide = ref.get("input")
                .getAsBoolean();
            int index = ref.get("portIndex")
                .getAsInt();
            double extent = rates[i] / machine.ports(inputSide)
                .get(index)
                .amount();
            affected.add(id);
            if (extent == 0) idle.add(id);
            // These four recipes have exactly one connected port and deterministic, single-craft quantities.
            // Every other port of an active recipe must appear at the boundary, at its own recipe rate.
            else for (boolean side : new boolean[] { true, false }) {
                var resources = machine.ports(side);
                for (int p = 0; p < resources.size(); p++) {
                    if (side == inputSide && p == index) continue;
                    terminals.put(
                        new PortRef(machine.id(), p, side),
                        extent * resources.get(p)
                            .amount());
                }
            }
            assertEquals(
                extent,
                solution.getAsJsonObject("extentsPerSecond")
                    .remove(id)
                    .getAsDouble(),
                1e-6);
            assertEquals(
                extent * machine.durationTicks() / 20,
                solution.getAsJsonObject("machineCounts")
                    .remove(id)
                    .getAsDouble(),
                1e-6);
        }
        for (String field : List.of("terminalInputs", "terminalOutputs", "unneeded")) {
            var entries = solution.getAsJsonArray(field)
                .iterator();
            while (entries.hasNext()) {
                JsonElement e = entries.next();
                if (field.equals("unneeded")) {
                    if (idle.remove(e.getAsString())) entries.remove();
                    continue;
                }
                var port = e.getAsJsonObject()
                    .getAsJsonObject("port");
                String id = port.get("nodeId")
                    .getAsString();
                if (!affected.contains(id)) continue;
                boolean side = field.equals("terminalInputs");
                assertEquals(
                    side,
                    port.get("input")
                        .getAsBoolean());
                PortRef key = new PortRef(
                    UUID.fromString(id),
                    port.get("portIndex")
                        .getAsInt(),
                    side);
                assertTrue(terminals.containsKey(key), () -> "Unexpected terminal " + key);
                assertEquals(
                    terminals.remove(key),
                    e.getAsJsonObject()
                        .get("ratePerSecond")
                        .getAsDouble(),
                    1e-6);
                entries.remove();
            }
        }
        assertTrue(terminals.isEmpty(), () -> "Missing terminals " + terminals);
        assertTrue(idle.isEmpty(), () -> "Missing idle machines " + idle);
    }

    private record Trade(boolean buying, int steps, Set<PortRef> ports, double cost) {}

    private static List<Trade> trades(SolveInput island, SolutionView view, boolean legs) {
        SolveContext ctx = BufferModels.context(island, legs);
        Map<PortRef, Double> rates = new HashMap<>();
        for (External e : view.gatedSources) rates.put(e.port(), e.ratePerSecond());
        for (External e : view.gatedSinks) rates.put(e.port(), e.ratePerSecond());
        double[] external = new double[ctx.model.connectedPorts.size()];
        List<Trade> result = new ArrayList<>();
        for (Solver.Level level : Solver.levels(ctx)) {
            Set<PortRef> ports = new HashSet<>();
            for (int p : level.ports()) {
                PortRef ref = ctx.refOf(p);
                ports.add(ref);
                external[p] = rates.getOrDefault(ref, 0.0);
            }
            result.add(new Trade(level.buying(), level.steps(), ports, level.measure(ctx, external)));
        }
        return result;
    }
}

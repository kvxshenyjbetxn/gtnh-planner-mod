package com.gtnhplanner.data.flowchart.balancer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Variable;

import com.gtnhplanner.data.flowchart.balancer.stages.TradeStage;

/**
 * A branch is the sum of this drawer's pair flows at one physical port. Direct wires at the same port never
 * participate. A zero closes the branch in every AUTO model, including relaxation and guard probes.
 */
final class BufferSplits {

    private record Branch(int port, int[] edges, double weight) {}

    private record Side(int[] edges, List<Branch> branches) {}

    private record Reserve(UUID drawer, Branch maker, double fraction, int[] direct) {}

    private final List<Side> sides = new ArrayList<>();
    private final Map<Integer, Reserve> reserves = new LinkedHashMap<>();
    private final Set<Integer> closed = new HashSet<>();

    BufferSplits(SolveInput input, ModelData model) {
        for (int i = 0; i < input.drawers()
            .size(); i++) {
            SolveInput.DrawerIn drawer = input.drawers()
                .get(i);
            if (drawer.weights()
                .isEmpty() && drawer.retainedPercent() == 0) continue;
            int[] edges = model.drawers.get(i)
                .flowEdges();
            for (boolean taker : new boolean[] { false, true }) {
                Map<Integer, List<Integer>> byPort = new LinkedHashMap<>();
                for (int e : edges) {
                    ModelData.EdgeData edge = model.edges.get(e);
                    byPort.computeIfAbsent(taker ? edge.dstPort() : edge.srcPort(), k -> new ArrayList<>())
                        .add(e);
                }
                List<Branch> branches = new ArrayList<>();
                boolean configured = drawer.weights()
                    .keySet()
                    .stream()
                    .anyMatch(ref -> ref.input() == taker);
                for (var entry : byPort.entrySet()) {
                    var port = model.connectedPorts.get(entry.getKey());
                    UUID node = model.machines.get(port.machine())
                        .spec()
                        .id();
                    Double weight = drawer.weights()
                        .get(new PortRef(node, port.portIndex(), taker));
                    if (weight != null && weight == 0) {
                        closed.addAll(entry.getValue());
                        continue;
                    }
                    Branch branch = new Branch(
                        entry.getKey(),
                        entry.getValue()
                            .stream()
                            .mapToInt(Integer::intValue)
                            .toArray(),
                        weight == null ? 1 : weight);
                    branches.add(branch);
                    if (!taker && drawer.retainedPercent() > 0) {
                        int[] direct = port.edges()
                            .stream()
                            .filter(e -> e < model.drawnEdges)
                            .mapToInt(Integer::intValue)
                            .toArray();
                        reserves
                            .put(branch.port, new Reserve(drawer.id(), branch, drawer.retainedPercent() / 100, direct));
                    }
                }
                if (configured && branches.size() > 1) sides.add(new Side(edges, branches));
            }
        }
    }

    boolean hasShares() {
        return !sides.isEmpty();
    }

    boolean closed(int edge) {
        return closed.contains(edge);
    }

    boolean blocked(ModelData.ConnectedPort port) {
        return !closed.isEmpty() && port.edges()
            .stream()
            .allMatch(closed::contains);
    }

    /** A direct wire bypasses the reserve. Only the remaining supply goes through the buffer. */
    double deliveredFraction(ModelData model, int maker, int taker) {
        Reserve reserve = reserves.get(maker);
        if (reserve == null) return 1;
        for (int e : reserve.direct) if (model.edges.get(e)
            .dstPort() == taker) return 1;
        return 1 - reserve.fraction;
    }

    /** Retained supply is a separate sink. Pricing it as a sale would bias AUTO against the buffer. */
    void constrain(ExpressionsBasedModel model, Variable[] flows, Variable[] extents, Expression[] rows,
        ModelData data) {
        for (int e : closed) flows[e].upper(0);
        for (Reserve r : reserves.values()) {
            int p = r.maker.port;
            var port = data.connectedPorts.get(p);
            double scale = 1 / Math.max(1, port.qtyPerCraft());
            Variable keep = model.addVariable("keep_" + p)
                .lower(0);
            rows[p].set(keep, scale);
            var row = model.addExpression("reserve_" + p)
                .level(0);
            row.set(keep, scale);
            row.set(extents[port.machine()], -scale * r.fraction * port.qtyPerCraft());
            for (int e : r.direct) row.set(flows[e], scale * r.fraction);
        }
    }

    boolean valid(double[] flows, double tolerance) {
        for (int e : closed) if (flows[e] > tolerance) return false;
        return true;
    }

    double kept(int port, double through, double[] flows) {
        if (reserves.isEmpty()) return 0;
        Reserve r = reserves.get(port);
        return r == null ? 0 : (through - sum(r.direct, flows)) * r.fraction;
    }

    Map<UUID, Double> retained(double[] flows, double[] extents, Map<UUID, List<External>> ports, SolveContext ctx) {
        if (reserves.isEmpty()) return null;
        Map<UUID, Double> retained = new HashMap<>();
        for (Reserve r : reserves.values()) {
            double net = sum(r.maker.edges, flows);
            var port = ctx.model.connectedPorts.get(r.maker.port);
            double kept = kept(r.maker.port, extents[port.machine()] * port.qtyPerCraft(), flows);
            retained.merge(r.drawer, kept, Double::sum);
            PortRef maker = ctx.refOf(r.maker.port);
            // The maker's wire includes the retained share. Taker wires and the drawer's net rate exclude it.
            ports.get(r.drawer)
                .replaceAll(
                    p -> p.port()
                        .equals(maker) ? new External(maker, net + kept) : p);
        }
        return retained;
    }

    private static double sum(int[] edges, double[] flows) {
        double total = 0;
        for (int e : edges) total += flows[e];
        return total;
    }

    private static Solver.Terms terms(Handles h, int[] edges) {
        Solver.Terms terms = new Solver.Terms();
        for (int e : edges) terms.add(h.flowVars()[e], 1);
        return terms;
    }

    record Hold(int[] edges, double flow) {

        void apply(Handles h) {
            terms(h, edges).row(h, "split", flow, flow);
        }
    }

    /**
     * Use the ordinary AUTO transfer as the budget. Maximising a drawer in isolation could run an unbounded
     * recycling loop. Recompute after each split so a newly fed downstream drawer can start moving.
     * Keep the trade levels and actual machine limits, releasing the preliminary Up to fairness bands.
     */
    Solver.Trades distribute(SolveContext ctx, Solver.Trades held, Solver.Trades pushed) {
        List<Side> pending = new ArrayList<>(sides);
        // A relay may already have another supplier. Settle what feeds it before freezing its current
        // positive budget. In the other direction split demand first, working back toward the makers.
        pending.sort(Comparator.comparingInt(side -> ctx.model.splitSteps[side.branches.getFirst().port]));
        List<Hold> fixed = new ArrayList<>();
        while (!pending.isEmpty()) {
            Solver.Trades drawn = TradeStage.settleDrawers(ctx, pushed);
            SolveResult baseline = Solver.leastFlowHolding(ctx, drawn);
            if (baseline.isRejected()) return fallback(ctx, held);
            Side side = pending.stream()
                .filter(s -> sum(s.edges, baseline.point().flows) > ctx.heuristics.numerics().dust)
                .findFirst()
                .orElse(null);
            if (side == null) break;
            pending.remove(side);
            double total = sum(side.edges, baseline.point().flows);
            fixed.add(new Hold(side.edges, total));
            if (!split(ctx, held, fixed, side, total)) return fallback(ctx, held);
            if (!pending.isEmpty()) pushed = UpTo.pushPools(ctx, held.withSplits(fixed));
        }
        return fixed.isEmpty() ? held : held.withSplits(fixed);
    }

    private static Solver.Trades fallback(SolveContext ctx, Solver.Trades held) {
        ctx.stageNotes.add(SolverMessage.BUFFER_SPLIT_FAILED.toNote());
        return held;
    }

    /**
     * Weighted max-min fairness over the whole feasible plan. Raise all open branches by the same amount per
     * part. Only freeze a branch when a second LP proves that it cannot take more at that floor. Redistribute
     * the remainder over the surviving branches. The last branch is fixed by the drawer total.
     */
    private static boolean split(SolveContext ctx, Solver.Trades held, List<Hold> fixed, Side side, double total) {
        List<Branch> active = new ArrayList<>(side.branches);
        double tolerance = ctx.heuristics.numerics().pushTol * Math.max(1, total);
        while (active.size() > 1 && total > tolerance) {
            Solver.Trades region = held.withSplits(fixed);
            Handles h = Solver.tradeModel(ctx, region);
            Variable level = h.model()
                .addVariable("per_part")
                .lower(0)
                .weight(-1);
            double scale = active.stream()
                .mapToDouble(Branch::weight)
                .max()
                .orElseThrow();
            for (Branch b : active) terms(h, b.edges).add(level, -b.weight / scale)
                .row(h, "share", 0, Double.POSITIVE_INFINITY);
            SolveResult best = Solver.run(ctx, h, "buffer shares");
            if (best.isRejected()) return false;
            double perPart = Solver.valueOf(level);
            double shares = 0;
            for (Branch b : active) shares += perPart * (b.weight / scale);
            if (shares >= total - tolerance) {
                for (Branch b : active) fixed.add(new Hold(b.edges, sum(b.edges, best.point().flows)));
                return true;
            }
            List<Branch> limited = new ArrayList<>();
            for (Branch b : active) {
                double floor = perPart * (b.weight / scale);
                if (sum(b.edges, best.point().flows) > floor + tolerance) continue;
                Handles probe = Solver.tradeModel(ctx, region);
                for (Branch peer : active) terms(probe, peer.edges)
                    .row(probe, "share", perPart * (peer.weight / scale), Double.POSITIVE_INFINITY);
                terms(probe, b.edges).price(-1);
                SolveResult most = Solver.run(ctx, probe, "buffer capacity");
                if (most.isRejected()) return false;
                if (sum(b.edges, most.point().flows) <= floor + tolerance) limited.add(b);
            }
            if (limited.isEmpty()) return false;
            for (Branch b : limited) {
                double reached = sum(b.edges, best.point().flows);
                fixed.add(new Hold(b.edges, reached));
                total -= reached;
            }
            active.removeAll(limited);
        }
        return true;
    }
}

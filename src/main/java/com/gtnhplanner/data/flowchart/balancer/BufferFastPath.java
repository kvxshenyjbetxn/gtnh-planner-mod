package com.gtnhplanner.data.flowchart.balancer;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import com.gtnhplanner.data.flowchart.Drawer;
import com.gtnhplanner.data.flowchart.balancer.stages.FastPathStage;

/**
 * Only use junctions where the pair tie-break cannot affect anything visible. With all gates closed, a
 * singly-connected port carries its machine rate. Each direct wire or matched buffer ingredient is one
 * balance equation. If only one port in that equation still has an unknown machine rate, conservation
 * determines it uniquely. We only prove uniqueness here. The ordinary LP still solves and validates the rates.
 */
final class BufferFastPath {

    private BufferFastPath() {}

    static Set<UUID> ids(SolveInput input) {
        Set<UUID> ids = new HashSet<>();
        for (var d : input.drawers()) if (d.kind() == Drawer.Kind.BUFFER && !configured(d)) ids.add(d.id());
        return ids;
    }

    private static boolean configured(SolveInput.DrawerIn d) {
        return d.retainedPercent() > 0 || !d.weights()
            .isEmpty();
    }

    static boolean candidate(SolveInput input) {
        if (input.mode() != BalanceMode.AUTO || !input.pools()
            .isEmpty()
            || input.choice() != null
            || !input.spares()
                .isEmpty())
            return false;
        long pairs = 0, legs = 0;
        for (var d : input.drawers()) {
            if (d.kind() != Drawer.Kind.BUFFER) continue;
            // BufferSplits uses the original pair edges on both sides of a configured drawer.
            if (configured(d)) return false;
            int m = d.links()
                .size(),
                n = d.takers()
                    .size();
            pairs += (long) m * n;
            legs += m + n;
        }
        return pairs >= 64 && pairs >= 2 * legs;
    }

    static boolean solve(SolveContext ctx) {
        if (!ctx.anyPin || !ctx.unmetDrawers.isEmpty() || ctx.model.bufferBalances.isEmpty()) return false;
        ctx.checkStop();
        if (!determined(ctx)) return false;
        new FastPathStage().run(ctx);
        // A shortage, surplus, infeasible bound or numerical rejection needs the original model and diagnostics.
        if (!ctx.shortCircuit || ctx.point() == null
            || !ctx.support()
                .isEmpty())
            return false;
        for (double rate : ctx.externals()) if (rate != 0) return false;
        for (double extent : ctx.extents()) if (!Double.isFinite(extent)) return false;
        for (double flow : ctx.flows()) if (!Double.isFinite(flow)) return false;
        if (!safeScale(ctx, ctx.extents(), ctx.flows(), ctx.externals())) return false;
        for (int i = 0; i < ctx.model.drawers.size(); i++) {
            double total = ctx.drawerTotal(i, ctx.extents(), ctx.flows(), ctx.externals());
            if (!Double.isFinite(total) || !ctx.drawerHolds(i, total)) return false;
        }
        return ctx.validate(ctx.extents(), ctx.flows(), ctx.externals()) == null;
    }

    /** Pair flows are rounded to zero separately. Bound the most a leg could lose, also at plan-wide scale. */
    static boolean safeScale(SolveContext ctx, double[] extents, double[] flows, double[] externals) {
        var numerics = ctx.heuristics.numerics();
        double dust = numerics.dust * Math.max(1, ctx.solutionScale(extents, flows, externals));
        for (var balance : ctx.model.bufferBalances) {
            if (!safeLegs(balance.makers(), flows, dust * balance.takers().length, numerics.validateTol)
                || !safeLegs(balance.takers(), flows, dust * balance.makers().length, numerics.validateTol))
                return false;
        }
        return true;
    }

    private static boolean safeLegs(int[] legs, double[] flows, double loss, double tolerance) {
        for (int leg : legs) if (loss > tolerance * Math.max(1, flows[leg])) return false;
        return true;
    }

    private static boolean determined(SolveContext ctx) {
        ModelData model = ctx.model;
        boolean[] known = new boolean[model.machines.size()];
        int left = 0;
        for (int i = 0; i < known.length; i++) {
            known[i] = Double.isFinite(ctx.pinnedExtent[i]);
            if (!known[i]) left++;
        }
        // A second route at one port would leave its flow ambiguous even with every count pinned.
        for (var port : model.connectedPorts) {
            if (port.edges()
                .size() != 1 || !(port.qtyPerCraft() > 0)
                || !Double.isFinite(port.qtyPerCraft())) return false;
        }
        if (left == 0) return true;
        int[] unknown = new int[model.drawnEdges + model.bufferBalances.size()];
        while (left > 0) {
            ctx.checkStop();
            java.util.Arrays.fill(unknown, -1);
            for (var port : model.connectedPorts) {
                if (known[port.machine()]) continue;
                int e = port.edges()
                    .getFirst();
                int row = e;
                if (e >= model.drawnEdges) {
                    var edge = model.edges.get(e);
                    int junction = port.input() ? edge.srcPort() : edge.dstPort();
                    row = model.drawnEdges + ~junction;
                }
                unknown[row] = unknown[row] == -1 ? port.machine() : -2;
            }
            int before = left;
            for (int m : unknown) if (m >= 0 && !known[m]) {
                known[m] = true;
                left--;
            }
            if (before == left) return false;
        }
        return true;
    }
}

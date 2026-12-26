package com.gtnhplanner.data.flowchart.balancer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import com.gtnhplanner.data.flowchart.Drawer;

/**
 * What the plan does at each drawer, and which drawers' rules it cannot keep.
 *
 * @param rates      per drawer id, the total flowing through it in units per second: what the
 *                   linked outputs deliver to a product, byproduct or trash, what a source supplies
 *                   to its linked inputs. Every drawer on the chart has an entry after a solve; empty
 *                   when nothing was solved.
 * @param unmet      drawers whose rule the plan does not keep (beyond the validation tolerance).
 * @param shortfalls for each unmet drawer the relaxation could measure, how far it gets and what
 *                   holds it back.
 * @param ports      per buffer id, each port linked to it and what it puts in (a maker's output) or takes out (a
 *                   user's input), makers first, in link order: what each of its wires carries.
 * @param banked     Up to plans only (docs/design/up-to.md, "Buffers"): per BUFFER with rule ANY, what it banks in
 *                   units per second, what its makers put into it beyond what its takers take (old Build's
 *                   overflow); never a forced flow. Null when the plan has no Up to pool or no such buffer.
 * @param retained   supply kept before distributing the rest to users. Null when no maker has a reserve.
 */
public record DrawerReadout(Map<UUID, Double> rates, Set<UUID> unmet, List<Shortfall> shortfalls,
    Map<UUID, List<External>> ports, @Nullable Map<UUID, Double> banked, @Nullable Map<UUID, Double> retained) {

    /** Nothing solved, nothing known. */
    public static final DrawerReadout NONE = new DrawerReadout(Map.of(), Set.of(), List.of(), Map.of());

    public DrawerReadout {
        rates = Collections.unmodifiableMap(new LinkedHashMap<>(rates));
        unmet = Collections.unmodifiableSet(new LinkedHashSet<>(unmet));
        shortfalls = List.copyOf(shortfalls);
        final Map<UUID, List<External>> copy = new LinkedHashMap<>();
        for (final Map.Entry<UUID, List<External>> e : ports.entrySet())
            copy.put(e.getKey(), List.copyOf(e.getValue()));
        ports = Collections.unmodifiableMap(copy);
        if (banked != null) banked = Collections.unmodifiableMap(new LinkedHashMap<>(banked));
        if (retained != null) retained = Map.copyOf(retained);
    }

    /** A read-out that banks nothing (no Up to pool or no bank). */
    public DrawerReadout(final Map<UUID, Double> rates, final Set<UUID> unmet, final List<Shortfall> shortfalls,
        final Map<UUID, List<External>> ports) {
        this(rates, unmet, shortfalls, ports, null, null);
    }

    public double retainedRate(final UUID id) {
        return retained == null ? 0 : retained.getOrDefault(id, 0.0);
    }

    /** What a buffer banks, units per second; 0 when it banks nothing. */
    public double bankedRate(final UUID drawer) {
        return banked == null ? 0 : banked.getOrDefault(drawer, 0.0);
    }

    /** What flows through one port of a buffer, in units per second; 0 when it is not one of its ports. */
    public double portRate(final UUID drawer, final PortRef port) {
        final List<External> list = ports.get(drawer);
        if (list == null) return 0;
        for (final External e : list) if (e.port()
            .equals(port)) return e.ratePerSecond();
        return 0;
    }

    /**
     * One drawer whose rule the chart cannot keep, measured by the relaxation: the most (or, for an
     * at-most rule, the least) the drawer can get while every pin and every other keepable rule
     * holds, and the constraints that, dropped one at a time, would let it be kept. A limit is a
     * pinned machine ({@code limitingNodes}), another drawer's rule ({@code limitingDrawers}) or a
     * capped machine group ({@code limitingGroups}, by capacity row order). All three empty means
     * the chart's own shape caps it (e.g. a drawer linked to nothing).
     */
    public record Shortfall(UUID drawer, Drawer.Rule rule, double target, double reachable, List<UUID> limitingNodes,
        List<UUID> limitingDrawers, int limitingGroups) {

        public Shortfall {
            limitingNodes = List.copyOf(limitingNodes);
            limitingDrawers = List.copyOf(limitingDrawers);
        }
    }

    /** Whether the drawer's rule holds (true for drawers with no rule, and for unknown ids). */
    public boolean met(final UUID drawer) {
        return !unmet.contains(drawer);
    }

    /** The drawer's total in units per second; 0 when nothing was solved. */
    public double rate(final UUID drawer) {
        return rates.getOrDefault(drawer, 0.0);
    }

    @Nullable
    public Shortfall shortfall(final UUID drawer) {
        for (final Shortfall s : shortfalls) {
            if (s.drawer()
                .equals(drawer)) return s;
        }
        return null;
    }

    /** The read-out at a committed point: every drawer's total, checked against its bounds. */
    static DrawerReadout of(final SolveContext ctx, final double[] extents, final double[] flows,
        final double[] externals) {
        final Map<UUID, Double> rates = new LinkedHashMap<>();
        final Set<UUID> unmet = new LinkedHashSet<>(ctx.unmetDrawers);
        final Map<UUID, List<External>> ports = new LinkedHashMap<>();
        final Map<UUID, Double> retained = new LinkedHashMap<>();
        for (int d = 0; d < ctx.model.drawers.size(); d++) {
            final ModelData.DrawerRow row = ctx.model.drawers.get(d);
            final UUID id = row.id();
            final double total = ctx.drawerTotal(d, extents, flows, externals);
            rates.put(id, total);
            if (!ctx.drawerHolds(d, total)) unmet.add(id);
            if (row.kind() == Drawer.Kind.BUFFER) ports.put(id, bufferPorts(ctx, row, extents, flows, retained));
        }
        // With Up to pools a buffer of rule ANY banks what its takers do not take (docs/design/up-to.md, "Buffers").
        final Map<UUID, Double> banked = new LinkedHashMap<>();
        for (final Map.Entry<Integer, Integer> e : ctx.bankPorts.entrySet()) banked.merge(
            ctx.model.drawers.get(e.getValue())
                .id(),
            externals[e.getKey()],
            Double::sum);
        return new DrawerReadout(
            rates,
            unmet,
            ctx.shortfalls,
            ports,
            banked.isEmpty() ? null : banked,
            retained.isEmpty() ? null : retained);
    }

    /** Sum each pair once, then report the linked ports in drawer order, including unmatched ports at zero. */
    private static List<External> bufferPorts(SolveContext ctx, ModelData.DrawerRow row, double[] extents,
        double[] flows, Map<UUID, Double> retained) {
        ModelData model = ctx.model;
        List<External> out = new ArrayList<>(
            row.links()
                .size());
        Map<PortRef, Integer> legs = model.bufferLegs.get(row.id());
        if (legs != null) {
            for (PortRef ref : row.links()) {
                Integer e = legs.get(ref);
                out.add(new External(ref, e == null ? 0 : flows[e]));
            }
            return out;
        }

        Map<Integer, Double> net = new HashMap<>();
        for (int e : row.flowEdges()) {
            if (flows[e] == 0) continue;
            var edge = model.edges.get(e);
            net.merge(edge.srcPort(), flows[e], Double::sum);
            net.merge(edge.dstPort(), flows[e], Double::sum);
        }
        for (PortRef ref : row.links()) {
            int machine = model.machineIndex.get(ref.nodeId());
            Integer p = model.portLookup.get(ModelData.portKey(machine, ref.portIndex(), ref.input()));
            double rate = p == null ? 0 : net.getOrDefault(p, 0.0);
            // Incoming wires include the reserve. The drawer total and outgoing wires exclude it.
            if (!ref.input() && p != null && ctx.splits.retains(row.id(), p)) {
                double made = extents[machine] * model.connectedPorts.get(p)
                    .qtyPerCraft();
                double kept = ctx.splits.kept(p, made, flows);
                retained.merge(row.id(), kept, Double::sum);
                rate += kept;
            }
            out.add(new External(ref, rate));
        }
        return out;
    }

    /** The read-out of a run that committed no point: only what the context already knew was unmet. */
    static DrawerReadout unsolved(final SolveContext ctx) {
        if (ctx.unmetDrawers.isEmpty() && ctx.shortfalls.isEmpty()) return NONE;
        return new DrawerReadout(Map.of(), ctx.unmetDrawers, ctx.shortfalls, Map.of());
    }
}

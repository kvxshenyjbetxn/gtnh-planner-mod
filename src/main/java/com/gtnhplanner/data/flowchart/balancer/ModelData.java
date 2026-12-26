package com.gtnhplanner.data.flowchart.balancer;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

import javax.annotation.Nullable;

import com.gtnhplanner.data.flowchart.Drawer;

/**
 * The chart as the solver sees it, built ONCE per run: machines in recipe-extent form, ports
 * interned per machine and direction, the drawn edges, gates over the connected components of ports
 * and the packed per-gate weights. Everything a stage reads from here is stable for the whole solve;
 * the per-run pins and the point arrays live on {@link SolveContext}. Distinguishing the "dataset"
 * from the "point" is what lets the stage pipeline thread state without rebuilding the chart per
 * stage.
 */
public final class ModelData {

    /** A machine as the solver sees it: the snapshot's machine plus its per-port rates in recipe-extent form. */
    public static final class Machine {

        final SolveInput.Machine spec;
        public final double durTicks;

        /** The machine as the snapshot took it: id, name, ports and effect. */
        public SolveInput.Machine spec() {
            return spec;
        }

        final double[] inQty;
        final double[] outQty;
        /** Extent implied by the node's target output and input rates, or zero when there is none. */
        final double targetExtent;
        /** Extent implied by the node's fixed machine count, or null when unfixed. */
        final @Nullable Double fixedExtent;

        private Machine(final SolveInput.Machine spec) {
            this.spec = spec;
            this.durTicks = spec.durationTicks() > 0 ? spec.durationTicks() : 1;
            final int tf = spec.throughputFactor();
            this.inQty = new double[spec.inputs()
                .size()];
            for (int i = 0; i < inQty.length; i++) {
                final SolveInput.PortIn s = spec.inputs()
                    .get(i);
                // Float arithmetic on purpose: the same product the node's own ports multiply out to.
                inQty[i] = Math.max(0, s.amount()) * s.chance() * s.multiplier() * tf;
            }
            this.outQty = new double[spec.outputs()
                .size()];
            for (int i = 0; i < outQty.length; i++) {
                final SolveInput.PortIn s = spec.outputs()
                    .get(i);
                outQty[i] = Math.max(0, s.amount()) * s.chance() * s.multiplier() * tf;
            }
            this.targetExtent = targetExtent(spec, inQty, outQty);
            // The Up to objective would otherwise fill a stalled machine with zero-cost, zero-output crafts.
            if (tf == 0) this.fixedExtent = 0.0;
            else this.fixedExtent = spec.countFixed()
                ? spec.machineCount() * (double) Numerics.TICKS_PER_SECOND / durTicks
                : null;
        }

        boolean hasPort(final int portIndex, final boolean input) {
            return portIndex >= 0 && portIndex < (input ? inQty.length : outQty.length);
        }

        double qty(final int portIndex, final boolean input) {
            return input ? inQty[portIndex] : outQty[portIndex];
        }

        /** The snapshot's port: its name and ingredient. */
        public SolveInput.PortIn port(final int portIndex, final boolean input) {
            return spec.ports(input)
                .get(portIndex);
        }

        /**
         * The extent implied by the node's target rates, outputs' and inputs': rate divided by per-craft quantity,
         * largest target winning (a recipe's ports share one extent, so only the tightest can be hit exactly).
         * Targets on stale ports are skipped the same way stale edges are.
         */
        private static double targetExtent(final SolveInput.Machine spec, final double[] inQty, final double[] outQty) {
            final double extent = Math
                .max(extentFor(spec.targetOutputRates(), outQty), extentFor(spec.targetInputRates(), inQty));
            return extent > 0 ? extent : 0;
        }

        private static double extentFor(final Map<Integer, Double> targets, final double[] qty) {
            double extent = 0;
            for (final Map.Entry<Integer, Double> t : targets.entrySet()) {
                if (t.getValue() == null || t.getValue() <= 0) continue;
                final int i = t.getKey();
                if (i < 0 || i >= qty.length || qty[i] <= 0) continue;
                extent = Math.max(extent, t.getValue() / qty[i]);
            }
            return extent;
        }
    }

    /** A negative endpoint denotes a buffer junction, indexed by the bitwise complement of the endpoint. */
    public record EdgeData(UUID id, int srcPort, int dstPort) {}

    /** One conservation equation per matched ingredient of a buffer. Both arrays index flows. */
    public record BufferBalance(int[] makers, int[] takers) {}

    public record ConnectedPort(int machine, int portIndex, boolean input, double qtyPerCraft, List<Integer> edges) {}

    /** One gate: an ingredient component in one direction, covering the listed ports. */
    public record Gate(boolean input, List<Integer> ports) {}

    /**
     * One machine-sharing group with a capacity: the machines that run on the same hardware and how
     * many machines that hardware is. Only groups the player capped are built - a sharing group
     * without a capacity constrains nothing, so it never reaches the model.
     *
     * @param upTo the Up to rule (docs/design/up-to.md): a cap the push runs the machines up against, never made up by
     *             forced flow. Never with {@code exact}.
     */
    public record Pool(List<Integer> machines, double capacity, boolean exact, boolean upTo) {}

    /**
     * A drawer as the solver sees it: who it is, the rule it asks for, and the terms of the total
     * that rule applies to. A linked port with no drawn edge sends its whole rate to the drawer, so
     * it contributes {@code extent * qty} of its machine ({@link #extentMachines}/{@link #extentQty},
     * summed per machine). A linked port that is also wired contributes its external variable
     * ({@link #externalPorts}): what crosses the boundary there, which is an output's surplus or an
     * input's import. Built for every drawer, rule or not, so the read-out covers byproducts too.
     *
     * <p>
     * A buffer has neither. Its total counts the edges leaving its makers, once per pair or once per maker
     * depending on the model.
     *
     * @param rule      the rule the solver applies ({@link Drawer#effectiveRule()}): ANY for byproducts
     *                  and trash whatever they store.
     * @param links     every linked port that made it into the row, wired or not, in link order (a buffer's makers,
     *                  then its users).
     * @param flowEdges a buffer's edges, whose flows are its total; empty for every other kind.
     */
    public record DrawerRow(UUID id, String label, Drawer.Kind kind, Drawer.Rule rule, double rate,
        int[] extentMachines, double[] extentQty, int[] externalPorts, List<PortRef> links, int[] flowEdges) {

        /** Whether anything at all can flow through the drawer in a model that binds externals or not. */
        public boolean hasTerms(final boolean bindsExternals) {
            return extentMachines.length > 0 || flowEdges.length > 0 || bindsExternals && externalPorts.length > 0;
        }
    }

    public final List<Machine> machines = new ArrayList<>();
    public final Map<UUID, Integer> machineIndex = new HashMap<>();
    public final List<EdgeData> edges = new ArrayList<>();
    /**
     * How many of {@link #edges} are the plan's own wires; the rest, after them, are the buffers' edges
     * ({@link #buildBuffers}), which the answer leaves out of its per-wire flows.
     */
    public int drawnEdges;
    /** Per drawer of the input, in its order, the buffer edges it drew (empty for any other kind). */
    private final List<int[]> bufferEdges = new ArrayList<>();
    public final List<BufferBalance> bufferBalances = new ArrayList<>();
    final Map<UUID, Map<PortRef, Integer>> bufferLegs = new HashMap<>();

    /** A unit of flow costs one even when it travels through two legs. Charge it on entry only. */
    public double flowCost(final int e) {
        return edges.get(e)
            .srcPort() < 0 ? 0 : 1;
    }

    /** Split the canonical tie-break coefficient between the two legs before applying their individual weights. */
    public double tieCost(final int e) {
        EdgeData edge = edges.get(e);
        return edge.srcPort() < 0 || edge.dstPort() < 0 ? 0.5 : 1;
    }

    public double totalFlow(final double[] flows) {
        double total = 0;
        for (int e = 0; e < flows.length; e++) if (flowCost(e) != 0) total += flows[e];
        return total;
    }

    public final List<ConnectedPort> connectedPorts = new ArrayList<>();
    public final Map<Long, Integer> portLookup = new HashMap<>();
    public final List<Gate> gates = new ArrayList<>();
    public final List<Pool> pools = new ArrayList<>();
    public final List<DrawerRow> drawers = new ArrayList<>();
    public int[] portGate;
    public int[] portComponent;
    /**
     * Per connected port, how far along the plan a trade there is, in machine steps ({@link #steps}): at an input, the
     * steps already in the good bought; at an output, the steps still ahead of the good sold. AUTO buys at the fewest
     * and sells at the fewest it can ({@link Solver#levels}).
     */
    public final int[] portSteps;
    /** For a split, follow the longest dependency chain from the supply (takers) or demand (makers). */
    final int[] splitSteps;

    ModelData(final SolveInput input, final Heuristics heuristics, Set<UUID> compact) {
        for (final SolveInput.Machine spec : input.machines()) {
            if (machineIndex.containsKey(spec.id())) continue;
            machineIndex.put(spec.id(), machines.size());
            machines.add(new Machine(spec));
        }

        for (final SolveInput.EdgeIn edge : input.edges()) {
            final Integer src = machineIndex.get(edge.source());
            final Integer dst = machineIndex.get(edge.target());
            if (src == null || dst == null) continue;
            // Edges keep the port indices they were saved with, while port lists can shrink (a
            // settings change, or a recipe that lost an output between modpack versions). Drop the
            // dangling edge rather than indexing past the node's ports.
            if (!machines.get(src)
                .hasPort(edge.sourceOutput(), false)
                || !machines.get(dst)
                    .hasPort(edge.targetInput(), true)) {
                continue;
            }
            final int srcPort = internPort(src, edge.sourceOutput(), false);
            final int dstPort = internPort(dst, edge.targetInput(), true);
            final int e = edges.size();
            edges.add(new EdgeData(edge.id(), srcPort, dstPort));
            connectedPorts.get(srcPort)
                .edges()
                .add(e);
            connectedPorts.get(dstPort)
                .edges()
                .add(e);
        }
        drawnEdges = edges.size();

        buildBuffers(input, compact);
        buildPools(input);
        buildDrawers(input);
        buildGates();
        splitSteps = input.drawers()
            .stream()
            .anyMatch(
                d -> !d.weights()
                    .isEmpty()) ? new int[connectedPorts.size()] : new int[0];
        portSteps = steps();
    }

    /**
     * Each connected port's machine steps ({@link #portSteps}). The plan is read as a graph of machines and
     * wire networks: a machine points at the networks it makes into, a network at the machines it feeds. A loop in it
     * counts as one step: its machines and networks share one place ({@link Loops}), so the graph of places is acyclic.
     * A machine's stage is the most machines before it (0 for one fed by nothing), its depth the most machines after it
     * (0 for one feeding nothing).
     *
     * <p>
     * At an input, the steps already in the good: the fewest machines of the plan it takes to make it, counting the one
     * that makes it (wheat 1, flour 2), so a plan short of bread buys wheat and runs its own mill. At an output, the
     * steps still ahead of the good: the most machines it could still go through, counting the one that would take it
     * (wheat 2, flour 1), so spare wheat is milled and sold as flour where nothing further on can take it.
     */
    private int[] steps() {
        final int n = machines.size();
        final Map<Integer, Integer> networkNode = new HashMap<>();
        for (int p = 0; p < connectedPorts.size(); p++)
            networkNode.putIfAbsent(portComponent[p], n + networkNode.size());
        final int nodes = n + networkNode.size();
        final List<List<Integer>> next = new ArrayList<>(nodes), makers = new ArrayList<>(nodes),
            takers = new ArrayList<>(nodes);
        for (int v = 0; v < nodes; v++) {
            next.add(new ArrayList<>());
            makers.add(new ArrayList<>());
            takers.add(new ArrayList<>());
        }
        for (int p = 0; p < connectedPorts.size(); p++) {
            final ConnectedPort port = connectedPorts.get(p);
            final int network = networkNode.get(portComponent[p]);
            final List<Integer> side = port.input() ? takers.get(network) : makers.get(network);
            if (side.contains(port.machine())) continue;
            side.add(port.machine());
            if (port.input()) next.get(network)
                .add(port.machine());
            else next.get(port.machine())
                .add(network);
        }
        final int[] loop = Loops.of(next);
        int loops = 0;
        for (final int l : loop) loops = Math.max(loops, l + 1);
        final boolean[] hasMachine = new boolean[loops];
        for (int m = 0; m < n; m++) hasMachine[loop[m]] = true;
        final List<List<Integer>> after = new ArrayList<>(loops);
        for (int l = 0; l < loops; l++) after.add(new ArrayList<>());
        for (int v = 0; v < nodes; v++) {
            for (final int w : next.get(v)) if (loop[v] != loop[w]) after.get(loop[v])
                .add(loop[w]);
        }
        // Loops numbers the places so that every edge between two runs from a higher number to a lower one: counting
        // down visits each after everything before it, counting up each after everything after it.
        final int[] stage = new int[loops], depth = new int[loops];
        for (int l = loops - 1; l >= 0; l--) {
            for (final int k : after.get(l)) stage[k] = Math.max(stage[k], stage[l] + (hasMachine[k] ? 1 : 0));
        }
        for (int l = 0; l < loops; l++) {
            for (final int k : after.get(l)) depth[l] = Math.max(depth[l], depth[k] + (hasMachine[k] ? 1 : 0));
        }
        final int[] out = new int[connectedPorts.size()];
        for (int p = 0; p < out.length; p++) {
            final ConnectedPort port = connectedPorts.get(p);
            final int network = networkNode.get(portComponent[p]);
            if (splitSteps.length > 0) splitSteps[p] = port.input() ? stage[loop[network]] : depth[loop[network]];
            if (port.input()) {
                int fewest = Integer.MAX_VALUE;
                for (final int m : makers.get(network)) fewest = Math.min(fewest, stage[loop[m]]);
                out[p] = fewest + 1;
            } else {
                int most = 0;
                for (final int m : takers.get(network)) most = Math.max(most, depth[loop[m]]);
                out[p] = most + 1;
            }
        }
        return out;
    }

    /**
     * The capped machine-sharing groups, as machine indices. A group holds node ids by geometry, so
     * a node that has since left the chart is skipped, and a group left with nothing to constrain
     * (no machines, or a capacity of zero) is not a pool at all.
     */
    private void buildPools(final SolveInput input) {
        for (final SolveInput.PoolIn pool : input.pools()) {
            if (pool.capacity() <= 0) continue;
            final List<Integer> members = new ArrayList<>();
            for (final UUID nodeId : pool.machines()) {
                final Integer m = machineIndex.get(nodeId);
                if (m != null && !members.contains(m)) members.add(m);
            }
            if (members.isEmpty()) continue;
            pools.add(new Pool(List.copyOf(members), pool.capacity(), pool.exact(), !pool.exact() && pool.upTo()));
        }
    }

    /**
     * By default a buffer adds an edge from each maker to each user of the same ingredient, after the drawn edges,
     * in drawer, link and taker order. The benchmark can connect the same ports through a junction instead.
     * Both layouts share one network's gates and use stable edge ids so islands solved apart merge by id.
     */
    private void buildBuffers(final SolveInput in, Set<UUID> compact) {
        for (final SolveInput.DrawerIn drawer : in.drawers()) {
            if (drawer.kind() != Drawer.Kind.BUFFER) {
                bufferEdges.add(new int[0]);
                continue;
            }
            if (compact.contains(drawer.id())) {
                buildBufferLegs(drawer);
                continue;
            }
            final List<Integer> made = new ArrayList<>();
            for (final Drawer.Link from : drawer.links()) {
                final Integer src = usable(from, false);
                if (src == null) continue;
                for (final Drawer.Link to : drawer.takers()) {
                    final Integer dst = usable(to, true);
                    if (dst == null) continue;
                    if (machines.get(src)
                        .port(from.portIndex(), false)
                        .resource()
                        != machines.get(dst)
                            .port(to.portIndex(), true)
                            .resource())
                        continue;
                    final int srcPort = internPort(src, from.portIndex(), false);
                    final int dstPort = internPort(dst, to.portIndex(), true);
                    final int e = edges.size();
                    edges.add(new EdgeData(bufferEdgeId(drawer.id(), from, to), srcPort, dstPort));
                    connectedPorts.get(srcPort)
                        .edges()
                        .add(e);
                    connectedPorts.get(dstPort)
                        .edges()
                        .add(e);
                    made.add(e);
                }
            }
            bufferEdges.add(
                made.stream()
                    .mapToInt(Integer::intValue)
                    .toArray());
        }
    }

    private record Junction(int endpoint, List<Integer> makers, int[] takers) {}

    /**
     * Index users by ingredient before visiting makers. The first maker of an ingredient interns its users
     * immediately, in link order, so the connected ports and gate order match the pair model. Unmatched ports
     * stay unwired. Each junction lives only in the edge graph, never as a machine in AUTO's step count.
     */
    private void buildBufferLegs(final SolveInput.DrawerIn drawer) {
        final Map<Integer, List<Drawer.Link>> users = new HashMap<>();
        for (final Drawer.Link link : new LinkedHashSet<>(drawer.takers())) {
            final Integer m = usable(link, true);
            if (m == null) continue;
            final int resource = machines.get(m)
                .port(link.portIndex(), true)
                .resource();
            users.computeIfAbsent(resource, k -> new ArrayList<>())
                .add(link);
        }
        final Map<PortRef, Integer> legs = new HashMap<>();
        bufferLegs.put(drawer.id(), legs);
        final Map<Integer, Junction> junctions = new LinkedHashMap<>();
        final List<Integer> made = new ArrayList<>();
        for (final Drawer.Link link : new LinkedHashSet<>(drawer.links())) {
            final Integer m = usable(link, false);
            if (m == null) continue;
            final int resource = machines.get(m)
                .port(link.portIndex(), false)
                .resource();
            final List<Drawer.Link> matches = users.get(resource);
            if (matches == null) continue;
            final Junction junction = junctions.computeIfAbsent(
                resource,
                k -> new Junction(
                    ~(bufferBalances.size() + junctions.size()),
                    new ArrayList<>(),
                    new int[matches.size()]));
            final int e = addLeg(drawer.id(), legs, link, false, junction.endpoint());
            made.add(e);
            junction.makers()
                .add(e);
            if (junction.makers()
                .size() == 1) {
                for (int i = 0; i < matches.size(); i++)
                    junction.takers()[i] = addLeg(drawer.id(), legs, matches.get(i), true, junction.endpoint());
            }
        }
        for (final Junction junction : junctions.values()) bufferBalances.add(
            new BufferBalance(
                junction.makers()
                    .stream()
                    .mapToInt(Integer::intValue)
                    .toArray(),
                junction.takers()));
        bufferEdges.add(
            made.stream()
                .mapToInt(Integer::intValue)
                .toArray());
    }

    private int addLeg(final UUID drawer, final Map<PortRef, Integer> legs, final Drawer.Link link, final boolean input,
        final int junction) {
        final int port = internPort(machineIndex.get(link.nodeId()), link.portIndex(), input);
        final String key = "leg:" + drawer + ":" + input + ":" + link.nodeId() + "#" + link.portIndex();
        final UUID id = UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
        final int e = edges.size();
        edges.add(input ? new EdgeData(id, junction, port) : new EdgeData(id, port, junction));
        connectedPorts.get(port)
            .edges()
            .add(e);
        legs.put(new PortRef(link.nodeId(), link.portIndex(), input), e);
        return e;
    }

    /** The machine a buffer's link names, when the port is there and carries something; else null. */
    @Nullable
    private Integer usable(final Drawer.Link link, final boolean input) {
        final Integer m = machineIndex.get(link.nodeId());
        if (m == null) return null;
        final Machine md = machines.get(m);
        return md.hasPort(link.portIndex(), input) && md.qty(link.portIndex(), input) > 0 ? m : null;
    }

    /** A buffer edge's id, from the same text as the TypeScript port's {@code bufferEdgeId}. */
    public static UUID bufferEdgeId(final UUID drawer, final Drawer.Link from, final Drawer.Link to) {
        return UUID.nameUUIDFromBytes(
            ("buffer:" + drawer
                + ":"
                + from.nodeId()
                + "#"
                + from.portIndex()
                + ">"
                + to.nodeId()
                + "#"
                + to.portIndex()).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Every drawer as a {@link DrawerRow}. Links are checked the way edges are: a link to a node that
     * left the chart, to a port index past the node's ports, or to a port that carries nothing is
     * skipped, so a stale link costs that link and not the solve. Must run after the edges are
     * interned: whether a linked port is wired is whether it was interned.
     */
    private void buildDrawers(final SolveInput in) {
        for (int at = 0; at < in.drawers()
            .size(); at++) {
            final SolveInput.DrawerIn drawer = in.drawers()
                .get(at);
            if (drawer.kind() == Drawer.Kind.BUFFER) {
                final List<PortRef> refs = new ArrayList<>();
                for (final Drawer.Link link : drawer.links())
                    if (usable(link, false) != null) refs.add(new PortRef(link.nodeId(), link.portIndex(), false));
                for (final Drawer.Link link : drawer.takers())
                    if (usable(link, true) != null) refs.add(new PortRef(link.nodeId(), link.portIndex(), true));
                drawers.add(
                    new DrawerRow(
                        drawer.id(),
                        drawer.label(),
                        drawer.kind(),
                        drawer.rule(),
                        drawer.rate(),
                        new int[0],
                        new double[0],
                        new int[0],
                        List.copyOf(refs),
                        bufferEdges.get(at)));
                continue;
            }
            final boolean input = drawer.kind()
                .linksInputs();
            final Map<Integer, Double> perMachine = new TreeMap<>();
            final List<Integer> ports = new ArrayList<>();
            final List<PortRef> refs = new ArrayList<>();
            for (final Drawer.Link link : drawer.links()) {
                final Integer m = machineIndex.get(link.nodeId());
                if (m == null) continue;
                final Machine md = machines.get(m);
                if (!md.hasPort(link.portIndex(), input)) continue;
                final double qty = md.qty(link.portIndex(), input);
                if (qty <= 0) continue;
                refs.add(new PortRef(link.nodeId(), link.portIndex(), input));
                final Integer port = portLookup.get(portKey(m, link.portIndex(), input));
                if (port != null) {
                    if (!ports.contains(port)) ports.add(port);
                } else {
                    perMachine.merge(m, qty, Double::sum);
                }
            }
            final int[] extentMachines = new int[perMachine.size()];
            final double[] extentQty = new double[perMachine.size()];
            int i = 0;
            for (final Map.Entry<Integer, Double> e : perMachine.entrySet()) {
                extentMachines[i] = e.getKey();
                extentQty[i++] = e.getValue();
            }
            drawers.add(
                new DrawerRow(
                    drawer.id(),
                    drawer.label(),
                    drawer.kind(),
                    drawer.kind()
                        .hasRule() ? drawer.rule() : Drawer.Rule.ANY,
                    drawer.rate(),
                    extentMachines,
                    extentQty,
                    ports.stream()
                        .mapToInt(Integer::intValue)
                        .toArray(),
                    List.copyOf(refs),
                    new int[0]));
        }
    }

    /** The {@link #portLookup} key of a machine's port. */
    public static long portKey(final int machine, final int portIndex, final boolean input) {
        return ((long) machine << 32) | ((long) portIndex << 1) | (input ? 1 : 0);
    }

    /**
     * Ingredient identity is structural: connected components of ports under the drawn edges. One
     * gate covers a component's input ports, one its output ports - so the binary count is ~2x
     * intermediates and not one per port.
     */
    private void buildGates() {
        final int n = connectedPorts.size();
        final int[] root = new int[n + bufferBalances.size()];
        for (int i = 0; i < root.length; i++) {
            root[i] = i;
        }
        for (final EdgeData e : edges) {
            final int src = e.srcPort(), dst = e.dstPort();
            union(root, src < 0 ? n + ~src : src, dst < 0 ? n + ~dst : dst);
        }
        portGate = new int[n];
        portComponent = new int[n];
        final Map<Long, Integer> gateLookup = new HashMap<>();
        for (int p = 0; p < n; p++) {
            final boolean input = connectedPorts.get(p)
                .input();
            portComponent[p] = find(root, p);
            final long key = ((long) portComponent[p] << 1) | (input ? 1 : 0);
            Integer gate = gateLookup.get(key);
            if (gate == null) {
                gates.add(new Gate(input, new ArrayList<>()));
                gate = gates.size() - 1;
                gateLookup.put(key, gate);
            }
            gates.get(gate)
                .ports()
                .add(p);
            portGate[p] = gate;
        }
    }

    private int internPort(final int machine, final int portIndex, final boolean input) {
        final long key = portKey(machine, portIndex, input);
        return portLookup.computeIfAbsent(key, k -> {
            connectedPorts.add(
                new ConnectedPort(
                    machine,
                    portIndex,
                    input,
                    machines.get(machine)
                        .qty(portIndex, input),
                    new ArrayList<>()));
            return connectedPorts.size() - 1;
        });
    }

    private static int find(final int[] root, final int i) {
        int r = i;
        while (root[r] != r) {
            r = root[r];
        }
        root[i] = r;
        return r;
    }

    private static void union(final int[] root, final int a, final int b) {
        root[find(root, a)] = find(root, b);
    }
}

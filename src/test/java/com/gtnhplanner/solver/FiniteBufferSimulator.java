package com.gtnhplanner.solver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.gtnhplanner.data.flowchart.balancer.SolveInput.Machine;
import com.gtnhplanner.data.flowchart.balancer.SolveInput.PortIn;

/**
 * A fixed line with one shared hopper per resource. The fixture supplies the routing, installed machines and
 * external connections. Only recipe quantities and timings come from the snapshot. No automatic buying or selling.
 *
 * At each tick boundary drain open outlets and refill sources, finish due crafts, then start idle machines.
 * Both passes use installation order for ties. Outputs must all fit together. A blocked craft keeps its inputs
 * until it can commit, so a full outlet can stop the whole line. A freed slot is usable at the next finish pass.
 */
final class FiniteBufferSimulator {

    static final int TICKS_PER_SECOND = 20;

    static final class Hopper {

        final int capacity, initial;
        int stock;
        boolean refill, drain;
        long supplied, withdrawn, produced, consumed;

        private Hopper(int capacity, int initial) {
            if (initial < 0 || initial > capacity) throw new IllegalArgumentException("Invalid initial stock");
            this.capacity = capacity;
            this.initial = stock = initial;
        }

        private void exchange() {
            if (drain) {
                withdrawn += stock;
                stock = 0;
            }
            if (refill) {
                supplied += capacity - stock;
                stock = capacity;
            }
        }
    }

    private final Map<Integer, Hopper> hoppers = new HashMap<>();
    private final List<Unit> units = new ArrayList<>();
    private long tick;

    Hopper hopper(PortIn port, int capacity, int initial) {
        Hopper hopper = new Hopper(capacity, initial);
        if (hoppers.putIfAbsent(port.resource(), hopper) != null)
            throw new IllegalArgumentException("Duplicate hopper for " + port.name());
        return hopper;
    }

    /** Shared by the physical copies of one recipe. */
    static final class Crafts {

        long completed;
    }

    Crafts install(Machine machine, int count) {
        if (machine.throughputFactor() != 1 || count <= 0) throw new IllegalArgumentException(machine.name());
        int duration = whole(machine.durationTicks());
        Map<Hopper, Integer> inputs = amounts(machine.inputs());
        Map<Hopper, Integer> outputs = amounts(machine.outputs());
        Crafts crafts = new Crafts();
        for (int i = 0; i < count; i++) units.add(new Unit(duration, inputs, outputs, crafts));
        return crafts;
    }

    private Map<Hopper, Integer> amounts(List<PortIn> ports) {
        Map<Hopper, Integer> amounts = new HashMap<>();
        for (PortIn port : ports) {
            Hopper hopper = hoppers.get(port.resource());
            if (hopper == null || port.chance() != 1 || port.free()) throw new IllegalArgumentException(port.name());
            amounts.merge(hopper, whole(port.amount() * port.multiplier()), Math::addExact);
        }
        return amounts;
    }

    private static int whole(double value) {
        if (value <= 0 || value != (int) value)
            throw new IllegalArgumentException("Expected positive integer " + value);
        return (int) value;
    }

    private static final class Unit {

        final int duration;
        final Map<Hopper, Integer> inputs, outputs;
        final Crafts crafts;
        long due = -1;

        Unit(int duration, Map<Hopper, Integer> inputs, Map<Hopper, Integer> outputs, Crafts crafts) {
            this.duration = duration;
            this.inputs = inputs;
            this.outputs = outputs;
            this.crafts = crafts;
        }

        void finish(long tick) {
            if (due < 0 || due > tick) return;
            for (var output : outputs.entrySet()) {
                Hopper h = output.getKey();
                if (h.capacity - h.stock < output.getValue()) return;
            }
            inputs.forEach((h, amount) -> h.consumed += amount);
            outputs.forEach((h, amount) -> {
                h.stock += amount;
                h.produced += amount;
            });
            crafts.completed++;
            due = -1;
        }

        void start(long tick) {
            if (due >= 0) return;
            for (var input : inputs.entrySet()) if (input.getKey().stock < input.getValue()) return;
            inputs.forEach((h, amount) -> h.stock -= amount);
            due = tick + duration;
        }
    }

    int held(Hopper hopper) {
        int total = 0;
        for (Unit unit : units) if (unit.due >= 0) total += unit.inputs.getOrDefault(hopper, 0);
        return total;
    }

    void run(int ticks) {
        for (int i = 0; i < ticks; i++) {
            for (Hopper h : hoppers.values()) h.exchange();
            for (Unit unit : units) unit.finish(tick);
            for (Unit unit : units) unit.start(tick);
            for (var entry : hoppers.entrySet()) {
                Hopper h = entry.getValue();
                long expected = h.initial + h.supplied + h.produced - h.consumed - h.withdrawn;
                int running = held(h);
                if (h.stock < 0 || h.stock > h.capacity || expected != (long) h.stock + running)
                    throw new AssertionError(
                        "Tick " + tick
                            + ", resource "
                            + entry.getKey()
                            + ", expected "
                            + expected
                            + ", in hopper "
                            + h.stock
                            + "/"
                            + h.capacity
                            + ", in crafts "
                            + running);
            }
            tick++;
        }
    }
}

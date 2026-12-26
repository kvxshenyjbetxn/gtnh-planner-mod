package com.gtnhplanner.importer;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import com.gtnhplanner.data.flowchart.Drawer;
import com.gtnhplanner.importer.FfDrawers.Role;
import com.gtnhplanner.importer.FfPlan.FfEdge;
import com.gtnhplanner.importer.FfPlan.FfStorage;

/** Resolve each ratio wire to its actual port. Only apply the split after every drawer has claimed its ports. */
public final class BufferRatios {

    private final Map<String, Split> buffers = new LinkedHashMap<>();

    public BufferRatios(final List<FfStorage> storages, final Map<String, Role> roles, final List<FfEdge> wires) {
        for (final FfStorage s : storages) {
            if (roles.get(s.id()) != Role.BUFFER) continue;
            final String mode = s.bufferMode();
            if (mode == null || mode.isBlank() || "strict".equals(mode) || "overflow".equals(mode)) continue;
            buffers.put(s.id(), new Split(s));
        }
        if (buffers.isEmpty()) return;
        for (final FfEdge e : wires) {
            final Split in = buffers.get(e.target()), out = buffers.get(e.source());
            if (in != null) in.branch(in.inputs, e.source(), e.ratioInputWeight());
            if (out != null) out.branch(out.outputs, e.target(), e.ratioWeight());
        }
    }

    /** The direction is the card's, so an input is a branch out of the buffer. */
    public void connected(final FfEdge edge, final UUID node, final int port, final boolean input) {
        final Split split = buffers.get(input ? edge.source() : edge.target());
        if (split != null) split.weights.put(
            new Drawer.Held(new Drawer.Link(node, port), input),
            input ? edge.ratioWeight() : edge.ratioInputWeight());
    }

    public void apply(final Map<String, Drawer> drawers, final ImportReport report) {
        buffers.forEach((id, split) -> split.apply(drawers.get(id), report));
    }

    private static final class Split {

        final FfStorage storage;
        final Map<String, BigDecimal> inputs = new LinkedHashMap<>(), outputs = new LinkedHashMap<>();
        final Map<Drawer.Held, Double> weights = new LinkedHashMap<>();
        int wires;
        boolean invalid;

        Split(final FfStorage storage) {
            this.storage = storage;
            final Double retained = storage.ratioExportPercent();
            invalid = retained != null && !(retained >= 0 && retained <= 100);
        }

        void branch(final Map<String, BigDecimal> side, final String card, @Nullable final Double weight) {
            wires++;
            if (weight != null && (!Double.isFinite(weight) || weight < 0)) invalid = true;
            addWeight(side, card, weight);
        }

        /** Shared sections are one branch on the site. A merged, missing or stolen link would change the split. */
        boolean matches(final Drawer drawer) {
            if (!drawer.isBuffer() || wires != inputs.size() + outputs.size() || wires != weights.size()) return false;
            final List<Drawer.Held> held = drawer.held();
            return held.size() == wires && weights.keySet()
                .containsAll(held);
        }

        void apply(@Nullable final Drawer drawer, final ImportReport report) {
            final Double retained = storage.ratioExportPercent();
            final boolean ratio = "ratio".equals(storage.bufferMode());
            if (ratio && !invalid && drawer != null && matches(drawer)) {
                weights.forEach(
                    (held, weight) -> { if (weight != null) drawer.setWeight(held.link(), held.input(), weight); });
                if (retained != null) drawer.setRetainedPercent(retained);
                return;
            }
            final List<String> lost = new ArrayList<>();
            if (!ratio) lost.add("unsupported buffer mode " + storage.bufferMode());
            describe(lost, "input", inputs);
            describe(lost, "output", outputs);
            if (retained != null && Double.isFinite(retained) && retained > 0)
                lost.add(number(BigDecimal.valueOf(retained)) + "% retained for export");
            if (invalid) lost.add("invalid ratio");
            if (lost.isEmpty()) lost.add("unresolved ratio branches");
            final String name = storage.displayName() == null || storage.displayName()
                .isBlank() ? storage.resourceId() : storage.displayName();
            report.add(
                ImportReport.Kind.DROPPED,
                name + " (" + storage.id() + ")",
                "Buffer rule lost: " + String.join(", ", lost));
        }
    }

    private static void addWeight(final Map<String, BigDecimal> weights, final String card,
        @Nullable final Double weight) {
        // Shared-machine sections are one branch on the website.
        final String owner = card.replaceFirst("#r[0-9]+$", "");
        weights.merge(
            owner,
            weight != null && Double.isFinite(weight) && weight >= 0 ? BigDecimal.valueOf(weight) : BigDecimal.ONE,
            BigDecimal::add);
    }

    private static void describe(final List<String> lost, final String side, final Map<String, BigDecimal> weights) {
        if (weights.size() > 1 || weights.values()
            .stream()
            .anyMatch(w -> w.signum() == 0)) {
            lost.add(
                side + " weights "
                    + weights.values()
                        .stream()
                        .map(BufferRatios::number)
                        .collect(Collectors.joining(":"))
                    + " ("
                    + String.join(", ", weights.keySet())
                    + ")");
        }
    }

    private static String number(final BigDecimal value) {
        return value.stripTrailingZeros()
            .toPlainString();
    }
}

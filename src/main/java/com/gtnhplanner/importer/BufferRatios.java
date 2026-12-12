package com.gtnhplanner.importer;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import com.gtnhplanner.importer.FfDrawers.Role;
import com.gtnhplanner.importer.FfPlan.FfEdge;
import com.gtnhplanner.importer.FfPlan.FfStorage;

/** Reports the website's active branch and export shares that ordinary buffer drawers cannot enforce. */
final class BufferRatios {

    private final Map<String, BigDecimal> inputs = new LinkedHashMap<>(), outputs = new LinkedHashMap<>();

    static void report(final FfPlan plan, final Map<String, Role> roles, final ImportReport report) {
        final Map<String, BufferRatios> buffers = new LinkedHashMap<>();
        for (final FfStorage s : plan.storages())
            if ("ratio".equals(s.bufferMode()) && roles.get(s.id()) == Role.BUFFER)
                buffers.put(s.id(), new BufferRatios());
        if (buffers.isEmpty()) return;
        for (final FfEdge e : plan.edges()) {
            final BufferRatios in = buffers.get(e.target()), out = buffers.get(e.source());
            if (in != null) addWeight(in.inputs, e.source(), e.ratioInputWeight());
            if (out != null) addWeight(out.outputs, e.target(), e.ratioWeight());
        }
        for (final FfStorage s : plan.storages()) {
            final BufferRatios ratio = buffers.get(s.id());
            if (ratio == null) continue;
            final List<String> lost = new ArrayList<>();
            describe(lost, "input", ratio.inputs);
            describe(lost, "output", ratio.outputs);
            final Double retained = s.ratioExportPercent();
            if (retained != null && Double.isFinite(retained) && retained > 0)
                lost.add(number(BigDecimal.valueOf(Math.min(100, retained))) + "% retained for export");
            if (!lost.isEmpty()) {
                final String name = s.displayName() == null || s.displayName()
                    .isBlank() ? s.resourceId() : s.displayName();
                report.add(
                    ImportReport.Kind.DROPPED,
                    name + " (" + s.id() + ")",
                    "Buffer rule lost: " + String.join(", ", lost));
            }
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

package com.gtnhplanner.ui.canvas;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.gtnhplanner.ui.canvas.WireLayer.Wire;

/** Display-only state for the wire experiment. The solver, router, minimap and exports always see the targets. */
final class WireMotion {

    private static final long DURATION = 240_000_000L;
    private final Map<UUID, Track> tracks = new HashMap<>();
    private final boolean transitions;
    private long now;
    private boolean values;
    private List<Wire> last;

    WireMotion(boolean transitions) {
        this.transitions = transitions;
    }

    private static final class Value {

        double from, target;
        long start, visible;
        boolean initial = true;

        double sample(double next, long now, boolean ease) {
            visible = now;
            if (initial || !ease) {
                initial = false;
                from = target = next;
            } else if (next != target) {
                from = at(now);
                target = next;
                start = now;
            }
            return at(now);
        }

        private double at(long now) {
            if (from == target || now - start >= DURATION) return target;
            double t = (double) (now - start) / DURATION;
            return from + (target - from) * t * (2 - t);
        }
    }

    private static final class Track {

        final Value rate = new Value(), width = new Value();
        double phase;
        long pathStart, previous;
        List<int[]> from, goal, shown;
        boolean steered;

        Wire frame(Wire w, long now, boolean move, boolean values, boolean morph) {
            double amount = rate.sample(w.perSecond(), now, values && w.perSecond() > 0);
            float size = (float) width.sample(w.width(), now, values && w.perSecond() > 0);
            if (previous != 0 && move && amount > 0) phase = (phase + (now - previous) * 1e-9 * speed(amount)) % 1;
            previous = now;

            boolean fixed = !w.stops()
                .isEmpty();
            // Never drag a dock away from a moving machine, or ease a waypoint out from under the mouse.
            if (!morph || fixed
                || steered
                || goal == null
                || !Arrays.equals(
                    goal.get(0),
                    w.path()
                        .get(0))
                || !Arrays.equals(
                    goal.get(goal.size() - 1),
                    w.path()
                        .get(
                            w.path()
                                .size() - 1))) {
                from = null;
                goal = w.path();
            } else if (goal != w.path()) {
                if (!same(goal, w.path())) {
                    pathStart = now;
                    from = shown;
                }
                goal = w.path();
            }
            steered = fixed;
            if (now - pathStart >= DURATION) from = null;
            shown = from == null ? goal : blend(from, goal, (double) (now - pathStart) / DURATION);
            if (shown == w.path() && size == w.width() && amount == w.perSecond()) return w;
            return new Wire(
                w.key(),
                w.kind(),
                w.edge(),
                w.drawer(),
                w.link(),
                w.color(),
                size,
                amount,
                shown,
                w.resource(),
                w.stops());
        }
    }

    static double speed(double rate) {
        return rate <= 0 ? 0 : 0.55 + Math.min(2, Math.log1p(rate) * 0.23);
    }

    private static boolean same(List<int[]> a, List<int[]> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!Arrays.equals(a.get(i), b.get(i))) return false;
        return true;
    }

    // Repeat vertices of the shorter path. This keeps every original bend at both ends of the transition.
    private static List<int[]> blend(List<int[]> a, List<int[]> b, double t) {
        int n = Math.max(a.size(), b.size());
        List<int[]> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            int[] p = a.get(i * (a.size() - 1) / (n - 1)), q = b.get(i * (b.size() - 1) / (n - 1));
            out.add(
                new int[] { (int) Math.round(p[0] * (1 - t) + q[0] * t), (int) Math.round(p[1] * (1 - t) + q[1] * t) });
        }
        return out;
    }

    List<Wire> frame(List<Wire> wires, long time, boolean movement, boolean animateValues, boolean direct) {
        fields.values()
            .removeIf(field -> field.visible != now);
        now = time;
        values = transitions && animateValues;
        if (!values) fields.clear();
        List<Wire> result = null;
        for (int i = 0; i < wires.size(); i++) {
            Wire w = wires.get(i);
            Track track = tracks.computeIfAbsent(w.key(), k -> new Track());
            Wire shown = track.frame(w, time, movement, values, transitions && movement && !direct);
            if (shown != w) {
                if (result == null) result = new ArrayList<>(wires);
                result.set(i, shown);
            }
        }
        if (wires != last) {
            tracks.values()
                .removeIf(t -> t.previous != time);
            last = wires;
        }
        return result == null ? wires : result;
    }

    float phase(UUID id) {
        Track t = tracks.get(id);
        return t == null ? 0 : (float) t.phase;
    }

    private record Field(UUID card, boolean output, int index) {}

    private final Map<Field, Value> fields = new HashMap<>();

    double value(UUID card, boolean output, int index, double target) {
        if (!values) return target;
        return fields.computeIfAbsent(new Field(card, output, index), k -> new Value())
            .sample(target, now, true);
    }
}

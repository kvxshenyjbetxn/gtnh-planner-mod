package com.gtnhplanner.ui.canvas;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.gtnhplanner.ui.canvas.WireLayer.Wire;

/** Only the stroke and its moving dashes ease. Rates, routes and steering dots always reflect the current plan. */
final class WireMotion {

    private static final long DURATION = 240_000_000L;
    private final Map<UUID, Track> tracks = new HashMap<>();
    private List<Wire> last;

    private static final class Track {

        double phase, speed, fromSpeed, toSpeed;
        float width, fromWidth, toWidth;
        long start, previous;

        float update(Wire w, long now, boolean move, boolean ease) {
            double target = speed(w.perSecond());
            if (previous == 0 || !ease || target == 0) {
                width = toWidth = fromWidth = w.width();
                speed = toSpeed = fromSpeed = target;
            } else if (toSpeed != target || toWidth != w.width()) {
                fromWidth = width;
                fromSpeed = speed;
                toSpeed = target;
                toWidth = w.width();
                start = now;
            }
            if (width != toWidth || speed != toSpeed) {
                double t = Math.min(1, (double) (now - start) / DURATION);
                double remaining = (1 - t) * (1 - t);
                width = (float) (toWidth + (fromWidth - toWidth) * remaining);
                speed = toSpeed + (fromSpeed - toSpeed) * remaining;
            }
            if (previous != 0 && move && target > 0) phase = (phase + (now - previous) * 1e-9 * speed) % 1;
            previous = now;
            return width;
        }
    }

    static double speed(double rate) {
        return rate <= 0 ? 0 : 0.55 + Math.min(2, Math.log1p(rate) * 0.23);
    }

    List<Wire> frame(List<Wire> wires, long time, boolean movement, boolean animateValues) {
        List<Wire> result = null;
        for (int i = 0; i < wires.size(); i++) {
            Wire w = wires.get(i);
            Track track = tracks.computeIfAbsent(w.key(), k -> new Track());
            float width = track.update(w, time, movement, animateValues);
            if (width != w.width()) {
                if (result == null) result = new ArrayList<>(wires);
                result.set(
                    i,
                    new Wire(
                        w.key(),
                        w.kind(),
                        w.edge(),
                        w.drawer(),
                        w.link(),
                        w.color(),
                        width,
                        w.perSecond(),
                        w.path(),
                        w.resource(),
                        w.stops()));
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
        return (float) tracks.get(id).phase;
    }

    double currentSpeed(UUID id) {
        return tracks.get(id).speed;
    }
}

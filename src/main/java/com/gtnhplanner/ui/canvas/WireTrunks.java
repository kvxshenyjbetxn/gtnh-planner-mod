package com.gtnhplanner.ui.canvas;

import java.awt.geom.Line2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.gtnhplanner.layout.WireRouter.Box;
import com.gtnhplanner.layout.WireRouter.Wire;

/** A display-only overview. The underlying routes and steering dots stay intact. */
final class WireTrunks {

    private WireTrunks() {}

    record Terminal(UUID node, int port) {}

    static Map<UUID, List<int[]>> paths(List<Box> boxes, List<Wire> wires, List<Terminal> sources,
        Map<UUID, List<int[]>> paths) {
        Map<Terminal, List<Wire>> groups = new LinkedHashMap<>();
        Map<Integer, Terminal> first = new HashMap<>();
        var multiple = new java.util.HashSet<Integer>();
        int[] incoming = new int[boxes.size()];
        for (int i = 0; i < wires.size(); i++) {
            Wire w = wires.get(i);
            incoming[w.to()]++;
            Terminal previous = first.putIfAbsent(w.from(), sources.get(i));
            if (previous != null && !previous.equals(sources.get(i))) multiple.add(w.from());
            if (w.stops()
                .isEmpty() && w.from() != w.to())
                groups.computeIfAbsent(sources.get(i), k -> new ArrayList<>())
                    .add(w);
        }
        Map<UUID, List<int[]>> result = new HashMap<>();
        List<Integer> lanes = new ArrayList<>();
        for (List<Wire> group : groups.values()) {
            if (group.size() < 3 || multiple.contains(
                group.get(0)
                    .from()))
                continue;
            Box source = boxes.get(
                group.get(0)
                    .from());
            int x = source.x() + source.w(), y = source.y() + source.h() / 2;
            int end = Integer.MAX_VALUE, top = y, bottom = y;
            for (Wire w : group) {
                Box target = boxes.get(w.to());
                end = Math.min(end, target.x());
                top = Math.min(top, target.y() + target.h() / 2);
                bottom = Math.max(bottom, target.y() + target.h() / 2);
            }
            if ((long) end - x < 80) continue;
            int lane = x + (end - x) / 2;
            for (int used : lanes) if (Math.abs((long) used - lane) < 20) lane = used + 20;
            if (lane >= end - 20 || !clear(boxes, x + 1, y, lane, y) || !clear(boxes, lane, top, lane, bottom))
                continue;
            Map<UUID, List<int[]>> branches = new HashMap<>();
            for (Wire w : group) {
                Box target = boxes.get(w.to());
                int ty = target.y() + target.h() / 2;
                if (incoming[w.to()] == 1 && clear(boxes, lane, ty, target.x() - 1, ty)) {
                    branches.put(
                        w.key(),
                        List.of(
                            new int[] { x, y },
                            new int[] { lane, y },
                            new int[] { lane, ty },
                            new int[] { target.x(), ty }));
                }
            }
            if (branches.size() >= 3 && safe(paths, result, branches)) {
                lanes.add(lane);
                lanes.sort(Integer::compare);
                result.putAll(branches);
            }
        }
        return result;
    }

    /**
     * Compare each outside connection with this fan-out, including earlier accepted trunks. Count shared
     * crossings once across the group too, so one old crossing cannot pay for two on separate branches.
     */
    static boolean safe(Map<UUID, List<int[]>> paths, Map<UUID, List<int[]>> accepted,
        Map<UUID, List<int[]>> proposed) {
        Rectangle2D bounds = bounds(proposed);
        Set<Point2D> before = new HashSet<>(), after = new HashSet<>(), hits = new HashSet<>();
        for (var entry : paths.entrySet()) {
            if (proposed.containsKey(entry.getKey())) continue;
            List<int[]> other = accepted.getOrDefault(entry.getKey(), entry.getValue());
            if (!near(other, bounds)) continue;
            hits.clear();
            if (!crossings(other, proposed.keySet(), proposed, hits, true)) return false;
            int next = hits.size();
            if (next == 0) continue;
            after.addAll(hits);
            hits.clear();
            crossings(other, proposed.keySet(), paths, hits, false);
            if (next > hits.size()) return false;
            before.addAll(hits);
        }
        if (after.size() > before.size()) return false;
        if (before.containsAll(after)) return true;
        // Moving a branch away doesn't remove a crossing if two outside routes still meet there.
        before.removeIf(p -> !after.contains(p) && stillOccupied(p, paths, accepted, proposed.keySet()));
        return after.size() <= before.size();
    }

    private static boolean stillOccupied(Point2D point, Map<UUID, List<int[]>> paths, Map<UUID, List<int[]>> accepted,
        Set<UUID> group) {
        // Allow for the rounding used to identify a crossing shared by several branches.
        Rectangle2D site = new Rectangle2D.Double(point.getX() - 1e-6, point.getY() - 1e-6, 2e-6, 2e-6);
        int runs = 0;
        for (var entry : paths.entrySet()) {
            if (group.contains(entry.getKey())) continue;
            List<int[]> path = accepted.getOrDefault(entry.getKey(), entry.getValue());
            for (int i = 1; i < path.size(); i++) {
                int[] a = path.get(i - 1), b = path.get(i);
                if (site.intersectsLine(a[0], a[1], b[0], b[1]) && ++runs > 1) return true;
            }
        }
        return false;
    }

    private static Rectangle2D bounds(Map<UUID, List<int[]>> branches) {
        int[] start = branches.values()
            .iterator()
            .next()
            .get(0);
        Rectangle2D area = new Rectangle2D.Double(start[0], start[1], 0, 0);
        for (List<int[]> path : branches.values()) for (int[] p : path) area.add(p[0], p[1]);
        return new Rectangle2D.Double(area.getX() - 1, area.getY() - 1, area.getWidth() + 2, area.getHeight() + 2);
    }

    private static boolean near(List<int[]> path, Rectangle2D area) {
        for (int i = 1; i < path.size(); i++) {
            int[] a = path.get(i - 1), b = path.get(i);
            if (area.intersectsLine(a[0], a[1], b[0], b[1])) return true;
        }
        return false;
    }

    /** Reject a touch, overlap or T junction that would look like a connection to a different net. */
    private static boolean crossings(List<int[]> other, Set<UUID> group, Map<UUID, List<int[]>> paths,
        Set<Point2D> hits, boolean rejectTouches) {
        for (int i = 1; i < other.size(); i++) {
            int[] a = other.get(i - 1), b = other.get(i);
            for (UUID id : group) {
                List<int[]> p = paths.get(id);
                for (int k = 1; k < p.size(); k++) {
                    int[] c = p.get(k - 1), d = p.get(k);
                    if (!Line2D.linesIntersect(a[0], a[1], b[0], b[1], c[0], c[1], d[0], d[1])) continue;
                    // Distances along the outside segment and the branch, as fractions of their lengths.
                    double dx = (double) b[0] - a[0], dy = (double) b[1] - a[1], ex = (double) d[0] - c[0],
                        ey = (double) d[1] - c[1];
                    double x = (double) c[0] - a[0], y = (double) c[1] - a[1], det = dx * ey - dy * ex;
                    double t = (x * ey - y * ex) / det, u = (x * dy - y * dx) / det;
                    if (t > 0 && t < 1 && u > 0 && u < 1) {
                        // The same site reached along different lengths of spine can differ by a few ulps.
                        hits.add(
                            new Point2D.Double(
                                Math.rint((a[0] + t * dx) * 1e6) / 1e6,
                                Math.rint((a[1] + t * dy) * 1e6) / 1e6));
                    } else if (rejectTouches) return false;
                }
            }
        }
        return true;
    }

    private static boolean clear(List<Box> boxes, int x, int y, int right, int bottom) {
        for (Box b : boxes)
            if (b.x() <= right && b.y() <= bottom && b.x() + b.w() >= x && b.y() + b.h() >= y) return false;
        return true;
    }
}

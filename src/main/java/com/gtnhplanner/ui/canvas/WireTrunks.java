package com.gtnhplanner.ui.canvas;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.gtnhplanner.layout.WireRouter.Box;
import com.gtnhplanner.layout.WireRouter.Wire;

/** Overview experiment. Keep the real routes for editing and use a spine only in a clear distribution aisle. */
final class WireTrunks {

    private WireTrunks() {}

    record Terminal(UUID node, int port) {}

    static Map<UUID, List<int[]>> paths(List<Box> boxes, List<Wire> wires, List<Terminal> sources) {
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
            if (branches.size() >= 3) {
                lanes.add(lane);
                lanes.sort(Integer::compare);
                result.putAll(branches);
            }
        }
        return result;
    }

    private static boolean clear(List<Box> boxes, int x, int y, int right, int bottom) {
        for (Box b : boxes)
            if (b.x() <= right && b.y() <= bottom && b.x() + b.w() >= x && b.y() + b.h() >= y) return false;
        return true;
    }
}

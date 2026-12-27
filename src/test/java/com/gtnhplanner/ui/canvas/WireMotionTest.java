package com.gtnhplanner.ui.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.ui.canvas.WireLayer.Wire;

class WireMotionTest {

    private final UUID id = UUID.randomUUID();
    private final WireMotion motion = new WireMotion();

    private Wire wire(int y, double amount) {
        return new Wire(
            id,
            WireLayer.Kind.EDGE,
            null,
            null,
            null,
            0,
            amount > 0 ? (float) amount : 2,
            amount,
            List.of(new int[] { 0, 0 }, new int[] { 50, y }, new int[] { 100, 0 }),
            "test",
            List.of(new int[] { 50, y }));
    }

    private Wire frame(Wire w, long ms, boolean move, boolean values) {
        return motion.frame(List.of(w), ms * 1_000_000, move, values)
            .get(0);
    }

    @Test
    void onlyWidthsAndSpeedsEaseEvenWhenInterrupted() {
        frame(wire(0, 1), 1, true, true);
        Wire two = wire(80, 5);
        frame(two, 10, true, true);
        Wire midway = frame(two, 130, true, true);
        assertSame(two.path(), midway.path());
        assertSame(two.stops(), midway.stops());
        assertEquals(5, midway.perSecond());
        assertEquals(4, midway.width());
        double partial = motion.currentSpeed(id);
        assertTrue(partial > WireMotion.speed(1) && partial < WireMotion.speed(5));
        Wire next = wire(-30, 2);
        Wire start = frame(next, 130, true, true);
        assertSame(next.path(), start.path());
        assertSame(next.stops(), start.stops());
        assertEquals(2, start.perSecond());
        assertEquals(4, start.width());
        assertEquals(partial, motion.currentSpeed(id));
        assertSame(next, frame(next, 370, true, true));
        assertEquals(WireMotion.speed(2), motion.currentSpeed(id));
    }

    @Test
    void zeroStopsImmediatelyAndSettingsAreIndependent() {
        frame(wire(0, 2), 1, true, true);
        Wire goal = wire(55, 6);
        Wire still = frame(goal, 30, false, true);
        assertEquals(2, still.width());
        assertEquals(0, motion.phase(id));
        Wire moved = wire(95, 7);
        assertSame(moved, frame(moved, 50, true, false));
        assertEquals(WireMotion.speed(7), motion.currentSpeed(id));
        float phase = motion.phase(id);
        assertTrue(phase > 0);
        Wire stopped = wire(95, 0);
        assertSame(stopped, frame(stopped, 100, true, true));
        assertEquals(phase, motion.phase(id));
        assertEquals(0, motion.currentSpeed(id));
        Wire restart = wire(12, 4);
        assertSame(restart, frame(restart, 110, false, false));
        assertEquals(phase, motion.phase(id));
    }

    @Test
    void stableFlowUsesElapsedTimeAndKeepsTheDisplayCache() {
        List<Wire> board = List.of(wire(0, 4));
        assertSame(board, motion.frame(board, 1, true, true));
        assertSame(board, motion.frame(board, 500_000_001, true, true));
        assertEquals(WireMotion.speed(4) / 2, motion.phase(id), 1e-6);
        motion.frame(List.of(), 600_000_001, true, true);
        motion.frame(board, 700_000_001, true, true);
        assertEquals(0, motion.phase(id));
    }
}

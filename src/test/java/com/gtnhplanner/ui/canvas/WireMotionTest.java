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
    private final WireMotion motion = new WireMotion(true);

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
            List.of());
    }

    private Wire frame(Wire w, long ms, boolean move, boolean values) {
        return motion.frame(List.of(w), ms * 1000000, move, values, false)
            .get(0);
    }

    @Test
    void retargetsBothChannelsFromTheVisibleFrameAndSettles() {
        frame(wire(0, 1), 1, true, true);
        Wire two = wire(80, 5);
        frame(two, 10, true, true);
        Wire midway = frame(two, 130, true, true);
        assertEquals(
            40,
            midway.path()
                .get(1)[1]);
        assertEquals(4, midway.perSecond());
        assertEquals(4, midway.width());
        Wire next = wire(-30, 2);
        Wire start = frame(next, 130, true, true);
        assertEquals(
            40,
            start.path()
                .get(1)[1]);
        assertEquals(4, start.perSecond());
        assertSame(next, frame(next, 370, true, true));
        assertEquals(
            80,
            two.path()
                .get(1)[1]);
    }

    @Test
    void zeroStopsImmediatelyAndSettingsAreIndependent() {
        frame(wire(0, 2), 1, true, true);
        Wire goal = wire(55, 6);
        Wire still = frame(goal, 30, false, true);
        assertEquals(
            55,
            still.path()
                .get(1)[1]);
        assertEquals(2, still.perSecond());
        assertEquals(0, motion.phase(id));
        Wire moved = frame(wire(95, 7), 50, true, false);
        assertEquals(7, moved.perSecond());
        assertEquals(
            55,
            moved.path()
                .get(1)[1]);
        float phase = motion.phase(id);
        assertTrue(phase > 0);
        assertEquals(0, frame(wire(95, 0), 100, true, true).perSecond());
        assertEquals(phase, motion.phase(id));
        assertEquals(0, WireMotion.speed(0));
        assertTrue(WireMotion.speed(7) > WireMotion.speed(2));
    }

    @Test
    void steerAndArrangeUseExactPaths() {
        frame(wire(0, 1), 1, true, true);
        Wire next = wire(-30, 1);
        frame(next, 20, true, true);
        assertSame(
            next,
            motion.frame(List.of(next), 40000000, true, true, true)
                .get(0));
        Wire dot = new Wire(
            id,
            next.kind(),
            null,
            null,
            null,
            0,
            1,
            1,
            wire(80, 1).path(),
            "test",
            List.of(new int[] { 50, 80 }));
        assertSame(dot, frame(dot, 50, true, true));
    }

    @Test
    void movingDocksStayAttachedAndHiddenFieldsRestartAtTheirActualRate() {
        frame(wire(0, 1), 1, true, true);
        motion.value(id, true, 0, 12);
        for (int x = 5; x <= 40; x += 5) {
            Wire w = wire(x, 1).withPath(List.of(new int[] { x, 0 }, new int[] { 100, 0 }));
            assertSame(w, frame(w, x, true, true));
        }
        assertEquals(55, motion.value(id, true, 0, 55));
    }

    @Test
    void displayValuesSettleEvenWhenInterrupted() {
        Wire w = wire(0, 1);
        frame(w, 1, true, true);
        assertEquals(0, motion.value(id, false, -1, 0));
        frame(w, 10, true, true);
        assertEquals(0, motion.value(id, false, -1, 1));
        frame(w, 130, true, true);
        assertEquals(0.75, motion.value(id, false, -1, 0.2));
        frame(w, 400, true, true);
        assertEquals(0.2, motion.value(id, false, -1, 0.2));
        frame(w, 420, true, false);
        assertEquals(0.8, motion.value(id, false, -1, 0.8));
    }
}

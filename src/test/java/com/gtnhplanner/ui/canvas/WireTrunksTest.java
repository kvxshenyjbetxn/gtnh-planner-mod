package com.gtnhplanner.ui.canvas;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.layout.WireRouter.Box;
import com.gtnhplanner.layout.WireRouter.Wire;

class WireTrunksTest {

    private final UUID source = UUID.randomUUID();
    private final WireTrunks.Terminal output = new WireTrunks.Terminal(source, 0);
    private final List<Box> boxes = new ArrayList<>(
        List.of(
            new Box(0, 200, 320, 100),
            new Box(620, 0, 320, 100),
            new Box(620, 200, 320, 100),
            new Box(620, 400, 320, 100),
            new Box(620, 600, 320, 100)));
    private final List<Wire> wires = new ArrayList<>(
        List.of(
            new Wire(UUID.randomUUID(), 0, 1, 1),
            new Wire(UUID.randomUUID(), 0, 2, 1),
            new Wire(UUID.randomUUID(), 0, 3, 1)));

    private Map<UUID, List<int[]>> routes() {
        Map<UUID, List<int[]>> result = new HashMap<>();
        for (Wire w : wires) result.put(
            w.key(),
            line(
                320,
                250,
                620,
                boxes.get(w.to())
                    .y() + 50));
        return result;
    }

    private static List<int[]> line(int x, int y, int a, int b) {
        return List.of(new int[] { x, y }, new int[] { a, b });
    }

    @Test
    void rejectsAnExtraCrossingEvenWhenAnotherWireWouldLoseOne() {
        UUID a = wires.get(0)
            .key(),
            b = wires.get(1)
                .key(),
            c = wires.get(2)
                .key();
        var old = Map.of(a, line(0, 0, 100, 0), b, line(30, -20, 30, 20), c, line(70, 20, 70, 80));
        assertFalse(WireTrunks.safe(old, Map.of(), Map.of(a, line(0, 50, 100, 50))));
        assertTrue(WireTrunks.safe(old, Map.of(), Map.of(a, line(0, 10, 100, 10))));
        assertTrue(WireTrunks.safe(old, Map.of(), Map.of(a, line(0, -30, 100, -30))));
        assertFalse(WireTrunks.safe(old, Map.of(c, line(70, 5, 70, 80)), Map.of(a, line(0, 10, 100, 10))));
    }

    @Test
    void countsAnOverlappingSpineOnlyOnceAndRejectsTouches() {
        UUID a = wires.get(0)
            .key(),
            b = wires.get(1)
                .key(),
            c = wires.get(2)
                .key();
        var old = Map.of(a, line(0, 0, 100, 0), b, line(0, 50, 100, 50), c, line(70, -10, 70, 30));
        var shared = line(0, 15, 100, 15);
        assertTrue(WireTrunks.safe(old, Map.of(), Map.of(a, shared, b, shared)));
        assertFalse(WireTrunks.safe(old, Map.of(), Map.of(a, line(0, 30, 100, 30))));
        assertFalse(WireTrunks.safe(old, Map.of(), Map.of(a, line(70, 5, 70, 15))));
    }

    @Test
    void movingOffACrossingStillUsedByOtherWiresCannotPayForANewOne() {
        UUID branch = wires.get(0)
            .key(),
            vertical = wires.get(1)
                .key(),
            other = wires.get(2)
                .key();
        var old = Map
            .of(branch, line(320, 225, 620, 225), vertical, line(545, 185, 545, 305), other, line(505, 225, 585, 225));
        var moved = Map.of(branch, line(320, 250, 620, 250));
        assertFalse(WireTrunks.safe(old, Map.of(), moved));
        assertFalse(WireTrunks.safe(old, Map.of(other, line(535, 215, 555, 235)), moved));
        assertTrue(WireTrunks.safe(old, Map.of(other, line(505, 225, 525, 225)), moved));
    }

    @Test
    void oneCrossingOnAnExistingSpineCannotBecomeTwoOnItsBranches() {
        UUID a = wires.get(0)
            .key(),
            b = wires.get(1)
                .key(),
            c = wires.get(2)
                .key();
        var old = Map.of(a, line(50, 15, 150, 15), b, line(0, 100, 300, 100), c, line(0, 200, 300, 200));
        var accepted = Map.of(
            b,
            List.of(new int[] { 100, 0 }, new int[] { 100, 170 }, new int[] { 300, 170 }),
            c,
            List.of(new int[] { 100, 0 }, new int[] { 100, 350 }, new int[] { 300, 350 }));
        assertFalse(WireTrunks.safe(old, accepted, Map.of(a, line(150, 50, 150, 400))));
    }

    @Test
    void skipsOnlyTheFanOutThatWouldCrossAnotherRoute() {
        wires.add(new Wire(UUID.randomUUID(), 0, 4, 1, 2, 1, List.of(new int[] { 550, 50 })));
        var existing = routes();
        existing.put(
            wires.get(3)
                .key(),
            line(545, 20, 545, 70));
        assertTrue(
            WireTrunks.paths(boxes, wires, Collections.nCopies(4, output), existing)
                .isEmpty());
    }

    @Test
    void duplicateTargetWouldMakeBothBranchesUnselectable() {
        wires.add(new Wire(UUID.randomUUID(), 0, 1, 1));
        assertTrue(
            WireTrunks.paths(boxes, wires, Collections.nCopies(4, output), routes())
                .isEmpty());
    }

    @Test
    void branchesKeepIdentityAndShareOnlyAnOutput() {
        var paths = WireTrunks.paths(boxes, wires, Collections.nCopies(3, output), routes());
        assertEquals(3, paths.size());
        for (Wire w : wires) {
            var p = paths.get(w.key());
            assertArrayEquals(new int[] { 320, 250 }, p.get(0));
            assertArrayEquals(new int[] { 470, 250 }, p.get(1));
            assertArrayEquals(
                new int[] { 620, boxes.get(w.to())
                    .y() + 50 },
                p.get(3));
        }
        assertTrue(
            WireTrunks.paths(boxes, wires, List.of(output, output, new WireTrunks.Terminal(source, 1)), routes())
                .isEmpty());
    }

    @Test
    void leavesSteeredRoutesAloneAndFallsBackAroundBlockers() {
        wires.add(new Wire(UUID.randomUUID(), 0, 4, 1, 2, 1, List.of(new int[] { 400, 650 })));
        var sources = Collections.nCopies(4, output);
        var existing = routes();
        existing.put(
            wires.get(3)
                .key(),
            List.of(new int[] { 160, 300 }, new int[] { 160, 650 }, new int[] { 620, 650 }));
        assertEquals(
            3,
            WireTrunks.paths(boxes, wires, sources, existing)
                .size());
        boxes.add(new Box(425, 75, 95, 100));
        assertTrue(
            WireTrunks.paths(boxes, wires, sources, existing)
                .isEmpty());
    }
}

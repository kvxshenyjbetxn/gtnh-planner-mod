package com.gtnhplanner.ui.canvas;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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

    @Test
    void duplicateTargetWouldMakeBothBranchesUnselectable() {
        wires.add(new Wire(UUID.randomUUID(), 0, 1, 1));
        assertTrue(
            WireTrunks.paths(boxes, wires, Collections.nCopies(4, output))
                .isEmpty());
    }

    @Test
    void branchesKeepIdentityAndShareOnlyAnOutput() {
        var paths = WireTrunks.paths(boxes, wires, Collections.nCopies(3, output));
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
            WireTrunks.paths(boxes, wires, List.of(output, output, new WireTrunks.Terminal(source, 1)))
                .isEmpty());
    }

    @Test
    void leavesSteeredRoutesAloneAndFallsBackAroundBlockers() {
        wires.add(new Wire(UUID.randomUUID(), 0, 4, 1, 2, 1, List.of(new int[] { 400, 500 })));
        var sources = Collections.nCopies(4, output);
        assertEquals(
            3,
            WireTrunks.paths(boxes, wires, sources)
                .size());
        boxes.add(new Box(425, 75, 95, 100));
        assertTrue(
            WireTrunks.paths(boxes, wires, sources)
                .isEmpty());
    }
}

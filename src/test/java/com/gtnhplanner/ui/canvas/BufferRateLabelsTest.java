package com.gtnhplanner.ui.canvas;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;

import org.junit.jupiter.api.Test;

class BufferRateLabelsTest {

    @Test
    void usesVisiblePartOfWireAndAvoidsCardsAndPreviousLabels() {
        var layout = new BufferRateLabels(0, 0, 200, 100);
        var path = List.of(new int[] { 0, 50 }, new int[] { 900, 50 });
        layout.avoid(new float[] { 80, 20, 120, 45 });
        assertArrayEquals(new float[] { 80, 55, 120, 68 }, layout.place(path, true, 40, 13, 5));
        assertNull(layout.place(path, true, 40, 13, 5));
        assertNull(layout.place(List.of(new int[] { 230, 0 }, new int[] { 230, 100 }), false, 40, 13, 5));
    }

    @Test
    void startsAtMachineEndInEitherDirection() {
        var layout = new BufferRateLabels(0, 0, 200, 100);
        var path = List.of(new int[] { 0, 20 }, new int[] { 100, 20 }, new int[] { 100, 80 });
        assertArrayEquals(new float[] { 30, 2, 70, 15 }, layout.place(path, false, 40, 13, 5));
        assertArrayEquals(new float[] { 55, 43.5f, 95, 56.5f }, layout.place(path, true, 40, 13, 5));
    }
}

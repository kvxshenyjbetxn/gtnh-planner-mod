package com.gtnhplanner.hologram;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class HologramPlacementTest {

    private static void near(final double[] want, final double[] got) {
        for (int i = 0; i < 3; i++) assertEquals(want[i], got[i], 1e-5);
    }

    private static Hologram at(final int face, final float x, final float y, final float z) {
        final Hologram h = new Hologram(0, 10, 64, -20);
        h.face = face;
        h.offsetX = x;
        h.offsetY = y;
        h.offsetZ = z;
        return h;
    }

    @Test
    void noFaceIsTheBlocksOwnAnchor() {
        near(new double[] { 10.5, 65.85, -19.5 }, HologramPlacement.anchor(at(-1, 0, 0, 0)));
        near(new double[] { 11.5, 65.35, -20.5 }, HologramPlacement.anchor(at(-1, 1, -0.5f, -1)));
    }

    @Test
    void aFaceMeasuresFromItsFrontPoint() {
        // Factory Holograms: centre = block + (0.5, 1.85, 1.5) + stored offsets; its front presets are (0,-0.5,z-1).
        near(new double[] { 10.5, 65.35, -18.5 }, HologramPlacement.anchor(at(3, 0, 0, 0)));
        near(new double[] { 10.5, 65.35, -20.5 }, HologramPlacement.anchor(at(2, 0, 0, 0)));
        near(new double[] { 9.5, 65.35, -19.5 }, HologramPlacement.anchor(at(4, 0, 0, 0)));
        near(new double[] { 12.0, 66.35, -19.0 }, HologramPlacement.anchor(at(5, 0.5f, 1f, 0.5f)));
    }

    @Test
    void theBlockCentreIsNeverMovedByFaceOrOffsets() {
        near(new double[] { 10.5, 64.5, -19.5 }, HologramPlacement.blockCentre(at(-1, 0, 0, 0)));
        final Hologram moved = at(5, 0.5f, 1f, 0.5f);
        near(new double[] { 10.5, 64.5, -19.5 }, HologramPlacement.blockCentre(moved));
        assertNotEquals(HologramPlacement.anchor(moved)[1], HologramPlacement.blockCentre(moved)[1], 1e-5);
    }

    @Test
    void horizontalFaceTakesTheSideOrTheViewer() {
        assertEquals(4, HologramPlacement.horizontalFace(4, 9, 9));
        assertEquals(5, HologramPlacement.horizontalFace(1, 2, 1));
        assertEquals(4, HologramPlacement.horizontalFace(0, -2, 1));
        assertEquals(3, HologramPlacement.horizontalFace(1, 1, 2));
        assertEquals(2, HologramPlacement.horizontalFace(1, 1, -2));
    }
}

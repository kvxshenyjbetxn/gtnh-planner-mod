package com.gtnhplanner.ui.world;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class TagPlacerTest {

    private static WireTag tag(final String key, final float x, final float y, final float ux, final float uy) {
        final WireTag t = new WireTag(key, 1);
        t.tag = true;
        t.tw = 70;
        t.th = 15;
        t.anchorX = x;
        t.anchorY = y;
        t.ux = ux;
        t.uy = uy;
        t.vis = new float[] { x - 100 * ux, y - 100 * uy, x + 100 * ux, y + 100 * uy };
        return t;
    }

    private static boolean hit(final WireTag a, final WireTag b) {
        return a.tx < b.tx + b.tw && b.tx < a.tx + a.tw && a.ty < b.ty + b.th && b.ty < a.ty + a.th;
    }

    private static boolean hit(final WireTag a, final float[] b) {
        return a.tx < b[2] && b[0] < a.tx + a.tw && a.ty < b[3] && b[1] < a.ty + a.th;
    }

    private static void assertApart(final List<WireTag> tags) {
        for (int i = 0; i < tags.size(); i++) for (int j = i + 1; j < tags.size(); j++)
            assertFalse(hit(tags.get(i), tags.get(j)), "tags " + i + " and " + j + " overlap");
    }

    private static List<WireTag> bundle(final int n, final float ux, final float uy) {
        final List<WireTag> tags = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            final float x = 200, y = 100 + 4 * i;
            tags.add(tag("w" + i, x, y, ux, uy));
        }
        return tags;
    }

    @Test
    void loneTagStaysOnItsSpot() {
        final WireTag t = tag("a", 200, 100, 1, 0);
        new TagPlacer().place(List.of(t), List.of());
        assertEquals(200 - 35, t.tx, 0.001);
        assertEquals(100 - 7.5f, t.ty, 0.001);
        assertFalse(t.leader);
    }

    @Test
    void parallelBundleDoesNotOverlap() {
        final List<WireTag> tags = bundle(8, 1, 0);
        new TagPlacer().place(tags, List.of());
        assertApart(tags);
    }

    @Test
    void bundleAvoidsTakenBox() {
        final List<WireTag> tags = bundle(8, 1, 0);
        final float[] taken = { 90, 80, 310, 140 };
        new TagPlacer().place(tags, List.of(taken));
        assertApart(tags);
        for (final WireTag t : tags) assertFalse(hit(t, taken));
    }

    @Test
    void diagonalBundleDoesNotOverlap() {
        final List<WireTag> tags = bundle(6, 0.7071f, 0.7071f);
        new TagPlacer().place(tags, List.of());
        assertApart(tags);
    }
}

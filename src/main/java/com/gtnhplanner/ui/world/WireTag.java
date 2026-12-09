package com.gtnhplanner.ui.world;

import javax.annotation.Nullable;

/**
 * The part of a wire's tag that {@link TagPlacer} places and {@link WireArt} draws: its box on the screen, its spot on
 * its wire and the wire's way across the screen. {@link PlanOverlay}'s wires and the hologram cards' lines both are
 * one.
 */
class WireTag {

    /** The wire's name across frames: its ends and what it carries. */
    final String key;
    /** How big the tag is drawn (and the wire is thick): the size of the cards it joins. */
    final float scale;
    float tx, ty, tw, th;
    /** The part of its line on the screen where its tag can sit {x0, y0, x1, y1}, or null when none is. */
    @Nullable
    float[] vis;
    /** Its tag's spot on its wire on the screen, the wire's way across the screen, and whether the tag is off it. */
    float anchorX, anchorY, ux = 1, uy;
    boolean leader;
    /** Whether its tag shows. */
    boolean tag;

    WireTag(final String key, final float scale) {
        this.key = key;
        this.scale = scale;
    }

    boolean covers(final float x, final float y) {
        return x >= tx && x < tx + tw && y >= ty && y < ty + th;
    }
}

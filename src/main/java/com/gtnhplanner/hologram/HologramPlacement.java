package com.gtnhplanner.hologram;

/**
 * Where a hologram's panel is centred in the world: a port of Factory Holograms' placement. The panel's centre sits at
 * the block's middle in x and z, {@link Hologram#ANCHOR_Y} above its floor, plus the offsets on the world's axes. A
 * hologram placed on a face (2 north, 3 south, 4 west, 5 east) has its offsets measured from the point one block out
 * from that face and half a block lower (the "front"), as Factory Holograms' editor shows them; face -1 has none.
 * Pure: no game classes.
 */
public final class HologramPlacement {

    /** The drop below the anchor of a face's front point. */
    public static final float FRONT_DROP = -0.5f;

    private HologramPlacement() {}

    /** The front point of a face from the anchor: {x, y, z}; all zero for no face. */
    public static float[] front(final int face) {
        return switch (face) {
            case 2 -> new float[] { 0f, FRONT_DROP, -1f };
            case 3 -> new float[] { 0f, FRONT_DROP, 1f };
            case 4 -> new float[] { -1f, FRONT_DROP, 0f };
            case 5 -> new float[] { 1f, FRONT_DROP, 0f };
            default -> new float[] { 0f, 0f, 0f };
        };
    }

    /** The world position of the panel's centre: {x, y, z}. */
    public static double[] anchor(final Hologram h) {
        final float[] f = front(h.face);
        return new double[] { h.x + 0.5 + f[0] + h.offsetX, h.y + Hologram.ANCHOR_Y + f[1] + h.offsetY,
            h.z + 0.5 + f[2] + h.offsetZ };
    }

    /** The middle of the hologram's block, where a card's line to it ends: never moved by the face or the offsets. */
    public static double[] blockCentre(final Hologram h) {
        return new double[] { h.x + 0.5, h.y + 0.5, h.z + 0.5 };
    }

    /**
     * The face a click on a block's side puts a new hologram on: the side if it is a horizontal one, else the viewer's.
     */
    public static int horizontalFace(final int hitSide, final double viewerX, final double viewerZ) {
        if (hitSide >= 2 && hitSide <= 5) return hitSide;
        if (Math.abs(viewerX) > Math.abs(viewerZ)) return viewerX >= 0 ? 5 : 4;
        return viewerZ >= 0 ? 3 : 2;
    }
}

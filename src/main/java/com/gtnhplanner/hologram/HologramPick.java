package com.gtnhplanner.hologram;

import javax.annotation.Nullable;

/** Pure maths of a billboarded panel in the world: where a ray meets it (ported from Factory Holograms' pick). */
public final class HologramPick {

    private HologramPick() {}

    /**
     * The ray (origin o, unit direction d) against a panel centred on c, turned as the renderer turns it (rotate
     * -yaw about y, then pitch about x, then scale -s, -s), {@code w} by {@code h} panel pixels of {@code scale}
     * blocks.
     *
     * @return {t, u, v}: distance along the ray and the hit in panel pixels from the top left; null for a miss
     */
    @Nullable
    public static double[] panelHit(final double ox, final double oy, final double oz, final double dx, final double dy,
        final double dz, final double cx, final double cy, final double cz, final double yawDeg, final double pitchDeg,
        final double scale, final double w, final double h) {
        final double[] ex = rotate(-1, 0, 0, yawDeg, pitchDeg), ey = rotate(0, -1, 0, yawDeg, pitchDeg),
            n = rotate(0, 0, 1, yawDeg, pitchDeg);
        final double denom = dx * n[0] + dy * n[1] + dz * n[2];
        if (Math.abs(denom) < 1e-9) return null;
        final double t = ((cx - ox) * n[0] + (cy - oy) * n[1] + (cz - oz) * n[2]) / denom;
        if (t <= 0) return null;
        final double hx = ox + dx * t - cx, hy = oy + dy * t - cy, hz = oz + dz * t - cz;
        final double u = (hx * ex[0] + hy * ex[1] + hz * ex[2]) / scale + w / 2;
        final double v = (hx * ey[0] + hy * ey[1] + hz * ey[2]) / scale + h / 2;
        if (u < 0 || u > w || v < 0 || v > h) return null;
        return new double[] { t, u, v };
    }

    /** Ry(-yaw) * Rx(pitch) applied to a vector, as glRotatef(-yaw, y) then glRotatef(pitch, x) make it. */
    static double[] rotate(final double x, final double y, final double z, final double yawDeg, final double pitchDeg) {
        final double p = Math.toRadians(pitchDeg), a = Math.toRadians(-yawDeg);
        final double y1 = y * Math.cos(p) - z * Math.sin(p), z1 = y * Math.sin(p) + z * Math.cos(p);
        final double x2 = x * Math.cos(a) + z1 * Math.sin(a), z2 = -x * Math.sin(a) + z1 * Math.cos(a);
        return new double[] { x2, y1, z2 };
    }
}

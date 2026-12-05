package com.gtnhplanner.ui.world;

import java.util.List;

import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

import com.gtnhplanner.hologram.HologramLinks;

/**
 * Draws the lines between holograms (Factory Holograms' look, in the planner's colours): a camera-facing ribbon along
 * a curve lifted in +Y, a darker outline, arrowheads running along it; once depth tested and, if asked, once more
 * through walls at 30%. Coordinates are relative to the camera.
 */
final class HologramLinkPaint {

    private static final double MAX_SEGMENT = 0.25;

    /** One line from {@code from} to {@code to}, drawn at {@code fade} (0 to 1). */
    record Segment(double[] from, double[] to, float fade, int argb) {}

    void draw(final List<Segment> segments, final double seconds, final float alpha, final boolean throughWalls) {
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDepthMask(false);
            for (final Segment s : segments) {
                final int argb = s.argb;
                final float r = (argb >> 16 & 255) / 255f, g = (argb >> 8 & 255) / 255f, b = (argb & 255) / 255f;
                final Path path = new Path(s.from, s.to);
                final double[] arrows = HologramLinks.arrowPositions(path.total, seconds);
                final float a = alpha * s.fade;
                if (a <= 0.01f) continue;
                if (throughWalls) {
                    GL11.glDisable(GL11.GL_DEPTH_TEST);
                    drawLink(path, arrows, r, g, b, a * 0.30f);
                }
                GL11.glEnable(GL11.GL_DEPTH_TEST);
                GL11.glDepthFunc(GL11.GL_LEQUAL);
                drawLink(path, arrows, r, g, b, a);
            }
        } finally {
            GL11.glPopAttrib();
            GL11.glColor4f(1f, 1f, 1f, 1f);
        }
    }

    private static void drawLink(final Path path, final double[] arrows, final float r, final float g, final float b,
        final float alpha) {
        path.ribbon(0f, 0f, 0f, 0.55f * alpha, true);
        path.ribbon(r, g, b, 0.90f * alpha, false);
        path.arrows(arrows, 0f, 0f, 0f, 0.6f * alpha, 1.3);
        path.arrows(arrows, r + (1f - r) * 0.35f, g + (1f - g) * 0.35f, b + (1f - b) * 0.35f, 0.95f * alpha, 1.0);
    }

    private static double length(final double[] v) {
        return Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    }

    private static double[] normalize(final double[] v) {
        final double len = length(v);
        if (len < 1e-9) return new double[] { 0, 1, 0 };
        return new double[] { v[0] / len, v[1] / len, v[2] / len };
    }

    /** Normalized cross(t, v), or null when they run alongside each other. */
    private static double[] side(final double[] t, final double[] v) {
        final double x = t[1] * v[2] - t[2] * v[1], y = t[2] * v[0] - t[0] * v[2], z = t[0] * v[1] - t[1] * v[0];
        final double len = Math.sqrt(x * x + y * y + z * z);
        return len < 1e-6 ? null : new double[] { x / len, y / len, z / len };
    }

    /** The sampled curve with its tangents, ribbon sides, half-widths and running arc lengths. */
    private static final class Path {

        final double[][] points, tangents, sides;
        final double[] halfWidths, arcs;
        final double total;

        Path(final double[] from, final double[] to) {
            final double dx = from[0] - to[0], dy = from[1] - to[1], dz = from[2] - to[2];
            final double chord = Math.sqrt(dx * dx + dy * dy + dz * dz);
            final int segments = (int) Math.max(8, Math.min(96, Math.ceil(chord * 1.1 / MAX_SEGMENT)));
            final int n = segments + 1;
            points = new double[n][];
            tangents = new double[n][];
            sides = new double[n][];
            halfWidths = new double[n];
            arcs = new double[n];
            for (int i = 0; i < n; i++) {
                points[i] = HologramLinks.curvePoint(from, to, i / (double) segments);
                if (i > 0) arcs[i] = arcs[i - 1] + dist(points[i - 1], points[i]);
            }
            total = arcs[n - 1];
            double[] previous = { 0, 1, 0 };
            for (int i = 0; i < n; i++) {
                final double[] p = points[Math.max(0, i - 1)], q = points[Math.min(n - 1, i + 1)];
                final double[] t = normalize(new double[] { q[0] - p[0], q[1] - p[1], q[2] - p[2] });
                double[] sd = side(t, normalize(points[i]));
                if (sd == null) sd = previous;
                previous = sd;
                tangents[i] = t;
                sides[i] = sd;
                halfWidths[i] = HologramLinks.ribbonHalfWidth(length(points[i]));
            }
        }

        private static double dist(final double[] a, final double[] b) {
            final double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        void ribbon(final float r, final float g, final float b, final float alpha, final boolean outline) {
            final Tessellator t = Tessellator.instance;
            t.startDrawing(GL11.GL_TRIANGLE_STRIP);
            t.setColorRGBA_F(r, g, b, alpha);
            for (int i = 0; i < points.length; i++) {
                final double[] p = points[i], n = sides[i];
                double hw = halfWidths[i];
                if (outline) hw += HologramLinks.outlineExtra(length(p));
                t.addVertex(p[0] + n[0] * hw, p[1] + n[1] * hw, p[2] + n[2] * hw);
                t.addVertex(p[0] - n[0] * hw, p[1] - n[1] * hw, p[2] - n[2] * hw);
            }
            t.draw();
        }

        void arrows(final double[] at, final float r, final float g, final float b, final float alpha,
            final double scale) {
            final Tessellator t = Tessellator.instance;
            t.startDrawing(GL11.GL_TRIANGLES);
            final int last = points.length - 1;
            int index = 0;
            for (final double s : at) {
                while (index < last - 1 && arcs[index + 1] < s) index++;
                final double span = arcs[index + 1] - arcs[index];
                final double f = span > 1e-9 ? Math.max(0, Math.min(1, (s - arcs[index]) / span)) : 0;
                final double[] p = new double[3];
                for (int k = 0; k < 3; k++) p[k] = points[index][k] + (points[index + 1][k] - points[index][k]) * f;
                final double[] tn = normalize(
                    new double[] { tangents[index][0] + (tangents[index + 1][0] - tangents[index][0]) * f,
                        tangents[index][1] + (tangents[index + 1][1] - tangents[index][1]) * f,
                        tangents[index][2] + (tangents[index + 1][2] - tangents[index][2]) * f });
                final double[] n = sides[f < 0.5 ? index : index + 1];
                final double hw = HologramLinks.ribbonHalfWidth(length(p));
                final double len = 4.5 * hw * scale, half = 2.4 * hw * scale;
                final double fade = HologramLinks.arrowFade(s, total);
                if (fade <= 0) continue;
                t.setColorRGBA_F(r, g, b, alpha * (float) fade);
                t.addVertex(p[0] + tn[0] * len * 0.6, p[1] + tn[1] * len * 0.6, p[2] + tn[2] * len * 0.6);
                t.addVertex(
                    p[0] - tn[0] * len * 0.4 + n[0] * half,
                    p[1] - tn[1] * len * 0.4 + n[1] * half,
                    p[2] - tn[2] * len * 0.4 + n[2] * half);
                t.addVertex(
                    p[0] - tn[0] * len * 0.4 - n[0] * half,
                    p[1] - tn[1] * len * 0.4 - n[1] * half,
                    p[2] - tn[2] * len * 0.4 - n[2] * half);
            }
            t.draw();
        }
    }
}

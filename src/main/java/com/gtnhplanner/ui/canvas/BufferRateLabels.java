package com.gtnhplanner.ui.canvas;

import java.util.ArrayList;
import java.util.List;

import com.gtnhplanner.ui.theme.Hyb;

/** Place each rate beside its branch, starting at the machine end where routes are least likely to overlap. */
final class BufferRateLabels {

    private final float left, top, right, bottom;
    private final List<float[]> occupied = new ArrayList<>();

    BufferRateLabels(float left, float top, float right, float bottom) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }

    void avoid(float[] box) {
        if (box != null && box[2] > left && box[0] < right && box[3] > top && box[1] < bottom) occupied.add(box);
    }

    void draw(WireLayer.Wire wire, boolean taker, String text, float zoom) {
        float scale = 1 / zoom;
        float w = (Hyb.width(text) + 8) * scale, h = 13 * scale;
        float[] pos = place(wire.path(), taker, w, h, wire.width() / 2 + 3 * scale);
        if (pos == null) return;
        float x = pos[0], y = pos[1];
        Hyb.rect(x, y, w, h, 0xFF686C77);
        Hyb.rect(x + scale, y + scale, w - 2 * scale, h - 2 * scale, 0xFF181A20);
        Hyb.text(text, x + 4 * scale, y + 3 * scale, scale, Hyb.INK);
    }

    float[] place(List<int[]> path, boolean taker, float w, float h, float gap) {
        int step = taker ? -1 : 1;
        for (int i = taker ? path.size() - 1 : 0; i + step >= 0 && i + step < path.size(); i += step) {
            int[] a = path.get(i), b = path.get(i + step);
            boolean horizontal = a[1] == b[1];
            float x0 = Math.max(left, Math.min(a[0], b[0])), x1 = Math.min(right, Math.max(a[0], b[0]));
            float y0 = Math.max(top, Math.min(a[1], b[1])), y1 = Math.min(bottom, Math.max(a[1], b[1]));
            if (x1 < x0 || y1 < y0) continue;
            float midX = (x0 + x1) / 2, midY = (y0 + y1) / 2;
            for (int side = -1; side <= 1; side += 2) {
                float x = horizontal ? midX - w / 2 : midX + (side < 0 ? -gap - w : gap);
                float y = horizontal ? midY + (side < 0 ? -gap - h : gap) : midY - h / 2;
                if (horizontal) x = Math.max(left, Math.min(x, right - w));
                else y = Math.max(top, Math.min(y, bottom - h));
                if (x < left || y < top || x + w > right || y + h > bottom || overlaps(x, y, w, h)) continue;
                float[] box = { x, y, x + w, y + h };
                occupied.add(box);
                return box;
            }
        }
        return null;
    }

    private boolean overlaps(float x, float y, float w, float h) {
        for (float[] box : occupied) {
            if (x < box[2] + 1 && y < box[3] + 1 && x + w > box[0] - 1 && y + h > box[1] - 1) return true;
        }
        return false;
    }
}

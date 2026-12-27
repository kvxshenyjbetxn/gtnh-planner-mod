package com.gtnhplanner.data.flowchart;

import lombok.Getter;
import lombok.Setter;

/** The main board saves its camera on the graph. Other windows move independently. */
public interface BoardCamera {

    float getZoom();

    float getPanX();

    float getPanY();

    void setZoom(float zoom);

    void setPanX(float panX);

    void setPanY(float panY);

    @Getter
    @Setter
    final class Local implements BoardCamera {

        private float zoom, panX, panY;

        public Local(BoardCamera initial) {
            zoom = initial.getZoom();
            panX = initial.getPanX();
            panY = initial.getPanY();
        }
    }
}

package com.gtnhplanner.ui;

/** Advances a HUD animation by elapsed time while keeping its original feel at 60 FPS. */
public final class FrameMotion {

    private final double decayPerNanosecond;
    private long previous;
    private boolean started;
    private double remaining = 1;

    private FrameMotion(final double retainedPerFrame) {
        decayPerNanosecond = Math.log(retainedPerFrame) * 60.0 / 1_000_000_000;
    }

    public static FrameMotion minimap() {
        return new FrameMotion(0.8);
    }

    public static FrameMotion overview() {
        return new FrameMotion(0.75);
    }

    public void frame(final long now, final boolean animate) {
        remaining = started ? Math.exp(decayPerNanosecond * Math.max(0L, now - previous)) : 1;
        if (!animate) remaining = 0;
        previous = now;
        started = true;
    }

    /** Both axes use the same frame. Snap the last hundredth of a coordinate to its exact destination. */
    public double toward(final double value, final double target) {
        final double distance = (value - target) * remaining;
        return Math.abs(distance) < 0.01 ? target : target + distance;
    }

    public double within(final double value, final int maximum) {
        return toward(value, Math.max(0, Math.min(maximum, value)));
    }
}

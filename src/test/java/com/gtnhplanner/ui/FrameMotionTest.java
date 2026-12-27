package com.gtnhplanner.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FrameMotionTest {

    private static final double ONE_SLOW_FRAME = 1.0 / 30;

    @Test
    void disablingMovementFinishesBothAxesAndScrollCorrectionInTheCurrentFrame() {
        for (final FrameMotion motion : new FrameMotion[] { FrameMotion.minimap(), FrameMotion.overview() }) {
            motion.frame(0, true);
            motion.frame(12_000_000, true);
            assertTrue(motion.within(100, 20) > 20);
            motion.frame(12_000_000, false);
            assertEquals(20, motion.within(100, 20));
            assertEquals(-77, motion.toward(300, -77));
            assertEquals(45, motion.toward(-10, 45));
            motion.frame(20_000_000, true);
            assertTrue(motion.within(100, 20) > 20);
        }
    }

    @Test
    void minimapReachesNinetyPercentAtTheSameTimeAndStopsAtTheTarget() {
        assertEquals(follow(30), follow(144), ONE_SLOW_FRAME);
    }

    private static double follow(final int fps) {
        final FrameMotion motion = FrameMotion.minimap();
        motion.frame(0, true);
        double x = 0, y = 80, reached = -1;
        for (int frame = 1; frame <= fps * 2; frame++) {
            motion.frame(Math.round(frame * 1e9 / fps), true);
            x = motion.toward(x, 100);
            y = motion.toward(y, -20);
            assertTrue(x <= 100 && y >= -20);
            if (reached < 0 && x >= 90 && y <= -10) reached = frame / (double) fps;
        }
        assertTrue(reached > 0);
        assertEquals(100, x);
        assertEquals(-20, y);
        return reached;
    }

    @Test
    void foldingWhileScrolledSettlesAtTheNewLimitEvenAfterADelayedFrame() {
        assertEquals(fold(30), fold(144), ONE_SLOW_FRAME);
    }

    private static double fold(final int fps) {
        final FrameMotion motion = FrameMotion.overview();
        double scroll = 240, reached = -1;
        motion.frame(0, true);
        assertEquals(scroll, motion.within(scroll, 300));
        // Both replays include a 100 ms gap immediately after folding to a 40 px scroll range.
        for (int frame = 0; frame < fps * 2; frame++) {
            final double seconds = 0.1 + frame / (double) fps;
            motion.frame(Math.round(seconds * 1e9), true);
            final double previous = scroll;
            scroll = motion.within(scroll, 40);
            assertTrue(scroll >= 40 && scroll <= previous);
            if (reached < 0 && scroll <= 41) reached = seconds;
        }
        assertTrue(reached > 0.1);
        assertEquals(40, scroll);
        motion.frame(12_000_000_000L, true);
        assertEquals(0, motion.within(-30, 40));
        return reached;
    }
}

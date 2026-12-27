package com.gtnhplanner.ui.canvas;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.ui.canvas.DragPlacement.Box;

class DragPlacementTest {

    @Test
    void equalDistancesPreferUpThenLeftAndEdgesMayTouch() {
        final List<Box> moving = List.of(new Box(0, 0, 10, 10));
        final Box centre = new Box(100, 0, 10, 10);
        assertArrayEquals(new int[] { 100, -10 }, new DragPlacement(moving, List.of(centre)).nearestClear(100, 0));
        final Box above = new Box(100, -10, 10, 10);
        assertArrayEquals(new int[] { 90, 0 }, new DragPlacement(moving, List.of(centre, above)).nearestClear(100, 0));
    }

    @Test
    void aGroupAndDistantDrawerKeepTheirSpacingAndIgnoreInitialOverlaps() {
        final List<Box> moving = List.of(new Box(0, 0, 680, 400), new Box(3100, 20, 116, 48));
        final List<Box> fixed = List.of(
            new Box(100, 50, 320, 172),
            new Box(3800, 20, 320, 172),
            new Box(2900, -80, 116, 48),
            new Box(-720, 30, 320, 172));
        final DragPlacement drag = new DragPlacement(moving, fixed);
        assertArrayEquals(new int[] { 10, 0 }, drag.nearestClear(10, 0));
        assertArrayEquals(new int[] { 580, 0 }, drag.nearestClear(600, 0));
        comparePath(moving, fixed);
    }

    @Test
    void expandingTheSearchAreaCannotWrapNearTheCoordinateLimit() {
        final int origin = Integer.MAX_VALUE - 210;
        final DragPlacement drag = new DragPlacement(
            List.of(new Box(origin, 0, 20, 20)),
            List.of(new Box(origin + 100, 0, 20, 20)));
        assertArrayEquals(new int[] { 100, -20 }, drag.nearestClear(100, 0));
    }

    @Test
    void lastRingAndNoSpaceFallback() {
        final List<Box> moving = List.of(new Box(0, 0, 10, 10));
        final Box wall = new Box(610, -500, 790, 1000);
        assertArrayEquals(new int[] { 600, 0 }, new DragPlacement(moving, List.of(wall)).nearestClear(1000, 0));
        final Box end = new Box(600, -500, 810, 1000);
        assertArrayEquals(new int[] { 1000, 0 }, new DragPlacement(moving, List.of(end)).nearestClear(1000, 0));
    }

    @Test
    void denseAndSparsePathsMatchExhaustiveSearch() {
        final Random random = new Random(42);
        for (final int spacing : new int[] { 210, 900 }) {
            final List<Box> fixed = new ArrayList<>();
            for (int i = -5; i < 6; i++) for (int j = -4; j < 5; j++)
                fixed.add(new Box(i * spacing, j * spacing, 100 + random.nextInt(100), 40 + random.nextInt(160)));
            comparePath(List.of(new Box(-200, -150, 116, 48)), fixed);
            comparePath(List.of(new Box(-810, -270, 320, 172), new Box(950, 360, 116, 48)), fixed);
        }
    }

    // Independent full scan, ordered by ring, distance, then top to bottom and left to right.
    private static void comparePath(final List<Box> moving, final List<Box> fixed) {
        final DragPlacement drag = new DragPlacement(moving, fixed);
        final List<Box> walls = new ArrayList<>(fixed);
        walls.removeIf(
            o -> moving.stream()
                .anyMatch(b -> overlap(b, o, 0, 0)));
        final List<int[]> steps = new ArrayList<>();
        for (int x = -400; x <= 400; x += 10) for (int y = -400; y <= 400; y += 10) steps.add(new int[] { x, y });
        steps.sort(
            Comparator.<int[]>comparingInt(p -> Math.max(Math.abs(p[0]), Math.abs(p[1])))
                .thenComparingInt(p -> p[0] * p[0] + p[1] * p[1])
                .thenComparingInt(p -> p[1])
                .thenComparingInt(p -> p[0]));
        for (int i = -40; i <= 40; i++) {
            final int dx = i * 30, dy = (i % 11) * 90;
            int[] expected = { dx, dy };
            search: for (final int[] step : steps) {
                final int x = dx + step[0], y = dy + step[1];
                for (final Box b : moving) for (final Box wall : walls) if (overlap(b, wall, x, y)) continue search;
                expected = new int[] { x, y };
                break;
            }
            assertArrayEquals(expected, drag.nearestClear(dx, dy), "at " + dx + ", " + dy);
        }
    }

    private static boolean overlap(final Box b, final Box o, int x, int y) {
        return b.x() + x < o.x() + o.w() && o.x() < b.x() + x + b.w()
            && b.y() + y < o.y() + o.h()
            && o.y() < b.y() + y + b.h();
    }
}

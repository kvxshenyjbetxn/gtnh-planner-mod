package com.gtnhplanner.ui.world;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import org.junit.jupiter.api.Test;

class WireBundlesTest {

    private record W(String from, String to, int n) {}

    private static List<WireBundles.Bundle<W>> group(final W... ws) {
        return WireBundles.group(List.of(ws), W::from, W::to);
    }

    @Test
    void sameDirectionMergesAndPairsTakeLanes() {
        final var b = group(
            new W("A", "B", 1),
            new W("B", "A", 2),
            new W("A", "B", 3),
            new W("A", "C", 4),
            new W("A", "B", 5));
        assertEquals(3, b.size());
        assertEquals(
            3,
            b.get(0)
                .members()
                .size());
        assertEquals(
            -0.5f,
            b.get(0)
                .lane());
        assertEquals(
            1,
            b.get(1)
                .members()
                .size());
        assertEquals(
            0.5f,
            b.get(1)
                .lane());
        assertEquals(
            1,
            b.get(2)
                .members()
                .size());
        assertEquals(
            0f,
            b.get(2)
                .lane());
    }

    @Test
    void aSingleWireIsOneBundleInTheMiddle() {
        final var b = group(new W("A", "B", 1));
        assertEquals(1, b.size());
        assertEquals(
            0f,
            b.get(0)
                .lane());
    }

    @Test
    void memberOrderIsKept() {
        final var b = group(new W("A", "B", 7), new W("A", "B", 3), new W("A", "B", 9));
        assertEquals(
            List.of(7, 3, 9),
            b.get(0)
                .members()
                .stream()
                .map(W::n)
                .toList());
    }

    @Test
    void keysNeedNotBeComparable() {
        final Object a = new Object(), b = new Object();
        final var out = WireBundles.group(List.of(1, 2, 3), n -> n == 2 ? b : a, n -> n == 2 ? a : b);
        assertEquals(2, out.size());
        assertEquals(
            -0.5f,
            out.get(0)
                .lane());
        assertEquals(
            0.5f,
            out.get(1)
                .lane());
    }
}

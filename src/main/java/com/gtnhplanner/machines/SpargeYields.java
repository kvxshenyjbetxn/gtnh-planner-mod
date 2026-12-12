package com.gtnhplanner.machines;

import java.util.Arrays;

/** Expected litres from the sparge tower's ordered, inclusive byproduct rolls. */
public final class SpargeYields {

    private SpargeYields() {}

    /** Recovered gas first, then each byproduct in recipe order. The tower reserves the last litre for the gas. */
    public static double[] expected(final int gas, final int cap, final int count) {
        final double[] litres = new double[count + 1];
        litres[0] = gas;
        if ((long) cap * count < gas) {
            Arrays.fill(litres, 1, litres.length, (1.0 + cap) / 2);
            litres[0] -= count * (1.0 + cap) / 2;
            return litres;
        }
        double[] used = { 1 };
        for (int i = 1; i <= count; i++) {
            final int last = (int) Math.min(gas - 1L, (long) i * cap);
            final double[] next = new double[last + 1];
            for (int total = 0; total < used.length; total++) {
                if (used[total] == 0) continue;
                final int high = Math.min(cap, gas - total - 1);
                if (high == 0) {
                    next[total] += used[total];
                    continue;
                }
                litres[i] += used[total] * (1.0 + high) / 2;
                // Add one uniform probability to the whole interval using its endpoints.
                final double share = used[total] / high;
                next[total + 1] += share;
                if (total + high < last) next[total + high + 1] -= share;
            }
            for (int total = 1; total <= last; total++) next[total] += next[total - 1];
            used = next;
            litres[0] -= litres[i];
        }
        return litres;
    }
}

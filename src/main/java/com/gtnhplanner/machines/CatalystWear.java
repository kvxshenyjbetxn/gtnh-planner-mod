package com.gtnhplanner.machines;

/** Long-run catalyst replacements per recipe operation in GT++'s Chemical Plant. */
public final class CatalystWear {

    private static final int DURABILITY = 50;

    private CatalystWear() {}

    public static double perOperation(final int pipeTier, final int coilTier, final int parallels) {
        if (parallels <= 0 || (coilTier >= 10 && pipeTier >= 4)) return 0;
        final double chance = Math.min(1, 1.2f - 0.2 * pipeTier);
        // Distribution of damage in one run. Hits beyond the break are discarded by damageCatalyst.
        final double[] hits = new double[Math.min(parallels + 1, DURABILITY)];
        hits[0] = 1;
        for (int trial = 0; trial < parallels; trial++) {
            for (int k = Math.min(trial + 1, hits.length - 1); k > 0; k--)
                hits[k] = hits[k] * (1 - chance) + hits[k - 1] * chance;
            hits[0] *= 1 - chance;
        }
        // E[runs with d damage left] = 1 + sum(P(k hits) * E[runs with d-k left]).
        // The zero-hit term is the only one on both sides. A broken catalyst starts its next run fresh.
        final double[] runs = new double[DURABILITY + 1];
        for (int left = 1; left <= DURABILITY; left++) {
            double remaining = 0;
            for (int k = 1; k < Math.min(left, hits.length); k++) remaining += hits[k] * runs[left - k];
            runs[left] = (1 + remaining) / (1 - hits[0]);
        }
        return 1 / (runs[DURABILITY] * parallels);
    }
}

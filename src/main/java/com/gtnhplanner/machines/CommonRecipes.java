package com.gtnhplanner.machines;

import java.util.Locale;

import com.gtnhplanner.data.effect.EffectResult;

/** One continuously supplied machine. Batch size and machine count are independent. */
public final class CommonRecipes {

    private CommonRecipes() {}

    public static EffectResult crafter(final String capacitor, final int rf, final int returns) {
        // TileCrafter increments first and requires ticksSinceLastCraft > getTicksPerCraft().
        final int delay = switch (capacitor) {
            case "Octadic" -> 2;
            case "Double-Layer" -> 10;
            default -> 20;
        };
        // Each timer expiry either ejects one stack of queued containers or makes a new product.
        return new EffectResult((delay + 1) * (1 + returns), 0, 1).charge("RF", rf);
    }

    public static EffectResult oven(final int width) {
        final int items = Math.max(1, Math.min(9, width));
        return new EffectResult(256, 0, 1).multipliers(new double[] { items }, new double[] { items })
            .charge("L", 8000);
    }

    public static boolean arcBonus(final String input, final String output) {
        // TileEntityElectricFurnace.smeltItem tests the unlocalized names.
        final String name = input.toLowerCase(Locale.ROOT);
        return output.toLowerCase(Locale.ROOT)
            .contains("ingot")
            && (name.contains("ore") || name.contains("raw")
                || name.contains("moon")
                || name.contains("mars")
                || name.contains("shard"));
    }

    public static EffectResult electric(final boolean arc, final boolean hard, final int tier, final boolean bonus) {
        final int ticks = arc ? 200 / (1 + Math.max(1, Math.min(2, tier))) : 130;
        final int gj = arc ? hard ? 90 : 60 : hard ? 60 : 45;
        return new EffectResult(ticks, 0, 1).multipliers(null, new double[] { arc && bonus ? 2 : 1 })
            .charge("gJ", ticks * gj);
    }

    public static EffectResult cinder(final int nearby, final boolean bonus) {
        final int logs = Math.max(0, Math.min(26, nearby));
        final double yield = bonus ? Math.max(1, logs / 10.0) : 1;
        return new EffectResult(1, 0, 1).exact(COOK[logs], 0)
            .multipliers(null, new double[] { yield });
    }

    // TileEntityTFCinderFurnace discards overshoot at 200. For odd counts each tick advances by
    // either adjacent integer with equal probability. Cache the mean time to reach each threshold.
    private static final double[] COOK = cookTimes();

    private static double[] cookTimes() {
        final double[] times = new double[27];
        for (int logs = 0; logs < times.length; logs++) {
            final int low = Math.max(1, logs / 2), high = Math.max(1, (logs + 1) / 2);
            final double[] ticks = new double[201];
            for (int left = 1; left <= 200; left++)
                ticks[left] = 1 + (ticks[Math.max(0, left - low)] + ticks[Math.max(0, left - high)]) / 2;
            times[logs] = ticks[200];
        }
        return times;
    }
}

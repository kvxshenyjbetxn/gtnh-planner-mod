package com.gtnhplanner.machines;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

class CatalystWearTest {

    @Test
    void excessParallelsAfterBreakDoNotDamageTheNextCatalyst() {
        assertEquals(1.0 / 50, CatalystWear.perOperation(1, 0, 2), 1e-14);
        assertEquals(1.0 / 56, CatalystWear.perOperation(1, 0, 8), 1e-14);
        assertEquals(0, CatalystWear.perOperation(4, 10, 8));
        assertEquals(0, CatalystWear.perOperation(4, 12, 8));
        assertTrue(CatalystWear.perOperation(3, 10, 6) > 0);
        assertTrue(CatalystWear.perOperation(4, 9, 8) > 0);
    }

    @Test
    void expectedReplacementsMatchCarriersFromTheGameLoop() {
        final Random random = new Random(265);
        for (int pipe = 1; pipe <= 4; pipe++) {
            final int parallels = pipe * 2;
            final int runs = 250_000;
            int damage = 0, carriers = 0;
            for (int run = 0; run < runs; run++) {
                for (int i = 0; i < parallels; i++) {
                    if (random.nextFloat() < 1.2f - 0.2 * pipe && ++damage == 50) {
                        carriers++;
                        damage = 0;
                        break;
                    }
                }
            }
            assertEquals(
                (double) carriers / (runs * parallels),
                CatalystWear.perOperation(pipe, 0, parallels),
                0.00005);
        }
    }
}

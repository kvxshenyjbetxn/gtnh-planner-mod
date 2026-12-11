package com.gtnhplanner.machines;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

class SpargeYieldsTest {

    @Test
    void registeredHeliumAndFluorineRecipesConserveGas() {
        final double[] helium = SpargeYields.expected(1000, 200, 5);
        assertArrayEquals(new double[] { 497.5, 100.5, 100.5, 100.5, 100.5, 100.5 }, helium, 1e-9);
        final double[] fluorine = SpargeYields.expected(100, 20, 5);
        assertArrayEquals(new double[] { 47.500003125, 10.5, 10.5, 10.5, 10.5, 10.499996875 }, fluorine, 1e-9);
        assertEquals(
            100,
            Arrays.stream(fluorine)
                .sum(),
            1e-10);
    }

    @Test
    void eachRollUsesTheGasLeftByEarlierRolls() {
        double third = 0;
        for (int a = 1; a <= 5; a++) for (int b = 1; b <= 5; b++) third += (1 + Math.min(5, 12 - a - b - 1)) / 2.0 / 25;
        assertEquals(third, SpargeYields.expected(12, 5, 3)[3], 1e-12);
        assertArrayEquals(new double[] { 96, 2, 2 }, SpargeYields.expected(100, 3, 2), 1e-12);
    }
}

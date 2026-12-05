package com.gtnhplanner.hologram;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EditorRulesTest {

    @Test
    void offsetsStepAndStopAtTheirLimit() {
        assertEquals(0.25f, EditorRules.step(0f, 1, false));
        assertEquals(-1f, EditorRules.step(0f, -1, true));
        assertEquals(32f, EditorRules.step(31.9f, 1, true));
        assertFalse(EditorRules.canStep(32f, 1));
        assertTrue(EditorRules.canStep(32f, -1));
    }

    @Test
    void tiersCycleThroughNoneAndWrap() {
        assertEquals("ULV", EditorRules.cycleTier("", 1));
        assertEquals("LV", EditorRules.cycleTier("ULV", 1));
        assertEquals("MAX", EditorRules.cycleTier("", -1));
        assertEquals("", EditorRules.cycleTier("ULV", -1));
        assertEquals("", EditorRules.cycleTier("MAX", 1));
        assertEquals("ULV", EditorRules.cycleTier("junk", 1));
    }

    @Test
    void tierNamesAreKnownOrNone() {
        assertEquals("LuV", EditorRules.tierName("luv"));
        assertEquals("", EditorRules.tierName("OFF"));
        assertEquals("", EditorRules.tierName(null));
    }

    @Test
    void countsParseFromFieldsAndCardText() {
        assertEquals(0, EditorRules.parseCount(""));
        assertEquals(12, EditorRules.parseCount("12"));
        assertEquals(123456, EditorRules.parseCount("12345678"));
        assertEquals("123", EditorRules.digitsOnly("1a2-3"));
        assertEquals("123456", EditorRules.digitsOnly("1234567"));
        assertEquals(4, EditorRules.countFromText("×4"));
        assertEquals(4, EditorRules.countFromText("2/4"));
        assertEquals(3, EditorRules.countFromText("×2.5"));
        assertEquals(1200, EditorRules.countFromText("×1,200"));
        assertEquals(0, EditorRules.countFromText(""));
    }

    @Test
    void aSideShowsItsIconsAndTheNextEmptyCell() {
        final String[] side = new String[16];
        assertEquals(1, EditorRules.cells(side));
        assertTrue(EditorRules.place(side, 0, "a"));
        assertTrue(EditorRules.place(side, 1, "b"));
        assertFalse(EditorRules.place(side, 3, "c"));
        assertEquals(3, EditorRules.cells(side));
        assertTrue(EditorRules.place(side, 0, "z"));
        assertEquals("z", side[0]);
    }

    @Test
    void clearingMovesTheRestUpAndAFullSideShowsNoExtraCell() {
        final String[] side = new String[16];
        for (int i = 0; i < 16; i++) EditorRules.place(side, i, "i" + i);
        assertEquals(16, EditorRules.cells(side));
        EditorRules.clear(side, 1);
        assertEquals("i2", side[1]);
        assertEquals(15, EditorRules.filled(side));
        final String[] gaps = { null, "x", null, "y" };
        EditorRules.pack(gaps);
        assertArrayEquals(new String[] { "x", "y", null, null }, gaps);
    }
}

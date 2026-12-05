package com.gtnhplanner.hologram;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HologramColorsTest {

    @Test
    void sixteenPresetsWithNames() {
        assertEquals(16, HologramColors.PRESETS.length);
        assertEquals(16, HologramColors.NAMES.length);
        assertEquals("Light Blue", HologramColors.name(HologramColors.PRESETS[3]));
        assertEquals("Standard", HologramColors.name(-1));
        assertEquals("#123456", HologramColors.name(0x123456));
    }

    @Test
    void hexReadsBothFormsAndRefusesTheRest() {
        assertEquals(0xAABBCC, HologramColors.parseHex("#AABBCC"));
        assertEquals(0xAABBCC, HologramColors.parseHex(" aabbcc "));
        assertEquals(0, HologramColors.parseHex("000000"));
        assertEquals(-1, HologramColors.parseHex("#ABC"));
        assertEquals(-1, HologramColors.parseHex("GGGGGG"));
        assertEquals(-1, HologramColors.parseHex(""));
        assertEquals(-1, HologramColors.parseHex(null));
        assertEquals("#00FF7F", HologramColors.hex(0x00FF7F));
        for (final int c : HologramColors.PRESETS) assertEquals(c, HologramColors.parseHex(HologramColors.hex(c)));
    }

    @Test
    void shadesStayReadable() {
        for (final int c : HologramColors.PRESETS) {
            assertTrue(HologramColors.luminance(HologramColors.background(c)) < 0.35f, HologramColors.name(c));
            assertTrue(HologramColors.luminance(HologramColors.text(c)) > 0.8f, HologramColors.name(c));
            assertTrue(HologramColors.luminance(HologramColors.frame(c)) >= 0.19f, HologramColors.name(c));
        }
        assertEquals(0xB02E26, HologramColors.frame(0xB02E26));
    }

    @Test
    void opacityIsClamped() {
        assertEquals(10, HologramColors.clampOpacity(-5));
        assertEquals(100, HologramColors.clampOpacity(400));
        assertEquals(75, HologramColors.clampOpacity(75));
    }
}

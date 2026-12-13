package com.gtnhplanner.ui.card;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class PowerPanelTest {

    @Test
    void extractorUsesHatchTierWithinRegisteredGlassGrades() {
        final String id = "large-fluid-extractor";
        assertEquals("HV", PowerPanel.minimumGlass(id, "LV"));
        assertEquals("IV", PowerPanel.minimumGlass(id, "IV"));
        assertEquals("LuV", PowerPanel.minimumGlass(id, "LuV"));
        assertEquals("IV", PowerPanel.minimumGlass(id, "IV"));
        assertEquals("UXV", PowerPanel.minimumGlass(id, "UXV"));
        assertEquals("", PowerPanel.minimumGlass(id, "MAX"));
        assertNull(PowerPanel.minimumGlass("large-thermal-refinery", "IV"));
    }
}

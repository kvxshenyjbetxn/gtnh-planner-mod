package com.gtnhplanner.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The top bar on one row: the tabs give way first, then the keys turn to pictures, then their gaps tighten. */
class TopBarFitTest {

    /**
     * The game's keys, the gap before them counted: Plans and Share labelled (38, 41), with settings and
     * help (18 each) and their gaps (3 in a group, 9 between); all four as pictures; the same closer (1 and 4).
     */
    private static final int[] KEYS = { 130 + 9, 87 + 9, 78 + 4 };

    /** Five plans open, each at its widest: the tabs want more than any bar gives. */
    private static final int MANY = 5 * (120 + 2) + 20;

    @Test
    void aRoomyBarKeepsItsLabels() {
        assertEquals(TopBarFit.ROOMY, TopBarFit.step(900, KEYS, MANY));
    }

    @Test
    void theTabsGiveWayToTwoWholeTabsBeforeTheKeysTurnToPictures() {
        // Room for the labelled keys and two whole tabs: still labels.
        assertEquals(TopBarFit.ROOMY, TopBarFit.step(KEYS[0] + TopBarFit.ROOM_TWO, KEYS, MANY));
        // A pixel less: pictures.
        assertEquals(TopBarFit.PICTURES, TopBarFit.step(KEYS[0] + TopBarFit.ROOM_TWO - 1, KEYS, MANY));
        // Then down to one whole tab, and the gaps tighten.
        assertEquals(TopBarFit.PICTURES, TopBarFit.step(KEYS[1] + TopBarFit.ROOM_ONE, KEYS, MANY));
        assertEquals(TopBarFit.TIGHT, TopBarFit.step(KEYS[1] + TopBarFit.ROOM_ONE - 1, KEYS, MANY));
    }

    @Test
    void gtnhDefaultsAtNormalAndLarge() {
        // 440 and 330 board px, less the bar's padding: only two keys are labelled now, so Normal keeps its labels and
        // Large turns them to pictures, the tabs with a whole tab beside them.
        assertEquals(TopBarFit.ROOMY, TopBarFit.step(432, KEYS, MANY));
        assertEquals(TopBarFit.PICTURES, TopBarFit.step(322, KEYS, MANY));
        // One plan with a short name fits beside the labels at Normal.
        assertEquals(TopBarFit.ROOMY, TopBarFit.step(432, KEYS, 70 + 2 + 20));
    }

    @Test
    void tooNarrowForEvenThatTheKeysStayAndTheTabsTakeWhatIsLeft() {
        assertEquals(TopBarFit.TIGHT, TopBarFit.step(150, KEYS, MANY));
    }
}

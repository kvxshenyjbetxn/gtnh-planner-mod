package com.gtnhplanner.nei;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.lwjgl.input.Keyboard;

import com.gtnhplanner.nei.NEIPlanConfig.HistoryKey;

import codechicken.nei.NEIClientUtils;

class HistoryKeyTest {

    private static final int CTRL_Z = NEIClientUtils.CTRL_HASH | Keyboard.KEY_Z;
    private static final int CTRL_SHIFT_Z = CTRL_Z | NEIClientUtils.SHIFT_HASH;

    @Test
    void quickChordUsesTheModifiersAtThePress() {
        int held = HistoryKey.modifier(Keyboard.KEY_LCONTROL, false);
        held |= HistoryKey.modifier(Keyboard.KEY_RSHIFT, false);
        assertTrue(HistoryKey.REDO.matches(held | Keyboard.KEY_Z, Keyboard.KEY_Z, true));
        held &= ~HistoryKey.modifier(Keyboard.KEY_RSHIFT, false);
        assertTrue(HistoryKey.UNDO.matches(held | Keyboard.KEY_Z, Keyboard.KEY_Z, true));
        held &= ~HistoryKey.modifier(Keyboard.KEY_LCONTROL, false);
        assertFalse(HistoryKey.UNDO.matches(held | Keyboard.KEY_Z, Keyboard.KEY_Z, true));
        assertTrue(
            HistoryKey.UNDO
                .matches(HistoryKey.modifier(Keyboard.KEY_LMETA, true) | Keyboard.KEY_Z, Keyboard.KEY_Z, true));
    }

    @Test
    void sameBaseKeyDistinguishesUndoAndRedo() {
        assertTrue(HistoryKey.UNDO.matches(CTRL_Z, Keyboard.KEY_Z, true));
        assertFalse(HistoryKey.REDO.matches(CTRL_Z, Keyboard.KEY_Z, true));
        assertTrue(HistoryKey.REDO.matches(CTRL_SHIFT_Z, Keyboard.KEY_Z, true));
        assertFalse(HistoryKey.UNDO.matches(CTRL_SHIFT_Z, Keyboard.KEY_Z, true));
        assertFalse(HistoryKey.UNDO.matches(Keyboard.KEY_Z, Keyboard.KEY_Z, true));
        assertFalse(HistoryKey.UNDO.matches(CTRL_Z | NEIClientUtils.ALT_HASH, Keyboard.KEY_Z, true));
    }

    @Test
    void alternateRedoFollowsTheConfiguredKeyAndCanBeUnbound() {
        final int ctrlY = NEIClientUtils.CTRL_HASH | Keyboard.KEY_Y;
        assertTrue(HistoryKey.REDO_ALT.matches(ctrlY, Keyboard.KEY_Y, true));
        assertFalse(HistoryKey.REDO_ALT.matches(ctrlY, Keyboard.KEY_R, true));
        assertTrue(HistoryKey.REDO_ALT.matches(NEIClientUtils.CTRL_HASH | Keyboard.KEY_R, Keyboard.KEY_R, true));
        assertFalse(HistoryKey.REDO_ALT.matches(ctrlY, Keyboard.KEY_NONE, true));
    }

    @Test
    void betaOneUsesTheWholeConfiguredChord() {
        assertTrue(HistoryKey.REDO.matches(CTRL_SHIFT_Z, CTRL_SHIFT_Z, false));
        assertFalse(HistoryKey.REDO.matches(CTRL_Z, CTRL_SHIFT_Z, false));
        assertTrue(HistoryKey.UNDO.matches(Keyboard.KEY_Z, Keyboard.KEY_Z, false));
        assertFalse(HistoryKey.UNDO.matches(CTRL_Z, Keyboard.KEY_Z, false));
    }
}

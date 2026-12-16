package com.rrajath.expander.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpansionGateTest {
    @Test fun spaceTypedAtEndExpands() {
        assertTrue(ExpansionGate.typedTrailingSpace("hi brb ", "hi brb", 6, 1, 0))
        // Composing keyboards replace the whole word with "word ".
        assertTrue(ExpansionGate.typedTrailingSpace("hi brb ", "hi brb", 3, 4, 3))
    }

    @Test fun editsAwayFromTheEndDoNotExpand() {
        // Deleting a letter in the middle keeps the old trailing space.
        assertFalse(ExpansionGate.typedTrailingSpace("hllo brb ", "hello brb ", 1, 0, 1))
        // Typing in the middle of a field that already ends with a space.
        assertFalse(ExpansionGate.typedTrailingSpace("heyllo brb ", "hello brb ", 2, 1, 0))
        assertFalse(ExpansionGate.typedTrailingSpace("brb", "br", 2, 1, 0))
    }

    @Test fun unknownRangeKeepsOldBehaviour() {
        assertTrue(ExpansionGate.typedTrailingSpace("brb ", null, -1, -1, -1))
    }

    @Test fun undoneTriggerStaysLiteralForOneSpace() {
        assertTrue(ExpansionGate.isSuppressed("hi brb ", "hi brb"))
        assertFalse(ExpansionGate.isSuppressed("hi brb ", null))
        assertFalse(ExpansionGate.isSuppressed("hi brbx ", "hi brb"))
    }

    @Test fun customInkStaysReadableOnBothSurfaces() {
        val navy = 0xFF0B1E3D.toInt()
        val darkSurface = 0xFF141414.toInt()
        val lightSurface = 0xFFF8F6F2.toInt()
        assertTrue(SuggestionResultColor.contrast(navy, darkSurface) < 4.5)
        val fixed = SuggestionResultColor.readable(navy, darkSurface)
        assertTrue(SuggestionResultColor.contrast(fixed, darkSurface) >= 4.5)
        // Already readable colors are left alone.
        assertEquals(navy, SuggestionResultColor.readable(navy, lightSurface))
        val lemon = 0xFFFFF176.toInt()
        assertTrue(SuggestionResultColor.contrast(SuggestionResultColor.readable(lemon, lightSurface), lightSurface) >= 4.5)
    }
}

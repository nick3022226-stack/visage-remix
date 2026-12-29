package com.nixpix.visage.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordMatcherTest {
    @Test
    fun recognizesWakePhraseWithPunctuationAndExtraWords() {
        assertTrue(WakeWordMatcher.matches("Hey, Visage!"))
        assertTrue(WakeWordMatcher.matches("Okay, hey Visage, are you there?"))
        assertTrue(WakeWordMatcher.matches("HEY... VISAGE"))
    }

    @Test
    fun doesNotMatchSimilarButDifferentWords() {
        assertFalse(WakeWordMatcher.matches("Hey vision"))
        assertFalse(WakeWordMatcher.matches("Visage, hey"))
        assertFalse(WakeWordMatcher.matches("Hey visageous"))
    }

    @Test
    fun parsesSavedAndRecalledNames() {
        assertEquals(UserNameCommand.SetName("Nick Smith"), UserNameCommandParser.parse("My name is Nick Smith."))
        assertEquals(UserNameCommand.SetName("Ada"), UserNameCommandParser.parse("Call me Ada"))
        assertEquals(UserNameCommand.SetName("Nick"), UserNameCommandParser.parse("Don't forget my name is Nick!"))
        assertEquals(UserNameCommand.Recall, UserNameCommandParser.parse("What's my name?"))
        assertEquals(UserNameCommand.Recall, UserNameCommandParser.parse("Do you know my name?"))
        assertEquals(null, UserNameCommandParser.parse("what's my nickname?"))
    }
}

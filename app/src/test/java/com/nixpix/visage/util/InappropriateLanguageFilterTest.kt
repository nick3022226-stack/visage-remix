package com.nixpix.visage.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InappropriateLanguageFilterTest {

    @Test
    fun masksMatchesCaseInsensitivelyAndPreservesPunctuation() {
        val result = InappropriateLanguageFilter.censor("What the FuCk?!")

        assertTrue(result.detected)
        assertEquals("What the ****?!", result.text)
        assertFalse(result.text.contains("fuck", ignoreCase = true))
    }

    @Test
    fun masksMultipleWordsWithoutRemovingSurroundingText() {
        val result = InappropriateLanguageFilter.censor("Oh, shit — you idiot")

        assertTrue(result.detected)
        assertEquals("Oh, **** — you idiot", result.text)
    }

    @Test
    fun respectsUnicodeWordBoundaries() {
        assertFalse(InappropriateLanguageFilter.censor("classic assistant classroom").detected)
        assertFalse(InappropriateLanguageFilter.censor("éshit!").detected)
    }

    @Test
    fun leavesCleanTextUnchanged() {
        val clean = "Hello, Visage. Let's talk about the forecast."
        val result = InappropriateLanguageFilter.censor(clean)

        assertFalse(result.detected)
        assertEquals(clean, result.text)
    }
}

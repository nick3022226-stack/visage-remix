package com.nixpix.visage.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchGestureRulesTest {
    @Test
    fun cheekHoldTriggersPettingAtThreshold() {
        assertTrue(shouldPetFromHold(CHEEK_PET_HOLD_MS, isCheek = true, dragged = false))
    }

    @Test
    fun shortHoldDoesNotTriggerPetting() {
        assertFalse(shouldPetFromHold(CHEEK_PET_HOLD_MS - 1, isCheek = true, dragged = false))
    }

    @Test
    fun holdOutsideCheekDoesNotTriggerPetting() {
        assertFalse(shouldPetFromHold(900, isCheek = false, dragged = false))
    }

    @Test
    fun movingFingerDoesNotTriggerHoldPetting() {
        assertFalse(shouldPetFromHold(900, isCheek = true, dragged = true))
    }
}

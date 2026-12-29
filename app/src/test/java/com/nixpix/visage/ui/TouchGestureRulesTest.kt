package com.nixpix.visage.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchGestureRulesTest {
    @Test
    fun touchAboveFaceBoundaryIsAHeadTouch() {
        assertTrue(isHeadTouch(startY = 99f, headBoundaryY = 100f))
    }

    @Test
    fun touchAtOrBelowFaceBoundaryIsNotAHeadTouch() {
        assertFalse(isHeadTouch(startY = 100f, headBoundaryY = 100f))
        assertFalse(isHeadTouch(startY = 101f, headBoundaryY = 100f))
    }

    @Test
    fun cheekHoldTriggersPettingAtThreshold() {
        assertTrue(shouldPetFromHold(CHEEK_PET_HOLD_MS, isCheek = true, dragged = false))
    }

    @Test
    fun headHoldTriggersPettingAtThreshold() {
        assertTrue(shouldPetFromHold(CHEEK_PET_HOLD_MS, isCheek = false, dragged = false, isHead = true))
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
    fun shortHeadHoldDoesNotTriggerPetting() {
        assertFalse(shouldPetFromHold(CHEEK_PET_HOLD_MS - 1, isCheek = false, dragged = false, isHead = true))
    }

    @Test
    fun movingFingerDoesNotTriggerHoldPetting() {
        assertFalse(shouldPetFromHold(900, isCheek = true, dragged = true))
    }

    @Test
    fun mouthTapHitTestAcceptsMouthCenterAndRejectsDistantTouches() {
        assertTrue(isMouthTouch(100f, 200f, 100f, 200f, 80f, 40f))
        assertFalse(isMouthTouch(250f, 200f, 100f, 200f, 80f, 40f))
    }
}

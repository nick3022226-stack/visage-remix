package com.nixpix.visage.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneShakeDetectorTest {
    @Test
    fun requiresTwoStrongPulsesBeforeTriggering() {
        val detector = PhoneShakeDetector()
        assertFalse(detector.onAcceleration(0f, 0f, 9.8f, 0))
        assertFalse(detector.onAcceleration(20f, 0f, 9.8f, 100))
        assertTrue(detector.onAcceleration(0f, 0f, 9.8f, 220))
    }

    @Test
    fun rejectsNoiseAndASingleJolt() {
        val detector = PhoneShakeDetector()
        assertFalse(detector.onAcceleration(0f, 0f, 9.8f, 0))
        assertFalse(detector.onAcceleration(3f, 0f, 9.8f, 50))
        assertFalse(detector.onAcceleration(20f, 0f, 9.8f, 150))
        assertFalse(detector.onAcceleration(20.5f, 0f, 9.8f, 250))
    }

    @Test
    fun enforcesPulseWindowAndCooldown() {
        val detector = PhoneShakeDetector()
        detector.onAcceleration(0f, 0f, 9.8f, 0)
        assertFalse(detector.onAcceleration(20f, 0f, 9.8f, 100))
        assertFalse(detector.onAcceleration(0f, 0f, 9.8f, 900)) // outside the 700 ms window
        assertTrue(detector.onAcceleration(20f, 0f, 9.8f, 1_000))
        assertFalse(detector.onAcceleration(0f, 0f, 9.8f, 1_200))
        assertFalse(detector.onAcceleration(20f, 0f, 9.8f, 1_350)) // cooldown has not expired
        assertFalse(detector.onAcceleration(0f, 0f, 9.8f, 2_900))
        assertTrue(detector.onAcceleration(20f, 0f, 9.8f, 3_050))
    }

    @Test
    fun resetDropsTheOldSampleAcrossLifecyclePause() {
        val detector = PhoneShakeDetector()
        detector.onAcceleration(0f, 0f, 9.8f, 0)
        detector.reset()
        assertFalse(detector.onAcceleration(20f, 0f, 9.8f, 5_000))
        assertFalse(detector.onAcceleration(0f, 0f, 9.8f, 5_100))
        assertTrue(detector.onAcceleration(20f, 0f, 9.8f, 5_250))
    }
}

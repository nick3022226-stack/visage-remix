package com.nixpix.visage.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechAmplitudeTest {
    @Test
    fun silenceKeepsTheMouthClosed() {
        assertEquals(0f, normalizeSpeechRms(0f), 0.001f)
    }

    @Test
    fun louderAudioProducesMoreMouthOpening() {
        val quiet = normalizeSpeechRms(0.02f)
        val loud = normalizeSpeechRms(0.06f)
        assertTrue(loud > quiet)
        assertTrue(quiet > 0f)
    }

    @Test
    fun amplitudeIsCappedAtOne() {
        assertEquals(1f, normalizeSpeechRms(1f), 0f)
    }

    @Test
    fun invalidMeasurementLeavesTheAnimationFallbackAvailable() {
        assertTrue(normalizeSpeechRms(Float.NaN).isNaN())
    }
}

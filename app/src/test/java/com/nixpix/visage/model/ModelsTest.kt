package com.nixpix.visage.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelsTest {

    @Test
    fun hourLabel_formats12HourClock() {
        assertEquals("5 PM", hourLabel("2026-12-24T17:00"))
        assertEquals("12 AM", hourLabel("00:00"))
        assertEquals("12 PM", hourLabel("12:00"))
        assertEquals("9 AM", hourLabel("2026-12-24T09:30"))
        assertEquals("11 PM", hourLabel("23:00"))
    }

    @Test
    fun dayAndDateLabels() {
        assertEquals("Today", dayLabelFromDate("2026-12-24", 0))
        assertEquals("Tomorrow", dayLabelFromDate("2026-12-25", 1))
        assertEquals("Sat", dayLabelFromDate("2026-12-26", 2))
        assertEquals("Dec 26", dateLabelFromDate("2026-12-26"))
        assertEquals("not-a-date", dateLabelFromDate("not-a-date"))
    }

    @Test
    fun weatherCodeMapping() {
        assertEquals(WeatherKind.CLEAR, weatherKind(0))
        assertEquals(WeatherKind.PARTLY, weatherKind(2))
        assertEquals(WeatherKind.RAIN, weatherKind(61))
        assertEquals(WeatherKind.RAIN, weatherKind(80))
        assertEquals(WeatherKind.SNOW, weatherKind(71))
        assertEquals(WeatherKind.STORM, weatherKind(95))
        assertEquals(WeatherKind.CLOUDY, weatherKind(999))
        assertEquals("sun", weatherGlyphName(WeatherKind.CLEAR))
        assertEquals("rain", weatherGlyphName(WeatherKind.RAIN))
        assertEquals("storm", weatherGlyphName(WeatherKind.STORM))
        assertEquals("Clear sky", weatherCondition(0))
    }

    @Test
    fun formatTemp_includesUnit() {
        assertEquals("12°C", formatTemp(12, "°C"))
        assertEquals("54°F", formatTemp(54, "°F"))
    }

    @Test
    fun faceColorPreferenceDefaultsToBlueAndSupportsAllPalettes() {
        assertEquals(FaceColor.BLUE, VisageSettings().faceColor)
        assertEquals(listOf("BLUE", "MINT", "PURPLE", "PINK", "GOLD"), FaceColor.values().map { it.name })
    }
}

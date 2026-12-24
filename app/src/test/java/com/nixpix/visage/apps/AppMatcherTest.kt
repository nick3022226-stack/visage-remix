package com.nixpix.visage.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppMatcherTest {

    private val installed = listOf(
        AppEntry("YouTube", "com.google.android.youtube", "com.google.android.youtube.HomeActivity"),
        AppEntry("YouTube Music", "com.google.android.apps.youtube.music", "com.google.android.apps.youtube.music.activity.MusicActivity"),
        AppEntry("Chrome", "com.android.chrome", "com.google.android.apps.chrome.Main"),
        AppEntry("Calculator", "com.google.android.calculator", "com.android.calculator2.Calculator"),
        AppEntry("Google Maps", "com.google.android.apps.maps", "com.google.android.maps.MapsActivity"),
        AppEntry("Camera", "com.sec.android.app.camera", "com.sec.android.app.camera.Camera"),
        AppEntry("Settings", "com.android.settings", "com.android.settings.Settings")
    )

    @Test
    fun normalize_stripsCasePunctuationAndSuffix() {
        assertEquals("youtube", AppMatcher.normalize("YouTube App"))
        assertEquals("google maps", AppMatcher.normalize("  Google   Maps! "))
        assertEquals("whatsapp", AppMatcher.normalize("WhatsApp application"))
    }

    @Test
    fun match_exactLabel() {
        assertEquals("YouTube", AppMatcher.match("YouTube", installed)?.label)
        assertEquals("YouTube Music", AppMatcher.match("youtube music", installed)?.label)
        assertEquals("Calculator", AppMatcher.match("Calculator app", installed)?.label)
    }

    @Test
    fun match_aliases() {
        assertEquals("com.google.android.youtube", AppMatcher.match("yt", installed)?.packageName)
        assertEquals("com.android.chrome", AppMatcher.match("browser", installed)?.packageName)
        assertEquals("com.google.android.apps.maps", AppMatcher.match("maps", installed)?.packageName)
        assertEquals("com.android.settings", AppMatcher.match("settings", installed)?.packageName)
        assertEquals("com.google.android.apps.youtube.music", AppMatcher.match("music", installed)?.packageName)
    }

    @Test
    fun match_prefixAndContains() {
        assertEquals("Calculator", AppMatcher.match("calc", installed)?.label)
        assertEquals("YouTube", AppMatcher.match("tube", installed)?.label)
        assertEquals("Camera", AppMatcher.match("cam", installed)?.label)
    }

    @Test
    fun match_unknownOrEmpty() {
        assertNull(AppMatcher.match("nonexistent app xyz", installed))
        assertNull(AppMatcher.match("", installed))
        assertNull(AppMatcher.match("YouTube", emptyList()))
    }

    @Test
    fun match_aliasFallsBackToInstalledLabel() {
        val generic = listOf(AppEntry("YouTube Music", "com.example.music", "com.example.music.Main"))
        assertEquals("com.example.music", AppMatcher.match("music", generic)?.packageName)
    }
}

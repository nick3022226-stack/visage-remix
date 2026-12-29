package com.nixpix.visage.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandParserTest {

    @Test
    fun openCommand_basic() {
        assertEquals("YouTube", CommandParser.parseOpenCommand("open YouTube"))
        assertEquals("YouTube", CommandParser.parseOpenCommand("Open YouTube."))
        assertEquals("Spotify", CommandParser.parseOpenCommand("launch Spotify!"))
        assertEquals("Settings", CommandParser.parseOpenCommand("start Settings"))
    }

    @Test
    fun openCommand_withFillerWords() {
        assertEquals("youtube", CommandParser.parseOpenCommand("open the youtube app"))
        assertEquals("camera", CommandParser.parseOpenCommand("Can you open up the camera application?"))
        assertEquals("Chrome", CommandParser.parseOpenCommand("hey Visage, please open Chrome"))
        assertEquals("Maps", CommandParser.parseOpenCommand("open the Maps app please"))
    }

    @Test
    fun openCommand_rejectsNonAppSentences() {
        assertNull(CommandParser.parseOpenCommand("open the door"))
        assertNull(CommandParser.parseOpenCommand("open"))
        assertNull(CommandParser.parseOpenCommand("what's the weather?"))
        assertNull(CommandParser.parseOpenCommand("tell me a joke"))
        assertNull(CommandParser.parseOpenCommand("open your eyes"))
    }

    @Test
    fun weatherIntent_andCityExtraction() {
        assertTrue(CommandParser.isWeatherQuery("What's the weather?"))
        assertTrue(CommandParser.isWeatherQuery("Will it rain tomorrow?"))
        assertFalse(CommandParser.isWeatherQuery("I don't know whether to go"))
        assertTrue(CommandParser.wantsForecastPanel("show me the forecast"))
        assertTrue(CommandParser.isRainQuery("do I need an umbrella"))
        assertTrue(CommandParser.isSnowQuery("will it snow"))
        assertTrue(CommandParser.isTomorrowQuery("what's it like tomorrow"))

        assertEquals("London", CommandParser.extractCityFromText("what's the weather in London?"))
        assertEquals("New York", CommandParser.extractCityFromText("forecast for New York today"))
        assertEquals("Paris", CommandParser.extractCityFromText("weather in Paris"))
        assertNull(CommandParser.extractCityFromText("what's the weather"))
    }

    @Test
    fun smallTalkIntents() {
        assertTrue(CommandParser.isGreeting("Hello Visage!"))
        assertTrue(CommandParser.isHowAreYou("how are you doing?"))
        assertTrue(CommandParser.isWhoAreYou("what can you do?"))
        assertTrue(CommandParser.isThanks("thank you"))
        assertTrue(CommandParser.isTimeQuery("what time is it?"))
        assertTrue(CommandParser.isJokeRequest("tell me a joke"))
        assertTrue(CommandParser.isSleepCommand("good night Visage"))
        assertTrue(CommandParser.isSleepCommand("Hey Visage, go to sleep"))
        assertTrue(CommandParser.isSleepCommand("enter sleep mode"))
        assertTrue(CommandParser.isSleepCommand("bedtime"))
        assertFalse(CommandParser.isSleepCommand("I had a good night's sleep"))
        assertTrue(CommandParser.isLaugh("haha"))
        assertFalse(CommandParser.isGreeting("hello, open YouTube"))
    }

    @Test
    fun sanitizeReply_stripsTemplateAndMarkdown() {
        assertEquals("Hello there.", CommandParser.sanitizeReply("<|im_end|>Hello **there**"))
        assertEquals("Hi.", CommandParser.sanitizeReply("Visage: Hi"))
        assertEquals("Sure thing.", CommandParser.sanitizeReply("Sure thing\nUser: next question"))
        assertEquals("One two.", CommandParser.sanitizeReply("- One\n- two"))
        assertEquals("", CommandParser.sanitizeReply("<|im_end|>   "))
    }

    @Test
    fun sanitizeReply_collapsesRepeatsAndKeepsLengthSane() {
        assertEquals("I think so.", CommandParser.sanitizeReply("I I I I I think so"))
        val long = "This is a sentence. ".repeat(60)
        val cleaned = CommandParser.sanitizeReply(long)
        assertTrue(cleaned.length <= 620)
        assertTrue(cleaned.endsWith("."))
    }

    @Test
    fun forSpeech_plainText() {
        assertEquals("It is 20 degrees Celsius outside.", CommandParser.forSpeech("It is 20°C outside"))
        assertEquals("See a link", CommandParser.forSpeech("See https://example.com"))
    }

    @Test
    fun greetingByHour() {
        assertEquals("Good morning", CommandParser.timeGreeting(8))
        assertEquals("Good afternoon", CommandParser.timeGreeting(14))
        assertEquals("Good evening", CommandParser.timeGreeting(20))
        assertEquals("Still up?", CommandParser.timeGreeting(2))
    }
}

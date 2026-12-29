package com.nixpix.visage.util

import java.util.Locale

/** Pure text helpers for Visage's local command layer. Easily unit-tested on the JVM. */
object CommandParser {

    private val openRegex = Regex(
        """^(?:(?:hey|ok|okay|yo)[,\s]+)?(?:visage[,\s]+)?(?:please\s+)?(?:can you\s+|could you\s+|would you\s+)?(?:open|launch|start)\s+(?:up\s+)?(?:the\s+)?(.+?)(?:\s+(?:app|application))?(?:\s+please)?[.!?]*$""",
        RegexOption.IGNORE_CASE
    )

    private val weatherRegex = Regex(
        """\b(forecast|weather|temperature|rain|raining|rainy|umbrella|snow|snowing|snowy|humidity|humid|windy|wind speed|sunny|degrees|hot outside|cold outside|warm outside|coat|jacket|what'?s it like outside|how'?s it outside|will it (?:rain|snow|be cold|be hot))\b""",
        RegexOption.IGNORE_CASE
    )

    private val greetingRegex = Regex(
        """^(?:(?:hey|hi|hello|yo|hiya|good (?:morning|afternoon|evening))(?:\s+visage)?)[\s!.,]*$""",
        RegexOption.IGNORE_CASE
    )

    private val howAreYouRegex = Regex(
        """^(?:hey\s+|hi\s+|hello\s+)?(?:visage[,\s]+)?(?:how are you(?: doing)?|how'?s it going|what'?s up|how do you feel)[\s?!.,]*$""",
        RegexOption.IGNORE_CASE
    )

    private val whoAreYouRegex = Regex(
        """^(?:hey\s+|hi\s+|hello\s+)?(?:visage[,\s]+)?(?:who are you|what are you|what'?s your name|tell me about yourself|what can you do|help)[\s?!.,]*$""",
        RegexOption.IGNORE_CASE
    )

    private val thanksRegex = Regex(
        """^(?:thanks|thank you|thx|ty|appreciate it|cheers|nice|cool|awesome|good job|well done)(?:\s+visage)?[\s!.,]*$""",
        RegexOption.IGNORE_CASE
    )

    private val sleepRegex = Regex(
        """^(?:(?:hey\s+|ok\s+|okay\s+)?visage[,\s]+)?(?:go to sleep|go sleep|enter sleep mode|sleep mode|time for bed|bedtime|stop|sleep|goodbye|good\s*night|bye(?: bye)?|shut up|be quiet|stop listening|that'?s all|never ?mind)(?:\s+visage)?[\s!.,]*$""",
        RegexOption.IGNORE_CASE
    )

    private val timeRegex = Regex(
        """\b(what time is it|what'?s the time|what time|current time|tell me the time|what(?:'s| is) the date|what day is it|what(?:'s| is) today'?s date|today'?s date)\b""",
        RegexOption.IGNORE_CASE
    )

    private val jokeRegex = Regex(
        """\b(tell me a joke|say something funny|make me laugh|know any jokes?|another joke)\b""",
        RegexOption.IGNORE_CASE
    )

    private val laughRegex = Regex(
        """^(?:lol|lmao|haha+|hehe+|hahaha+|😂|🤣)[\s!.,]*$""",
        RegexOption.IGNORE_CASE
    )

    private val forecastModeRegex = Regex(
        """\b(forecast|weather|umbrella|rain|snow|temperature|how (?:hot|cold|warm) is it|what'?s it like outside|how'?s it outside|this week|next few days|hourly|daily)\b""",
        RegexOption.IGNORE_CASE
    )

    private val tomorrowRegex = Regex("""\btomorrow\b""", RegexOption.IGNORE_CASE)
    private val tonightRegex = Regex("""\b(tonight|this evening)\b""", RegexOption.IGNORE_CASE)
    private val rainRegex = Regex("""\b(rain|umbrella|showers?|precip\w*)\b""", RegexOption.IGNORE_CASE)
    private val snowRegex = Regex("""\b(snow|sleet|blizzard)\b""", RegexOption.IGNORE_CASE)

    fun parseOpenCommand(text: String): String? {
        val cleaned = text.trim().replace(Regex("""\s+"""), " ")
        val match = openRegex.matchEntire(cleaned) ?: return null
        val raw = match.groupValues[1].trim().trim('"', '\'', '.', '!', '?', ',')
        if (raw.isBlank() || raw.length > 60) return null
        // Guard against common non-app sentences such as "open the door".
        val lower = raw.lowercase(Locale.ROOT)
        if (lower in setOf("door", "window", "fridge", "box", "it", "this", "that", "your eyes", "your mouth", "your mouth please")) return null
        return raw
    }

    fun isWeatherQuery(text: String): Boolean {
        val t = text.lowercase(Locale.ROOT)
        if (t.contains("whether")) return false
        return weatherRegex.containsMatchIn(t)
    }

    fun wantsForecastPanel(text: String): Boolean {
        val t = text.lowercase(Locale.ROOT)
        return forecastModeRegex.containsMatchIn(t)
    }

    fun isTomorrowQuery(text: String): Boolean = tomorrowRegex.containsMatchIn(text)
    fun isTonightQuery(text: String): Boolean = tonightRegex.containsMatchIn(text)
    fun isRainQuery(text: String): Boolean = rainRegex.containsMatchIn(text)
    fun isSnowQuery(text: String): Boolean = snowRegex.containsMatchIn(text)

    fun isGreeting(text: String): Boolean = greetingRegex.matches(text.trim())
    fun isHowAreYou(text: String): Boolean = howAreYouRegex.matches(text.trim())
    fun isWhoAreYou(text: String): Boolean = whoAreYouRegex.matches(text.trim())
    fun isThanks(text: String): Boolean = thanksRegex.matches(text.trim())
    fun isSleepCommand(text: String): Boolean = sleepRegex.matches(text.trim())
    fun isTimeQuery(text: String): Boolean = timeRegex.containsMatchIn(text.trim())
    fun isJokeRequest(text: String): Boolean = jokeRegex.containsMatchIn(text.trim())
    fun isLaugh(text: String): Boolean = laughRegex.matches(text.trim())
    fun isStopListeningWord(text: String): Boolean = sleepRegex.matches(text.trim())

    fun extractCityFromText(text: String): String? {
        // "weather in London", "forecast for Tokyo", "how's the weather in Paris"
        val m = Regex("""\b(?:in|for|at)\s+([A-Za-z][A-Za-z .'\-]{1,40}?)(?:\s+(?:today|tomorrow|tonight|this week|right now|please|now))?[?.!]*$""", RegexOption.IGNORE_CASE)
            .find(text.trim()) ?: return null
        val city = m.groupValues[1].trim()
        if (city.lowercase(Locale.ROOT) in setOf("the morning", "the evening", "a bit", "general", "here", "my area", "outside")) return null
        return city
    }

    /**
     * Cleans a raw local-model reply so it is safe to show and speak:
     * strips chat-template tokens, role prefixes, markdown and runaway whitespace.
     */
    fun sanitizeReply(raw: String): String {
        var t = raw
        // Remove template/control tokens.
        t = t.replace(Regex("""<\|[^|>]{0,40}\|>"""), " ")
        t = t.replace(Regex("""</?s>"""), " ")
        t = t.replace(Regex("""<end_of_utterance>|<start_of_utterance>|<__media__>"""), " ")
        // Cut off if the model starts hallucinating a new turn.
        val cut = listOf("\nUser:", "\nHuman:", "\nAssistant:", "\nSystem:", "User:", "\nVisage:")
        for (marker in cut) {
            val idx = t.indexOf(marker)
            if (idx > 0) t = t.substring(0, idx)
        }
        t = t.trim()
        t = t.replace(Regex("""^(?:Visage|Assistant|AI|Bot)\s*:\s*""", RegexOption.IGNORE_CASE), "")
        // Strip common markdown formatting and roleplay asterisks.
        t = t.replace(Regex("""\*\*(.*?)\*\*"""), "$1")
        t = t.replace(Regex("""__(.*?)__"""), "$1")
        t = t.replace(Regex("""`([^`]*)`"""), "$1")
        t = t.replace(Regex("""(?m)^\s{0,3}#{1,6}\s*"""), "")
        t = t.replace(Regex("""(?m)^\s*[-*•]\s+"""), "")
        t = t.replace("*", "")
        t = t.replace(Regex("""\s+"""), " ").trim()
        t = t.trim('"', '“', '”').trim()
        // Collapse pathological immediate repeats like "I I I I I".
        t = t.replace(Regex("""\b(\w+)(?:\s+\1\b){4,}""", RegexOption.IGNORE_CASE), "$1")
        if (t.isBlank()) return ""
        if (t.last() !in ".!?…:;\"')") t += "."
        if (t.length > 620) {
            val cutAt = t.lastIndexOfAny(charArrayOf('.', '!', '?'), startIndex = 600)
            t = if (cutAt > 120) t.substring(0, cutAt + 1) else t.substring(0, 600).trimEnd() + "…"
        }
        return t
    }

    /** Short, plain text suitable for Android TTS. */
    fun forSpeech(text: String): String {
        var t = sanitizeReply(text)
        t = t.replace(Regex("""https?://\S+"""), "a link")
        t = t.replace(Regex("""[°]C\b"""), " degrees Celsius")
        t = t.replace(Regex("""[°]F\b"""), " degrees Fahrenheit")
        t = t.replace(Regex("""\s+"""), " ").trim()
        if (t.length > 520) {
            val cut = t.lastIndexOfAny(charArrayOf('.', '!', '?'), startIndex = 500)
            t = if (cut > 80) t.substring(0, cut + 1) else t.substring(0, 500)
        }
        return t
    }

    fun timeGreeting(hour24: Int): String = when (hour24) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        in 18..22 -> "Good evening"
        else -> "Still up?"
    }
}

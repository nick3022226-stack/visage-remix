package com.nixpix.visage.util

/**
 * Small, deterministic on-device language filter. Matched words are replaced before
 * they can be persisted, displayed, routed to the model, or sent to speech output.
 */
data class CensorResult(val text: String, val detected: Boolean)

object InappropriateLanguageFilter {

    private val wordPattern = Regex(
        "(?<![\\p{L}\\p{N}_])(?:motherfuckers?|motherfucker|fuck(?:ers?|ing|ed|s)?|" +
            "shit(?:ting|ted|ty|s)?|bullshit|asshole|dumbass|jackass|bitch(?:es|ing|y)?|" +
            "bastard(?:s)?|damn(?:ed|ing)?|hell|crap|dick(?:head|s)?|pussy|cock|cunt|" +
            "prick(?:s)?|bollocks|wanker|slut|whore|nigger|nigga|faggot|retard(?:ed)?|" +
            "twat|piss(?:ed|ing)?|goddamn)(?![\\p{L}\\p{N}_])",
        setOf(RegexOption.IGNORE_CASE)
    )

    fun censor(text: String): CensorResult {
        var detected = false
        val masked = wordPattern.replace(text) { match ->
            detected = true
            "*".repeat(match.value.codePointCount(0, match.value.length))
        }
        return CensorResult(masked, detected)
    }
}

package com.nixpix.visage.util

import java.util.Locale

object WakeWordMatcher {
    private val phrase = Regex("""(?:^|\s)hey\s+visage(?:$|\s)""")

    fun matches(transcript: String): Boolean {
        val normalized = transcript.lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()
        return phrase.containsMatchIn(normalized)
    }
}

sealed class UserNameCommand {
    data class SetName(val name: String) : UserNameCommand()
    object Recall : UserNameCommand()
}

object UserNameCommandParser {
    private val setName = Regex(
        """^(?:my name is|my name's|call me|remember my name is|don't forget my name is)\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val recallName = Regex(
        """^(?:what is|what's|do you know)\s+my name$""",
        RegexOption.IGNORE_CASE
    )

    fun parse(input: String): UserNameCommand? {
        val text = input.trim().trimEnd('.', '!', '?')
        if (text.isEmpty()) return null
        if (recallName.matches(text)) return UserNameCommand.Recall
        val name = setName.matchEntire(text)?.groupValues?.getOrNull(1)
            ?.trim()?.trimEnd('.', '!', '?', ',')
            ?.replace(Regex("\\s+"), " ")
            ?.takeIf { it.isNotBlank() }
        return name?.let(UserNameCommand::SetName)
    }
}

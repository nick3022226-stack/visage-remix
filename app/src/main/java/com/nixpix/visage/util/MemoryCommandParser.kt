package com.nixpix.visage.util

import java.util.Locale

sealed class MemoryCommand {
    data class Remember(val text: String) : MemoryCommand()
    data class Forget(val text: String) : MemoryCommand()
    object Recall : MemoryCommand()
    object ForgetAll : MemoryCommand()
}

/** Parses only explicit memory commands; ordinary conversation is left for the local model. */
object MemoryCommandParser {
    private val rememberPattern = Regex(
        """^(?:please\s+)?(?:remember(?:\s+that)?|don't\s+forget(?:\s+that)?|do\s+not\s+forget(?:\s+that)?)\s*[:,]?\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val forgetPattern = Regex(
        """^(?:please\s+)?forget(?:\s+that)?\s*[:,]?\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val recallPattern = Regex(
        """^(?:what\s+do\s+you\s+remember(?:\s+about\s+me)?|what\s+have\s+you\s+remembered(?:\s+about\s+me)?|list\s+(?:my\s+)?memories|what(?:'s|\s+is)\s+in\s+your\s+memory)$""",
        RegexOption.IGNORE_CASE
    )

    fun parse(input: String): MemoryCommand? {
        val text = input.trim()
        if (text.isEmpty()) return null
        val normalized = text.lowercase(Locale.ROOT).trimEnd('.', '!', '?', ' ')
        if (normalized in setOf(
                "forget everything",
                "forget everything you remember",
                "forget all memories",
                "forget all my memories",
                "clear my memories",
                "clear all memories"
            )) return MemoryCommand.ForgetAll
        if (recallPattern.matches(normalized)) return MemoryCommand.Recall
        rememberPattern.matchEntire(text)?.groupValues?.getOrNull(1)?.trim()
            ?.takeIf { it.isNotEmpty() }?.let { return MemoryCommand.Remember(it) }
        forgetPattern.matchEntire(text)?.groupValues?.getOrNull(1)?.trim()
            ?.takeIf { it.isNotEmpty() }?.let { return MemoryCommand.Forget(it) }
        return null
    }
}

package com.nixpix.visage.util

data class FoodVisionResult(
    val foodName: String?,
    val reply: String
)

/** Parses the explicit FOOD metadata line requested from the on-device vision model. */
object FoodVisionParser {
    private val foodLine = Regex("(?im)^\\s*FOOD:\\s*(.*?)\\s*$")

    fun parse(raw: String): FoodVisionResult {
        val match = foodLine.find(raw)
        val candidate = match?.groupValues?.getOrNull(1)
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("NONE", ignoreCase = true) }
            ?.take(60)
        val reply = (if (match == null) raw.trim() else raw.removeRange(match.range).trim())
            .replace(Regex("(?im)^\\s*(?:DETAIL|DESCRIPTION):\\s*"), "")
            .trim()
        return FoodVisionResult(candidate, reply)
    }

    fun foodReply(foodName: String, visualDetail: String): String {
        val detail = visualDetail.trim().removePrefix("DETAIL:").trim()
            .trimEnd('.', '!', '?')
        val safeDetail = detail.takeIf { it.isNotBlank() }
        return buildString {
            append("I want a bite of that! That ")
            append(foodName.trim().trimEnd('.', '!', '?'))
            append(" looks delicious")
            if (safeDetail != null) append(" — ").append(safeDetail)
            append('!')
        }
    }
}

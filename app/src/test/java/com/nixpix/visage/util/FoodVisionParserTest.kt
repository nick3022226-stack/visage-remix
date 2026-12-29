package com.nixpix.visage.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FoodVisionParserTest {
    @Test
    fun parsesFoodAndKeepsOnlyHumanReadableDetails() {
        val result = FoodVisionParser.parse("FOOD: strawberry shortcake\nDETAIL: fluffy cream and bright red berries")

        assertEquals("strawberry shortcake", result.foodName)
        assertEquals("fluffy cream and bright red berries", result.reply)
        assertEquals(
            "I want a bite of that! That strawberry shortcake looks delicious — fluffy cream and bright red berries!",
            FoodVisionParser.foodReply(result.foodName!!, result.reply)
        )
    }

    @Test
    fun noneMarkerDoesNotEnableFeedingAndIsHiddenFromDescription() {
        val result = FoodVisionParser.parse("FOOD: NONE\nDESCRIPTION: A blue mug sits on the table.")

        assertNull(result.foodName)
        assertEquals("A blue mug sits on the table.", result.reply)
    }

    @Test
    fun absentMetadataDoesNotGuessFood() {
        val result = FoodVisionParser.parse("A bowl is on the counter.")

        assertNull(result.foodName)
        assertEquals("A bowl is on the counter.", result.reply)
    }
}

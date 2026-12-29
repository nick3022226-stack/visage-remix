package com.nixpix.visage.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MemoryCommandParserTest {
    @Test
    fun parsesRememberAndDontForgetCommands() {
        assertEquals(MemoryCommand.Remember("I prefer concise answers"), MemoryCommandParser.parse("Remember that I prefer concise answers"))
        assertEquals(MemoryCommand.Remember("my cat is named Pip"), MemoryCommandParser.parse("Please don't forget: my cat is named Pip"))
    }

    @Test
    fun parsesRecallAndForgetCommands() {
        assertEquals(MemoryCommand.Recall, MemoryCommandParser.parse("What do you remember about me?"))
        assertEquals(MemoryCommand.Forget("I prefer concise answers"), MemoryCommandParser.parse("Forget that I prefer concise answers"))
        assertEquals(MemoryCommand.ForgetAll, MemoryCommandParser.parse("Forget everything you remember."))
    }

    @Test
    fun leavesOrdinaryConversationAlone() {
        assertNull(MemoryCommandParser.parse("Do you remember the movie we discussed?"))
        assertNull(MemoryCommandParser.parse("Hello Visage"))
    }
}

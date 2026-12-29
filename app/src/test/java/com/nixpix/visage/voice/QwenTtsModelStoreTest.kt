package com.nixpix.visage.voice

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QwenTtsModelStoreTest {

    @Test
    fun specs_areThePinnedPhoneOptimizedQwenPair() {
        val specs = QwenTtsModelStore.specs(File("unused-model-test-dir"))

        assertEquals(2, specs.size)
        assertEquals("qwen3-tts-0.6b-q4_0.gguf", specs[0].file.name)
        assertEquals(381_561_568L, specs[0].bytes)
        assertEquals(
            "8a6b644bafd7b3b95b6e9b0125d72de87626770ad559ab9b1f788ac867718679",
            specs[0].sha256
        )
        assertEquals("codec-q8_0-lm-q4_k_m.gguf", specs[1].file.name)
        assertEquals(682_225_408L, specs[1].bytes)
        assertEquals(
            "1689a633900cf5ceb3ed1c743350510b4acd0f87aa059c434c5bd8d48fa6b5c9",
            specs[1].sha256
        )
        assertEquals(QwenTtsModelStore.TOTAL_BYTES, specs.sumOf { it.bytes })
        assertTrue(specs.all { it.url.startsWith("https://huggingface.co/BricksDisplay/Qwen3-TTS-12Hz-0.6B-GGUF/") })
    }
}

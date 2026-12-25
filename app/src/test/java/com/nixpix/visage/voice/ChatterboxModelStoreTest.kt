package com.nixpix.visage.voice

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatterboxModelStoreTest {

    @Test
    fun specs_areThePinnedMatchingF32Pair() {
        val specs = ChatterboxModelStore.specs(File("unused-model-test-dir"))

        assertEquals(2, specs.size)
        assertEquals("chatterbox-mtl-f32.gguf", specs[0].file.name)
        assertEquals(2_023_624_064L, specs[0].bytes)
        assertEquals(
            "2d950445ab247986ad5a943eedd1dc3c94dfa4c811a212939ce36fe520cf0494",
            specs[0].sha256
        )
        assertEquals("codec-f32.gguf", specs[1].file.name)
        assertEquals(1_192_517_792L, specs[1].bytes)
        assertEquals(
            "6c42266f2a3f5a579476070b5bda9dfaa9db880662a8f126c9d426a9b403bf1a",
            specs[1].sha256
        )
        assertEquals(ChatterboxModelStore.TOTAL_BYTES, specs.sumOf { it.bytes })
        assertTrue(specs.all { it.url.startsWith("https://huggingface.co/") })
    }
}

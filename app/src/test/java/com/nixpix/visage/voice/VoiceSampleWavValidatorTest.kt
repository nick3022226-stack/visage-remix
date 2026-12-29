package com.nixpix.visage.voice

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSampleWavValidatorTest {
    @Test
    fun bundledVisageReferenceVoiceIsValidForCloning() {
        val file = File("src/main/assets/voice/visage_reference.wav")
        assertTrue("Bundled Visage reference voice WAV is missing", file.isFile)
        VoiceSampleWavValidator.validate(file)
    }

    @Test
    fun acceptsStandardPcmWavInRecommendedRange() {
        val file = wavFile(seconds = 6, sampleRate = 16_000, channels = 1, bits = 16)
        try {
            VoiceSampleWavValidator.validate(file)
        } finally {
            file.delete()
        }
    }

    @Test
    fun rejectsNonWavAudio() {
        val file = File.createTempFile("visage-voice", ".audio")
        try {
            file.writeBytes("not a wav file".toByteArray())
            assertThrows(IOException::class.java) { VoiceSampleWavValidator.validate(file) }
        } finally {
            file.delete()
        }
    }

    @Test
    fun rejectsSamplesShorterThanTwoSeconds() {
        val file = wavFile(seconds = 1, sampleRate = 16_000, channels = 1, bits = 16)
        try {
            assertThrows(IOException::class.java) { VoiceSampleWavValidator.validate(file) }
        } finally {
            file.delete()
        }
    }

    @Test
    fun rejectsUnsupportedSampleRate() {
        val file = wavFile(seconds = 5, sampleRate = 8_000, channels = 1, bits = 16)
        try {
            assertThrows(IOException::class.java) { VoiceSampleWavValidator.validate(file) }
        } finally {
            file.delete()
        }
    }

    private fun wavFile(seconds: Int, sampleRate: Int, channels: Int, bits: Int): File {
        val dataBytes = seconds * sampleRate * channels * (bits / 8)
        val file = File.createTempFile("visage-voice", ".wav")
        FileOutputStream(file).use { out ->
            out.write("RIFF".toByteArray())
            writeU32(out, 36 + dataBytes)
            out.write("WAVEfmt ".toByteArray())
            writeU32(out, 16)
            writeU16(out, 1)
            writeU16(out, channels)
            writeU32(out, sampleRate)
            writeU32(out, sampleRate * channels * (bits / 8))
            writeU16(out, channels * (bits / 8))
            writeU16(out, bits)
            out.write("data".toByteArray())
            writeU32(out, dataBytes)
            out.write(ByteArray(dataBytes))
        }
        return file
    }

    private fun writeU16(out: FileOutputStream, value: Int) {
        out.write(value and 0xff)
        out.write((value ushr 8) and 0xff)
    }

    private fun writeU32(out: FileOutputStream, value: Int) {
        out.write(value and 0xff)
        out.write((value ushr 8) and 0xff)
        out.write((value ushr 16) and 0xff)
        out.write((value ushr 24) and 0xff)
    }
}

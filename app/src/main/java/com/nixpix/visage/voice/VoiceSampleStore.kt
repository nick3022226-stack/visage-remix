package com.nixpix.visage.voice

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile

/** Stores the bundled or user-selected Qwen3-TTS reference WAV privately; audio is never uploaded. */
class VoiceSampleStore(context: Context) {
    private val appContext = context.applicationContext
    private val directory: File get() = File(appContext.filesDir, "models/chatterbox-f32")
    private val sampleFile: File get() = File(directory, SAMPLE_NAME)

    fun currentSample(): File? = sampleFile.takeIf { it.isFile }

    fun installBundledDefault(replaceExisting: Boolean = false): File {
        if (!replaceExisting && sampleFile.isFile && runCatching {
                VoiceSampleWavValidator.validate(sampleFile)
            }.isSuccess
        ) return sampleFile
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create Visage's private voice-sample folder.")
        }
        val temp = File(directory, "$SAMPLE_NAME.builtin.part")
        try {
            appContext.assets.open(DEFAULT_ASSET).use { source ->
                FileOutputStream(temp).use { output ->
                    source.copyTo(output)
                    output.flush()
                    output.fd.sync()
                }
            }
            VoiceSampleWavValidator.validate(temp)
            deleteSpeakerCacheFiles()
            if (sampleFile.exists() && !sampleFile.delete()) {
                throw IOException("Could not replace the previous voice sample.")
            }
            if (!temp.renameTo(sampleFile)) {
                temp.copyTo(sampleFile, overwrite = true)
                temp.delete()
            }
            return sampleFile
        } catch (t: Throwable) {
            temp.delete()
            if (t is IOException) throw t
            throw IOException(t.message ?: "Could not install Visage's built-in reference voice.", t)
        }
    }

    /** Copy first, validate completely, then replace the prior sample atomically. */
    fun installFrom(uri: Uri): File {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create Visage's private voice-sample folder.")
        }
        val temp = File(directory, "$SAMPLE_NAME.part")
        try {
            val input = appContext.contentResolver.openInputStream(uri)
                ?: throw IOException("Visage could not open that audio file.")
            input.use { source ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        total += count
                        if (total > VoiceSampleWavValidator.MAX_FILE_BYTES) {
                            throw IOException("Choose a WAV file smaller than 32 MB.")
                        }
                        output.write(buffer, 0, count)
                    }
                    output.flush()
                    output.fd.sync()
                }
            }
            VoiceSampleWavValidator.validate(temp)
            deleteSpeakerCacheFiles() // cached embeddings belong to the old sample/transcript
            if (sampleFile.exists() && !sampleFile.delete()) {
                throw IOException("Could not replace the previous voice sample.")
            }
            if (!temp.renameTo(sampleFile)) {
                temp.copyTo(sampleFile, overwrite = true)
                temp.delete()
            }
            return sampleFile
        } catch (t: Throwable) {
            temp.delete()
            if (t is IOException) throw t
            throw IOException(t.message ?: "Could not import that WAV voice sample.", t)
        }
    }

    fun remove() {
        sampleFile.delete()
        deleteSpeakerCacheFiles()
        File(directory, "$SAMPLE_NAME.part").delete()
    }

    private fun deleteSpeakerCacheFiles() {
        directory.listFiles()
            ?.filter { it.name.startsWith("$SAMPLE_NAME.") && it.name.endsWith(".speaker.gguf") }
            ?.forEach { it.delete() }
    }

    companion object {
        const val SAMPLE_NAME = "reference_voice.wav"
        const val DEFAULT_ASSET = "voice/visage_reference.wav"
        const val DEFAULT_TRANSCRIPT = "Hi, I'm Visage. I'm here to listen, chat, and help you out. Tell me what's on your mind."
    }
}

/** Strict, small WAV contract for predictable local Qwen3-TTS reference conditioning. */
internal object VoiceSampleWavValidator {
    const val MAX_FILE_BYTES = 32L * 1024 * 1024
    private const val MIN_DURATION_SECONDS = 2.0
    private const val MAX_DURATION_SECONDS = 30.0

    @Throws(IOException::class)
    fun validate(file: File) {
        if (!file.isFile || file.length() < 44L) {
            throw IOException("Choose a valid WAV recording at least 2 seconds long.")
        }
        if (file.length() > MAX_FILE_BYTES) {
            throw IOException("Choose a WAV file smaller than 32 MB.")
        }

        RandomAccessFile(file, "r").use { wav ->
            if (readFourCc(wav) != "RIFF") throw IOException("Unsupported audio format. Choose a standard WAV file.")
            val riffLength = readU32(wav)
            if (readFourCc(wav) != "WAVE") throw IOException("Unsupported audio format. Choose a standard WAV file.")
            val end = riffLength + 8L
            if (end > wav.length() || end < 12L) throw IOException("That WAV file is incomplete.")

            var format: Int? = null
            var channels: Int? = null
            var sampleRate: Long? = null
            var byteRate: Long? = null
            var blockAlign: Int? = null
            var bitsPerSample: Int? = null
            var dataBytes = 0L

            while (wav.filePointer + 8L <= end) {
                val id = readFourCc(wav)
                val chunkSize = readU32(wav)
                val chunkStart = wav.filePointer
                val chunkEnd = chunkStart + chunkSize
                if (chunkEnd > end) throw IOException("That WAV file has a truncated audio chunk.")
                if (id == "fmt ") {
                    if (chunkSize < 16L) throw IOException("That WAV file has an invalid format header.")
                    format = readU16(wav)
                    channels = readU16(wav)
                    sampleRate = readU32(wav)
                    byteRate = readU32(wav)
                    blockAlign = readU16(wav)
                    bitsPerSample = readU16(wav)
                } else if (id == "data") {
                    dataBytes += chunkSize
                }
                val paddedEnd = chunkEnd + (chunkSize and 1L)
                if (paddedEnd > end) throw IOException("That WAV file is incomplete.")
                wav.seek(paddedEnd)
            }

            val fmt = format ?: throw IOException("That WAV file is missing its format header.")
            val ch = channels ?: throw IOException("That WAV file is missing its channel count.")
            val rate = sampleRate ?: throw IOException("That WAV file is missing its sample rate.")
            val bytesPerSecond = byteRate ?: throw IOException("That WAV file is missing its byte rate.")
            val align = blockAlign ?: throw IOException("That WAV file is missing its sample alignment.")
            val bits = bitsPerSample ?: throw IOException("That WAV file is missing its sample depth.")

            val supportedEncoding = fmt == PCM_FORMAT && bits in setOf(16, 24, 32) ||
                fmt == IEEE_FLOAT_FORMAT && bits == 32
            if (!supportedEncoding || ch !in 1..2 || rate !in 16_000L..48_000L) {
                throw IOException("Use mono or stereo PCM WAV audio at 16–48 kHz (16/24/32-bit PCM or 32-bit float).")
            }
            val expectedAlign = ch * (bits / 8)
            val expectedByteRate = rate * expectedAlign
            if (align != expectedAlign || bytesPerSecond != expectedByteRate || dataBytes == 0L || dataBytes % align != 0L) {
                throw IOException("That WAV file has inconsistent audio data.")
            }
            val duration = dataBytes.toDouble() / bytesPerSecond.toDouble()
            if (duration < MIN_DURATION_SECONDS || duration > MAX_DURATION_SECONDS) {
                throw IOException("Choose a clear 2–30 second voice sample; 5–10 seconds is recommended.")
            }
        }
    }

    private fun readFourCc(file: RandomAccessFile): String {
        val bytes = ByteArray(4)
        file.readFully(bytes)
        return String(bytes, Charsets.US_ASCII)
    }

    private fun readU16(file: RandomAccessFile): Int =
        file.readUnsignedByte() or (file.readUnsignedByte() shl 8)

    private fun readU32(file: RandomAccessFile): Long =
        file.readUnsignedByte().toLong() or
            (file.readUnsignedByte().toLong() shl 8) or
            (file.readUnsignedByte().toLong() shl 16) or
            (file.readUnsignedByte().toLong() shl 24)

    private const val PCM_FORMAT = 1
    private const val IEEE_FLOAT_FORMAT = 3
}

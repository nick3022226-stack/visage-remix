package com.nixpix.visage.voice

import android.content.Context
import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/** Downloads the codec.cpp phone-optimized Qwen3-TTS Base model pair; inference is offline. */
class QwenTtsModelStore(context: Context) {
    data class ModelFile(val file: File, val sha256: String, val bytes: Long, val url: String)

    private val appContext = context.applicationContext
    val directory: File get() = File(appContext.filesDir, "models/qwen3-tts-base")

    companion object {
        const val BACKBONE_NAME = "qwen3-tts-0.6b-q4_0.gguf"
        const val CODEC_NAME = "codec-q8_0-lm-q4_k_m.gguf"
        const val TOTAL_BYTES = 1_063_786_976L
        private const val BACKBONE_BYTES = 381_561_568L
        private const val CODEC_BYTES = 682_225_408L
        private const val BACKBONE_SHA256 = "8a6b644bafd7b3b95b6e9b0125d72de87626770ad559ab9b1f788ac867718679"
        private const val CODEC_SHA256 = "1689a633900cf5ceb3ed1c743350510b4acd0f87aa059c434c5bd8d48fa6b5c9"
        private const val BASE_URL = "https://huggingface.co/BricksDisplay/Qwen3-TTS-12Hz-0.6B-GGUF/resolve/main/"

        fun specs(directory: File): List<ModelFile> = listOf(
            ModelFile(
                File(directory, BACKBONE_NAME), BACKBONE_SHA256, BACKBONE_BYTES,
                "${BASE_URL}${BACKBONE_NAME}?download=true"
            ),
            ModelFile(
                File(directory, CODEC_NAME), CODEC_SHA256, CODEC_BYTES,
                "${BASE_URL}${CODEC_NAME}?download=true"
            )
        )
    }

    fun isInstalled(): Boolean =
        File(directory, ".qwen-pair-verified").isFile && specs(directory).all { model ->
            model.file.isFile && model.file.length() == model.bytes &&
                runCatching { File(model.file.path + ".sha256").readText().trim() == model.sha256 }.getOrDefault(false)
        }

    fun backboneFile(): File = File(directory, BACKBONE_NAME)
    fun codecFile(): File = File(directory, CODEC_NAME)

    suspend fun install(onProgress: (String, Float) -> Unit) = withContext(Dispatchers.IO) {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create the private Qwen TTS model folder.")
        }
        val files = specs(directory)
        val missingBytes = files.sumOf { model ->
            if (isVerified(model)) 0L else {
                val partial = File(model.file.path + ".part")
                (model.bytes - if (partial.isFile) partial.length().coerceAtMost(model.bytes) else 0L).coerceAtLeast(0L)
            }
        }
        val available = StatFs(directory.absolutePath).availableBytes
        if (available < missingBytes + 128L * 1024 * 1024) {
            throw IOException("Qwen3-TTS phone model needs about 1.1 GB free, plus temporary space.")
        }

        var completed = files.filter(::isVerified).sumOf { it.bytes }
        onProgress("Preparing Qwen3-TTS Base…", (completed.toFloat() / TOTAL_BYTES).coerceIn(0f, 1f))
        for (model in files) {
            coroutineContext.ensureActive()
            if (isVerified(model)) continue
            val part = File(model.file.path + ".part")
            download(model, part) { downloaded ->
                val label = if (model.file.name == CODEC_NAME) "Downloading Qwen audio codec…" else "Downloading Qwen voice model…"
                onProgress(label, ((completed + downloaded).toFloat() / TOTAL_BYTES).coerceIn(0f, 1f))
            }
            val actualHash = sha256(part)
            if (part.length() != model.bytes || !actualHash.equals(model.sha256, ignoreCase = true)) {
                part.delete()
                throw IOException("${model.file.name} failed its size or SHA-256 check; the incomplete download was removed.")
            }
            if (model.file.exists() && !model.file.delete()) throw IOException("Could not replace ${model.file.name}.")
            if (!part.renameTo(model.file)) {
                part.copyTo(model.file, overwrite = true)
                part.delete()
            }
            File(model.file.path + ".sha256").writeText(model.sha256)
            completed += model.bytes
            onProgress("Verified ${model.file.name}", (completed.toFloat() / TOTAL_BYTES).coerceIn(0f, 1f))
        }
        File(directory, ".qwen-pair-verified").writeText("$BACKBONE_SHA256\n$CODEC_SHA256\n")
        onProgress("Qwen3-TTS Base is ready for offline voice cloning.", 1f)
    }

    fun remove() {
        directory.deleteRecursively()
    }

    private fun isVerified(model: ModelFile): Boolean {
        if (!model.file.isFile || model.file.length() != model.bytes) return false
        val hashFile = File(model.file.path + ".sha256")
        if (hashFile.isFile && hashFile.readText().trim().equals(model.sha256, ignoreCase = true)) return true
        val actual = runCatching { sha256(model.file) }.getOrNull() ?: return false
        if (!actual.equals(model.sha256, ignoreCase = true)) return false
        hashFile.writeText(model.sha256)
        return true
    }

    private suspend fun download(model: ModelFile, part: File, report: (Long) -> Unit) {
        var offset = if (part.isFile) part.length().coerceAtMost(model.bytes) else 0L
        if (offset >= model.bytes) return
        val connection = (URL(model.url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 20_000
            readTimeout = 60_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "Visage-Android/3.2.8")
            setRequestProperty("Accept-Encoding", "identity")
            if (offset > 0L) setRequestProperty("Range", "bytes=$offset-")
        }
        try {
            val status = connection.responseCode
            if (status !in 200..299) throw IOException("Qwen model download failed with HTTP $status.")
            val append = offset > 0L && status == HttpURLConnection.HTTP_PARTIAL
            if (!append) {
                offset = 0L
                part.delete()
            }
            val initial = offset
            connection.inputStream.use { input ->
                FileOutputStream(part, append).use { output ->
                    val buffer = ByteArray(1024 * 1024)
                    var downloaded = initial
                    var lastReport = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        output.write(buffer, 0, count)
                        downloaded += count
                        if (downloaded > model.bytes) throw IOException("${model.file.name} exceeded its expected size.")
                        if (downloaded - lastReport >= 8L * 1024 * 1024) {
                            report(downloaded)
                            lastReport = downloaded
                        }
                    }
                    output.flush()
                    output.fd.sync()
                }
            }
            if (part.length() != model.bytes) {
                throw IOException("${model.file.name} download ended early (${part.length()} of ${model.bytes} bytes). Retry to resume it.")
            }
            report(model.bytes)
        } finally {
            connection.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(1024 * 1024).use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

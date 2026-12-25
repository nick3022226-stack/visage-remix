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

/** Downloads the official, matching Chatterbox F32 pair; synthesis itself is fully offline. */
class ChatterboxModelStore(context: Context) {
    data class ModelFile(val file: File, val sha256: String, val bytes: Long, val url: String)

    private val appContext = context.applicationContext
    val directory: File get() = File(appContext.filesDir, "models/chatterbox-f32")

    companion object {
        const val BACKBONE_NAME = "chatterbox-mtl-f32.gguf"
        const val CODEC_NAME = "codec-f32.gguf"
        const val TOTAL_BYTES = 3_216_141_856L
        private const val BACKBONE_BYTES = 2_023_624_064L
        private const val CODEC_BYTES = 1_192_517_792L
        private const val BACKBONE_SHA256 = "2d950445ab247986ad5a943eedd1dc3c94dfa4c811a212939ce36fe520cf0494"
        private const val CODEC_SHA256 = "6c42266f2a3f5a579476070b5bda9dfaa9db880662a8f126c9d426a9b403bf1a"
        private const val BASE_URL = "https://huggingface.co/BricksDisplay/Chatterbox-Multilingual-TTS-GGUF/resolve/main/"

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

    fun isInstalled(): Boolean {
        val files = specs(directory)
        return File(directory, ".f32-pair-verified").isFile && files.all { file ->
            file.file.isFile && file.file.length() == file.bytes &&
                runCatching { File(file.file.path + ".sha256").readText().trim() == file.sha256 }.getOrDefault(false)
        }
    }

    fun backboneFile(): File = File(directory, BACKBONE_NAME)
    fun codecFile(): File = File(directory, CODEC_NAME)

    suspend fun install(onProgress: (String, Float) -> Unit) = withContext(Dispatchers.IO) {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create the private Chatterbox model folder.")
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
            throw IOException("Chatterbox F32 needs about 3.2 GB free for its two separate model files, plus temporary space.")
        }

        var completed = files.filter(::isVerified).sumOf { it.bytes }
        onProgress("Preparing local Chatterbox F32…", (completed.toFloat() / TOTAL_BYTES).coerceIn(0f, 1f))
        for (model in files) {
            coroutineContext.ensureActive()
            if (isVerified(model)) continue
            val part = File(model.file.path + ".part")
            download(model, part) { downloaded ->
                onProgress(
                    if (model.file.name == CODEC_NAME) "Downloading matching F32 codec…" else "Downloading Chatterbox F32 voice model…",
                    ((completed + downloaded).toFloat() / TOTAL_BYTES).coerceIn(0f, 1f)
                )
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
        File(directory, ".f32-pair-verified").writeText("$BACKBONE_SHA256\n$CODEC_SHA256\n")
        onProgress("Chatterbox F32 is ready for offline speech.", 1f)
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
            setRequestProperty("User-Agent", "Visage-Android/2.1.0")
            setRequestProperty("Accept-Encoding", "identity")
            if (offset > 0L) setRequestProperty("Range", "bytes=$offset-")
        }
        try {
            val status = connection.responseCode
            if (status !in 200..299) throw IOException("Model download failed with HTTP $status.")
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

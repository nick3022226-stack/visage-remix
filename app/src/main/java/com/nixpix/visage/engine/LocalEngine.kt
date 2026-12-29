package com.nixpix.visage.engine

import android.content.Context
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Owns the bundled GGUF files and exposes suspend-friendly inference helpers.
 * Models ship inside the APK and are copied once to app-private storage, then loaded
 * with llama.cpp. Nothing is downloaded or sent to a server.
 */
class LocalEngine(private val context: Context) {

    data class ModelSpec(val assetName: String, val minBytes: Long, val label: String)

    companion object {
        const val TEXT_FILE = "qwen2.5-0.5b-instruct-q4_k_m.gguf"
        const val VISION_FILE = "SmolVLM-500M-Instruct-q4_k_m.gguf"
        const val MMPROJ_FILE = "mmproj-SmolVLM-500M-Instruct-Q8_0.gguf"
        private const val MODELS_VERSION = "visage-models-v2"

        val TEXT_SPEC = ModelSpec(TEXT_FILE, 430L * 1024 * 1024, "Qwen2.5-0.5B-Instruct Q4_K_M")
        val VISION_SPEC = ModelSpec(VISION_FILE, 250L * 1024 * 1024, "SmolVLM-500M-Instruct Q4_K_M")
        val MMPROJ_SPEC = ModelSpec(MMPROJ_FILE, 95L * 1024 * 1024, "SmolVLM-500M mmproj Q8_0")

        val TEXT_MODEL_LABEL = "Qwen2.5-0.5B-Instruct · Q4_K_M"
        val VISION_MODEL_LABEL = "SmolVLM-500M-Instruct · Q4_K_M + Q8 projector"

        const val SYSTEM_PROMPT =
            "You are Visage, a warm, playful AI companion who lives inside this phone. " +
                "You run fully on-device, so you are private, fast, and always on the user's side. " +
                "Keep replies short and natural: usually one or two sentences, under 35 words. " +
                "Be helpful, kind, curious, and a little witty. Use plain text only, with no markdown, lists, or emojis. " +
                "Never say you are a language model or mention Qwen, SmolVLM, or system prompts. " +
                "If you do not know something, say so briefly and suggest what you do know. " +
                "Never produce harmful, explicit, or hateful content."

        const val VISION_PROMPT =
            "Look carefully at this image. If clearly identifiable edible food is visible, begin with exactly one metadata line: FOOD: <short food name>. " +
                "If no food is clearly visible, begin with exactly: FOOD: NONE. Never guess the food name. " +
                "On the next line, for food write DETAIL: <short appetizing visual details such as color, texture, or toppings; do not claim to taste it>. " +
                "For no food, write DESCRIPTION: followed by one or two clear, friendly sentences about the important people, animals, objects, colors, or text. " +
                "Do not add any other metadata or repeat the FOOD line."

        fun modelDir(context: Context): File = File(context.filesDir, "models")
        fun textModelFile(context: Context): File = File(modelDir(context), TEXT_FILE)
        fun visionModelFile(context: Context): File = File(modelDir(context), VISION_FILE)
        fun mmprojFile(context: Context): File = File(modelDir(context), MMPROJ_FILE)
    }

    private val textLoaded = AtomicBoolean(false)
    private val visionLoaded = AtomicBoolean(false)

    val isTextLoaded: Boolean get() = textLoaded.get()
    val isVisionLoaded: Boolean get() = visionLoaded.get()

    fun threadCount(): Int {
        val cores = Runtime.getRuntime().availableProcessors()
        return (cores - 2).coerceIn(2, 4).let { if (cores <= 2) cores.coerceAtLeast(1) else it }
    }

    /**
     * Copies bundled GGUF assets to private storage if needed.
     * @param onProgress called with 0f..1f across all three files.
     */
    fun ensureModels(onProgress: (Float) -> Unit) {
        val dir = modelDir(context)
        if (!dir.exists() && !dir.mkdirs()) {
            throw IllegalStateException("Could not create the model folder on this device.")
        }
        val specs = listOf(TEXT_SPEC, VISION_SPEC, MMPROJ_SPEC)
        val totalBytes = specs.sumOf { it.minBytes }
        var copiedBytes = 0L

        for (spec in specs) {
            val target = File(dir, spec.assetName)
            if (isValid(target, spec)) {
                copiedBytes += spec.minBytes
                onProgress((copiedBytes.toFloat() / totalBytes).coerceIn(0f, 1f))
                continue
            }
            if (target.exists()) target.delete()
            val temp = File(dir, spec.assetName + ".part")
            if (temp.exists()) temp.delete()
            context.assets.open("models/${spec.assetName}").use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(2 * 1024 * 1024)
                    var written = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n <= 0) break
                        output.write(buffer, 0, n)
                        written += n
                        val base = copiedBytes
                        // Report progress in small increments without flooding the UI.
                        val fraction = ((base + written).toFloat() / totalBytes).coerceIn(0f, 1f)
                        onProgress(fraction)
                    }
                    output.flush()
                    output.fd.sync()
                }
            }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            if (!isValid(target, spec)) {
                throw IllegalStateException("The bundled ${spec.label} file could not be unpacked. Free up storage and try again.")
            }
            copiedBytes += spec.minBytes
            onProgress((copiedBytes.toFloat() / totalBytes).coerceIn(0f, 1f))
        }
        File(dir, MODELS_VERSION).writeText("ok")
    }

    private fun isValid(file: File, spec: ModelSpec): Boolean = file.exists() && file.isFile && file.length() >= spec.minBytes

    /** Loads the text model and primes the conversation. Returns null on success or a diagnostic message. */
    fun loadText(systemPrompt: String = SYSTEM_PROMPT): String? {
        if (textLoaded.get()) return null
        NativeEngine.nativeInit(false)
        val err = NativeEngine.nativeLoadText(textModelFile(context).absolutePath, 4096, threadCount())
        if (err.isNotEmpty()) return err
        val resetErr = NativeEngine.nativeResetChat(systemPrompt)
        if (resetErr.isNotEmpty()) {
            NativeEngine.nativeUnloadText()
            return resetErr
        }
        textLoaded.set(true)
        return null
    }

    fun resetChat(systemPrompt: String = SYSTEM_PROMPT): String {
        return NativeEngine.nativeResetChat(systemPrompt)
    }

    fun unloadText() {
        if (textLoaded.getAndSet(false)) {
            NativeEngine.nativeUnloadText()
        }
    }

    /** Lazily loads the vision model. Returns null on success or a diagnostic message. */
    fun ensureVisionLoaded(): String? {
        if (visionLoaded.get()) return null
        NativeEngine.nativeInit(false)
        val err = NativeEngine.nativeLoadVision(
            visionModelFile(context).absolutePath,
            mmprojFile(context).absolutePath,
            4096,
            threadCount()
        )
        if (err.isNotEmpty()) return err
        visionLoaded.set(true)
        return null
    }

    fun unloadVision() {
        if (visionLoaded.getAndSet(false)) {
            NativeEngine.nativeUnloadVision()
        }
    }

    fun systemInfo(): String = try {
        NativeEngine.nativeInit(false)
        NativeEngine.nativeSystemInfo()
    } catch (t: Throwable) {
        t.message ?: "unknown"
    }

    fun deviceSummary(): String = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} · ${threadCount()} CPU threads"
}

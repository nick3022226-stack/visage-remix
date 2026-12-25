package com.nixpix.visage.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.nixpix.visage.engine.NativeEngine
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * Uses the optional, downloaded Chatterbox F32 pair for fully local neural speech. Android's
 * installed offline TextToSpeech engine remains the zero-download fallback.
 */
class SpeechEngine(context: Context, private val onAvailabilityChanged: (Boolean) -> Unit) {

    private val main = Handler(Looper.getMainLooper())
    private val appContext = context.applicationContext
    private val modelStore = ChatterboxModelStore(appContext)
    private val chatterboxExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "visage-chatterbox-tts").apply { priority = Thread.NORM_PRIORITY - 1 }
    }
    private var tts: TextToSpeech? = null
    private var ready = false
    private var systemAvailable = false
    var available = false
        private set

    private var droidVoice = false
    private var useChatterbox = false
    @Volatile private var currentId: String? = null
    private var currentOnStart: (() -> Unit)? = null
    private var currentOnDone: (() -> Unit)? = null
    private var currentOnError: (() -> Unit)? = null
    @Volatile private var activeTrack: AudioTrack? = null
    @Volatile private var chatterboxLoaded = false
    @Volatile private var speechTask: Future<*>? = null

    init {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(appContext) { status ->
            main.post { handleInit(engine, status) }
        }
        tts = engine
    }

    private fun handleInit(engine: TextToSpeech?, status: Int) {
        if (engine == null || status != TextToSpeech.SUCCESS) {
            systemAvailable = false
            updateAvailability()
            return
        }
        try {
            engine.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            if (!pickOfflineVoice(engine)) {
                systemAvailable = false
                updateAvailability()
                return
            }
            applyVoiceStyle(engine)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    main.post {
                        if (utteranceId != null && utteranceId == currentId) currentOnStart?.invoke()
                    }
                }

                override fun onDone(utteranceId: String?) {
                    main.post {
                        if (utteranceId != null && utteranceId == currentId) {
                            val done = currentOnDone
                            clearCurrent()
                            done?.invoke()
                        }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) = postError(utteranceId)

                override fun onError(utteranceId: String?, errorCode: Int) = postError(utteranceId)

                override fun onStop(utteranceId: String?, interrupted: Boolean) {
                    if (interrupted) postError(utteranceId)
                }

                private fun postError(utteranceId: String?) {
                    main.post {
                        if (utteranceId != null && utteranceId == currentId) {
                            val err = currentOnError
                            clearCurrent()
                            err?.invoke()
                        }
                    }
                }
            })
            ready = true
            systemAvailable = true
        } catch (_: Throwable) {
            systemAvailable = false
        }
        updateAvailability()
    }

    private fun pickOfflineVoice(engine: TextToSpeech): Boolean {
        return try {
            val voices: Set<Voice> = engine.voices ?: return false
            val offlineVoices = voices.filter { voice ->
                !voice.isNetworkConnectionRequired &&
                    !voice.name.contains("network", ignoreCase = true) &&
                    !voice.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
            }
            val preferredLanguage = Locale.getDefault().language
            val candidates = offlineVoices.sortedWith(
                compareByDescending<Voice> { it.locale.language == "en" }
                    .thenByDescending { it.locale.country == "US" }
                    .thenByDescending { it.locale.country == "GB" }
                    .thenByDescending { it.locale.language == preferredLanguage }
                    .thenByDescending { it.quality }
            )
            for (voice in candidates) {
                val languageResult = runCatching { engine.setLanguage(voice.locale) }
                    .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                if (languageResult >= TextToSpeech.LANG_AVAILABLE) {
                    engine.voice = voice
                    return true
                }
            }
            false
        } catch (_: Throwable) { false }
    }

    private fun applyVoiceStyle(engine: TextToSpeech? = tts) {
        val engine = engine ?: return
        try {
            if (droidVoice) {
                engine.setPitch(0.74f)
                engine.setSpeechRate(1.06f)
            } else {
                engine.setPitch(1.02f)
                engine.setSpeechRate(1.03f)
            }
        } catch (_: Throwable) { /* ignore */ }
    }

    fun setDroidVoice(enabled: Boolean) {
        droidVoice = enabled
        if (ready) applyVoiceStyle()
    }

    fun setChatterboxEnabled(enabled: Boolean) {
        useChatterbox = enabled
        updateAvailability()
    }

    fun refreshModelAvailability() = updateAvailability()

    fun hasChatterboxModels(): Boolean = modelStore.isInstalled()

    private fun updateAvailability() {
        val now = systemAvailable || (useChatterbox && modelStore.isInstalled())
        if (now != available) {
            available = now
            onAvailabilityChanged(now)
        }
    }

    fun speak(
        text: String,
        utteranceId: String,
        onStart: () -> Unit,
        onDone: () -> Unit,
        onError: () -> Unit
    ): Boolean {
        if (text.isBlank()) {
            onError()
            return false
        }
        if (useChatterbox && modelStore.isInstalled()) {
            stopPlaybackOnly()
            currentId = utteranceId
            currentOnStart = onStart
            currentOnDone = onDone
            currentOnError = onError
            speechTask = chatterboxExecutor.submit {
                try {
                    if (!chatterboxLoaded) {
                        val loadError = NativeEngine.nativeLoadTts(
                            modelStore.codecFile().absolutePath,
                            modelStore.backboneFile().absolutePath,
                            Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
                        )
                        if (loadError.isNotEmpty()) throw IllegalStateException(loadError)
                        chatterboxLoaded = true
                    }
                    if (Thread.currentThread().isInterrupted || currentId != utteranceId) return@submit
                    val normalized = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFKD)
                    val pcm = NativeEngine.nativeSynthesizeTts("[en] $normalized")
                        ?: throw IllegalStateException(NativeEngine.nativeTtsLastError().ifBlank { "Chatterbox speech synthesis failed." })
                    if (Thread.currentThread().isInterrupted || currentId != utteranceId) return@submit
                    playPcm(pcm, NativeEngine.nativeTtsSampleRate(), utteranceId)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                } catch (_: Throwable) {
                    fallbackToSystem(text, utteranceId, onStart, onDone, onError)
                }
            }
            return true
        }
        return speakSystem(text, utteranceId, onStart, onDone, onError)
    }

    private fun speakSystem(
        text: String,
        utteranceId: String,
        onStart: () -> Unit,
        onDone: () -> Unit,
        onError: () -> Unit
    ): Boolean {
        val engine = tts
        if (!ready || engine == null || !systemAvailable) {
            currentId = utteranceId
            currentOnError = onError
            clearCurrent()
            onError()
            return false
        }
        currentId = utteranceId
        currentOnStart = onStart
        currentOnDone = onDone
        currentOnError = onError
        val result = try {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        } catch (_: Throwable) {
            TextToSpeech.ERROR
        }
        if (result != TextToSpeech.SUCCESS) {
            clearCurrent()
            onError()
            return false
        }
        return true
    }

    private fun fallbackToSystem(
        text: String,
        utteranceId: String,
        onStart: () -> Unit,
        onDone: () -> Unit,
        onError: () -> Unit
    ) {
        main.post {
            if (currentId == utteranceId) speakSystem(text, utteranceId, onStart, onDone, onError)
        }
    }

    private fun playPcm(pcm: FloatArray, sampleRate: Int, utteranceId: String) {
        if (sampleRate <= 0 || pcm.isEmpty()) throw IllegalStateException("Chatterbox returned empty or invalid audio.")
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val minimum = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(minimum, sampleRate * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        activeTrack = track
        try {
            if (droidVoice) {
                runCatching { track.playbackParams = track.playbackParams.setPitch(0.82f) }
            }
            track.play()
            main.post { if (currentId == utteranceId) currentOnStart?.invoke() }
            var offset = 0
            while (offset < pcm.size && currentId == utteranceId && !Thread.currentThread().isInterrupted) {
                val count = minOf(16_384, pcm.size - offset)
                val written = track.write(pcm, offset, count, AudioTrack.WRITE_BLOCKING)
                if (written <= 0) throw IllegalStateException("Android audio playback failed ($written).")
                offset += written
            }
            if (currentId == utteranceId && offset >= pcm.size) {
                track.stop()
                main.post {
                    if (currentId == utteranceId) {
                        val done = currentOnDone
                        clearCurrent()
                        done?.invoke()
                    }
                }
            }
        } finally {
            if (activeTrack === track) activeTrack = null
            runCatching { track.release() }
        }
    }

    fun stop() {
        val id = currentId
        currentId = null
        speechTask?.cancel(true)
        speechTask = null
        stopPlaybackOnly()
        try { tts?.stop() } catch (_: Throwable) { /* ignore */ }
        if (id != null) clearCallbacks()
    }

    private fun stopPlaybackOnly() {
        speechTask?.cancel(true)
        speechTask = null
        val track = activeTrack
        activeTrack = null
        if (track != null) {
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    fun shutdown() {
        stop()
        ready = false
        try { tts?.stop() } catch (_: Throwable) { }
        try { tts?.shutdown() } catch (_: Throwable) { }
        tts = null
        if (chatterboxLoaded) {
            runCatching { chatterboxExecutor.execute { NativeEngine.nativeUnloadTts(); chatterboxLoaded = false } }
        }
        chatterboxExecutor.shutdown()
    }

    private fun clearCurrent() {
        currentId = null
        clearCallbacks()
    }

    private fun clearCallbacks() {
        currentOnStart = null
        currentOnDone = null
        currentOnError = null
    }
}

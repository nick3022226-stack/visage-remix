package com.nixpix.visage.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.nixpix.visage.engine.NativeEngine
import java.io.File
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.sqrt

internal fun normalizeSpeechRms(rms: Float): Float {
    if (!rms.isFinite()) return Float.NaN
    return ((rms - 0.006f) * 12f).coerceIn(0f, 1f)
}

/**
 * Uses the optional, downloaded Qwen3-TTS Base pair for local voice cloning. Android's
 * installed TextToSpeech engine remains the zero-download fallback.
 */
class SpeechEngine(
    context: Context,
    private val onAvailabilityChanged: (Boolean) -> Unit,
    private val onMouthAmplitude: (Float) -> Unit = {}
) {

    private val main = Handler(Looper.getMainLooper())
    private val appContext = context.applicationContext
    private val modelStore = QwenTtsModelStore(appContext)
    private val qwenExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "visage-qwen-tts").apply { priority = Thread.NORM_PRIORITY - 1 }
    }
    private var tts: TextToSpeech? = null
    private var ready = false
    private var systemAvailable = false
    var available = false
        private set

    private var droidVoice = false
    private var useQwenTts = false
    @Volatile private var referenceAudioPath: String? = null
    @Volatile private var referenceText: String = ""
    @Volatile private var currentId: String? = null
    @Volatile private var systemAudioFormat = AudioFormat.ENCODING_PCM_16BIT
    private var currentOnStart: (() -> Unit)? = null
    private var currentOnDone: (() -> Unit)? = null
    private var currentOnError: (() -> Unit)? = null
    @Volatile private var activeTrack: AudioTrack? = null
    @Volatile private var qwenLoaded = false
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
            configureSystemVoice(engine)
            applyVoiceStyle(engine)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onBeginSynthesis(utteranceId: String?, sampleRate: Int, audioFormat: Int, channelCount: Int) {
                    if (utteranceId != null && utteranceId == currentId) systemAudioFormat = audioFormat
                }

                override fun onAudioAvailable(utteranceId: String?, audio: ByteArray?) {
                    if (utteranceId == null || utteranceId != currentId || audio == null) return
                    val amplitude = audioAmplitude(audio, systemAudioFormat) ?: return
                    publishMouthAmplitude(utteranceId, amplitude)
                }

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

    private fun configureSystemVoice(engine: TextToSpeech) {
        try {
            val voices = engine.voices.orEmpty().filter { voice ->
                !voice.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
            }
            val preferredLanguage = Locale.getDefault().language
            val rank = compareByDescending<Voice> { it.locale.language == "en" }
                .thenByDescending { it.locale.country == "US" }
                .thenByDescending { it.locale.country == "GB" }
                .thenByDescending { it.locale.language == preferredLanguage }
                .thenByDescending { it.quality }

            // Prefer offline voices, but don't disable speech entirely on devices whose
            // TTS engine exposes only an installed network voice.
            val candidates = voices.filter { voice ->
                !voice.isNetworkConnectionRequired &&
                    !voice.name.contains("network", ignoreCase = true)
            }.sortedWith(rank) + voices.sortedWith(rank)
            for (voice in candidates.distinctBy { it.name }) {
                val languageResult = runCatching { engine.setLanguage(voice.locale) }
                    .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                if (languageResult >= TextToSpeech.LANG_AVAILABLE) {
                    engine.voice = voice
                    return
                }
            }
            // Some OEM engines can speak with their own default even if they do not
            // expose Voice entries; attempt the device language before reporting errors.
            runCatching { engine.setLanguage(Locale.getDefault()) }
        } catch (_: Throwable) {
            // Keep the initialized TTS engine usable as a last-resort default voice.
        }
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

    fun setQwenTtsEnabled(enabled: Boolean) {
        useQwenTts = enabled
        updateAvailability()
    }

    fun setReferenceAudioPath(path: String?) {
        referenceAudioPath = path?.takeIf { File(it).isFile }
    }

    fun setReferenceText(text: String) {
        referenceText = text.take(1000)
    }

    fun refreshModelAvailability() = updateAvailability()

    fun hasQwenModels(): Boolean = modelStore.isInstalled()

    private fun updateAvailability() {
        val now = systemAvailable || (useQwenTts && modelStore.isInstalled())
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
        onMouthAmplitude(Float.NaN)
        val voicePath = referenceAudioPath?.takeIf { File(it).isFile }
        if (useQwenTts && modelStore.isInstalled() && voicePath != null) {
            stopPlaybackOnly()
            currentId = utteranceId
            currentOnStart = onStart
            currentOnDone = onDone
            currentOnError = onError
            speechTask = qwenExecutor.submit {
                try {
                    if (!qwenLoaded) {
                        val loadError = NativeEngine.nativeLoadTts(
                            modelStore.codecFile().absolutePath,
                            modelStore.backboneFile().absolutePath,
                            Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
                        )
                        if (loadError.isNotEmpty()) throw IllegalStateException(loadError)
                        qwenLoaded = true
                    }
                    if (Thread.currentThread().isInterrupted || currentId != utteranceId) return@submit
                    val normalized = Normalizer.normalize(text, Normalizer.Form.NFKC)
                    val pcm = NativeEngine.nativeSynthesizeTts(normalized, voicePath, referenceText)
                        ?: throw IllegalStateException(NativeEngine.nativeTtsLastError().ifBlank { "Qwen3-TTS speech synthesis failed." })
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
        if (sampleRate <= 0 || pcm.isEmpty()) throw IllegalStateException("Qwen3-TTS returned empty or invalid audio.")
        val pcm16 = ShortArray(pcm.size) { index ->
            val sample = pcm[index].takeIf { it.isFinite() }?.coerceIn(-1f, 1f) ?: 0f
            (sample * Short.MAX_VALUE).toInt().toShort()
        }
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val minimum = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minimum <= 0) throw IllegalStateException("This device cannot play Qwen3-TTS audio at $sampleRate Hz.")
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(minimum, sampleRate * 2))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        activeTrack = track
        try {
            if (track.state != AudioTrack.STATE_INITIALIZED) {
                throw IllegalStateException("Android could not initialize Qwen3-TTS audio playback.")
            }
            track.setVolume(1.0f)
            if (droidVoice) {
                runCatching { track.playbackParams = track.playbackParams.setPitch(0.82f) }
            }
            track.play()
            main.post { if (currentId == utteranceId) currentOnStart?.invoke() }
            var offset = 0
            val levelWindowSamples = (sampleRate / 30).coerceAtLeast(1)
            val maxQueuedSamples = (sampleRate / 5).coerceAtLeast(4096)
            var lastLevelWindow = -1
            fun updateMouthLevelFromPlayback() {
                val played = (track.playbackHeadPosition.toLong() and 0xffffffffL)
                    .coerceAtMost(pcm16.size.toLong()).toInt()
                if (played >= pcm16.size) return
                val window = played / levelWindowSamples
                if (window == lastLevelWindow) return
                lastLevelWindow = window
                val start = window * levelWindowSamples
                val end = minOf(start + levelWindowSamples, pcm16.size)
                var squareSum = 0.0
                for (index in start until end) {
                    val sample = pcm16[index].toDouble() / Short.MAX_VALUE
                    squareSum += sample * sample
                }
                if (end > start) {
                    publishMouthAmplitude(utteranceId, normalizeSpeechRms(sqrt(squareSum / (end - start)).toFloat()))
                }
            }
            while (offset < pcm16.size && currentId == utteranceId && !Thread.currentThread().isInterrupted) {
                updateMouthLevelFromPlayback()
                val played = (track.playbackHeadPosition.toLong() and 0xffffffffL)
                    .coerceAtMost(pcm16.size.toLong()).toInt()
                if (offset - played > maxQueuedSamples) {
                    Thread.sleep(5)
                    continue
                }
                val count = minOf(4_096, pcm16.size - offset)
                val written = track.write(pcm16, offset, count, AudioTrack.WRITE_BLOCKING)
                if (written <= 0) throw IllegalStateException("Android audio playback failed ($written).")
                offset += written
            }
            if (currentId == utteranceId && offset >= pcm16.size) {
                // WRITE_BLOCKING only guarantees that data reached AudioTrack's buffer.
                // Calling stop immediately can flush a short utterance before it is heard.
                val drainDeadline = SystemClock.elapsedRealtime() + pcm16.size * 1000L / sampleRate + 2_000L
                while (currentId == utteranceId && !Thread.currentThread().isInterrupted &&
                    (track.playbackHeadPosition.toLong() and 0xffffffffL) < pcm16.size.toLong() &&
                    SystemClock.elapsedRealtime() < drainDeadline
                ) {
                    updateMouthLevelFromPlayback()
                    Thread.sleep(10)
                }
            }
            if (currentId == utteranceId && offset >= pcm16.size) {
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
        onMouthAmplitude(Float.NaN)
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
        if (qwenLoaded) {
            runCatching { qwenExecutor.execute { NativeEngine.nativeUnloadTts(); qwenLoaded = false } }
        }
        qwenExecutor.shutdown()
    }

    private fun clearCurrent() {
        currentId = null
        clearCallbacks()
        onMouthAmplitude(Float.NaN)
    }

    private fun publishMouthAmplitude(utteranceId: String, amplitude: Float) {
        if (!amplitude.isFinite()) return
        val level = amplitude.coerceIn(0f, 1f)
        main.post { if (currentId == utteranceId) onMouthAmplitude(level) }
    }

    private fun audioAmplitude(audio: ByteArray, encoding: Int): Float? {
        var squareSum = 0.0
        var sampleCount = 0
        when (encoding) {
            AudioFormat.ENCODING_PCM_16BIT -> {
                for (index in 0 until audio.size / 2) {
                    val offset = index * 2
                    val raw = (audio[offset].toInt() and 0xff) or (audio[offset + 1].toInt() shl 8)
                    val signed = if (raw > Short.MAX_VALUE) raw - 65_536 else raw
                    val sample = signed.toDouble() / 32_768.0
                    squareSum += sample * sample
                }
                sampleCount = audio.size / 2
            }
            AudioFormat.ENCODING_PCM_8BIT -> {
                for (byte in audio) {
                    val sample = ((byte.toInt() and 0xff) - 128).toDouble() / 128.0
                    squareSum += sample * sample
                }
                sampleCount = audio.size
            }
            AudioFormat.ENCODING_PCM_FLOAT -> {
                for (index in 0 until audio.size / 4) {
                    val offset = index * 4
                    val bits = (audio[offset].toInt() and 0xff) or
                        ((audio[offset + 1].toInt() and 0xff) shl 8) or
                        ((audio[offset + 2].toInt() and 0xff) shl 16) or
                        (audio[offset + 3].toInt() shl 24)
                    val sample = Float.fromBits(bits).takeIf { it.isFinite() }?.coerceIn(-1f, 1f)?.toDouble() ?: 0.0
                    squareSum += sample * sample
                }
                sampleCount = audio.size / 4
            }
        }
        if (sampleCount == 0) return null
        return normalizeSpeechRms(sqrt(squareSum / sampleCount).toFloat())
    }

    private fun clearCallbacks() {
        currentOnStart = null
        currentOnDone = null
        currentOnError = null
    }
}

package com.nixpix.visage.voice

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale

/**
 * Wraps Android's on-device TextToSpeech engine. Prefers an installed offline voice so
 * speech keeps working without a network connection. Fails soft when a device has no
 * usable TTS engine — Visage continues as a text companion.
 */
class SpeechEngine(context: Context, private val onAvailabilityChanged: (Boolean) -> Unit) {

    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    var available = false
        private set

    private var droidVoice = false
    private var currentId: String? = null
    private var currentOnStart: (() -> Unit)? = null
    private var currentOnDone: (() -> Unit)? = null
    private var currentOnError: (() -> Unit)? = null

    init {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            main.post { handleInit(engine, status) }
        }
        tts = engine
    }

    private fun handleInit(engine: TextToSpeech?, status: Int) {
        if (engine == null) {
            available = false
            onAvailabilityChanged(false)
            return
        }
        if (status != TextToSpeech.SUCCESS) {
            available = false
            onAvailabilityChanged(false)
            return
        }
        try {
            engine.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            var langResult = engine.setLanguage(Locale.US)
            if (langResult < 0) langResult = engine.setLanguage(Locale.UK)
            if (langResult < 0) langResult = engine.setLanguage(Locale.getDefault())
            if (langResult < 0) {
                available = false
                onAvailabilityChanged(false)
                return
            }
            pickOfflineVoice(engine)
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
                override fun onError(utteranceId: String?) {
                    main.post {
                        if (utteranceId != null && utteranceId == currentId) {
                            val err = currentOnError
                            clearCurrent()
                            err?.invoke()
                        }
                    }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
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
            available = true
            onAvailabilityChanged(true)
        } catch (_: Throwable) {
            available = false
            onAvailabilityChanged(false)
        }
    }

    private fun pickOfflineVoice(engine: TextToSpeech) {
        try {
            val voices: Set<Voice> = engine.voices ?: return
            val offlineEnglish = voices.filter { v ->
                v.locale.language == "en" && !v.isNetworkConnectionRequired &&
                    !v.name.contains("network", ignoreCase = true)
            }
            val best = offlineEnglish.sortedWith(
                compareByDescending<Voice> { it.quality }
                    .thenByDescending { it.locale.country == "US" }
                    .thenByDescending { it.locale.country == "GB" }
            ).firstOrNull()
            if (best != null) engine.voice = best
        } catch (_: Throwable) { /* engine default voice is fine */ }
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

    fun speak(
        text: String,
        utteranceId: String,
        onStart: () -> Unit,
        onDone: () -> Unit,
        onError: () -> Unit
    ): Boolean {
        val engine = tts
        if (!ready || engine == null || !available || text.isBlank()) {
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

    fun stop() {
        clearCurrent()
        try { tts?.stop() } catch (_: Throwable) { /* ignore */ }
    }

    fun shutdown() {
        clearCurrent()
        ready = false
        try { tts?.stop() } catch (_: Throwable) { }
        try { tts?.shutdown() } catch (_: Throwable) { }
        tts = null
    }

    private fun clearCurrent() {
        currentId = null
        currentOnStart = null
        currentOnDone = null
        currentOnError = null
    }
}

package com.nixpix.visage.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Wraps Android's SpeechRecognizer. On Android 12+ it uses the on-device recognizer when
 * available; otherwise it asks the standard recognizer to prefer offline recognition.
 */
class VoiceRecognizer(
    private val context: Context,
    private val onPartial: (String) -> Unit,
    private val onResult: (String) -> Unit,
    private val onError: (Int, String) -> Unit,
    private val onReady: () -> Unit,
    private val onEnd: () -> Unit
) {
    private var recognizer: SpeechRecognizer? = null
    private var usingOnDevice = false
    private var listening = false

    val isAvailable: Boolean
        get() = try {
            SpeechRecognizer.isRecognitionAvailable(context) ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
        } catch (_: Throwable) { false }

    fun start() {
        if (listening) return
        try {
            destroy()
            val canUseOnDevice = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            usingOnDevice = canUseOnDevice
            recognizer = if (canUseOnDevice) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
            recognizer?.setRecognitionListener(listener)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-US")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            }
            listening = true
            recognizer?.startListening(intent)
        } catch (t: Throwable) {
            listening = false
            onError(SpeechRecognizer.ERROR_CLIENT, t.message ?: "Speech recognition could not start")
        }
    }

    fun stopListening() {
        if (!listening) return
        listening = false
        try { recognizer?.stopListening() } catch (_: Throwable) { }
    }

    fun cancel() {
        listening = false
        try { recognizer?.cancel() } catch (_: Throwable) { }
        destroy()
    }

    fun destroy() {
        listening = false
        try { recognizer?.setRecognitionListener(null) } catch (_: Throwable) { }
        try { recognizer?.destroy() } catch (_: Throwable) { }
        recognizer = null
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (listening) onReady()
        }

        override fun onBeginningOfSpeech() { /* listening animation already active */ }

        override fun onRmsChanged(rmsdB: Float) {
            // Could drive a visualizer; the face animator generates its own listening pulse.
        }

        override fun onBufferReceived(buffer: ByteArray?) { }

        override fun onEndOfSpeech() {
            // Result or error arrives next; do not reset state here.
        }

        override fun onError(error: Int) {
            if (!listening) return
            listening = false
            onError(error, describeError(error))
        }

        override fun onResults(results: Bundle?) {
            if (!listening) return
            listening = false
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
            if (text.isNotEmpty()) onResult(text) else onError(SpeechRecognizer.ERROR_NO_MATCH, "I didn't catch that.")
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (!listening) return
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
            if (text.isNotEmpty()) onPartial(text)
        }

        override fun onEvent(eventType: Int, params: Bundle?) { }
    }

    companion object {
        fun describeError(code: Int): String = when (code) {
            SpeechRecognizer.ERROR_AUDIO -> "The microphone didn't cooperate."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "I need microphone permission to hear you."
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Voice recognition needs its offline language pack. Try downloading it in Android's speech settings, or type instead."
            SpeechRecognizer.ERROR_NO_MATCH -> "I didn't catch that."
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "My ears are busy for a second."
            SpeechRecognizer.ERROR_SERVER -> "The speech service didn't answer. Try again or type instead."
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn't hear anything."
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "That speech language isn't installed on this phone."
            else -> "I couldn't hear that clearly."
        }
    }
}

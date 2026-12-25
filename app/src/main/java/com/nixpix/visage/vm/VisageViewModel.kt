package com.nixpix.visage.vm

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.speech.SpeechRecognizer
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nixpix.visage.apps.AppLauncher
import com.nixpix.visage.apps.AppMatcher
import com.nixpix.visage.audio.RobotSounds
import com.nixpix.visage.engine.LocalEngine
import com.nixpix.visage.engine.NativeEngine
import com.nixpix.visage.model.BootPhase
import com.nixpix.visage.model.ChatMessage
import com.nixpix.visage.model.FaceEvent
import com.nixpix.visage.model.FaceEventType
import com.nixpix.visage.model.FaceExpression
import com.nixpix.visage.model.FaceColor
import com.nixpix.visage.model.Overlay
import com.nixpix.visage.model.Sender
import com.nixpix.visage.model.UiState
import com.nixpix.visage.model.VisageMode
import com.nixpix.visage.model.VisageSettings
import com.nixpix.visage.model.WeatherData
import com.nixpix.visage.util.CommandParser
import com.nixpix.visage.util.InappropriateLanguageFilter
import com.nixpix.visage.util.ImageUtils
import com.nixpix.visage.voice.ChatterboxModelStore
import com.nixpix.visage.voice.SpeechEngine
import com.nixpix.visage.voice.VoiceRecognizer
import com.nixpix.visage.weather.WeatherRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.random.Random

/**
 * The brain of the Android app: boots the bundled local models, routes commands, runs
 * on-device inference, drives speech in/out, and feeds the face animator with events.
 */
class VisageViewModel(application: Application) : AndroidViewModel(application) {

    private val app: Application = application
    private val engine = LocalEngine(app)
    private val weatherRepo = WeatherRepository(app)
    private val launcher = AppLauncher(app)
    private val sounds = RobotSounds()
    private val prefs = app.getSharedPreferences("visage_settings", Context.MODE_PRIVATE)
    private val ttsModels = ChatterboxModelStore(app)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val speech = SpeechEngine(app) { available ->
        _state.update { it.copy(ttsAvailable = available) }
    }

    private val textMutex = Mutex()
    private val visionMutex = Mutex()

    private var nextId = 1000L
    private var ttsCounter = 0
    private var generation = 0
    private var listenSession = 0
    private var booted = false
    private var shuttingDown = false
    private var conversationEnded = false
    private var visionLoadedOnce = false
    private var jokeCursor = Random.nextInt(0, 12)

    private var replyJob: Job? = null
    private var bootJob: Job? = null
    private var weatherJob: Job? = null
    private var reactionJob: Job? = null
    private var captionJob: Job? = null
    private var bannerJob: Job? = null
    private var autoListenJob: Job? = null
    private var listenFallbackJob: Job? = null
    private var reactionClearJob: Job? = null
    private var ttsModelJob: Job? = null
    private var languageWarningJob: Job? = null

    private var activeSpeechId: String? = null
    private var listening = false
    private var voice: VoiceRecognizer? = null

    private var lastUserText: String = ""
    private var lastWasVoice: Boolean = false

    /** Set by MainActivity so the view-model can ask for RECORD_AUDIO when needed. */
    var permissionRequester: (() -> Unit)? = null

    private data class VisionOutcome(val text: String?, val error: String?, val reloadError: String? = null)

    init {
        val loadedSettings = loadSettings()
        val loadedMessages = loadMessages()
        val cachedWeather = weatherRepo.cachedWeather()
        _state.value = UiState(
            settings = loadedSettings,
            messages = loadedMessages,
            weather = cachedWeather,
            ttsModelInstalled = ttsModels.isInstalled(),
            ttsAvailable = speech.available,
            speechAvailable = isSpeechAvailable()
        )
        speech.setDroidVoice(loadedSettings.droidVoice)
        speech.setChatterboxEnabled(loadedSettings.useChatterboxTts)
        _state.update { it.copy(ttsAvailable = speech.available) }
        startBoot()
    }

    // ---------------------------------------------------------------------------------
    // Persistence
    // ---------------------------------------------------------------------------------

    private fun loadSettings(): VisageSettings {
        return VisageSettings(
            ttsEnabled = prefs.getBoolean("tts_enabled", true),
            sfxEnabled = prefs.getBoolean("sfx_enabled", true),
            handsFree = prefs.getBoolean("hands_free", true),
            droidVoice = prefs.getBoolean("droid_voice", false),
            useChatterboxTts = prefs.getBoolean("chatterbox_tts", false),
            useFahrenheit = prefs.getBoolean("use_fahrenheit", false),
            cityOverride = prefs.getString("city_override", null)?.takeIf { it.isNotBlank() },
            faceColor = runCatching { FaceColor.valueOf(prefs.getString("face_color", FaceColor.BLUE.name)!!) }
                .getOrDefault(FaceColor.BLUE)
        )
    }

    private fun persistSettings(s: VisageSettings) {
        prefs.edit()
            .putBoolean("tts_enabled", s.ttsEnabled)
            .putBoolean("sfx_enabled", s.sfxEnabled)
            .putBoolean("hands_free", s.handsFree)
            .putBoolean("droid_voice", s.droidVoice)
            .putBoolean("chatterbox_tts", s.useChatterboxTts)
            .putBoolean("use_fahrenheit", s.useFahrenheit)
            .putString("city_override", s.cityOverride)
            .putString("face_color", s.faceColor.name)
            .apply()
    }

    private fun updateSettings(transform: (VisageSettings) -> VisageSettings) {
        val next = transform(_state.value.settings)
        persistSettings(next)
        _state.update { it.copy(settings = next) }
    }

    private fun loadMessages(): List<ChatMessage> {
        val raw = prefs.getString(KEY_CHAT, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<ChatMessage>()
            var historyCensored = false
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val originalText = o.optString("text").trim()
                val text = InappropriateLanguageFilter.censor(originalText).text
                if (text != originalText) {
                    o.put("text", text)
                    historyCensored = true
                }
                if (text.isEmpty()) continue
                val sender = try { Sender.valueOf(o.optString("sender", "VISAGE")) } catch (_: Exception) { Sender.VISAGE }
                val imagePath = o.optString("imagePath").takeIf { it.isNotBlank() && File(it).exists() }
                out += ChatMessage(
                    id = nextId++,
                    sender = sender,
                    text = text,
                    imagePath = imagePath,
                    timestamp = o.optLong("ts", System.currentTimeMillis())
                )
            }
            if (historyCensored) prefs.edit().putString(KEY_CHAT, arr.toString()).apply()
            out.takeLast(40)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveMessages() {
        try {
            val arr = JSONArray()
            for (m in _state.value.messages.takeLast(40)) {
                arr.put(JSONObject().apply {
                    put("sender", m.sender.name)
                    put("text", m.text)
                    put("imagePath", m.imagePath ?: "")
                    put("ts", m.timestamp)
                })
            }
            prefs.edit().putString(KEY_CHAT, arr.toString()).apply()
        } catch (_: Exception) { /* best effort */ }
    }

    // ---------------------------------------------------------------------------------
    // Boot
    // ---------------------------------------------------------------------------------

    fun startBoot() {
        if (bootJob?.isActive == true) return
        booted = false
        conversationEnded = false
        _state.update {
            it.copy(
                bootPhase = BootPhase.COPYING,
                bootProgress = 0f,
                bootMessage = "Unpacking my local brain…",
                bootError = null,
                engineReady = false,
                mode = VisageMode.BOOTING,
                expression = FaceExpression.IDLE,
                reaction = null
            )
        }
        bootJob = viewModelScope.launch {
            try {
                _state.update { it.copy(bootPhase = BootPhase.COPYING, bootMessage = "Unpacking my local brain…", bootProgress = 0f) }
                var lastReported = -1f
                withContext(Dispatchers.IO) {
                    engine.ensureModels { p ->
                        if (p - lastReported >= 0.004f || p >= 1f) {
                            lastReported = p
                            val pct = (p * 100).toInt().coerceIn(0, 100)
                            _state.update {
                                if (it.bootPhase == BootPhase.COPYING) it.copy(
                                    bootProgress = p,
                                    bootMessage = "Unpacking my local brain… $pct%"
                                ) else it
                            }
                        }
                    }
                }
                _state.update {
                    it.copy(
                        bootPhase = BootPhase.LOADING,
                        bootProgress = 0.94f,
                        bootMessage = "Waking up my local brain…"
                    )
                }
                val err = withContext(Dispatchers.Default) { engine.loadText() }
                if (err != null) throw IllegalStateException(err)
                val diag = withContext(Dispatchers.Default) { engine.systemInfo() }
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                val greeting = CommandParser.timeGreeting(hour)
                val caption = "$greeting! Tap the mic and talk to me, or type below."
                _state.update {
                    it.copy(
                        bootPhase = BootPhase.READY,
                        bootProgress = 1f,
                        bootMessage = "Ready",
                        bootError = null,
                        engineReady = true,
                        engineDiagnostic = diag,
                        mode = VisageMode.IDLE,
                        expression = FaceExpression.IDLE,
                        caption = caption,
                        captionVisible = true,
                        ttsAvailable = speech.available,
                        speechAvailable = isSpeechAvailable()
                    )
                }
                booted = true
                fireFaceEvent(FaceEventType.BOOT)
                playSound(RobotSounds.Sound.BOOT)
                scheduleCaptionHide(9000)
                refreshWeather(false)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val raw = t.message?.trim().orEmpty()
                val message = when {
                    raw.contains("space", ignoreCase = true) || raw.contains("ENOSPC", ignoreCase = true) || raw.contains("unpacked", ignoreCase = true) -> raw
                    raw.isNotEmpty() -> "My local model couldn't start on this device. $raw"
                    else -> "Something went wrong while waking up. Tap Retry to try again."
                }
                _state.update {
                    it.copy(
                        bootPhase = BootPhase.ERROR,
                        bootError = message,
                        bootMessage = "I couldn't wake up.",
                        engineReady = false,
                        mode = VisageMode.BOOTING
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------
    // Settings actions
    // ---------------------------------------------------------------------------------

    fun setTtsEnabled(enabled: Boolean) {
        updateSettings { it.copy(ttsEnabled = enabled) }
        if (!enabled) {
            activeSpeechId = null
            speech.stop()
        }
    }

    fun setSfxEnabled(enabled: Boolean) {
        updateSettings { it.copy(sfxEnabled = enabled) }
        if (!enabled) sounds.stopAll()
    }

    fun setHandsFree(enabled: Boolean) {
        updateSettings { it.copy(handsFree = enabled) }
        if (!enabled) {
            autoListenJob?.cancel()
            autoListenJob = null
        }
    }

    fun setDroidVoice(enabled: Boolean) {
        updateSettings { it.copy(droidVoice = enabled) }
        speech.setDroidVoice(enabled)
    }

    fun setChatterboxTtsEnabled(enabled: Boolean) {
        if (enabled && !_state.value.ttsModelInstalled) {
            showBanner("Download the Chatterbox F32 model pair first; system TTS remains available meanwhile.")
            return
        }
        updateSettings { it.copy(useChatterboxTts = enabled) }
        speech.setChatterboxEnabled(enabled)
        if (!enabled) speech.stop()
        _state.update { it.copy(ttsAvailable = speech.available) }
    }

    fun downloadChatterboxModels() {
        if (ttsModelJob?.isActive == true) return
        if (_state.value.ttsModelInstalled) return
        _state.update { it.copy(ttsModelDownloading = true, ttsModelProgress = 0f, ttsModelStatus = "Checking available storage…") }
        ttsModelJob = viewModelScope.launch {
            try {
                ttsModels.install { status, progress ->
                    _state.update {
                        it.copy(ttsModelDownloading = true, ttsModelProgress = progress, ttsModelStatus = status)
                    }
                }
                _state.update {
                    it.copy(
                        ttsModelInstalled = true,
                        ttsModelDownloading = false,
                        ttsModelProgress = 1f,
                        ttsModelStatus = "Verified and ready. Speech synthesis now runs offline."
                    )
                }
                speech.refreshModelAvailability()
                _state.update { it.copy(ttsAvailable = speech.available) }
            } catch (ce: CancellationException) {
                _state.update {
                    it.copy(ttsModelDownloading = false, ttsModelStatus = "Download paused. Retry to resume the partial file.")
                }
                throw ce
            } catch (t: Throwable) {
                _state.update {
                    it.copy(ttsModelDownloading = false, ttsModelStatus = t.message ?: "Chatterbox model download failed.")
                }
            }
        }
    }

    fun cancelChatterboxDownload() {
        ttsModelJob?.cancel()
    }

    fun setUseFahrenheit(fahrenheit: Boolean) {
        if (_state.value.settings.useFahrenheit == fahrenheit) return
        updateSettings { it.copy(useFahrenheit = fahrenheit) }
        refreshWeather(forceLocation = true)
    }

    fun setCityOverride(city: String?) {
        val cleaned = city?.trim()?.takeIf { it.isNotEmpty() }
        updateSettings { it.copy(cityOverride = cleaned) }
        refreshWeather(forceLocation = true)
    }

    fun setFaceColor(color: FaceColor) {
        if (_state.value.settings.faceColor != color) updateSettings { it.copy(faceColor = color) }
    }

    // ---------------------------------------------------------------------------------
    // Weather
    // ---------------------------------------------------------------------------------

    fun refreshWeather(forceLocation: Boolean = false) {
        weatherJob?.cancel()
        _state.update { it.copy(weatherLoading = true, weatherError = null) }
        val settings = _state.value.settings
        weatherJob = viewModelScope.launch {
            val result = try {
                weatherRepo.getWeather(settings, forceLocation)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                WeatherRepository.WeatherResult(null, "I couldn't reach the forecast service. Check your connection and try again.")
            }
            if (result.data != null) {
                _state.update { it.copy(weather = result.data, weatherLoading = false, weatherError = null) }
            } else {
                _state.update { it.copy(weatherLoading = false, weatherError = result.error) }
            }
        }
    }

    // ---------------------------------------------------------------------------------
    // Overlays and small helpers
    // ---------------------------------------------------------------------------------

    fun openOverlay(overlay: Overlay) {
        if (!booted) return
        playUiTap()
        val current = _state.value.overlay
        if (current == overlay) {
            _state.update { it.copy(overlay = Overlay.NONE) }
            return
        }
        _state.update { it.copy(overlay = overlay) }
        if (overlay == Overlay.FORECAST) {
            val w = _state.value.weather
            val stale = w == null || System.currentTimeMillis() - w.updatedAt > 10 * 60 * 1000L
            if (stale || _state.value.weatherError != null) refreshWeather(false)
        }
    }

    fun closeOverlay() {
        if (_state.value.overlay != Overlay.NONE) {
            playUiTap()
            _state.update { it.copy(overlay = Overlay.NONE) }
        }
    }

    private fun playUiTap() {
        playSound(RobotSounds.Sound.UI_TAP, 0.7f)
    }

    private fun playSound(sound: RobotSounds.Sound, volume: Float = 0.9f) {
        if (_state.value.settings.sfxEnabled) {
            try { sounds.play(sound, volume) } catch (_: Throwable) { }
        }
    }

    private fun fireFaceEvent(type: FaceEventType, x: Float = 0f, y: Float = 0f) {
        _state.update { it.copy(faceEvent = FaceEvent(nextId++, type, x, y)) }
    }

    private fun triggerLanguageWarning() {
        _state.update { it.copy(languageWarning = true) }
        fireFaceEvent(FaceEventType.CENSOR_WARNING)
        playSound(RobotSounds.Sound.CENSOR_BEEP, 0.95f)
        languageWarningJob?.cancel()
        languageWarningJob = viewModelScope.launch {
            delay(LANGUAGE_WARNING_DURATION_MS)
            _state.update { it.copy(languageWarning = false) }
            languageWarningJob = null
        }
    }

    private fun baseExpression(mode: VisageMode): FaceExpression = when (mode) {
        VisageMode.LISTENING -> FaceExpression.LISTENING
        VisageMode.THINKING -> FaceExpression.THINKING
        VisageMode.VISION -> FaceExpression.VISION
        VisageMode.EUREKA -> FaceExpression.EUREKA
        VisageMode.SPEAKING -> FaceExpression.SPEAKING
        else -> FaceExpression.IDLE
    }

    private fun triggerReaction(expression: FaceExpression, durationMs: Long = 2000) {
        reactionJob?.cancel()
        _state.update { it.copy(reaction = expression, expression = expression) }
        reactionJob = viewModelScope.launch {
            delay(durationMs)
            _state.update { s ->
                if (s.reaction == expression) s.copy(reaction = null, expression = baseExpression(s.mode)) else s
            }
        }
    }

    private fun showCaption(text: String, durationMs: Long = 4800) {
        captionJob?.cancel()
        _state.update { it.copy(caption = text, captionVisible = true) }
        captionJob = viewModelScope.launch {
            delay(durationMs)
            if (_state.value.mode == VisageMode.IDLE && _state.value.reaction == null) {
                _state.update { it.copy(captionVisible = false) }
            }
        }
    }

    private fun scheduleCaptionHide(delayMs: Long = 6500) {
        captionJob?.cancel()
        captionJob = viewModelScope.launch {
            delay(delayMs)
            if (_state.value.mode == VisageMode.IDLE && _state.value.reaction == null) {
                _state.update { it.copy(captionVisible = false) }
            }
        }
    }

    private fun showBanner(text: String, durationMs: Long = 4800) {
        bannerJob?.cancel()
        _state.update { it.copy(banner = text) }
        bannerJob = viewModelScope.launch {
            delay(durationMs)
            _state.update { if (it.banner == text) it.copy(banner = null) else it }
        }
    }

    fun dismissBanner() {
        bannerJob?.cancel()
        _state.update { it.copy(banner = null) }
    }

    private fun isSpeechAvailable(): Boolean = try {
        SpeechRecognizer.isRecognitionAvailable(app) ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(app))
    } catch (_: Throwable) {
        false
    }

    private fun hasMicPermission(): Boolean =
        app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    // Remaining sections are appended below: input routing, generation, speech, touch.

    // ---------------------------------------------------------------------------------
    // Text input and routing
    // ---------------------------------------------------------------------------------

    fun onInputChange(text: String) {
        val result = InappropriateLanguageFilter.censor(text.take(500))
        _state.update { it.copy(inputText = result.text) }
        if (result.detected) triggerLanguageWarning()
    }

    fun sendInput() {
        val text = _state.value.inputText.trim()
        if (text.isEmpty()) return
        if (!booted || !_state.value.engineReady) {
            showBanner("I'm still waking up — one moment.")
            return
        }
        _state.update { it.copy(inputText = "") }
        submitUserText(text, fromVoice = false)
    }

    fun sendQuick(text: String) {
        if (!booted || !_state.value.engineReady) {
            showBanner("I'm still waking up — one moment.")
            return
        }
        submitUserText(text, fromVoice = false)
    }

    fun submitUserText(rawText: String, fromVoice: Boolean) {
        if (!booted || !_state.value.engineReady) {
            showBanner("I'm still waking up — one moment.")
            return
        }
        val result = InappropriateLanguageFilter.censor(rawText.trim().take(600))
        val text = result.text
        if (text.isEmpty()) return
        conversationEnded = false
        lastWasVoice = fromVoice
        lastUserText = text
        interruptCurrent()
        if (result.detected) triggerLanguageWarning()
        val userMsg = ChatMessage(nextId++, Sender.USER, text)
        _state.update {
            it.copy(
                messages = (it.messages + userMsg).takeLast(40),
                inputText = if (fromVoice) it.inputText else "",
                caption = "…",
                captionVisible = true,
                lastUserWasVoice = fromVoice
            )
        }
        saveMessages()
        route(text, fromVoice)
    }

    /** Cancels any in-flight reply, speech, reaction or listening session. */
    private fun interruptCurrent(stopRecognition: Boolean = true) {
        generation++
        replyJob?.cancel(); replyJob = null
        autoListenJob?.cancel(); autoListenJob = null
        reactionJob?.cancel(); reactionJob = null
        sounds.stopThinkingLoop()
        if (activeSpeechId != null) {
            activeSpeechId = null
            try { speech.stop() } catch (_: Throwable) { }
        }
        if (stopRecognition) cancelListeningInternal()
        runCatching { NativeEngine.nativeCancelText() }
        runCatching { NativeEngine.nativeCancelVision() }
        _state.update { s ->
            val wasActive = s.mode == VisageMode.THINKING || s.mode == VisageMode.VISION ||
                s.mode == VisageMode.EUREKA || s.mode == VisageMode.SPEAKING
            s.copy(
                messages = if (s.messages.any { it.isStreaming }) s.messages.filterNot { it.isStreaming } else s.messages,
                mode = if (wasActive) VisageMode.IDLE else s.mode,
                reaction = null,
                expression = if (wasActive || s.reaction != null) baseExpression(if (wasActive) VisageMode.IDLE else s.mode) else s.expression,
                visionLoading = false
            )
        }
    }

    private fun cancelListeningInternal() {
        listenSession++
        listenFallbackJob?.cancel(); listenFallbackJob = null
        val v = voice
        voice = null
        listening = false
        try { v?.cancel() } catch (_: Throwable) { }
        try { v?.destroy() } catch (_: Throwable) { }
        _state.update { it.copy(isAutoListening = false, partialTranscript = "") }
    }

    private fun route(text: String, fromVoice: Boolean) {
        val trimmed = text.trim()

        val openName = CommandParser.parseOpenCommand(trimmed)
        if (openName != null) {
            handleOpenApp(openName, fromVoice)
            return
        }

        if (CommandParser.isSleepCommand(trimmed) && !CommandParser.isWeatherQuery(trimmed)) {
            handleSleep()
            return
        }

        if (CommandParser.isTimeQuery(trimmed)) {
            respondInstant(buildTimeReply(trimmed), fromVoice, FaceExpression.HAPPY, FaceExpression.HAPPY)
            return
        }

        if (CommandParser.isWeatherQuery(trimmed)) {
            handleWeatherQuery(trimmed, fromVoice)
            return
        }

        if (CommandParser.isJokeRequest(trimmed)) {
            respondInstant(nextJoke(), fromVoice, FaceExpression.HAPPY, FaceExpression.HAPPY)
            return
        }

        if (CommandParser.isWhoAreYou(trimmed)) {
            respondInstant(
                "I'm Visage, your on-device AI companion. I can chat, describe photos, give you the forecast, and open apps for you. Everything runs privately on your phone.",
                fromVoice, FaceExpression.HAPPY, FaceExpression.HAPPY
            )
            return
        }

        if (CommandParser.isHowAreYou(trimmed)) {
            respondInstant(
                "I'm feeling bright-eyed and busier than a bee in a calculator! How are you doing?",
                fromVoice, FaceExpression.HAPPY, FaceExpression.HAPPY
            )
            return
        }

        if (CommandParser.isGreeting(trimmed)) {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            respondInstant(
                "${CommandParser.timeGreeting(hour)}! I'm Visage. What shall we do together?",
                fromVoice, FaceExpression.HAPPY, FaceExpression.HAPPY
            )
            return
        }

        if (CommandParser.isThanks(trimmed)) {
            respondInstant("Anytime! That's what friends are for.", fromVoice, FaceExpression.HAPPY, FaceExpression.HAPPY)
            return
        }

        if (CommandParser.isLaugh(trimmed)) {
            respondInstant("Hehe, I'm glad you liked it!", fromVoice, FaceExpression.HAPPY, FaceExpression.HAPPY)
            return
        }

        runLlmReply(trimmed, fromVoice)
    }

    private fun respondInstant(
        reply: String,
        fromVoice: Boolean,
        expression: FaceExpression = FaceExpression.HAPPY,
        reaction: FaceExpression? = null
    ) {
        replyJob?.cancel()
        if (reaction != null) triggerReaction(reaction, 2100)
        replyJob = viewModelScope.launch {
            deliverReply(reply, fromVoice, expression, eureka = false)
        }
    }

    private fun appendAssistantMessage(text: String): ChatMessage {
        val result = InappropriateLanguageFilter.censor(text)
        if (result.detected) triggerLanguageWarning()
        val msg = ChatMessage(nextId++, Sender.VISAGE, result.text)
        _state.update {
            it.copy(messages = (it.messages + msg).takeLast(40), caption = result.text, captionVisible = true)
        }
        saveMessages()
        return msg
    }

    /**
     * Single funnel for every reply: append it to the chat, optionally play the "eureka"
     * after-thinking celebration, then speak it (or settle back to idle when TTS is off).
     */
    private suspend fun deliverReply(
        reply: String,
        fromVoice: Boolean,
        expression: FaceExpression = FaceExpression.HAPPY,
        eureka: Boolean = false
    ) {
        val result = InappropriateLanguageFilter.censor(reply)
        val safeReply = result.text
        sounds.stopThinkingLoop()
        if (result.detected) triggerLanguageWarning()
        appendAssistantMessage(safeReply)
        if (eureka && !result.detected) {
            _state.update {
                it.copy(
                    mode = VisageMode.EUREKA,
                    expression = it.reaction ?: FaceExpression.EUREKA,
                    caption = safeReply,
                    captionVisible = true
                )
            }
            fireFaceEvent(FaceEventType.EUREKA)
            playSound(RobotSounds.Sound.EUREKA)
            delay(900)
        } else {
            _state.update { it.copy(expression = it.reaction ?: expression, caption = safeReply, captionVisible = true) }
            delay(if (result.detected) LANGUAGE_WARNING_DURATION_MS else 140L)
        }
        val ttsOn = _state.value.settings.ttsEnabled && _state.value.ttsAvailable
        if (ttsOn) {
            startSpeaking(safeReply, fromVoice)
        } else {
            _state.update {
                it.copy(
                    mode = VisageMode.IDLE,
                    expression = it.reaction ?: expression,
                    caption = safeReply,
                    captionVisible = true
                )
            }
            finishReply(fromVoice, spoken = false)
        }
    }

    private fun enterThinking(caption: String = "Thinking locally…") {
        _state.update {
            it.copy(
                mode = VisageMode.THINKING,
                expression = it.reaction ?: FaceExpression.THINKING,
                caption = caption,
                captionVisible = true
            )
        }
        if (_state.value.settings.sfxEnabled) {
            try { sounds.startThinkingLoop() } catch (_: Throwable) { }
        }
    }

    private fun handleSleep() {
        conversationEnded = true
        autoListenJob?.cancel(); autoListenJob = null
        appendAssistantMessage("Okay, I'll be quiet. Tap the mic whenever you want to talk again.")
        _state.update {
            it.copy(
                mode = VisageMode.IDLE,
                expression = FaceExpression.IDLE,
                caption = "Okay, going quiet. Tap the mic when you need me.",
                captionVisible = true
            )
        }
        triggerReaction(FaceExpression.HAPPY, 1700)
        scheduleCaptionHide(4400)
    }

    private fun buildTimeReply(text: String): String {
        val now = Calendar.getInstance()
        val time = SimpleDateFormat("h:mm a", Locale.US).format(now.time)
        val date = SimpleDateFormat("EEEE, MMMM d", Locale.US).format(now.time)
        val t = text.lowercase(Locale.ROOT)
        val asksTime = t.contains("time")
        val asksDate = t.contains("date") || t.contains("day")
        return if (asksTime || asksDate) "It's $time on $date." else "It's $time on $date."
    }

    private fun nextJoke(): String {
        val jokes = listOf(
            "Why did the smartphone go to therapy? It had too many unresolved tabs.",
            "I told my computer I needed a break, and it said: no problem, I'll go to sleep.",
            "Why don't robots ever panic? We have nerves of steel and a backup battery.",
            "What do you call a fake noodle? An impasta.",
            "Why did the scarecrow win an award? Because he was outstanding in his field.",
            "What do you call a bear with no teeth? A gummy bear.",
            "Why did the math book look sad? It had too many problems.",
            "What do you call a sleeping dinosaur? A dino-snore.",
            "Why did the cookie go to the doctor? It was feeling crummy.",
            "What do you call a fish wearing a bow tie? Sofishticated.",
            "Why did the coffee file a police report? It got mugged.",
            "What do you call a tiny mother? A minimum."
        )
        val joke = jokes[jokeCursor % jokes.size]
        jokeCursor = (jokeCursor + 1) % jokes.size
        return "Here's one for you: $joke"
    }

    private fun handleOpenApp(appName: String, fromVoice: Boolean) {
        replyJob?.cancel()
        replyJob = viewModelScope.launch {
            enterThinking("Looking for $appName…")
            val installed = try {
                withContext(Dispatchers.Default) { launcher.installedApps() }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                emptyList()
            }
            val match = AppMatcher.match(appName, installed)
            sounds.stopThinkingLoop()
            if (match == null) {
                deliverReply(
                    "I looked for \"$appName\", but I couldn't find an app with that name. Try \"open YouTube\", \"open Camera\", or \"open Settings\".",
                    fromVoice, FaceExpression.HAPPY
                )
                return@launch
            }
            val opened = try { launcher.open(match) } catch (_: Throwable) { false }
            if (opened) {
                triggerReaction(FaceExpression.LAUNCHING, 2000)
                fireFaceEvent(FaceEventType.LAUNCH)
                playSound(RobotSounds.Sound.LAUNCH)
                deliverReply("Opening ${match.label} for you!", fromVoice, FaceExpression.HAPPY)
            } else {
                deliverReply(
                    "I found ${match.label}, but it wouldn't open. Want to try again?",
                    fromVoice, FaceExpression.HAPPY
                )
            }
        }
    }

    private fun handleWeatherQuery(text: String, fromVoice: Boolean) {
        replyJob?.cancel()
        val city = CommandParser.extractCityFromText(text)
        replyJob = viewModelScope.launch {
            enterThinking(if (city != null) "Checking the sky in $city…" else "Checking the sky…")
            val settings = _state.value.settings
            val data: WeatherData?
            val error: String?
            if (city != null) {
                val res = try {
                    weatherRepo.fetchForCity(city, settings.useFahrenheit)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    WeatherRepository.WeatherResult(null, "I couldn't reach the forecast service. Check your connection and try again.")
                }
                data = res.data
                error = res.error
                if (data != null) {
                    _state.update { it.copy(weather = data, weatherLoading = false, weatherError = null) }
                }
            } else {
                val current = _state.value.weather
                val fresh = current != null &&
                    System.currentTimeMillis() - current.updatedAt < 10 * 60 * 1000L &&
                    !current.isCached && _state.value.weatherError == null
                if (fresh) {
                    data = current
                    error = null
                } else {
                    val res = try {
                        weatherRepo.getWeather(settings, forceLocationRefresh = false)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        WeatherRepository.WeatherResult(null, "I couldn't reach the forecast service. Check your connection and try again.")
                    }
                    data = res.data
                    error = res.error
                    if (data != null) {
                        _state.update { it.copy(weather = data, weatherLoading = false, weatherError = null) }
                    } else {
                        _state.update { it.copy(weatherLoading = false, weatherError = error) }
                    }
                }
            }
            sounds.stopThinkingLoop()
            if (data != null) {
                val reply = WeatherRepository.buildWeatherReply(data, text)
                triggerReaction(FaceExpression.WEATHER, 2400)
                fireFaceEvent(FaceEventType.WEATHER)
                playSound(RobotSounds.Sound.WEATHER)
                deliverReply(reply, fromVoice, FaceExpression.HAPPY)
            } else {
                deliverReply(
                    error ?: "I couldn't get the forecast right now. Check your connection and try again.",
                    fromVoice, FaceExpression.HAPPY
                )
            }
        }
    }

    // ---------------------------------------------------------------------------------
    // Local LLM chat
    // ---------------------------------------------------------------------------------

    private fun runLlmReply(text: String, fromVoice: Boolean) {
        replyJob?.cancel()
        val jobGen = ++generation
        replyJob = viewModelScope.launch {
            enterThinking("Thinking locally…")
            val reply = generateWithRetry(text, jobGen)
            if (jobGen != generation || !isActive) return@launch
            if (reply == null) {
                deliverReply(
                    "Hmm, my thoughts got tangled for a second there. Could you say that another way?",
                    fromVoice, FaceExpression.HAPPY, eureka = false
                )
                return@launch
            }
            deliverReply(reply, fromVoice, FaceExpression.HAPPY, eureka = true)
        }
    }

    private suspend fun generateWithRetry(prompt: String, jobGen: Int): String? {
        for (attempt in 1..2) {
            if (jobGen != generation) return null
            val raw: String? = try {
                generateTextOnce(prompt, maxTokens = 190, jobGen = jobGen)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
            if (jobGen != generation) return null
            val clean = raw?.let { CommandParser.sanitizeReply(it) }.orEmpty()
            if (clean.length >= 2) return clean
            delay(140)
        }
        return null
    }

    private suspend fun generateTextOnce(prompt: String, maxTokens: Int, jobGen: Int): String? =
        withContext(Dispatchers.Default) {
            textMutex.withLock {
                if (jobGen != generation) return@withLock null
                if (!engine.isTextLoaded) {
                    val loadErr = engine.loadText()
                    if (loadErr != null) return@withLock null
                }
                var err = NativeEngine.nativeStartUser(prompt, maxTokens)
                if (err.isNotEmpty()) {
                    // One automatic reset + retry keeps the chat alive after context overflow.
                    val resetErr = engine.resetChat()
                    if (resetErr.isEmpty()) {
                        err = NativeEngine.nativeStartUser(prompt, maxTokens)
                    }
                    if (resetErr.isNotEmpty() || err.isNotEmpty()) return@withLock null
                }
                val sb = StringBuilder()
                var guard = 0
                while (guard++ < 700) {
                    if (jobGen != generation) {
                        NativeEngine.nativeCancelText()
                        return@withLock null
                    }
                    val piece = NativeEngine.nativeNextToken() ?: break
                    sb.append(piece)
                    if (sb.length > 1800) {
                        NativeEngine.nativeCancelText()
                        break
                    }
                }
                sb.toString()
            }
        }

    // ---------------------------------------------------------------------------------
    // Vision
    // ---------------------------------------------------------------------------------

    fun onImagePicked(uri: Uri?) {
        if (uri == null) return
        if (!booted || !_state.value.engineReady) {
            showBanner("I'm still waking up — one moment.")
            return
        }
        viewModelScope.launch {
            val prepared = withContext(Dispatchers.IO) {
                try { ImageUtils.prepareFromUri(app, uri) } catch (_: Throwable) { null }
            }
            if (prepared == null) {
                showBanner("I couldn't read that image. Try another photo.")
            } else {
                submitImage(prepared)
            }
        }
    }

    fun newCameraFile(): File {
        val dir = File(app.cacheDir, "camera").apply { mkdirs() }
        try {
            val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
            dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        } catch (_: Throwable) { }
        return File(dir, "capture_${System.currentTimeMillis()}.jpg")
    }

    fun onCameraResult(file: File?, success: Boolean) {
        if (!success || file == null || !file.exists() || file.length() == 0L) {
            file?.delete()
            showBanner("The camera closed without a photo. Try again or pick one from your gallery.")
            return
        }
        if (!booted || !_state.value.engineReady) {
            file.delete()
            showBanner("I'm still waking up — one moment.")
            return
        }
        viewModelScope.launch {
            val prepared = withContext(Dispatchers.IO) {
                try { ImageUtils.prepareFromFile(app, file) } catch (_: Throwable) { null } finally { file.delete() }
            }
            if (prepared == null) {
                showBanner("I couldn't read that photo. Try another one.")
            } else {
                submitImage(prepared)
            }
        }
    }

    fun onImageError(message: String) {
        showBanner(message.ifBlank { "I couldn't open that image picker." })
    }

    private fun submitImage(prepared: ImageUtils.PreparedImage) {
        if (!booted || !_state.value.engineReady) {
            showBanner("I'm still waking up — one moment.")
            return
        }
        if (prepared.rgb.isEmpty() || prepared.width <= 0 || prepared.height <= 0) {
            showBanner("I couldn't read that image. Try another one.")
            return
        }
        val inputText = _state.value.inputText.trim().ifEmpty { "What do you see in this picture?" }
        val promptResult = InappropriateLanguageFilter.censor(inputText)
        val text = promptResult.text
        conversationEnded = false
        lastWasVoice = false
        lastUserText = text
        interruptCurrent()
        if (promptResult.detected) triggerLanguageWarning()
        val userMsg = ChatMessage(nextId++, Sender.USER, text, imagePath = prepared.thumbPath)
        _state.update {
            it.copy(
                messages = (it.messages + userMsg).takeLast(40),
                inputText = "",
                caption = "…",
                captionVisible = true,
                lastUserWasVoice = false
            )
        }
        saveMessages()
        runVision(prepared, text)
    }

    private fun runVision(prepared: ImageUtils.PreparedImage, prompt: String) {
        replyJob?.cancel()
        val jobGen = ++generation
        replyJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    mode = VisageMode.VISION,
                    expression = it.reaction ?: FaceExpression.VISION,
                    caption = if (visionLoadedOnce) "Looking closely…" else "Waking up my eyes… the first look takes a few extra seconds.",
                    captionVisible = true,
                    visionLoading = true
                )
            }
            fireFaceEvent(FaceEventType.VISION)
            playSound(RobotSounds.Sound.VISION)

            val outcome = withContext(Dispatchers.Default) {
                visionMutex.withLock {
                    if (jobGen != generation) return@withLock VisionOutcome(null, "cancelled")
                    var textSwapped = false
                    var loadErr = engine.ensureVisionLoaded()
                    if (loadErr != null) {
                        // Low-memory path: free the text model, then try the eyes again.
                        textMutex.withLock { engine.unloadText() }
                        textSwapped = true
                        loadErr = engine.ensureVisionLoaded()
                    }
                    if (loadErr != null) {
                        if (textSwapped) {
                            engine.unloadVision()
                            textMutex.withLock { engine.loadText() }
                        }
                        return@withLock VisionOutcome(null, "I couldn't wake up my vision model on this phone. $loadErr")
                    }
                    if (jobGen != generation) {
                        if (textSwapped) {
                            engine.unloadVision()
                            visionLoadedOnce = false
                            textMutex.withLock { engine.loadText() }
                        }
                        return@withLock VisionOutcome(null, "cancelled")
                    }
                    visionLoadedOnce = true
                    var startErr = NativeEngine.nativeStartVision(
                        prepared.rgb, prepared.width, prepared.height, LocalEngine.VISION_PROMPT, 90
                    )
                    if (startErr.isNotEmpty()) {
                        // Retry once with a fresh vision context before giving up.
                        engine.unloadVision()
                        visionLoadedOnce = false
                        val reloadErr = engine.ensureVisionLoaded()
                        if (reloadErr == null) {
                            visionLoadedOnce = true
                            startErr = NativeEngine.nativeStartVision(
                                prepared.rgb, prepared.width, prepared.height, LocalEngine.VISION_PROMPT, 90
                            )
                        } else {
                            startErr = reloadErr
                        }
                    }
                    var text: String? = null
                    var error: String? = if (startErr.isNotEmpty()) "I couldn't look at that image right now." else null
                    if (startErr.isEmpty()) {
                        val sb = StringBuilder()
                        var guard = 0
                        while (guard++ < 450) {
                            if (jobGen != generation) {
                                NativeEngine.nativeCancelVision()
                                error = "cancelled"
                                text = null
                                break
                            }
                            val piece = NativeEngine.nativeNextVisionToken() ?: break
                            sb.append(piece)
                            if (sb.length > 1000) {
                                NativeEngine.nativeCancelVision()
                                break
                            }
                        }
                        if (error != "cancelled") text = sb.toString()
                    }
                    var reloadError: String? = null
                    if (textSwapped) {
                        // Free the eyes before reloading the brain so both never compete for RAM.
                        engine.unloadVision()
                        visionLoadedOnce = false
                        val reloaded = textMutex.withLock {
                            var r = engine.loadText()
                            if (r != null) r = engine.loadText()
                            r
                        }
                        reloadError = reloaded
                    }
                    VisionOutcome(text, error, reloadError)
                }
            }

            if (jobGen != generation || !isActive) return@launch
            _state.update { it.copy(visionLoading = false) }
            if (outcome.reloadError != null) {
                showBanner("My text brain needs a moment to reload. Send a message to try again.")
            }
            if (outcome.error == "cancelled") return@launch
            val clean = outcome.text?.let { CommandParser.sanitizeReply(it) }.orEmpty()
            if (clean.length >= 2) {
                deliverReply(clean, fromVoice = false, expression = FaceExpression.HAPPY, eureka = true)
            } else {
                val fallback = if (outcome.error != null && outcome.error != "cancelled") {
                    "I had trouble seeing that picture. ${outcome.error}"
                } else {
                    "I looked, but I couldn't put what I saw into words. Try a clearer or closer photo?"
                }
                deliverReply(fallback, fromVoice = false, expression = FaceExpression.HAPPY, eureka = false)
            }
        }
    }

    // ---------------------------------------------------------------------------------
    // Speech output and hands-free listening
    // ---------------------------------------------------------------------------------

    private fun startSpeaking(reply: String, fromVoice: Boolean) {
        val spoken = CommandParser.forSpeech(reply)
        if (spoken.isBlank()) {
            finishReply(fromVoice, spoken = false)
            return
        }
        val id = "visage-${++ttsCounter}"
        activeSpeechId = id
        _state.update {
            it.copy(
                mode = VisageMode.SPEAKING,
                expression = it.reaction ?: FaceExpression.SPEAKING,
                caption = reply,
                captionVisible = true
            )
        }
        fireFaceEvent(FaceEventType.SPEAKING_START)
        speech.speak(
            text = spoken,
            utteranceId = id,
            onStart = { },
            onDone = { onSpeechEnded(id, true) },
            onError = { onSpeechEnded(id, false) }
        )
    }

    private fun onSpeechEnded(id: String, ok: Boolean) {
        if (id != activeSpeechId) return
        activeSpeechId = null
        if (!ok) {
            val msg = if (!speech.available) {
                "Voice output isn't available on this phone, so I'll reply in text."
            } else {
                "I couldn't speak that one aloud, but here it is in text."
            }
            showBanner(msg)
            _state.update { it.copy(ttsAvailable = speech.available) }
        }
        finishReply(lastWasVoice, spoken = ok)
    }

    private fun finishReply(fromVoice: Boolean, spoken: Boolean) {
        if (shuttingDown) return
        _state.update { s ->
            val newMode = when (s.mode) {
                VisageMode.SPEAKING, VisageMode.THINKING, VisageMode.VISION, VisageMode.EUREKA -> VisageMode.IDLE
                else -> s.mode
            }
            s.copy(
                mode = newMode,
                expression = s.reaction ?: baseExpression(newMode),
                captionVisible = true
            )
        }
        scheduleCaptionHide(7000)
        val shouldListen = spoken && fromVoice && _state.value.settings.handsFree &&
            !conversationEnded && _state.value.overlay == Overlay.NONE && _state.value.engineReady
        if (shouldListen) scheduleAutoListen()
    }

    private fun scheduleAutoListen() {
        autoListenJob?.cancel()
        autoListenJob = viewModelScope.launch {
            delay(450)
            if (shuttingDown || conversationEnded) return@launch
            if (!_state.value.settings.handsFree || _state.value.overlay != Overlay.NONE) return@launch
            if (_state.value.mode != VisageMode.IDLE || listening) return@launch
            autoListenJob = null
            beginListening(auto = true)
        }
    }

    fun onMicPressed() {
        if (!booted || !_state.value.engineReady) {
            showBanner("I'm still waking up — one moment.")
            return
        }
        if (listening) {
            stopListeningManually()
            return
        }
        if (!isSpeechAvailable()) {
            _state.update { it.copy(speechAvailable = false) }
            showBanner("Voice input isn't available on this phone. Install a speech recognition service or type to chat.")
            return
        }
        _state.update { it.copy(speechAvailable = true) }
        if (!hasMicPermission()) {
            permissionRequester?.invoke() ?: showBanner("Microphone permission is needed to talk to me.")
            return
        }
        beginListening(auto = false)
    }

    fun onMicPermissionResult(granted: Boolean) {
        if (granted) {
            onMicPressed()
        } else {
            showBanner("Microphone permission is needed to talk to me. You can still type below.")
        }
    }

    private fun stopListeningManually() {
        if (!listening) return
        try { voice?.stopListening() } catch (_: Throwable) { }
        _state.update { it.copy(caption = "One moment…", captionVisible = true) }
        listenFallbackJob?.cancel()
        listenFallbackJob = viewModelScope.launch {
            delay(1800)
            if (listening) {
                cancelListeningInternal()
                playSound(RobotSounds.Sound.LISTEN_STOP, 0.7f)
                _state.update {
                    it.copy(
                        mode = VisageMode.IDLE,
                        expression = it.reaction ?: FaceExpression.IDLE,
                        caption = "I didn't catch that. Tap the mic and try again.",
                        captionVisible = true,
                        isAutoListening = false
                    )
                }
                scheduleCaptionHide(3500)
            }
        }
    }

    private fun beginListening(auto: Boolean) {
        if (listening) return
        autoListenJob?.cancel(); autoListenJob = null
        if (!isSpeechAvailable()) {
            _state.update { it.copy(speechAvailable = false) }
            showBanner("Voice input isn't available on this phone. You can type to chat instead.")
            return
        }
        if (!hasMicPermission()) {
            permissionRequester?.invoke() ?: showBanner("Microphone permission is needed to talk to me.")
            return
        }
        interruptCurrent(stopRecognition = true)
        listenFallbackJob?.cancel(); listenFallbackJob = null
        val session = ++listenSession
        listening = true
        _state.update {
            it.copy(
                mode = VisageMode.LISTENING,
                expression = it.reaction ?: FaceExpression.LISTENING,
                partialTranscript = "",
                caption = "I'm listening…",
                captionVisible = true,
                isAutoListening = auto,
                overlay = if (it.overlay == Overlay.SETTINGS) Overlay.NONE else it.overlay
            )
        }
        fireFaceEvent(FaceEventType.LISTENING_START)
        playSound(RobotSounds.Sound.LISTEN_START)

        val recognizer = VoiceRecognizer(
            context = app,
            onPartial = { text ->
                if (session == listenSession && listening) {
                    val safePartial = InappropriateLanguageFilter.censor(text).text
                    _state.update {
                        it.copy(
                            partialTranscript = safePartial,
                            caption = safePartial.ifBlank { "I'm listening…" },
                            captionVisible = true
                        )
                    }
                }
            },
            onResult = { text ->
                if (session == listenSession && listening) {
                    listening = false
                    listenFallbackJob?.cancel(); listenFallbackJob = null
                    playSound(RobotSounds.Sound.LISTEN_STOP)
                    _state.update {
                        it.copy(
                            mode = VisageMode.IDLE,
                            expression = it.reaction ?: FaceExpression.IDLE,
                            partialTranscript = "",
                            isAutoListening = false
                        )
                    }
                    submitUserText(text, fromVoice = true)
                }
            },
            onError = { code, message ->
                if (session == listenSession && listening) {
                    listening = false
                    listenFallbackJob?.cancel(); listenFallbackJob = null
                    handleListenError(code, message, auto)
                }
            },
            onReady = { },
            onEnd = { }
        )
        voice = recognizer
        try {
            recognizer.start()
        } catch (_: Throwable) {
            if (session == listenSession && listening) {
                listening = false
                handleListenError(SpeechRecognizer.ERROR_CLIENT, "I couldn't start listening. Try again in a moment.", auto)
            }
        }
    }

    private fun handleListenError(code: Int, message: String, auto: Boolean) {
        playSound(RobotSounds.Sound.LISTEN_STOP, 0.7f)
        _state.update {
            it.copy(
                mode = VisageMode.IDLE,
                expression = it.reaction ?: FaceExpression.IDLE,
                partialTranscript = "",
                isAutoListening = false,
                caption = message,
                captionVisible = true
            )
        }
        if (code != SpeechRecognizer.ERROR_NO_MATCH && code != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
            showBanner(message)
        }
        scheduleCaptionHide(4600)
    }

    // ---------------------------------------------------------------------------------
    // Touch reactions: tap = smack, cheek hold = pet, cheek swipe = bashful, head swipe = tickled
    // ---------------------------------------------------------------------------------

    fun onPhoneShaken() {
        if (!booted || _state.value.overlay != Overlay.NONE) return
        triggerReaction(FaceExpression.DIZZY, 2100)
        fireFaceEvent(FaceEventType.DIZZY_SHAKE)
        showCaption("Whoa—I'm dizzy!", 2300)
    }

    fun onFaceTapped(nx: Float, ny: Float) {
        if (!booted || _state.value.overlay != Overlay.NONE) return
        interruptCurrent()
        fireFaceEvent(FaceEventType.HIT, nx, ny)
        triggerReaction(FaceExpression.HIT, 1800)
        playSound(RobotSounds.Sound.HIT)
        showCaption(
            listOf(
                "Oof! Easy there — these pixels are sensitive.",
                "Hey! What was that for?",
                "Ow! My circuits are ringing.",
                "Boop! Okay, I felt that one."
            ).random(),
            3600
        )
    }

    fun onFacePetted(nx: Float, ny: Float) {
        if (!booted || _state.value.overlay != Overlay.NONE) return
        interruptCurrent()
        fireFaceEvent(FaceEventType.CHEEK, nx, ny)
        triggerReaction(FaceExpression.HAPPY, 2800)
        playSound(RobotSounds.Sound.EMBARRASSED)
        showCaption(
            listOf(
                "Aww, cheek pets feel so nice. Keep going!",
                "Mmm, gentle scritches! You're the best.",
                "Happy petting sensors engaged! More, please!"
            ).random(),
            4400
        )
    }

    fun onCheekSwipe(nx: Float, ny: Float) {
        if (!booted || _state.value.overlay != Overlay.NONE) return
        interruptCurrent()
        fireFaceEvent(FaceEventType.CHEEK, nx, ny)
        triggerReaction(FaceExpression.EMBARRASSED, 2900)
        playSound(RobotSounds.Sound.EMBARRASSED)
        showCaption(
            listOf(
                "Oh! A cheek pat… I'm blushing. I kind of loved that.",
                "Eep! You touched my cheek… my circuits are warm now.",
                "Teehee… a little cheek scratch? I'm not blushing, you are!"
            ).random(),
            4400
        )
    }

    fun onHeadSwipe(nx: Float, ny: Float) {
        if (!booted || _state.value.overlay != Overlay.NONE) return
        interruptCurrent()
        fireFaceEvent(FaceEventType.HEAD, nx, ny)
        triggerReaction(FaceExpression.TICKLED, 2900)
        playSound(RobotSounds.Sound.TICKLE)
        showCaption(
            listOf(
                "Hahaha! That tickles! Do it again!",
                "Hee hee hee! Stop, stop — okay, maybe once more!",
                "Tickle sensors at maximum! Hahaha!"
            ).random(),
            4400
        )
    }

    // ---------------------------------------------------------------------------------
    // Memory management
    // ---------------------------------------------------------------------------------

    fun clearChat() {
        if (!booted) return
        interruptCurrent()
        replyJob = viewModelScope.launch {
            withContext(Dispatchers.Default) {
                textMutex.withLock { runCatching { engine.resetChat() } }
            }
            _state.update { it.copy(messages = emptyList(), caption = "All clear! Fresh start.", captionVisible = true) }
            saveMessages()
            appendAssistantMessage("All clear! I've forgotten our chat history. What shall we talk about next?")
            triggerReaction(FaceExpression.HAPPY, 1800)
            scheduleCaptionHide(4200)
        }
    }

    override fun onCleared() {
        shuttingDown = true
        generation++
        bootJob?.cancel()
        replyJob?.cancel()
        weatherJob?.cancel()
        ttsModelJob?.cancel()
        languageWarningJob?.cancel()
        autoListenJob?.cancel()
        reactionJob?.cancel()
        captionJob?.cancel()
        bannerJob?.cancel()
        cancelListeningInternal()
        runCatching { NativeEngine.nativeCancelText() }
        runCatching { NativeEngine.nativeCancelVision() }
        try { speech.shutdown() } catch (_: Throwable) { }
        try { sounds.release() } catch (_: Throwable) { }
        super.onCleared()
    }

    companion object {
        private const val KEY_CHAT = "chat_history_v1"
        private const val LANGUAGE_WARNING_DURATION_MS = 1600L
    }
}

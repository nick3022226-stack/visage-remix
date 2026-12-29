package com.nixpix.visage.model

import java.util.Locale

enum class BootPhase { COPYING, LOADING, READY, ERROR }

enum class VisageMode { BOOTING, IDLE, LISTENING, THINKING, VISION, EUREKA, SPEAKING, SLEEPING }

enum class FaceColor { BLUE, MINT, PURPLE, PINK, GOLD }

enum class FaceExpression {
    IDLE, LISTENING, THINKING, EUREKA, SPEAKING, HAPPY,
    EMBARRASSED, TICKLED, HIT, LAUNCHING, VISION, WEATHER, DIZZY, SLEEPING
}

enum class Overlay { NONE, CHAT, FORECAST, SETTINGS, SCHEDULE }

enum class Sender { USER, VISAGE }

enum class FaceEventType { HIT, CHEEK, HEAD, HEAD_PET, FEED, DIZZY_SHAKE, EUREKA, LAUNCH, VISION, CAMERA_HANDOFF, LISTENING_START, SPEAKING_START, WEATHER, ERROR, BOOT, CENSOR_WARNING, SLEEP_START, SLEEP_WAKE }

data class FaceEvent(
    val id: Long,
    val type: FaceEventType,
    val x: Float = 0f, // normalized to face center, -1..1
    val y: Float = 0f
)

data class ChatMessage(
    val id: Long,
    val sender: Sender,
    val text: String,
    val imagePath: String? = null,
    val isStreaming: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

data class VisageSettings(
    val ttsEnabled: Boolean = true,
    val sfxEnabled: Boolean = true,
    val handsFree: Boolean = true,
    val wakeWordEnabled: Boolean = true,
    val userName: String = "Nick",
    val droidVoice: Boolean = false,
    val useQwenTts: Boolean = false,
    val voiceSamplePath: String? = null,
    val voiceSampleTranscript: String = "",
    val voiceSampleIsDefault: Boolean = false,
    val useFahrenheit: Boolean = false,
    val cityOverride: String? = null,
    val faceColor: FaceColor = FaceColor.BLUE,
    val scheduleRemindersEnabled: Boolean = true,
    val scheduleReminderLeadMinutes: Int = 10,
    val morningAnnouncementEnabled: Boolean = false,
    val morningAnnouncementHour: Int = 8,
    val morningAnnouncementMinute: Int = 0,
    val bedtimeSleepEnabled: Boolean = false,
    val bedtimeSleepHour: Int = 22,
    val bedtimeSleepMinute: Int = 0
)

enum class WeatherKind { CLEAR, PARTLY, CLOUDY, FOG, DRIZZLE, RAIN, SNOW, STORM }

data class HourlyPoint(
    val time: String,          // "17:00" local
    val temperature: Int,
    val weatherCode: Int,
    val precipProbability: Int,
    val isNow: Boolean = false
)

data class DailyPoint(
    val dayLabel: String,      // "Today", "Tomorrow", "Fri"
    val dateLabel: String,     // "Dec 25"
    val weatherCode: Int,
    val high: Int,
    val low: Int,
    val precipProbability: Int
)

data class WeatherData(
    val location: String,
    val region: String? = null,
    val temperature: Int,
    val feelsLike: Int,
    val humidity: Int,
    val windSpeed: Int,
    val isDay: Boolean,
    val weatherCode: Int,
    val high: Int,
    val low: Int,
    val precipProbability: Int,
    val sunrise: String? = null,
    val sunset: String? = null,
    val hourly: List<HourlyPoint> = emptyList(),
    val daily: List<DailyPoint> = emptyList(),
    val unitSymbol: String = "°C",
    val updatedAt: Long = System.currentTimeMillis(),
    val isCached: Boolean = false
) {
    val condition: String get() = weatherCondition(weatherCode)
    val kind: WeatherKind get() = weatherKind(weatherCode)
}

data class UiState(
    val bootPhase: BootPhase = BootPhase.COPYING,
    val bootProgress: Float = 0f,
    val bootMessage: String = "Unpacking my local brain…",
    val bootError: String? = null,

    val mode: VisageMode = VisageMode.BOOTING,
    val reaction: FaceExpression? = null,
    val expression: FaceExpression = FaceExpression.IDLE,
    val faceEvent: FaceEvent? = null,

    val messages: List<ChatMessage> = emptyList(),
    val memories: List<String> = emptyList(),
    val overlay: Overlay = Overlay.NONE,
    val inputText: String = "",

    val partialTranscript: String = "",
    val cameraCaptureRequested: Boolean = false,
    val feedableFood: String? = null,
    val caption: String = "Tap the mic, ask me to look at something, and I'll open the vision camera after you speak.",
    val captionVisible: Boolean = true,
    val languageWarning: Boolean = false,

    val settings: VisageSettings = VisageSettings(),
    val weather: WeatherData? = null,
    val weatherLoading: Boolean = false,
    val weatherError: String? = null,
    val scheduleEvents: List<com.nixpix.visage.schedule.ScheduleEvent> = emptyList(),

    val engineReady: Boolean = false,
    val visionLoading: Boolean = false,
    val engineDiagnostic: String? = null,
    val ttsAvailable: Boolean = true,
    val ttsModelInstalled: Boolean = false,
    val ttsModelDownloading: Boolean = false,
    val ttsModelProgress: Float = 0f,
    val ttsModelStatus: String? = null,
    val voiceSampleStatus: String? = null,
    val speechAvailable: Boolean = true,
    val lastUserWasVoice: Boolean = false,
    val isAutoListening: Boolean = false,
    val isWakeWordListening: Boolean = false,
    val banner: String? = null
)

fun weatherKind(code: Int): WeatherKind = when (code) {
    0 -> WeatherKind.CLEAR
    1, 2 -> WeatherKind.PARTLY
    3 -> WeatherKind.CLOUDY
    45, 48 -> WeatherKind.FOG
    51, 53, 55, 56, 57 -> WeatherKind.DRIZZLE
    61, 63, 65, 66, 67, 80, 81, 82 -> WeatherKind.RAIN
    71, 73, 75, 77, 85, 86 -> WeatherKind.SNOW
    95, 96, 99 -> WeatherKind.STORM
    else -> WeatherKind.CLOUDY
}

fun weatherCondition(code: Int): String = when (code) {
    0 -> "Clear sky"
    1 -> "Mainly clear"
    2 -> "Partly cloudy"
    3 -> "Overcast"
    45 -> "Foggy"
    48 -> "Freezing fog"
    51, 53, 55 -> "Drizzle"
    56, 57 -> "Freezing drizzle"
    61 -> "Light rain"
    63 -> "Rain"
    65 -> "Heavy rain"
    66, 67 -> "Freezing rain"
    71, 73, 75 -> "Snow"
    77 -> "Snow grains"
    80 -> "Light showers"
    81 -> "Showers"
    82 -> "Heavy showers"
    85, 86 -> "Snow showers"
    95 -> "Thunderstorm"
    96, 99 -> "Thunderstorm with hail"
    else -> "Cloudy"
}

fun weatherGlyphName(kind: WeatherKind): String = when (kind) {
    WeatherKind.CLEAR -> "sun"
    WeatherKind.PARTLY -> "partly"
    WeatherKind.CLOUDY -> "cloud"
    WeatherKind.FOG -> "fog"
    WeatherKind.DRIZZLE, WeatherKind.RAIN -> "rain"
    WeatherKind.SNOW -> "snow"
    WeatherKind.STORM -> "storm"
}

fun formatTemp(value: Int, unit: String): String = "$value$unit"

fun hourLabel(time: String): String {
    // Accepts "2026-12-24T17:00" or "17:00"
    val t = time.substringAfter('T', time)
    val hour = t.substringBefore(':').toIntOrNull() ?: return t
    return when {
        hour == 0 -> "12 AM"
        hour < 12 -> "${hour} AM"
        hour == 12 -> "12 PM"
        else -> "${hour - 12} PM"
    }
}

fun dayLabelFromDate(date: String, index: Int): String {
    if (index == 0) return "Today"
    if (index == 1) return "Tomorrow"
    return try {
        val d = java.time.LocalDate.parse(date)
        d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH)
    } catch (_: Exception) { date }
}

fun dateLabelFromDate(date: String): String = try {
    val d = java.time.LocalDate.parse(date)
    d.format(java.time.format.DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH))
} catch (_: Exception) { date }

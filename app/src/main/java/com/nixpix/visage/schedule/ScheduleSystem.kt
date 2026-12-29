package com.nixpix.visage.schedule

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.nixpix.visage.R
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** A locally stored appointment. Times are absolute epoch milliseconds in the device's zone. */
data class ScheduleEvent(
    val id: String,
    val title: String,
    val startAtMillis: Long,
    val reminderMinutes: Int
)

enum class ScheduleSaveResult { SAVED, DUPLICATE, FAILED }

/** Synchronous commits make successful scheduling claims reflect durable private storage. */
class ScheduleStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun all(): List<ScheduleEvent> {
        val raw = prefs.getString(KEY_EVENTS, null) ?: return emptyList()
        return runCatching {
            val values = JSONArray(raw)
            (0 until values.length()).mapNotNull { i ->
                val o = values.optJSONObject(i) ?: return@mapNotNull null
                val title = o.optString("title").trim()
                val id = o.optString("id")
                val at = o.optLong("startAt", 0L)
                if (id.isBlank() || title.isBlank() || at <= 0L) return@mapNotNull null
                ScheduleEvent(id, title, at, o.optInt("reminderMinutes", 10).coerceIn(0, 1440))
            }.sortedBy { it.startAtMillis }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun add(title: String, startAtMillis: Long, reminderMinutes: Int): ScheduleSaveResult {
        val clean = title.trim().replace(Regex("\\s+"), " ").take(120)
        if (clean.isBlank() || startAtMillis <= System.currentTimeMillis()) return ScheduleSaveResult.FAILED
        val current = all()
        val duplicate = current.any {
            it.startAtMillis == startAtMillis && normalize(it.title) == normalize(clean)
        }
        if (duplicate) return ScheduleSaveResult.DUPLICATE
        val event = ScheduleEvent(UUID.randomUUID().toString(), clean, startAtMillis, reminderMinutes.coerceIn(0, 1440))
        val next = (current + event).sortedBy { it.startAtMillis }
        return if (write(next) && all().any { it.id == event.id }) ScheduleSaveResult.SAVED else ScheduleSaveResult.FAILED
    }

    @Synchronized
    fun delete(id: String): Boolean {
        val current = all()
        if (current.none { it.id == id }) return false
        val next = current.filterNot { it.id == id }
        return write(next) && all().none { it.id == id }
    }

    @Synchronized
    fun setReminder(id: String, minutes: Int): Boolean {
        val current = all()
        if (current.none { it.id == id }) return false
        val next = current.map { if (it.id == id) it.copy(reminderMinutes = minutes.coerceIn(0, 1440)) else it }
        return write(next) && all().any { it.id == id && it.reminderMinutes == minutes.coerceIn(0, 1440) }
    }

    private fun write(events: List<ScheduleEvent>): Boolean = try {
        val array = JSONArray()
        events.forEach { e ->
            array.put(JSONObject().apply {
                put("id", e.id)
                put("title", e.title)
                put("startAt", e.startAtMillis)
                put("reminderMinutes", e.reminderMinutes)
            })
        }
        prefs.edit().putString(KEY_EVENTS, array.toString()).commit()
    } catch (_: Throwable) { false }

    private fun normalize(value: String): String = value.lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N}]"), "")

    companion object {
        const val PREFS = "visage_schedule_store"
        const val SETTINGS_PREFS = "visage_schedule_settings"
        private const val KEY_EVENTS = "events_json"
    }
}

/** AlarmManager scheduling with stable event identities; falls back to inexact idle alarms. */
object ScheduleAlarms {
    const val ACTION_REMINDER = "com.nixpix.visage.schedule.EVENT_REMINDER"
    const val ACTION_MORNING = "com.nixpix.visage.schedule.MORNING_ANNOUNCEMENT"
    private const val CHANNEL_ID = "visage_schedule"
    private const val NOTIFICATION_ID_BASE = 73000
    private const val MORNING_REQUEST = 73100

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return alarm.canScheduleExactAlarms()
    }

    fun refreshAll(context: Context) {
        val app = context.applicationContext
        val alarm = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val store = ScheduleStore(app)
        store.all().forEach { event ->
            val pending = eventPendingIntent(app, event)
            alarm.cancel(pending)
            val settings = app.getSharedPreferences(ScheduleStore.SETTINGS_PREFS, Context.MODE_PRIVATE)
            val enabled = settings.getBoolean("schedule_reminders_enabled", true)
            if (!enabled || event.reminderMinutes <= 0) return@forEach
            val triggerAt = event.startAtMillis - event.reminderMinutes * 60_000L
            if (triggerAt <= System.currentTimeMillis()) return@forEach
            schedule(app, alarm, pending, triggerAt)
        }
        refreshMorning(app)
    }

    fun scheduleEvent(context: Context, event: ScheduleEvent) {
        val app = context.applicationContext
        val settings = app.getSharedPreferences(ScheduleStore.SETTINGS_PREFS, Context.MODE_PRIVATE)
        val alarm = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = eventPendingIntent(app, event)
        alarm.cancel(pending)
        if (!settings.getBoolean("schedule_reminders_enabled", true) || event.reminderMinutes <= 0) return
        val triggerAt = event.startAtMillis - event.reminderMinutes * 60_000L
        if (triggerAt > System.currentTimeMillis()) schedule(app, alarm, pending, triggerAt)
    }

    fun cancelEvent(context: Context, id: String) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ScheduleAlarmReceiver::class.java).apply {
            action = ACTION_REMINDER
            data = Uri.parse("visage://schedule/reminder/$id")
        }
        val pending = PendingIntent.getBroadcast(context, id.hashCode(), intent, pendingFlags())
        alarm.cancel(pending)
        pending.cancel()
    }

    fun refreshMorning(context: Context) {
        val app = context.applicationContext
        val alarm = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = morningPendingIntent(app)
        alarm.cancel(pending)
        val prefs = app.getSharedPreferences(ScheduleStore.SETTINGS_PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean("schedule_morning_enabled", false)) return
        val hour = prefs.getInt("schedule_morning_hour", 8).coerceIn(0, 23)
        val minute = prefs.getInt("schedule_morning_minute", 0).coerceIn(0, 59)
        val now = java.util.Calendar.getInstance()
        val target = (now.clone() as java.util.Calendar).apply {
            set(java.util.Calendar.HOUR_OF_DAY, hour)
            set(java.util.Calendar.MINUTE, minute)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
            if (timeInMillis <= now.timeInMillis) add(java.util.Calendar.DAY_OF_YEAR, 1)
        }
        schedule(app, alarm, pending, target.timeInMillis)
    }

    private fun eventPendingIntent(context: Context, event: ScheduleEvent): PendingIntent {
        val intent = Intent(context, ScheduleAlarmReceiver::class.java).apply {
            action = ACTION_REMINDER
            data = Uri.parse("visage://schedule/reminder/${event.id}")
            putExtra("event_id", event.id)
        }
        return PendingIntent.getBroadcast(context, event.id.hashCode(), intent, pendingFlags())
    }

    private fun morningPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, ScheduleAlarmReceiver::class.java).apply {
            action = ACTION_MORNING
            data = Uri.parse("visage://schedule/morning")
        }
        return PendingIntent.getBroadcast(context, MORNING_REQUEST, intent, pendingFlags())
    }

    private fun pendingFlags(): Int = PendingIntent.FLAG_UPDATE_CURRENT or
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0

    private fun schedule(context: Context, alarm: AlarmManager, pending: PendingIntent, atMillis: Long) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && canScheduleExact(context)) {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
            } else {
                alarm.set(AlarmManager.RTC_WAKEUP, atMillis, pending)
            }
        } catch (_: SecurityException) {
            runCatching { alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending) }
        } catch (_: Throwable) {
            runCatching { alarm.set(AlarmManager.RTC_WAKEUP, atMillis, pending) }
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Schedule reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Local event reminders and morning schedule summaries"
            })
        }
    }

    internal fun showNotification(context: Context, title: String, text: String, id: Int) {
        ensureChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher_remastered)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, notification) }
    }

    private fun formatTime(millis: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(millis))

    internal fun morningSummary(context: Context): String {
        val now = java.time.LocalDate.now()
        val events = ScheduleStore(context).all().filter {
            java.time.Instant.ofEpochMilli(it.startAtMillis).atZone(java.time.ZoneId.systemDefault()).toLocalDate() == now
        }
        if (events.isEmpty()) return "Good morning! You have no events scheduled for today."
        val details = events.take(8).joinToString(". ") { "${it.title} at ${formatTime(it.startAtMillis)}" }
        val extra = if (events.size > 8) ". And ${events.size - 8} more" else ""
        return "Good morning! Here's your schedule for today. You have ${events.size} ${if (events.size == 1) "event" else "events"}. $details$extra."
    }

    fun notifyPermissionMissing(context: Context): Boolean = Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED

    internal fun showEventReminder(context: Context, event: ScheduleEvent) {
        val whenText = formatTime(event.startAtMillis)
        val delta = event.startAtMillis - System.currentTimeMillis()
        val text = if (delta >= 50 * 60_000L) "${event.title} is coming up at $whenText." else "${event.title} starts at $whenText."
        showNotification(context, "Upcoming event", text, NOTIFICATION_ID_BASE + (event.id.hashCode().ushr(1) % 2000))
    }
}

class ScheduleAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ScheduleAlarms.ACTION_REMINDER -> {
                val id = intent.getStringExtra("event_id") ?: return
                val event = ScheduleStore(context).all().firstOrNull { it.id == id } ?: return
                if (!ScheduleAlarms.notifyPermissionMissing(context)) return
                ScheduleAlarms.showEventReminder(context, event)
            }
            ScheduleAlarms.ACTION_MORNING -> announceMorning(context)
        }
    }

    private fun announceMorning(context: Context) {
        val app = context.applicationContext
        val text = ScheduleAlarms.morningSummary(app)
        if (ScheduleAlarms.notifyPermissionMissing(app)) {
            ScheduleAlarms.showNotification(app, "Visage's morning schedule", text, 73101)
        }
        val pending = goAsync()
        val handler = Handler(Looper.getMainLooper())
        var tts: TextToSpeech? = null
        var finished = false
        fun finish(fallback: Boolean) {
            if (finished) return
            finished = true
            if (fallback && ScheduleAlarms.notifyPermissionMissing(app)) {
                ScheduleAlarms.showNotification(app, "Visage's morning schedule", text, 73102)
            }
            try { tts?.stop(); tts?.shutdown() } catch (_: Throwable) { }
            pending.finish()
        }
        handler.postDelayed({ finish(true) }, 12_000L)
        try {
            tts = TextToSpeech(app) { status ->
                if (status != TextToSpeech.SUCCESS) {
                    finish(true)
                } else {
                    try {
                        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) = Unit
                            override fun onDone(utteranceId: String?) { handler.post { finish(false) } }
                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) { handler.post { finish(true) } }
                            override fun onError(utteranceId: String?, errorCode: Int) { handler.post { finish(true) } }
                        })
                        tts?.language = Locale.getDefault()
                        val result = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "visage-morning-${System.currentTimeMillis()}")
                        if (result == TextToSpeech.ERROR) finish(true)
                    } catch (_: Throwable) { finish(true) }
                }
            }
        } catch (_: Throwable) { finish(true) }
        // Plan the next daily occurrence immediately; this receiver may be killed after its work ends.
        ScheduleAlarms.refreshMorning(app)
    }
}

class ScheduleRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ScheduleAlarms.refreshAll(context)
    }
}

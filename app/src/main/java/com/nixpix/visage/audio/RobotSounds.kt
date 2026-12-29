package com.nixpix.visage.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.MediaPlayer
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import com.nixpix.visage.R
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Tiny local sound engine for Visage's robotic personality. Earcons are synthesized as
 * PCM at startup, with the supplied robotic purr clip bundled as a raw Android resource.
 */
class RobotSounds(context: Context) {

    private val appContext = context.applicationContext

    enum class Sound {
        UI_TAP, LISTEN_START, LISTEN_STOP, THINK, EUREKA, HIT, DIZZY, EMBARRASSED, PURR,
        TICKLE, LAUNCH, VISION, WEATHER, ERROR, BOOT, MESSAGE_SENT, CENSOR_BEEP, SLEEP
    }

    private enum class Wave { SINE, SQUARE, SAW, TRI }

    private val handler = Handler(Looper.getMainLooper())
    private val clips = HashMap<Sound, ShortArray>()
    private val liveTracks = ArrayList<AudioTrack>()
    private var thinkTrack: AudioTrack? = null
    private var sleepTrack: AudioTrack? = null
    private var purrPlayer: MediaPlayer? = null
    private var released = false

    init {
        clips[Sound.UI_TAP] = Synth(70).apply {
            tone(0, 60, 720f, 940f, 0.15f, Wave.SINE)
            tone(0, 45, 1440f, 1880f, 0.05f, Wave.SINE)
        }.toPcm()
        clips[Sound.LISTEN_START] = Synth(230).apply {
            tone(0, 85, 520f, 780f, 0.15f, Wave.SQUARE, ringHz = 44f, ringMix = 0.18f)
            tone(85, 120, 780f, 1040f, 0.18f, Wave.SINE, ringHz = 55f, ringMix = 0.12f)
        }.toPcm()
        clips[Sound.LISTEN_STOP] = Synth(190).apply {
            tone(0, 75, 760f, 520f, 0.13f, Wave.SQUARE, ringHz = 40f, ringMix = 0.15f)
            tone(75, 95, 520f, 360f, 0.14f, Wave.SINE)
        }.toPcm()
        clips[Sound.THINK] = Synth(840).apply {
            tone(0, 70, 392f, 523f, 0.16f, Wave.SINE, ringHz = 52f, ringMix = 0.12f)
            tone(75, 65, 523f, 466f, 0.09f, Wave.SQUARE, ringHz = 60f, ringMix = 0.12f)
            tone(150, 90, 660f, 587f, 0.11f, Wave.TRI, vibratoHz = 19f, vibratoDepth = 12f)
            // 600 ms of silence makes the loop feel like a gentle processing pulse.
        }.toPcm()
        clips[Sound.SLEEP] = Synth(2600).apply {
            // Soft low tones swell like a tiny robot's slow, sleepy breathing.
            tone(0, 2380, 62f, 68f, 0.075f, Wave.SINE, vibratoHz = 0.22f, vibratoDepth = 2.2f, ringHz = 0.22f, ringMix = 0.45f)
            tone(0, 2380, 124f, 136f, 0.026f, Wave.SINE, vibratoHz = 0.22f, vibratoDepth = 3f, ringHz = 0.22f, ringMix = 0.45f)
        }.toPcm()
        clips[Sound.EUREKA] = Synth(680).apply {
            val notes = floatArrayOf(523.25f, 659.25f, 783.99f, 1046.5f)
            for ((i, f) in notes.withIndex()) {
                val start = i * 68
                tone(start, 130, f, f * 1.01f, 0.18f, Wave.SINE, ringHz = 62f, ringMix = 0.10f)
                tone(start, 95, f * 2f, f * 2f, 0.05f, Wave.SQUARE)
            }
            tone(290, 300, 1568f, 2093f, 0.08f, Wave.SINE, vibratoHz = 24f, vibratoDepth = 30f)
            noise(270, 130, 0.035f)
        }.toPcm()
        clips[Sound.HIT] = Synth(390).apply {
            noise(0, 55, 0.28f)
            tone(0, 175, 132f, 46f, 0.55f, Wave.SINE)
            tone(25, 210, 440f, 150f, 0.16f, Wave.SQUARE, ringHz = 35f, ringMix = 0.25f)
        }.toPcm()
        clips[Sound.DIZZY] = Synth(640).apply {
            // A descending, wobbling oscillator with a little static for a cartoon robot spin.
            tone(0, 420, 640f, 260f, 0.22f, Wave.SQUARE, vibratoHz = 10f, vibratoDepth = 38f, ringHz = 20f, ringMix = 0.42f)
            tone(90, 330, 300f, 560f, 0.16f, Wave.SAW, vibratoHz = 14f, vibratoDepth = 52f, ringHz = 25f, ringMix = 0.55f)
            tone(245, 250, 800f, 420f, 0.10f, Wave.TRI, vibratoHz = 19f, vibratoDepth = 30f)
            noise(500, 70, 0.04f)
        }.toPcm()
        clips[Sound.EMBARRASSED] = Synth(640).apply {
            tone(0, 190, 420f, 560f, 0.16f, Wave.SINE, vibratoHz = 6f, vibratoDepth = 14f)
            tone(150, 200, 560f, 660f, 0.15f, Wave.TRI, vibratoHz = 7f, vibratoDepth = 16f)
            tone(320, 230, 880f, 680f, 0.07f, Wave.SQUARE, vibratoHz = 11f, vibratoDepth = 24f)
        }.toPcm()
        clips[Sound.PURR] = Synth(1250).apply {
            // Low warm tones with a gentle electronic flutter to suggest a tiny robot purr.
            tone(0, 1180, 54f, 62f, 0.34f, Wave.SINE, vibratoHz = 3f, vibratoDepth = 1.4f, ringHz = 26f, ringMix = 0.76f)
            tone(0, 1180, 108f, 124f, 0.17f, Wave.TRI, vibratoHz = 5f, vibratoDepth = 2.2f, ringHz = 26f, ringMix = 0.70f)
            tone(20, 1120, 216f, 248f, 0.065f, Wave.SINE, vibratoHz = 9f, vibratoDepth = 4f, ringHz = 26f, ringMix = 0.56f)
        }.toPcm()
        clips[Sound.TICKLE] = Synth(590).apply {
            val seq = arrayOf(
                floatArrayOf(0f, 880f, 1100f), floatArrayOf(72f, 1100f, 1320f),
                floatArrayOf(144f, 990f, 1240f), floatArrayOf(216f, 1320f, 990f),
                floatArrayOf(288f, 1180f, 1480f), floatArrayOf(360f, 1480f, 1100f)
            )
            for (s in seq) {
                tone(s[0].toInt(), 78, s[1], s[2], 0.115f, Wave.SQUARE, vibratoHz = 28f, vibratoDepth = 45f, ringHz = 70f, ringMix = 0.10f)
                tone(s[0].toInt(), 70, s[1] * 1.5f, s[2] * 1.5f, 0.04f, Wave.SINE)
            }
        }.toPcm()
        clips[Sound.LAUNCH] = Synth(520).apply {
            tone(0, 310, 220f, 1180f, 0.14f, Wave.SAW, vibratoHz = 18f, vibratoDepth = 25f)
            tone(90, 100, 523f, 523f, 0.08f, Wave.SQUARE)
            tone(175, 100, 659f, 659f, 0.08f, Wave.SQUARE)
            tone(260, 170, 784f, 1046f, 0.10f, Wave.SINE)
            noise(0, 260, 0.04f)
        }.toPcm()
        clips[Sound.VISION] = Synth(390).apply {
            noise(0, 28, 0.22f)
            noise(78, 36, 0.18f)
            tone(95, 220, 600f, 1550f, 0.11f, Wave.SINE, vibratoHz = 14f, vibratoDepth = 20f)
            tone(110, 190, 1200f, 2400f, 0.04f, Wave.SQUARE)
        }.toPcm()
        clips[Sound.WEATHER] = Synth(460).apply {
            tone(0, 150, 659.25f, 659.25f, 0.15f, Wave.SINE)
            tone(115, 260, 987.77f, 987.77f, 0.13f, Wave.SINE)
            tone(115, 240, 1318.5f, 1318.5f, 0.04f, Wave.TRI)
        }.toPcm()
        clips[Sound.ERROR] = Synth(320).apply {
            tone(0, 140, 330f, 300f, 0.15f, Wave.TRI, vibratoHz = 9f, vibratoDepth = 10f)
            tone(130, 170, 260f, 180f, 0.15f, Wave.SINE)
        }.toPcm()
        clips[Sound.BOOT] = Synth(920).apply {
            tone(0, 210, 392f, 392f, 0.14f, Wave.SINE, ringHz = 49f, ringMix = 0.10f)
            tone(150, 210, 523.25f, 523.25f, 0.14f, Wave.SINE)
            tone(300, 520, 783.99f, 783.99f, 0.16f, Wave.SINE, vibratoHz = 5.5f, vibratoDepth = 6f)
            tone(330, 420, 1567.98f, 1567.98f, 0.035f, Wave.TRI)
        }.toPcm()
        clips[Sound.MESSAGE_SENT] = Synth(90).apply {
            tone(0, 70, 880f, 1175f, 0.09f, Wave.SINE)
        }.toPcm()
        clips[Sound.CENSOR_BEEP] = Synth(760).apply {
            tone(0, 740, 1680f, 1680f, 0.30f, Wave.SQUARE)
            tone(0, 720, 2260f, 2260f, 0.08f, Wave.SINE)
            noise(0, 22, 0.06f)
        }.toPcm()
    }

    fun play(sound: Sound, volume: Float = 1f) {
        if (released) return
        if (sound == Sound.PURR && playBundledPurr(volume)) return
        val pcm = clips[sound] ?: return
        try {
            val track = buildTrack(pcm) ?: return
            track.setVolume(volume.coerceIn(0f, 1f))
            liveTracks += track
            track.play()
            val durationMs = (pcm.size * 1000L / SAMPLE_RATE) + 180L
            handler.postDelayed({
                runCatching { track.stop() }
                runCatching { track.release() }
                liveTracks.remove(track)
            }, durationMs)
        } catch (_: Throwable) { /* audio is a nicety, never a crash */ }
    }

    private fun playBundledPurr(volume: Float): Boolean {
        stopPurr()
        return try {
            val player = MediaPlayer.create(appContext, R.raw.robotic_purr) ?: return false
            purrPlayer = player
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            player.setVolume(volume.coerceIn(0f, 1f), volume.coerceIn(0f, 1f))
            player.setOnCompletionListener { completed ->
                if (purrPlayer === completed) purrPlayer = null
                runCatching { completed.release() }
            }
            player.start()
            true
        } catch (_: Throwable) {
            stopPurr()
            false
        }
    }

    private fun stopPurr() {
        val player = purrPlayer ?: return
        purrPlayer = null
        runCatching { if (player.isPlaying) player.stop() }
        runCatching { player.release() }
    }

    fun startThinkingLoop() {
        if (released) return
        stopThinkingLoop()
        val pcm = clips[Sound.THINK] ?: return
        try {
            val track = buildTrack(pcm) ?: return
            track.setVolume(0.8f)
            track.setLoopPoints(0, pcm.size, -1)
            thinkTrack = track
            track.play()
        } catch (_: Throwable) { /* ignore */ }
    }

    fun stopThinkingLoop() {
        val t = thinkTrack
        thinkTrack = null
        if (t != null) {
            runCatching { t.stop() }
            runCatching { t.release() }
        }
    }

    fun startSleepingLoop() {
        if (released) return
        stopSleepingLoop()
        stopThinkingLoop()
        val pcm = clips[Sound.SLEEP] ?: return
        try {
            val track = buildTrack(pcm) ?: return
            track.setVolume(0.18f)
            track.setLoopPoints(0, pcm.size, -1)
            sleepTrack = track
            track.play()
        } catch (_: Throwable) { /* optional ambience must never crash the app */ }
    }

    fun stopSleepingLoop() {
        val t = sleepTrack
        sleepTrack = null
        if (t != null) {
            runCatching { t.stop() }
            runCatching { t.release() }
        }
    }

    fun stopAll() {
        stopPurr()
        stopThinkingLoop()
        stopSleepingLoop()
        val copy = liveTracks.toList()
        liveTracks.clear()
        for (t in copy) {
            runCatching { t.pause() }
            runCatching { t.flush() }
            runCatching { t.release() }
        }
    }

    fun release() {
        released = true
        stopAll()
        handler.removeCallbacksAndMessages(null)
    }

    private fun buildTrack(pcm: ShortArray): AudioTrack? {
        val bytes = pcm.size * 2
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bytes)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            return null
        }
        track.write(pcm, 0, pcm.size)
        return track
    }

    private inner class Synth(durationMs: Int) {
        private val buffer = FloatArray(SAMPLE_RATE * durationMs / 1000)

        fun tone(
            startMs: Int, durMs: Int, f0: Float, f1: Float, amp: Float, wave: Wave,
            vibratoHz: Float = 0f, vibratoDepth: Float = 0f,
            ringHz: Float = 0f, ringMix: Float = 0f
        ) {
            val start = startMs * SAMPLE_RATE / 1000
            val count = durMs * SAMPLE_RATE / 1000
            var phase = 0.0
            val attack = max(1, (SAMPLE_RATE * 0.004).toInt())
            val release = max(1, (SAMPLE_RATE * 0.018).toInt())
            for (i in 0 until count) {
                val idx = start + i
                if (idx >= buffer.size) break
                val t = i.toFloat() / SAMPLE_RATE
                val u = i.toFloat() / count
                var freq = f0 + (f1 - f0) * u
                if (vibratoHz > 0f) freq += sin(2.0 * PI * vibratoHz * t).toFloat() * vibratoDepth
                phase += 2.0 * PI * freq / SAMPLE_RATE
                var v: Float = when (wave) {
                    Wave.SINE -> sin(phase).toFloat()
                    Wave.SQUARE -> if (sin(phase) >= 0.0) 1f else -1f
                    Wave.TRI -> (2.0 / PI * asin(sin(phase))).toFloat()
                    Wave.SAW -> (2.0 * (phase / (2.0 * PI) - floor(phase / (2.0 * PI) + 0.5))).toFloat()
                }
                if (ringHz > 0f && ringMix > 0f) {
                    val ring = 0.5f + 0.5f * sin(2.0 * PI * ringHz * t).toFloat()
                    v *= (1f - ringMix) + ringMix * ring
                }
                // Soft, click-free envelope with a slightly percussive decay.
                val env = when {
                    i < attack -> i.toFloat() / attack
                    i > count - release -> (count - i).toFloat() / release
                    else -> 1f - 0.18f * u
                }
                buffer[idx] += v * amp * env
            }
        }

        fun noise(startMs: Int, durMs: Int, amp: Float) {
            val start = startMs * SAMPLE_RATE / 1000
            val count = durMs * SAMPLE_RATE / 1000
            val rng = Random(1337 + start)
            for (i in 0 until count) {
                val idx = start + i
                if (idx >= buffer.size) break
                val u = i.toFloat() / count
                val env = (1f - u) * (1f - u) * min(1f, i / 24f)
                buffer[idx] += (rng.nextFloat() * 2f - 1f) * amp * env
            }
        }

        fun toPcm(): ShortArray {
            var peak = 0.001f
            for (v in buffer) peak = max(peak, kotlin.math.abs(v))
            val gain = if (peak > 0.92f) 0.92f / peak else 1f
            return ShortArray(buffer.size) { i ->
                val v = (buffer[i] * gain * Short.MAX_VALUE).toInt()
                v.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
    }

    companion object {
        private const val SAMPLE_RATE = 22050
    }
}

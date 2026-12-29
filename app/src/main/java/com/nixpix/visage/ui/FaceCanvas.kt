package com.nixpix.visage.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.nixpix.visage.model.FaceEvent
import com.nixpix.visage.model.FaceEventType
import com.nixpix.visage.model.FaceExpression
import com.nixpix.visage.model.VisageMode
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

data class FaceGeometry(
    val w: Float,
    val h: Float,
    val landscape: Boolean,
    val eyeY: Float,
    val eyeOffset: Float,
    val eyeR: Float,
    val mouthCx: Float,
    val mouthCy: Float,
    val mouthW: Float,
    val mouthH: Float
)

fun faceGeometry(w: Float, h: Float): FaceGeometry {
    val landscape = w > h * 1.12f
    return if (landscape) {
        val eyeR = min(w * 0.105f, h * 0.24f)
        FaceGeometry(
            w = w, h = h, landscape = true,
            eyeY = h * 0.22f, eyeOffset = w * 0.235f, eyeR = eyeR,
            mouthCx = w * 0.5f, mouthCy = h * 0.72f,
            mouthW = w * 0.215f, mouthH = h * 0.23f
        )
    } else {
        val eyeR = w * 0.135f
        FaceGeometry(
            w = w, h = h, landscape = false,
            eyeY = h * 0.255f, eyeOffset = w * 0.205f, eyeR = eyeR,
            mouthCx = w * 0.5f, mouthCy = h * 0.50f,
            mouthW = w * 0.32f, mouthH = h * 0.155f
        )
    }
}

private const val KIND_HEART = 0
private const val KIND_STAR = 1
private const val KIND_SPARKLE = 2
private const val KIND_DOT = 3
private const val KIND_STREAK = 4
private const val AGE_DONE = 999f

private class Particle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    var maxLife: Float,
    var kind: Int,
    var size: Float,
    var color: Color,
    var rot: Float = 0f,
    var rotV: Float = 0f,
    var gravity: Float = 0f
)

/**
 * A single 60 fps state machine that drives every facial animation. Mutable fields are
 * updated in one frame loop and a monotonically increasing [tick] is read inside the
 * Canvas draw block, so the face animates without triggering recomposition.
 */
class FaceAnimator {

    var tick by mutableLongStateOf(0L)
        private set

    private var t = 0f
    private var lastEventId = -1L
    private val rng = Random(System.nanoTime())

    // Blinking
    private var blink = 0f
    private var blinkT = -1f
    private var nextBlinkIn = 2.4f
    private var blinkDouble = false
    private var doublePending = false

    // Gaze
    private var gazeX = 0f
    private var gazeY = 0f
    private var gazeTargetX = 0f
    private var gazeTargetY = 0f
    private var gazeTimer = 1.6f

    // Speech
    private var speakAmp = 0f
    private var speakTarget = 0f
    private var speakSwitch = 0f

    // Smoothed expression / mode weights
    private var wIdle = 1f
    private var wListening = 0f
    private var wThinking = 0f
    private var wEureka = 0f
    private var wSpeaking = 0f
    private var wHappy = 0f
    private var wEmbarrassed = 0f
    private var wTickled = 0f
    private var wHit = 0f
    private var wLaunching = 0f
    private var wVision = 0f
    private var wWeather = 0f
    private var wDizzy = 0f
    private var wSleeping = 0f
    private var speakW = 0f
    private var thinkModeW = 0f
    private var visionModeW = 0f
    private var listenModeW = 0f

    // One-shot ages (seconds since the event, AGE_DONE when idle)
    private var eurekaAge = AGE_DONE
    private var hitAge = AGE_DONE
    private var cheekAge = AGE_DONE
    private var tickleAge = AGE_DONE
    private var launchAge = AGE_DONE
    private var weatherAge = AGE_DONE
    private var visionAge = AGE_DONE
    private var listenAge = AGE_DONE
    private var speakAge = AGE_DONE
    private var censorAge = AGE_DONE
    private var dizzyAge = AGE_DONE
    private var feedAge = AGE_DONE
    private var cameraHandoffAge = AGE_DONE
    private var sleepTransitionAge = AGE_DONE
    private var wakeTransitionAge = AGE_DONE
    private var hitX = 0.5f
    private var hitY = 0.5f

    private var tickleSpawnTimer = 0f
    private var cheekSpawnTimer = 0f
    private var heartSide = 1f
    private val particles = ArrayList<Particle>()

    private fun approach(cur: Float, target: Float, rate: Float, dt: Float): Float =
        cur + (target - cur) * (1f - exp(-rate * dt))

    private fun clamp01(v: Float): Float = v.coerceIn(0f, 1f)

    // ---------------------------------------------------------------------------------
    // Events
    // ---------------------------------------------------------------------------------

    fun onEvent(event: FaceEvent) {
        if (event.id == lastEventId) return
        lastEventId = event.id
        val px = (0.5f + event.x * 0.5f).coerceIn(0.08f, 0.92f)
        val py = (0.5f + event.y * 0.5f).coerceIn(0.08f, 0.92f)
        when (event.type) {
            FaceEventType.HIT -> {
                hitAge = 0f
                hitX = px
                hitY = py
                spawnRadial(
                    KIND_STAR, 11, px, py, 0.14f, 0.42f, 0.45f, 0.95f, 0.022f, 0.042f,
                    listOf(VisageColors.Sunny, Color.White, VisageColors.Coral), gravity = 0.30f
                )
                spawnRadial(
                    KIND_SPARKLE, 5, px, py, 0.10f, 0.28f, 0.35f, 0.65f, 0.016f, 0.028f,
                    listOf(Color.White, VisageColors.BlueLight), gravity = 0.05f
                )
            }
            FaceEventType.CHEEK -> {
                cheekAge = 0f
                cheekSpawnTimer = 0f
                for (side in listOf(-1f, 1f)) {
                    for (i in 0 until 4) {
                        spawnHeart(
                            0.5f + side * 0.19f + (rng.nextFloat() - 0.5f) * 0.05f,
                            0.58f + rng.nextFloat() * 0.06f
                        )
                    }
                }
                spawnHeart(px, py)
            }
            FaceEventType.HEAD -> {
                tickleAge = 0f
                tickleSpawnTimer = 0f
                spawnRadial(
                    KIND_SPARKLE, 14, 0.5f, 0.36f, 0.10f, 0.34f, 0.5f, 1.0f, 0.016f, 0.034f,
                    listOf(VisageColors.Mint, VisageColors.BlueLight, VisageColors.Lavender, Color.White),
                    gravity = -0.02f
                )
            }
            FaceEventType.HEAD_PET -> {
                for (i in 0 until 5) {
                    spawnHeart(
                        (px + (rng.nextFloat() - 0.5f) * 0.24f).coerceIn(0.12f, 0.88f),
                        (py - 0.045f - rng.nextFloat() * 0.08f).coerceIn(0.10f, 0.42f)
                    )
                }
                spawnRadial(
                    KIND_SPARKLE, 8, px, py, 0.08f, 0.24f, 0.45f, 0.85f, 0.014f, 0.028f,
                    listOf(VisageColors.Mint, VisageColors.BlueLight, Color.White), gravity = -0.02f
                )
            }
            FaceEventType.FEED -> {
                feedAge = 0f
                spawnRadial(
                    KIND_SPARKLE, 9, 0.5f, 0.58f, 0.08f, 0.22f, 0.45f, 0.9f, 0.014f, 0.028f,
                    listOf(VisageColors.Sunny, VisageColors.Mint, Color.White), gravity = -0.02f
                )
            }
            FaceEventType.DIZZY_SHAKE -> { dizzyAge = 0f }
            FaceEventType.EUREKA -> {
                eurekaAge = 0f
                spawnRadial(
                    KIND_STAR, 10, 0.5f, 0.47f, 0.20f, 0.55f, 0.7f, 1.3f, 0.022f, 0.044f,
                    listOf(VisageColors.Sunny, Color.White, VisageColors.BlueLight), gravity = 0.02f
                )
                spawnRadial(
                    KIND_SPARKLE, 16, 0.5f, 0.47f, 0.16f, 0.48f, 0.6f, 1.25f, 0.016f, 0.036f,
                    listOf(VisageColors.BlueLight, VisageColors.Lavender, VisageColors.Mint, Color.White),
                    gravity = -0.01f
                )
            }
            FaceEventType.LAUNCH -> {
                launchAge = 0f
                val palette = listOf(VisageColors.BlueLight, VisageColors.Mint, Color.White, VisageColors.Coral)
                for (i in 0 until 12) {
                    particles += Particle(
                        x = rng.nextFloat(), y = 1.05f + rng.nextFloat() * 0.1f,
                        vx = (rng.nextFloat() - 0.5f) * 0.05f, vy = -(0.55f + rng.nextFloat() * 0.65f),
                        life = 0.6f + rng.nextFloat() * 0.5f, maxLife = 1.1f, kind = KIND_STREAK,
                        size = 0.02f + rng.nextFloat() * 0.02f, color = palette[i % palette.size], gravity = 0f
                    )
                }
            }
            FaceEventType.VISION -> {
                visionAge = 0f
                spawnRadial(
                    KIND_DOT, 8, 0.5f, 0.47f, 0.12f, 0.30f, 0.4f, 0.8f, 0.012f, 0.024f,
                    listOf(VisageColors.BlueLight, VisageColors.Mint), gravity = 0f
                )
            }
            FaceEventType.CAMERA_HANDOFF -> {
                cameraHandoffAge = 0f
                spawnRadial(
                    KIND_DOT, 8, 0.5f, 0.42f, 0.10f, 0.22f, 0.25f, 0.48f, 0.010f, 0.018f,
                    listOf(VisageColors.BlueLight, VisageColors.Mint, Color.White), gravity = 0f
                )
            }
            FaceEventType.WEATHER -> {
                weatherAge = 0f
                spawnRadial(
                    KIND_SPARKLE, 10, 0.5f, 0.42f, 0.10f, 0.30f, 0.6f, 1.1f, 0.016f, 0.032f,
                    listOf(VisageColors.Sunny, VisageColors.BlueLight, Color.White), gravity = 0.03f
                )
            }
            FaceEventType.LISTENING_START -> { listenAge = 0f }
            FaceEventType.SPEAKING_START -> { speakAge = 0f }
            FaceEventType.CENSOR_WARNING -> { censorAge = 0f }
            FaceEventType.SLEEP_START -> {
                sleepTransitionAge = 0f
                spawnRadial(
                    KIND_SPARKLE, 9, 0.5f, 0.38f, 0.025f, 0.10f, 0.45f, 1.05f, 0.014f, 0.028f,
                    listOf(VisageColors.Lavender, VisageColors.BlueLight, Color(0xFFFFE7A8)), gravity = -0.015f
                )
            }
            FaceEventType.SLEEP_WAKE -> {
                wakeTransitionAge = 0f
                spawnRadial(
                    KIND_SPARKLE, 13, 0.5f, 0.42f, 0.05f, 0.20f, 0.45f, 1.0f, 0.014f, 0.030f,
                    listOf(VisageColors.Mint, VisageColors.BlueLight, Color.White), gravity = -0.015f
                )
            }
            FaceEventType.ERROR -> {
                hitAge = 0f
                hitX = 0.5f
                hitY = 0.47f
                spawnRadial(
                    KIND_SPARKLE, 6, 0.5f, 0.47f, 0.10f, 0.25f, 0.4f, 0.7f, 0.016f, 0.028f,
                    listOf(VisageColors.Coral, VisageColors.Sunny), gravity = 0.05f
                )
            }
            FaceEventType.BOOT -> {
                spawnRadial(
                    KIND_SPARKLE, 12, 0.5f, 0.47f, 0.10f, 0.30f, 0.7f, 1.3f, 0.016f, 0.034f,
                    listOf(VisageColors.BlueLight, VisageColors.Mint, Color.White), gravity = 0f
                )
            }
        }
    }

    private fun spawnHeart(x: Float, y: Float) {
        val colors = listOf(Color(0xFFFF8A73), Color(0xFFFFA3B5), Color(0xFFFF6F91), Color(0xFFFFB59E))
        val life = 1.1f + rng.nextFloat() * 0.9f
        particles += Particle(
            x = x + (rng.nextFloat() - 0.5f) * 0.04f,
            y = y,
            vx = (rng.nextFloat() - 0.5f) * 0.08f,
            vy = -(0.09f + rng.nextFloat() * 0.09f),
            life = life, maxLife = life, kind = KIND_HEART,
            size = 0.035f + rng.nextFloat() * 0.035f,
            color = colors[rng.nextInt(colors.size)],
            rot = (rng.nextFloat() - 0.5f) * 0.6f,
            rotV = (rng.nextFloat() - 0.5f) * 0.8f,
            gravity = 0f
        )
    }

    private fun spawnRadial(
        kind: Int, count: Int, ox: Float, oy: Float,
        speedMin: Float, speedMax: Float, lifeMin: Float, lifeMax: Float,
        sizeMin: Float, sizeMax: Float, colors: List<Color>, gravity: Float,
        spreadDeg: Float = 360f, baseDeg: Float = 0f
    ) {
        val base = Math.toRadians(baseDeg.toDouble()).toFloat()
        val spread = Math.toRadians(spreadDeg.toDouble()).toFloat()
        for (i in 0 until count) {
            val a = base + (rng.nextFloat() - 0.5f) * spread
            val sp = speedMin + rng.nextFloat() * (speedMax - speedMin)
            val life = lifeMin + rng.nextFloat() * (lifeMax - lifeMin)
            particles += Particle(
                x = ox + (rng.nextFloat() - 0.5f) * 0.02f,
                y = oy + (rng.nextFloat() - 0.5f) * 0.02f,
                vx = cos(a) * sp * 0.78f,
                vy = sin(a) * sp,
                life = life, maxLife = life, kind = kind,
                size = sizeMin + rng.nextFloat() * (sizeMax - sizeMin),
                color = colors[rng.nextInt(colors.size)],
                rot = rng.nextFloat() * 6.28f,
                rotV = (rng.nextFloat() - 0.5f) * 4f,
                gravity = gravity
            )
        }
    }

    // ---------------------------------------------------------------------------------
    // Frame update
    // ---------------------------------------------------------------------------------

    fun update(rawDt: Float, mode: VisageMode, expression: FaceExpression, audioLevel: Float = Float.NaN) {
        val dt = rawDt.coerceIn(0.001f, 0.05f)
        t += dt

        eurekaAge = min(AGE_DONE, eurekaAge + dt)
        hitAge = min(AGE_DONE, hitAge + dt)
        cheekAge = min(AGE_DONE, cheekAge + dt)
        tickleAge = min(AGE_DONE, tickleAge + dt)
        launchAge = min(AGE_DONE, launchAge + dt)
        weatherAge = min(AGE_DONE, weatherAge + dt)
        visionAge = min(AGE_DONE, visionAge + dt)
        listenAge = min(AGE_DONE, listenAge + dt)
        speakAge = min(AGE_DONE, speakAge + dt)
        censorAge = min(AGE_DONE, censorAge + dt)
        dizzyAge = min(AGE_DONE, dizzyAge + dt)
        feedAge = min(AGE_DONE, feedAge + dt)
        cameraHandoffAge = min(AGE_DONE, cameraHandoffAge + dt)
        sleepTransitionAge = min(AGE_DONE, sleepTransitionAge + dt)
        wakeTransitionAge = min(AGE_DONE, wakeTransitionAge + dt)

        // Expression weights: one-hot target, exponentially smoothed for silky crossfades.
        var tIdle = 0f; var tListening = 0f; var tThinking = 0f; var tEureka = 0f
        var tSpeaking = 0f; var tHappy = 0f; var tEmbarrassed = 0f; var tTickled = 0f
        var tHit = 0f; var tLaunching = 0f; var tVision = 0f; var tWeather = 0f; var tDizzy = 0f; var tSleeping = 0f
        when (expression) {
            FaceExpression.IDLE -> tIdle = 1f
            FaceExpression.LISTENING -> tListening = 1f
            FaceExpression.THINKING -> tThinking = 1f
            FaceExpression.EUREKA -> tEureka = 1f
            FaceExpression.SPEAKING -> tSpeaking = 1f
            FaceExpression.HAPPY -> tHappy = 1f
            FaceExpression.EMBARRASSED -> tEmbarrassed = 1f
            FaceExpression.TICKLED -> tTickled = 1f
            FaceExpression.HIT -> tHit = 1f
            FaceExpression.LAUNCHING -> tLaunching = 1f
            FaceExpression.VISION -> tVision = 1f
            FaceExpression.WEATHER -> tWeather = 1f
            FaceExpression.DIZZY -> tDizzy = 1f
            FaceExpression.SLEEPING -> tSleeping = 1f
        }
        val rate = 9f
        wIdle = approach(wIdle, tIdle, rate, dt)
        wListening = approach(wListening, tListening, rate, dt)
        wThinking = approach(wThinking, tThinking, rate, dt)
        wEureka = approach(wEureka, tEureka, rate, dt)
        wSpeaking = approach(wSpeaking, tSpeaking, rate, dt)
        wHappy = approach(wHappy, tHappy, rate, dt)
        wEmbarrassed = approach(wEmbarrassed, tEmbarrassed, rate, dt)
        wTickled = approach(wTickled, tTickled, rate, dt)
        wHit = approach(wHit, tHit, rate, dt)
        wLaunching = approach(wLaunching, tLaunching, rate, dt)
        wVision = approach(wVision, tVision, rate, dt)
        wWeather = approach(wWeather, tWeather, rate, dt)
        wDizzy = approach(wDizzy, tDizzy, rate, dt)
        wSleeping = approach(wSleeping, tSleeping, 4.8f, dt)

        speakW = approach(speakW, if (mode == VisageMode.SPEAKING) 1f else 0f, 8f, dt)
        thinkModeW = approach(thinkModeW, if (mode == VisageMode.THINKING) 1f else 0f, 8f, dt)
        visionModeW = approach(visionModeW, if (mode == VisageMode.VISION) 1f else 0f, 7f, dt)
        listenModeW = approach(listenModeW, if (mode == VisageMode.LISTENING) 1f else 0f, 9f, dt)

        // Blink scheduler: random 2.2–5.2 s interval, 25% chance of a quick double blink.
        if (blinkT < 0f) {
            nextBlinkIn -= dt
            if (nextBlinkIn <= 0f) {
                blinkT = 0f
                blinkDouble = !doublePending && rng.nextFloat() < 0.25f
            }
        }
        if (blinkT >= 0f) {
            blinkT += dt
            val dur = 0.17f
            blink = when {
                blinkT < 0.07f -> blinkT / 0.07f
                blinkT < 0.10f -> 1f
                blinkT < dur -> 1f - (blinkT - 0.10f) / (dur - 0.10f)
                else -> 0f
            }
            if (blinkT >= dur) {
                blinkT = -1f
                blink = 0f
                if (blinkDouble) {
                    doublePending = true
                    nextBlinkIn = 0.12f
                } else {
                    doublePending = false
                    nextBlinkIn = 2.2f + rng.nextFloat() * 3.0f
                }
            }
        }

        updateGaze(dt)

        // Use measured speech volume when the TTS engine exposes audio; keep a syllabic
        // fallback for engines that do not provide synthesis PCM callbacks.
        if (speakW > 0.03f) {
            if (audioLevel.isFinite()) {
                speakTarget = audioLevel.coerceIn(0f, 1f)
                speakAmp = approach(speakAmp, speakTarget, 26f, dt)
            } else {
                speakSwitch -= dt
                if (speakSwitch <= 0f) {
                    speakTarget = 0.12f + rng.nextFloat() * 0.88f
                    speakSwitch = 0.06f + rng.nextFloat() * 0.09f
                }
                speakAmp = approach(speakAmp, speakTarget, 16f, dt)
            }
        } else {
            speakAmp = approach(speakAmp, 0f, 12f, dt)
        }

        // Ongoing particle emitters for tickles and cheek pats.
        if (tickleAge < 1.9f) {
            tickleSpawnTimer -= dt
            if (tickleSpawnTimer <= 0f) {
                tickleSpawnTimer = 0.10f
                spawnRadial(
                    KIND_SPARKLE, 1, 0.34f + rng.nextFloat() * 0.32f, 0.24f + rng.nextFloat() * 0.16f,
                    0.05f, 0.16f, 0.4f, 0.8f, 0.014f, 0.028f,
                    listOf(VisageColors.Mint, VisageColors.BlueLight, VisageColors.Lavender, Color.White),
                    gravity = -0.02f
                )
            }
        }
        if (cheekAge < 1.8f) {
            cheekSpawnTimer -= dt
            if (cheekSpawnTimer <= 0f) {
                cheekSpawnTimer = 0.16f
                heartSide = -heartSide
                spawnHeart(0.5f + heartSide * (0.17f + rng.nextFloat() * 0.04f), 0.58f + rng.nextFloat() * 0.05f)
            }
        }

        // Particle integration.
        val it = particles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.life -= dt
            if (p.life <= 0f) {
                it.remove()
                continue
            }
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.vy += p.gravity * dt
            p.rot += p.rotV * dt
            if (p.y < -0.18f || p.y > 1.22f || p.x < -0.12f || p.x > 1.12f) it.remove()
        }

        tick++
    }

    private fun updateGaze(dt: Float) {
        var tx = 0f
        var ty = 0f
        val thinkingLook = max(wThinking, thinkModeW)
        when {
            wSleeping > 0.35f -> { tx = 0f; ty = 0f }
            thinkingLook > 0.35f -> { tx = 0.30f; ty = -0.34f }
            wEmbarrassed > 0.35f -> { tx = -0.36f; ty = 0.14f }
            wLaunching > 0.35f -> { tx = 0f; ty = -0.46f }
            (wVision + visionModeW) > 0.35f -> {
                tx = sin(t * 1.7f) * 0.30f
                ty = cos(t * 1.15f) * 0.22f
            }
            wHit > 0.35f -> { tx = 0f; ty = 0f }
            wEureka > 0.35f -> { tx = 0f; ty = 0f }
            wIdle > 0.5f -> {
                gazeTimer -= dt
                if (gazeTimer <= 0f) {
                    gazeTargetX = (rng.nextFloat() - 0.5f) * 0.55f
                    gazeTargetY = (rng.nextFloat() - 0.5f) * 0.36f
                    gazeTimer = 1.8f + rng.nextFloat() * 2.6f
                }
                tx = gazeTargetX
                ty = gazeTargetY
            }
            else -> { tx = 0f; ty = -0.05f }
        }
        gazeX = approach(gazeX, tx, 5.5f, dt)
        gazeY = approach(gazeY, ty, 5.5f, dt)
    }

    // ---------------------------------------------------------------------------------
    // Drawing
    // ---------------------------------------------------------------------------------

    fun DrawScope.drawFace(w: Float, h: Float, palette: FacePalette) {
        val geo = faceGeometry(w, h)
        val minDim = min(w, h)
        val cx = w * 0.5f

        // Soft ambient glow behind the face (keeps the pure-black canvas feeling deep).
        val glowCenter = Offset(cx, geo.eyeY + geo.eyeR * 0.65f)
        val glowR = max(w, h) * 0.66f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(palette.glow.copy(alpha = 0.13f), palette.core.copy(alpha = 0.04f), Color.Transparent),
                center = glowCenter, radius = glowR
            ),
            radius = glowR, center = glowCenter
        )
        val warningStrength = (1f - censorAge / 1.6f).coerceIn(0f, 1f)
        val warningShake = if (censorAge < 0.55f) 1f - censorAge / 0.55f else 0f
        val flashStrength = if (censorAge < 0.9f) {
            abs(sin(censorAge * 19f)) * (1f - censorAge / 0.9f)
        } else 0f
        if (flashStrength > 0.02f) {
            drawRect(Color(0xFFFF3F32).copy(alpha = 0.075f * flashStrength), size = Size(w, h))
        }
        val sleepGlow = if (sleepTransitionAge < 0.95f) (1f - sleepTransitionAge / 0.95f).coerceIn(0f, 1f) else 0f
        if (sleepGlow > 0.01f) {
            drawCircle(
                color = VisageColors.Lavender.copy(alpha = 0.15f * sleepGlow),
                radius = minDim * (0.13f + 0.40f * (1f - sleepGlow)),
                center = Offset(cx, geo.eyeY + geo.eyeR * 0.72f),
                style = Stroke(width = minDim * 0.012f)
            )
        }
        val wakeGlow = if (wakeTransitionAge < 0.8f) (1f - wakeTransitionAge / 0.8f).coerceIn(0f, 1f) else 0f
        if (wakeGlow > 0.01f) {
            drawCircle(
                color = Color(0xFFFFE7A8).copy(alpha = 0.12f * wakeGlow),
                radius = minDim * (0.12f + 0.42f * (1f - wakeGlow)),
                center = Offset(cx, geo.eyeY + geo.eyeR * 0.72f),
                style = Stroke(width = minDim * 0.012f)
            )
        }

        val hitDecay = if (hitAge < 0.55f) 1f - hitAge / 0.55f else 0f
        val tickleDecay = if (tickleAge < 2.6f) 1f - tickleAge / 2.6f else 0f
        val cheekDecay = if (cheekAge < 2.6f) 1f - cheekAge / 2.6f else 0f
        val eurekaBurst = if (eurekaAge < 1.3f) 1f - eurekaAge / 1.3f else 0f
        val visionStrength = max(wVision, visionModeW)
        val thinkStrength = max(wThinking, thinkModeW)
        val listenStrength = max(wListening, listenModeW)
        val dizzyStrength = max(wDizzy, if (dizzyAge < 1.9f) 1f - dizzyAge / 1.9f else 0f)

        val idleBob = sin(t * 1.15f) * h * 0.006f * (wIdle + wListening * 0.5f + wWeather * 0.5f)
        val sleepBreathe = sin(t * 0.72f) * h * 0.0018f * wSleeping
        val speakBob = sin(t * 17f) * h * 0.0035f * speakAmp * speakW
        val eurekaBounce = -abs(sin(eurekaAge * 9f)) * h * 0.02f * (if (eurekaAge < 0.9f) 1f else 0f) +
            sin(t * 2.6f) * h * 0.005f * wEureka
        val shakeX = sin(hitAge * 74f) * w * 0.014f * hitDecay + sin(tickleAge * 46f) * w * 0.0045f * tickleDecay +
            sin(censorAge * 82f) * w * 0.013f * warningShake + sin(dizzyAge * 18f) * w * 0.020f * dizzyStrength
        val shakeY = cos(hitAge * 61f) * h * 0.010f * hitDecay + sin(tickleAge * 52f) * h * 0.006f * tickleDecay +
            cos(censorAge * 76f) * h * 0.010f * warningShake + cos(dizzyAge * 15f) * h * 0.012f * dizzyStrength
        val ox = shakeX
        val oy = idleBob + sleepBreathe + speakBob + eurekaBounce + shakeY

        // --- Eureka burst rays (behind the face) ---
        val rayStrength = max(eurekaBurst, wEureka * 0.85f)
        if (rayStrength > 0.02f) {
            val center = Offset(cx + ox, geo.eyeY + geo.eyeR * 0.75f + oy)
            val rayCount = 16
            for (i in 0 until rayCount) {
                val a = (i.toFloat() / rayCount) * (2f * PI.toFloat()) + t * 0.35f
                val long = i % 2 == 0
                val inner = minDim * (0.20f + 0.03f * sin(t * 5f + i))
                val outer = minDim * (if (long) 0.46f else 0.34f) * (0.72f + 0.42f * rayStrength)
                val dir = Offset(cos(a), sin(a))
                val color = when (i % 4) {
                    0 -> VisageColors.Sunny
                    1 -> VisageColors.BlueLight
                    2 -> VisageColors.Mint
                    else -> VisageColors.Lavender
                }
                drawLine(
                    color = color.copy(alpha = 0.55f * rayStrength),
                    start = center + dir * inner,
                    end = center + dir * outer,
                    strokeWidth = minDim * (if (long) 0.012f else 0.008f),
                    cap = StrokeCap.Round
                )
            }
            val ringT = (eurekaAge % 1.0f)
            drawCircle(
                color = VisageColors.BlueLight.copy(alpha = 0.32f * rayStrength),
                radius = minDim * (0.22f + 0.38f * ringT),
                center = center,
                style = Stroke(width = minDim * 0.008f)
            )
        }

        // --- Launch speed lines ---
        val launchStrength = max(if (launchAge < 1.1f) 1f - launchAge / 1.1f else 0f, wLaunching)
        if (launchStrength > 0.05f) {
            for (i in 0 until 9) {
                val x = w * (0.12f + i * 0.095f) + sin(t * 3f + i) * w * 0.01f
                val len = h * (0.10f + 0.06f * ((i * 37) % 5) / 4f) * launchStrength
                val y = h * (1.0f - ((t * 1.8f + i * 0.19f) % 1.0f)) * 1.1f
                drawLine(
                    color = VisageColors.BlueLight.copy(alpha = 0.30f * launchStrength),
                    start = Offset(x, y),
                    end = Offset(x, y - len),
                    strokeWidth = w * 0.0035f,
                    cap = StrokeCap.Round
                )
            }
        }

        // --- Listening sonar ripples ---
        if (listenStrength > 0.03f) {
            val center = Offset(cx + ox, geo.eyeY + geo.eyeR * 0.35f + oy)
            val baseR = (geo.eyeOffset + geo.eyeR) * 0.92f
            for (i in 0 until 3) {
                val phase = ((t * 0.75f + i / 3f) % 1f)
                val radius = baseR * (1f + phase * 0.55f)
                drawCircle(
                    color = VisageColors.BlueLight.copy(alpha = (1f - phase) * 0.22f * listenStrength),
                    radius = radius,
                    center = center,
                    style = Stroke(width = minDim * 0.006f)
                )
            }
        }

        // --- Eyes ---
        val circleW = clamp01(
            wIdle + wListening + wThinking + wVision + wEureka + wSpeaking + wLaunching + wWeather + wEmbarrassed + wDizzy
        ) * (1f - wSleeping)
        val arcW = clamp01(wHappy + wTickled + wSleeping)
        val chevronW = clamp01(wHit)
        val eyePulse = 1f + 0.018f * sin(t * 2.3f) * (wIdle + wListening) +
            0.045f * sin(t * 6.5f) * wListening + 0.06f * wEureka + 0.03f * wLaunching - 0.04f * wThinking
        val baseEyeR = geo.eyeR * eyePulse
        val circleRy = baseEyeR * (1f - 0.26f * wEmbarrassed - 0.06f * wThinking) * (1f - blink * 0.94f)
        val circleRx = baseEyeR * (1f + 0.06f * wEmbarrassed + blink * 0.06f)
        val gx = gazeX * geo.eyeR * 0.20f
        val gy = gazeY * geo.eyeR * 0.17f
        val tickleBounce = sin(tickleAge * 24f) * geo.eyeR * 0.10f * tickleDecay
        val eyeCenterY = geo.eyeY + oy + gy + tickleBounce
        val leftX = cx - geo.eyeOffset + ox + gx
        val rightX = cx + geo.eyeOffset + ox + gx

        if (circleW > 0.01f) {
            drawCircleEye(Offset(leftX, eyeCenterY), circleRx, circleRy, circleW, geo.eyeR, palette)
            drawCircleEye(Offset(rightX, eyeCenterY), circleRx, circleRy, circleW, geo.eyeR, palette)
            if (wEureka > 0.05f) {
                for (ex in listOf(leftX, rightX)) {
                    drawSparkle(
                        Offset(ex - baseEyeR * 0.32f, eyeCenterY - baseEyeR * 0.36f),
                        baseEyeR * 0.26f,
                        Color.White.copy(alpha = 0.9f * wEureka),
                        t * 0.8f
                    )
                }
            }
        }
        if (dizzyStrength > 0.04f && warningStrength < 0.2f) {
            drawDizzySpiral(Offset(leftX, eyeCenterY), geo.eyeR * 0.68f, Color(0xFFFFD166), dizzyStrength)
            drawDizzySpiral(Offset(rightX, eyeCenterY), geo.eyeR * 0.68f, Color(0xFFFFD166), dizzyStrength)
        }
        if (arcW > 0.01f) {
            val r = geo.eyeR * (0.60f + 0.07f * wSleeping) * (1f + 0.05f * sin(t * 8f) * wTickled)
            val arcY = eyeCenterY + geo.eyeR * (0.10f + 0.06f * wSleeping)
            val strokeW = geo.eyeR * (0.30f - 0.04f * wSleeping)
            for (ex in listOf(leftX, rightX)) {
                drawArc(
                    color = palette.core.copy(alpha = 0.16f * arcW),
                    startAngle = 200f, sweepAngle = 140f, useCenter = false,
                    topLeft = Offset(ex - r, arcY - r), size = Size(r * 2f, r * 2f),
                    style = Stroke(width = strokeW * 1.7f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = palette.bright.copy(alpha = arcW),
                    startAngle = 200f, sweepAngle = 140f, useCenter = false,
                    topLeft = Offset(ex - r, arcY - r), size = Size(r * 2f, r * 2f),
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }
        }
        if (chevronW > 0.01f) {
            val ew = geo.eyeR * 0.82f
            val eh = geo.eyeR * 0.70f
            val sw = geo.eyeR * 0.26f
            val tremble = sin(hitAge * 55f) * geo.eyeR * 0.03f * hitDecay
            val cyC = eyeCenterY + tremble
            val color = palette.bright.copy(alpha = chevronW)
            drawLine(color, Offset(leftX - ew * 0.5f, cyC - eh), Offset(leftX + ew * 0.5f, cyC), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(color, Offset(leftX + ew * 0.5f, cyC), Offset(leftX - ew * 0.5f, cyC + eh), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(color, Offset(rightX + ew * 0.5f, cyC - eh), Offset(rightX - ew * 0.5f, cyC), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(color, Offset(rightX - ew * 0.5f, cyC), Offset(rightX + ew * 0.5f, cyC + eh), strokeWidth = sw, cap = StrokeCap.Round)
        }
        if (warningStrength > 0.01f) {
            drawCensorEye(Offset(leftX, eyeCenterY), geo.eyeR * 0.92f, warningStrength)
            drawCensorEye(Offset(rightX, eyeCenterY), geo.eyeR * 0.92f, warningStrength)
            val markY = max(minDim * 0.05f, geo.eyeY - geo.eyeR * 1.55f) + oy
            val markSize = minDim * 0.10f
            val markColor = Color(0xFFFF543D).copy(alpha = warningStrength)
            drawLine(
                color = markColor,
                start = Offset(cx + ox, markY),
                end = Offset(cx + ox, markY + markSize * 0.55f),
                strokeWidth = markSize * 0.17f,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = markColor,
                radius = markSize * 0.085f,
                center = Offset(cx + ox, markY + markSize * 0.78f)
            )
        }

        if (wSleeping > 0.015f) {
            drawSleepAccents(cx, geo, minDim, wSleeping, t)
        }

        // --- Embarrassed blush ---
        if (wEmbarrassed > 0.02f) {
            val blushColor = Color(0xFFFF7F9A)
            val alpha = (0.34f + 0.08f * sin(t * 5f)) * wEmbarrassed
            for (side in listOf(-1f, 1f)) {
                val bc = Offset(cx + side * geo.eyeOffset + ox, geo.eyeY + geo.eyeR * 1.18f + oy)
                drawOval(
                    color = blushColor.copy(alpha = alpha),
                    topLeft = Offset(bc.x - geo.eyeR * 0.58f, bc.y - geo.eyeR * 0.26f),
                    size = Size(geo.eyeR * 1.16f, geo.eyeR * 0.52f)
                )
                for (k in -1..1) {
                    val x = bc.x + k * geo.eyeR * 0.26f
                    drawLine(
                        color = Color(0xFFFFC2CE).copy(alpha = alpha * 0.9f),
                        start = Offset(x - geo.eyeR * 0.06f, bc.y + geo.eyeR * 0.12f),
                        end = Offset(x + geo.eyeR * 0.06f, bc.y - geo.eyeR * 0.12f),
                        strokeWidth = geo.eyeR * 0.06f,
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        // --- Mouth ---
        val mouthWScale = wIdle + wListening * 0.84f + wThinking * 0.46f + wEureka * 1.08f + wSpeaking +
            wHappy * 1.06f + wEmbarrassed * 0.62f + wTickled * 1.10f + wHit * 0.46f + wLaunching * 0.56f +
            wVision * 0.92f + wWeather * 1.02f + wDizzy * 0.90f + wSleeping * 0.34f
        val mouthHScale = wIdle * (0.97f + 0.03f * sin(t * 2.1f)) + wListening * 0.68f + wThinking * 0.42f +
            wEureka * (1.14f + 0.08f * sin(t * 11f)) + wSpeaking + wHappy * 1.04f + wEmbarrassed * 0.56f +
            wTickled * (1.24f + 0.22f * abs(sin(tickleAge * 15f)) * tickleDecay) + wHit * 0.48f +
            wLaunching * 0.86f + wVision * 0.90f + wWeather * 0.98f + wDizzy * 1.12f + wSleeping * 0.22f
        val speakAdd = speakAmp * speakW
        val feedChew = if (feedAge < 1.35f) abs(sin(feedAge * 17f)) * (1f - feedAge / 1.35f) else 0f
        val mw = geo.mouthW * max(0.2f, mouthWScale + speakAdd * 0.08f + feedChew * 0.10f)
        val mh = geo.mouthH * max(0.2f, mouthHScale + speakAdd * 0.78f + feedChew * 0.52f)
        val mouthWiggleX = sin(t * 9f) * w * 0.006f * wEmbarrassed + sin(hitAge * 60f) * w * 0.004f * hitDecay +
            geo.mouthW * 0.10f * wThinking + sin(t * 3.2f) * w * 0.004f * wThinking
        val mouthWiggleY = sin(t * 12f) * h * 0.008f * tickleDecay - geo.mouthH * 0.05f * wLaunching
        val mcx = geo.mouthCx + ox + mouthWiggleX
        val top = geo.mouthCy + oy - geo.mouthH * 0.5f - (mh - geo.mouthH) * 0.30f + mouthWiggleY
        drawPath(
            path = mouthPath(mcx, top, mw, mh),
            brush = Brush.verticalGradient(
                colors = listOf(palette.bright, palette.core, shade(palette.core, 0.72f)),
                startY = top, endY = top + mh
            )
        )

        // --- Thinking orbit ---
        if (thinkStrength > 0.03f) {
            val center = Offset(cx + ox, geo.eyeY - geo.eyeR * 0.28f + oy)
            val rx = geo.eyeOffset * 0.62f
            val ry = geo.eyeR * 0.42f
            drawOval(
                color = VisageColors.BlueLight.copy(alpha = 0.16f * thinkStrength),
                topLeft = Offset(center.x - rx, center.y - ry),
                size = Size(rx * 2f, ry * 2f),
                style = Stroke(width = minDim * 0.004f)
            )
            for (i in 0 until 3) {
                val a = t * 2.3f + i * (2f * PI.toFloat() / 3f)
                val p = Offset(center.x + cos(a) * rx, center.y + sin(a) * ry)
                val front = 0.55f + 0.45f * ((sin(a) + 1f) / 2f)
                drawCircle(
                    color = VisageColors.BlueLight.copy(alpha = 0.25f * thinkStrength * front),
                    radius = minDim * 0.026f * front, center = p
                )
                drawCircle(
                    color = Color(0xFF9CC0FF).copy(alpha = 0.95f * thinkStrength * front),
                    radius = minDim * 0.011f * front, center = p
                )
            }
        }

        // --- Vision viewfinder and scan line ---
        if (visionStrength > 0.02f) {
            val pad = geo.eyeR * 0.35f
            val left = cx - geo.eyeOffset - geo.eyeR - pad + ox
            val right = cx + geo.eyeOffset + geo.eyeR + pad + ox
            val topEdge = geo.eyeY - geo.eyeR - pad + oy
            val bottom = geo.mouthCy + geo.mouthH * 0.55f + pad + oy
            val corner = min(w * 0.05f, (right - left) * 0.12f)
            val c = VisageColors.BlueLight.copy(alpha = 0.55f * visionStrength)
            val sw = minDim * 0.006f
            drawLine(c, Offset(left, topEdge + corner), Offset(left, topEdge), sw, StrokeCap.Round)
            drawLine(c, Offset(left, topEdge), Offset(left + corner, topEdge), sw, StrokeCap.Round)
            drawLine(c, Offset(right - corner, topEdge), Offset(right, topEdge), sw, StrokeCap.Round)
            drawLine(c, Offset(right, topEdge), Offset(right, topEdge + corner), sw, StrokeCap.Round)
            drawLine(c, Offset(left, bottom - corner), Offset(left, bottom), sw, StrokeCap.Round)
            drawLine(c, Offset(left, bottom), Offset(left + corner, bottom), sw, StrokeCap.Round)
            drawLine(c, Offset(right - corner, bottom), Offset(right, bottom), sw, StrokeCap.Round)
            drawLine(c, Offset(right, bottom), Offset(right, bottom - corner), sw, StrokeCap.Round)
            if (visionAge < 3.4f) {
                val sweep = (visionAge * 0.65f) % 1f
                val sy = topEdge + (bottom - topEdge) * (0.5f - 0.5f * cos(sweep * 2f * PI.toFloat()))
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, VisageColors.Mint.copy(alpha = 0.10f * visionStrength), Color.Transparent),
                        startY = sy - minDim * 0.06f, endY = sy + minDim * 0.06f
                    ),
                    topLeft = Offset(left, sy - minDim * 0.06f),
                    size = Size(right - left, minDim * 0.12f)
                )
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, VisageColors.Mint.copy(alpha = 0.75f * visionStrength), Color.Transparent),
                        startX = left, endX = right
                    ),
                    start = Offset(left, sy), end = Offset(right, sy),
                    strokeWidth = minDim * 0.007f
                )
            }
        }

        // --- Mic-to-camera handoff: focus brackets close around the face as the lens opens. ---
        if (cameraHandoffAge < 0.62f) {
            val progress = (cameraHandoffAge / 0.46f).coerceIn(0f, 1f)
            val eased = progress * progress * (3f - 2f * progress)
            val fade = (1f - cameraHandoffAge / 0.62f).coerceIn(0f, 1f)
            val frameScale = 1.14f - 0.16f * eased
            val left = cx - (geo.eyeOffset + geo.eyeR * 0.92f) * frameScale + ox
            val right = cx + (geo.eyeOffset + geo.eyeR * 0.92f) * frameScale + ox
            val top = geo.eyeY - geo.eyeR * 1.30f * frameScale + oy
            val bottom = geo.eyeY + geo.eyeR * 1.30f * frameScale + oy
            val corner = minDim * 0.055f
            val stroke = minDim * 0.007f
            val focusColor = VisageColors.BlueLight.copy(alpha = 0.82f * fade)
            drawLine(focusColor, Offset(left, top + corner), Offset(left, top), stroke, StrokeCap.Round)
            drawLine(focusColor, Offset(left, top), Offset(left + corner, top), stroke, StrokeCap.Round)
            drawLine(focusColor, Offset(right - corner, top), Offset(right, top), stroke, StrokeCap.Round)
            drawLine(focusColor, Offset(right, top), Offset(right, top + corner), stroke, StrokeCap.Round)
            drawLine(focusColor, Offset(left, bottom - corner), Offset(left, bottom), stroke, StrokeCap.Round)
            drawLine(focusColor, Offset(left, bottom), Offset(left + corner, bottom), stroke, StrokeCap.Round)
            drawLine(focusColor, Offset(right - corner, bottom), Offset(right, bottom), stroke, StrokeCap.Round)
            drawLine(focusColor, Offset(right, bottom), Offset(right, bottom - corner), stroke, StrokeCap.Round)

            val lensCenter = Offset(cx + ox, geo.eyeY + oy)
            val lensRadius = minDim * (0.034f + 0.009f * abs(sin(t * 13f)))
            drawCircle(
                color = VisageColors.Mint.copy(alpha = 0.72f * fade),
                radius = lensRadius * 1.48f,
                center = lensCenter,
                style = Stroke(width = stroke * 0.75f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.76f * fade),
                radius = lensRadius * 0.48f,
                center = lensCenter
            )
            for (i in 0 until 6) {
                val a = t * 2.6f + i * (2f * PI.toFloat() / 6f)
                val dir = Offset(cos(a), sin(a))
                drawLine(
                    color = VisageColors.BlueLight.copy(alpha = 0.72f * fade),
                    start = lensCenter + dir * (lensRadius * 1.72f),
                    end = lensCenter + dir * (lensRadius * 2.20f),
                    strokeWidth = stroke * 0.72f,
                    cap = StrokeCap.Round
                )
            }
            val flashProgress = ((cameraHandoffAge - 0.34f) / 0.20f).coerceIn(0f, 1f)
            val flash = sin(flashProgress * PI.toFloat()) * 0.12f * fade
            if (flash > 0.001f) {
                drawCircle(
                    color = Color.White.copy(alpha = flash),
                    radius = minDim * (0.08f + 0.16f * flashProgress),
                    center = lensCenter
                )
            }
        }

        // --- Hit impact burst ---
        if (hitDecay > 0.02f) {
            val center = Offset(hitX * w, hitY * h)
            val progress = (hitAge / 0.55f).coerceIn(0f, 1f)
            val alpha = (1f - progress) * 0.9f
            val inner = minDim * (0.03f + 0.05f * progress)
            val outer = minDim * (0.09f + 0.13f * progress)
            for (i in 0 until 8) {
                val a = i * PI.toFloat() / 4f + 0.25f
                val dir = Offset(cos(a), sin(a))
                drawLine(
                    color = Color(0xFFFFF1C9).copy(alpha = alpha),
                    start = center + dir * inner,
                    end = center + dir * outer,
                    strokeWidth = minDim * 0.011f * (1f - progress * 0.5f),
                    cap = StrokeCap.Round
                )
            }
            drawCircle(color = Color.White.copy(alpha = alpha * 0.6f), radius = inner * 0.65f, center = center)
        }

        // --- Particles ---
        for (p in particles) {
            val raw = (p.life / p.maxLife).coerceIn(0f, 1f)
            val alpha = raw * raw * (3f - 2f * raw)
            val px = p.x * w
            val py = p.y * h
            val s = p.size * minDim
            val center = Offset(px, py)
            when (p.kind) {
                KIND_HEART -> drawHeartShape(center, s, p.color.copy(alpha = alpha), p.rot)
                KIND_STAR -> drawStarShape(center, s, p.color.copy(alpha = alpha), p.rot)
                KIND_SPARKLE -> drawSparkle(center, s, p.color.copy(alpha = alpha), p.rot)
                KIND_DOT -> {
                    drawCircle(p.color.copy(alpha = 0.25f * alpha), s * 0.9f, center)
                    drawCircle(p.color.copy(alpha = alpha), s * 0.45f, center)
                }
                KIND_STREAK -> drawLine(
                    color = p.color.copy(alpha = 0.55f * alpha),
                    start = center, end = Offset(px, py + s * 3.2f),
                    strokeWidth = s * 0.45f, cap = StrokeCap.Round
                )
            }
        }
    }

    private fun DrawScope.drawCircleEye(center: Offset, rx: Float, ry: Float, alpha: Float, baseEyeR: Float, palette: FacePalette) {
        if (alpha <= 0.01f || rx <= 0.5f || ry <= 0.5f) return
        drawCircle(color = palette.glow.copy(alpha = 0.20f * alpha), radius = max(rx, ry) * 1.28f, center = center)
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(palette.bright, palette.core, shade(palette.core, 0.72f)),
                center = Offset(center.x - rx * 0.35f, center.y - ry * 0.40f),
                radius = max(rx, ry) * 1.9f
            ),
            topLeft = Offset(center.x - rx, center.y - ry),
            size = Size(rx * 2f, ry * 2f),
            alpha = alpha
        )
        if (ry > baseEyeR * 0.35f) {
            drawOval(
                color = Color.White.copy(alpha = 0.15f * alpha),
                topLeft = Offset(center.x - rx * 0.52f, center.y - ry * 0.58f),
                size = Size(rx * 0.55f, ry * 0.34f)
            )
        }
    }

    private fun DrawScope.drawDizzySpiral(center: Offset, radius: Float, color: Color, strength: Float) {
        val path = Path()
        val points = 44
        for (i in 0..points) {
            val progress = i / points.toFloat()
            val angle = progress * 4.4f * PI.toFloat() + dizzyAge * 7f
            val r = radius * (0.08f + progress * 0.78f)
            val point = Offset(center.x + cos(angle) * r, center.y + sin(angle) * r)
            if (i == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
        }
        drawPath(path, color.copy(alpha = strength), style = Stroke(width = radius * 0.14f, cap = StrokeCap.Round))
    }

    private fun DrawScope.drawSleepAccents(cx: Float, geo: FaceGeometry, minDim: Float, strength: Float, time: Float) {
        val eyeR = geo.eyeR
        val moonCenter = Offset(cx - geo.eyeOffset * 0.58f, geo.eyeY - eyeR * 1.16f)
        val moonR = eyeR * 0.22f
        drawArc(
            color = Color(0xFFFFE7A8).copy(alpha = 0.92f * strength),
            startAngle = 48f, sweepAngle = 278f, useCenter = false,
            topLeft = Offset(moonCenter.x - moonR, moonCenter.y - moonR),
            size = Size(moonR * 2f, moonR * 2f),
            style = Stroke(width = max(minDim * 0.004f, eyeR * 0.12f), cap = StrokeCap.Round)
        )
        val shimmer = 0.78f + 0.18f * sin(time * 2.2f)
        drawSparkle(
            Offset(cx - geo.eyeOffset * 1.10f, geo.eyeY - eyeR * 1.48f), eyeR * 0.12f,
            Color.White.copy(alpha = shimmer * strength), time * 0.3f
        )
        drawSparkle(
            Offset(cx - geo.eyeOffset * 0.08f, geo.eyeY - eyeR * 1.78f), eyeR * 0.08f,
            Color(0xFFFFE7A8).copy(alpha = 0.72f * strength), -time * 0.2f
        )
        val zColor = VisageColors.Lavender.copy(alpha = 0.82f * strength)
        drawSleepZ(Offset(cx + geo.eyeOffset + eyeR * 0.76f, geo.eyeY - eyeR * 1.26f), eyeR * 0.36f, zColor, -8f)
        drawSleepZ(
            Offset(cx + geo.eyeOffset + eyeR * 1.18f, geo.eyeY - eyeR * 1.72f + sin(time * 1.8f) * eyeR * 0.05f),
            eyeR * 0.25f, zColor.copy(alpha = 0.62f * strength), 7f
        )
    }

    private fun DrawScope.drawSleepZ(center: Offset, size: Float, color: Color, angle: Float) {
        val path = Path().apply {
            moveTo(center.x - size * 0.45f, center.y - size * 0.38f)
            lineTo(center.x + size * 0.45f, center.y - size * 0.38f)
            lineTo(center.x - size * 0.45f, center.y + size * 0.38f)
            lineTo(center.x + size * 0.45f, center.y + size * 0.38f)
        }
        rotate(angle, pivot = center) {
            drawPath(path, color, style = Stroke(width = size * 0.16f, cap = StrokeCap.Round))
        }
    }

    private fun shade(color: Color, factor: Float): Color = Color(
        red = (color.red * factor).coerceIn(0f, 1f),
        green = (color.green * factor).coerceIn(0f, 1f),
        blue = (color.blue * factor).coerceIn(0f, 1f),
        alpha = color.alpha
    )

    private fun DrawScope.drawCensorEye(center: Offset, radius: Float, strength: Float) {
        drawCircle(
            color = Color(0xFFFF3B30).copy(alpha = 0.30f * strength),
            radius = radius * 1.35f,
            center = center
        )
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFD166), Color(0xFFFF6938), Color(0xFFE52C3F)),
                center = Offset(center.x - radius * 0.22f, center.y - radius * 0.30f),
                radius = radius * 1.65f
            ),
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2f, radius * 2f),
            alpha = strength
        )
    }

    private fun mouthPath(cx: Float, top: Float, w: Float, h: Float): Path {
        val r = w * 0.5f
        val straight = h * 0.42f
        val p = Path()
        p.moveTo(cx - r, top)
        p.lineTo(cx + r, top)
        p.lineTo(cx + r, top + straight)
        p.cubicTo(cx + r, top + h * 0.80f, cx + w * 0.26f, top + h, cx, top + h)
        p.cubicTo(cx - w * 0.26f, top + h, cx - r, top + h * 0.80f, cx - r, top + straight)
        p.close()
        return p
    }

    private fun DrawScope.drawHeartShape(center: Offset, size: Float, color: Color, rotationDeg: Float) {
        val s = size
        val path = Path().apply {
            moveTo(center.x, center.y + s * 0.55f)
            cubicTo(center.x - s * 0.95f, center.y - s * 0.05f, center.x - s * 0.55f, center.y - s * 0.85f, center.x, center.y - s * 0.30f)
            cubicTo(center.x + s * 0.55f, center.y - s * 0.85f, center.x + s * 0.95f, center.y - s * 0.05f, center.x, center.y + s * 0.55f)
            close()
        }
        rotate(rotationDeg, pivot = center) { drawPath(path, color = color) }
    }

    private fun DrawScope.drawStarShape(center: Offset, radius: Float, color: Color, rotationDeg: Float) {
        val path = Path()
        val points = 5
        for (i in 0 until points * 2) {
            val r = if (i % 2 == 0) radius else radius * 0.45f
            val a = -PI.toFloat() / 2f + i * PI.toFloat() / points
            val x = center.x + cos(a) * r
            val y = center.y + sin(a) * r
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        rotate(rotationDeg, pivot = center) { drawPath(path, color = color) }
    }

    private fun DrawScope.drawSparkle(center: Offset, radius: Float, color: Color, rotationDeg: Float) {
        rotate(rotationDeg, pivot = center) {
            val path = Path().apply {
                moveTo(center.x, center.y - radius)
                quadraticBezierTo(center.x + radius * 0.18f, center.y - radius * 0.18f, center.x + radius, center.y)
                quadraticBezierTo(center.x + radius * 0.18f, center.y + radius * 0.18f, center.x, center.y + radius)
                quadraticBezierTo(center.x - radius * 0.18f, center.y + radius * 0.18f, center.x - radius, center.y)
                quadraticBezierTo(center.x - radius * 0.18f, center.y - radius * 0.18f, center.x, center.y - radius)
                close()
            }
            drawPath(path, color = color)
        }
    }
}

// ---------------------------------------------------------------------------------------
// Composable: 60 fps render loop + touch sensor gestures
// ---------------------------------------------------------------------------------------

@Composable
fun FaceCanvas(
    mode: VisageMode,
    expression: FaceExpression,
    event: FaceEvent?,
    palette: FacePalette,
    mouthAmplitude: StateFlow<Float>,
    onTap: (Float, Float) -> Unit,
    onMouthTap: (Float, Float) -> Unit,
    onPet: (Float, Float) -> Unit,
    onHeadPet: (Float, Float) -> Unit,
    onCheekSwipe: (Float, Float) -> Unit,
    onHeadSwipe: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val animator = remember { FaceAnimator() }
    val latestMode by rememberUpdatedState(mode)
    val latestExpression by rememberUpdatedState(expression)
    val mouthAmplitudeValue by mouthAmplitude.collectAsStateWithLifecycle()
    val latestMouthAmplitude by rememberUpdatedState(mouthAmplitudeValue)
    val latestOnHeadPet by rememberUpdatedState(onHeadPet)

    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (isActive) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
            last = now
            animator.update(dt, latestMode, latestExpression, latestMouthAmplitude)
        }
    }

    LaunchedEffect(event?.id) {
        if (event != null) animator.onEvent(event)
    }

    val haptic = LocalHapticFeedback.current
    val latestOnTap by rememberUpdatedState(onTap)
    val latestOnMouthTap by rememberUpdatedState(onMouthTap)
    val latestOnPet by rememberUpdatedState(onPet)
    val latestOnCheek by rememberUpdatedState(onCheekSwipe)
    val latestOnHead by rememberUpdatedState(onHeadSwipe)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val start = down.position
                    val width = size.width.toFloat().coerceAtLeast(1f)
                    val height = size.height.toFloat().coerceAtLeast(1f)
                    val pointer = down.id
                    var lastPos = start
                    var holdDurationMs = 0L
                    var dragging = false
                    while (true) {
                        val ev = awaitPointerEvent()
                        val change = ev.changes.firstOrNull { it.id == pointer } ?: break
                        lastPos = change.position
                        holdDurationMs = (change.uptimeMillis - down.uptimeMillis).coerceAtLeast(0L)
                        if (!change.pressed) break
                        if (!dragging && (change.position - start).getDistance() > viewConfiguration.touchSlop) {
                            dragging = true
                        }
                        if (dragging) change.consume()
                    }
                    val dx = lastPos.x - start.x
                    val dy = lastPos.y - start.y
                    val dist = hypot(dx, dy)
                    val nx = ((start.x / width) - 0.5f) * 2f
                    val ny = ((start.y / height) - 0.5f) * 2f
                    val geo = faceGeometry(width, height)
                    val isHead = isHeadTouch(start.y, geo.eyeY + geo.eyeR * 0.35f)
                    val mouthTouch = isMouthTouch(start.x, start.y, geo.mouthCx, geo.mouthCy, geo.mouthW, geo.mouthH)
                    val cheekTouch = start.y > geo.eyeY + geo.eyeR * 0.35f &&
                        abs(start.x - geo.mouthCx) > geo.mouthW * 0.62f

                    if (shouldPetFromHold(holdDurationMs, cheekTouch, dragging, isHead)) {
                        // A stationary hold on either cheek or the head is gentle petting.
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (isHead) latestOnHeadPet(nx, ny) else latestOnPet(nx, ny)
                    } else if (!dragging && dist < 24.dp.toPx()) {
                        // Only a short tap on the mouth is a feeding gesture; all other taps retain their behavior.
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (!isHead && mouthTouch && holdDurationMs < CHEEK_PET_HOLD_MS) latestOnMouthTap(nx, ny)
                        else if (isHead) latestOnHead(nx, ny) else latestOnTap(nx, ny)
                    } else if (dist >= 56.dp.toPx()) {
                        if (isHead) {
                            // Swiping the head / forehead also tickles.
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            latestOnHead(nx, ny)
                        } else {
                            // 2. Swipe on a cheek (outside the mouth, mostly horizontal) = embarrassed.
                            val outsideMouth = abs(start.x - geo.mouthCx) > geo.mouthW * 0.62f
                            if (outsideMouth && abs(dx) > abs(dy) * 0.55f) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                latestOnCheek(nx, ny)
                            }
                        }
                    }
                }
            }
    ) {
        // Reading the tick state inside draw schedules a redraw without recomposing.
        animator.tick
        with(animator) {
            drawFace(size.width, size.height, palette)
        }
    }
}

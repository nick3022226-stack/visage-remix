package com.nixpix.visage.util

import kotlin.math.sqrt

/** Detects deliberate back-and-forth motion while filtering single jolts and sensor noise. */
class PhoneShakeDetector(
    private val impulseThreshold: Float = 13.5f,
    private val pulseWindowMs: Long = 700L,
    private val minimumPulseGapMs: Long = 90L,
    private val cooldownMs: Long = 1_800L
) {
    private var previousX: Float? = null
    private var previousY: Float? = null
    private var previousZ: Float? = null
    private var firstPulseAt: Long? = null
    private var lastPulseAt: Long? = null
    private var lastShakeAt: Long? = null

    /** [nowMs] must be a monotonic timestamp, such as SystemClock.elapsedRealtime(). */
    fun onAcceleration(x: Float, y: Float, z: Float, nowMs: Long): Boolean {
        val oldX = previousX
        val oldY = previousY
        val oldZ = previousZ
        previousX = x
        previousY = y
        previousZ = z
        if (oldX == null || oldY == null || oldZ == null) return false

        val lastShake = lastShakeAt
        if (lastShake != null && nowMs - lastShake < cooldownMs) return false
        val dx = x - oldX
        val dy = y - oldY
        val dz = z - oldZ
        val impulse = sqrt(dx * dx + dy * dy + dz * dz)
        if (impulse < impulseThreshold) return false

        val first = firstPulseAt
        val last = lastPulseAt
        if (first == null || nowMs - first > pulseWindowMs || (last != null && nowMs - last < minimumPulseGapMs)) {
            firstPulseAt = nowMs
            lastPulseAt = nowMs
            return false
        }

        lastPulseAt = nowMs
        lastShakeAt = nowMs
        firstPulseAt = null
        lastPulseAt = null
        return true
    }

    /** Drop the previous sensor sample across lifecycle pauses, preserving the cooldown. */
    fun reset() {
        previousX = null
        previousY = null
        previousZ = null
        firstPulseAt = null
        lastPulseAt = null
    }
}

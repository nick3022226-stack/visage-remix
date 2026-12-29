package com.nixpix.visage.ui

internal const val CHEEK_PET_HOLD_MS = 520L

internal fun isHeadTouch(startY: Float, headBoundaryY: Float): Boolean = startY < headBoundaryY

internal fun shouldPetFromHold(
    durationMs: Long,
    isCheek: Boolean,
    dragged: Boolean,
    isHead: Boolean = false
): Boolean =
    (isCheek || isHead) && !dragged && durationMs >= CHEEK_PET_HOLD_MS

internal fun isMouthTouch(x: Float, y: Float, mouthCx: Float, mouthCy: Float, mouthW: Float, mouthH: Float): Boolean {
    if (mouthW <= 0f || mouthH <= 0f) return false
    val nx = (x - mouthCx) / (mouthW * 0.72f)
    val ny = (y - mouthCy) / (mouthH * 0.90f)
    return nx * nx + ny * ny <= 1f
}

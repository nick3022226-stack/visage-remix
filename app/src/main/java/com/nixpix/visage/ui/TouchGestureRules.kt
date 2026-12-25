package com.nixpix.visage.ui

internal const val CHEEK_PET_HOLD_MS = 520L

internal fun shouldPetFromHold(durationMs: Long, isCheek: Boolean, dragged: Boolean): Boolean =
    isCheek && !dragged && durationMs >= CHEEK_PET_HOLD_MS

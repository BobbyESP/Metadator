/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.backdrop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalInspectionMode
import kotlin.math.PI

/**
 * Drives the backdrop's drift clock, running while audio plays and coasting to a stop when paused
 * so no frames are requested at rest.
 */
@Stable
internal class BackdropDrift {
    var timeSeconds by mutableFloatStateOf(INITIAL_TIME_SECONDS)
        private set

    private var speed = 0f

    /**
     * Advances the clock by [elapsedMs] toward [targetSpeed] (0 or 1), returning false once at
     * rest.
     */
    fun step(elapsedMs: Float, targetSpeed: Float): Boolean {
        val clampedMs = elapsedMs.coerceIn(0f, MAX_FRAME_STEP_MS)
        val rampMs = if (targetSpeed > speed) SPEED_UP_MS else SLOW_DOWN_MS
        val step = clampedMs / rampMs
        speed =
            if (targetSpeed > speed) (speed + step).coerceAtMost(targetSpeed)
            else (speed - step).coerceAtLeast(targetSpeed)
        if (speed <= 0f && targetSpeed <= 0f) return false
        timeSeconds = (timeSeconds + (clampedMs * speed) / 1_000f) % WRAP_SECONDS
        return true
    }
}

@Composable
internal fun rememberBackdropDrift(isPlaying: Boolean): BackdropDrift {
    val drift = remember { BackdropDrift() }
    val inspection = LocalInspectionMode.current
    LaunchedEffect(drift, isPlaying, inspection) {
        if (inspection) return@LaunchedEffect
        val target = if (isPlaying) 1f else 0f
        var lastNanos = withFrameNanos { it }
        while (true) {
            val nowNanos = withFrameNanos { it }
            val elapsedMs = ((nowNanos - lastNanos) / NANOS_PER_MS).toFloat()
            lastNanos = nowNanos
            if (!drift.step(elapsedMs, target)) break
        }
    }
    return drift
}

private const val NANOS_PER_MS = 1_000_000.0
private const val MAX_FRAME_STEP_MS = 64f
private const val SPEED_UP_MS = 900f
private const val SLOW_DOWN_MS = 1_200f
private const val INITIAL_TIME_SECONDS = 4.2f

/** A large multiple of 2π, so that wrapping around does not show. */
private const val WRAP_SECONDS = (2.0 * PI * 1_000.0).toFloat()

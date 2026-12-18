/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalInspectionMode
import com.bobbyesp.metadator.feature.lyrics.state.PreviewTransport
import com.bobbyesp.metadator.lyrics.api.format.Lrc
import com.bobbyesp.metadator.lyrics.api.format.TimestampPrecision
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Draw-phase interpolated audio clock supporting variable playback speeds (`0.5×`–`1.25×`).
 *
 * Read [positionMs] strictly inside draw/placement phases so Review and Sync previews stay smooth
 * without recomposing every frame.
 */
@Stable
internal class PreviewPlaybackClock(initialMs: Long) {
    var positionMs by mutableLongStateOf(initialMs)
        private set

    private var exactMs = initialMs.toDouble()
    private var driftMs = 0.0

    fun report(reportedMs: Long, running: Boolean) {
        val drift = reportedMs - exactMs
        if (running && abs(drift) < SNAP_MS) {
            driftMs = drift
        } else {
            driftMs = 0.0
            exactMs = reportedMs.toDouble()
            positionMs = reportedMs
        }
    }

    fun advance(elapsedMs: Double, speed: Float) {
        val clamped = elapsedMs.coerceIn(0.0, MAX_FRAME_STEP_MS) * speed
        val correction = driftMs * min(1.0, elapsedMs.coerceIn(0.0, MAX_FRAME_STEP_MS) / BLEND_MS)
        driftMs -= correction
        exactMs = (exactMs + clamped + correction).coerceAtLeast(0.0)
        positionMs = exactMs.toLong()
    }

    private companion object {
        const val SNAP_MS = 350.0
        const val BLEND_MS = 180.0
        const val MAX_FRAME_STEP_MS = 100.0
    }
}

@Composable
internal fun rememberPreviewPlaybackClock(
    playback: PreviewTransport,
    positionMs: () -> Long,
): PreviewPlaybackClock {
    val clock = remember { PreviewPlaybackClock(positionMs()) }
    val running = playback.isPlaying && !playback.isBuffering
    val inspection = LocalInspectionMode.current
    LaunchedEffect(clock, running) {
        snapshotFlow(positionMs).collect { clock.report(it, running) }
    }
    LaunchedEffect(clock, running, playback.speed, inspection) {
        if (!running || inspection) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            clock.advance((now - last) / NANOS_PER_MS, playback.speed)
            last = now
        }
    }
    return clock
}

internal fun formatCentiseconds(millis: Long): String =
    Lrc.formatTimestamp(millis, TimestampPrecision.Centiseconds)

internal fun formatMinutesSeconds(millis: Long): String {
    val totalSec = (millis.coerceAtLeast(0L) / 1000L)
    return String.format(Locale.ROOT, "%02d:%02d", totalSec / 60L, totalSec % 60L)
}

/** Parses `mm:ss.xx`, `mm:ss`, `hh:mm:ss.xxx`, or plain milliseconds/seconds (`12.5`) into ms. */
internal fun parseTimestampInput(raw: String): Long? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    if (':' in text) {
        val parts = text.split(':')
        if (parts.size !in 2..3) return null
        var totalSeconds = 0.0
        for (part in parts) {
            val v = part.toDoubleOrNull() ?: return null
            if (v < 0.0) return null
            totalSeconds = totalSeconds * 60.0 + v
        }
        return (totalSeconds * 1000.0).roundToLong()
    }
    val seconds = text.toDoubleOrNull() ?: return null
    if (seconds < 0.0) return null
    return (seconds * 1000.0).roundToLong()
}

private const val NANOS_PER_MS = 1_000_000.0

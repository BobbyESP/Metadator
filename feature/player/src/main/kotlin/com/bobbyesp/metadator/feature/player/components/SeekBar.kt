/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.bobbyesp.metadator.core.common.formatDuration
import com.bobbyesp.metadator.player.api.PlaybackState
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/**
 * The position in the song, as a wave that moves while it plays and lies flat while it is paused or
 * being dragged.
 *
 * @param positionMs where the song is, read here so that only this follows it
 * @param interactive false while hidden, so that a tap meant to bring the controls back does not
 *   also seek
 */
@Composable
internal fun SeekBar(
    playback: PlaybackState,
    positionMs: () -> Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    showTimes: Boolean = true,
    interactive: Boolean = true,
) {
    val state = rememberSliderState()
    val progress =
        if (playback.durationMs <= 0) 0f
        else (positionMs().toFloat() / playback.durationMs).coerceIn(0f, 1f)
    // Where the user let go, until the player reports it. Without it the thumb jumps back to the
    // old position for as long as the seek takes.
    var sought by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(progress, state.isDragging, sought) {
        val target = sought
        if (target != null && abs(progress - target) < SEEK_TOLERANCE) sought = null
        if (!state.isDragging && sought == null) state.value = progress
    }
    LaunchedEffect(sought) {
        if (sought != null) {
            delay(SEEK_TIMEOUT_MS.milliseconds)
            sought = null
        }
    }

    val waving = playback.isPlaying && !state.isDragging
    Column(modifier) {
        Slider(
            state = state,
            onValueChange = { if (interactive) state.value = it },
            onValueChangeFinished = {
                if (interactive) {
                    sought = state.value
                    onSeek((state.value * playback.durationMs).toLong())
                }
            },
            enabled = playback.durationMs > 0,
            track = { slider ->
                LinearWavyProgressIndicator(
                    progress = { slider.coercedValueAsFraction },
                    modifier = Modifier.fillMaxWidth(),
                    amplitude = { if (waving) 1f else 0f },
                )
            },
        )
        if (showTimes) {
            Row(Modifier.fillMaxWidth()) {
                Text(
                    formatDuration((state.value * playback.durationMs).toLong()),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    formatDuration(playback.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private const val SEEK_TOLERANCE = 0.02f
private const val SEEK_TIMEOUT_MS = 1_500L

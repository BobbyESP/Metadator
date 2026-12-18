/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.input.ActionChip
import com.bobbyesp.metadator.core.designsystem.component.input.ToggleChip
import com.bobbyesp.metadator.core.designsystem.component.surface.ActionMenu
import com.bobbyesp.metadator.core.designsystem.component.surface.MenuAction
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.editor.LyricsSync
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Preview
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Sync
import com.bobbyesp.metadator.feature.lyrics.state.PreviewTransport
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val SpeedPresets = listOf(0.5f, 0.75f, 1.0f, 1.25f)

/** The player's full controls, shown while it is expanded. */
@Composable
internal fun TransportControls(
    playback: PreviewTransport,
    clock: PreviewPlaybackClock,
    lines: List<LyricLineEntry>,
    sync: SyncPlayerExtras?,
    compact: Boolean,
    onIntent: (LyricsEditorIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement =
            Arrangement.spacedBy(if (compact) Spacing.extraSmall else Spacing.small),
    ) {
        SeekBar(playback, clock, lines, onSeekTo = { onIntent(Preview.SeekTo(it)) })
        SeekButtons(onSeekBy = { onIntent(Preview.SeekBy(it)) })
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
            verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
        ) {
            SpeedChip(playback.speed, onSetSpeed = { onIntent(Preview.SetSpeed(it)) })
            if (sync != null) {
                ToggleChip(
                    selected = sync.loopActiveLine,
                    onClick = { onIntent(Sync.ToggleLoopActiveLine) },
                    label = stringResource(R.string.sync_loop_line),
                    icon = Icons.Rounded.RepeatOne,
                )
            }
        }
        if (sync != null) {
            TapLatency(sync.tapOffsetMs, onChange = { onIntent(Sync.SetTapOffsetMs(it)) })
        }
    }
}

/** A seek slider over the start of every timed line and the looped range. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeekBar(
    playback: PreviewTransport,
    clock: PreviewPlaybackClock,
    lines: List<LyricLineEntry>,
    onSeekTo: (Long) -> Unit,
) {
    val durationMs = playback.durationMs.coerceAtLeast(1L)
    val sliderState = rememberSliderState()
    LaunchedEffect(sliderState, clock, durationMs) {
        snapshotFlow { clock.positionMs }
            .collect { ms ->
                if (!sliderState.isDragging) {
                    sliderState.value = (ms.toFloat() / durationMs).coerceIn(0f, 1f)
                }
            }
    }
    val markerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    val loopColor = MaterialTheme.colorScheme.tertiary
    Box(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier =
                Modifier.fillMaxWidth()
                    .height(10.dp)
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = Spacing.small)
        ) {
            if (playback.durationMs <= 0L) return@Canvas
            playback.loopRange?.let { range ->
                val startX = (range.first.toFloat() / durationMs).coerceIn(0f, 1f) * size.width
                val endX = (range.last.toFloat() / durationMs).coerceIn(0f, 1f) * size.width
                drawLine(
                    color = loopColor,
                    start = Offset(startX, size.height / 2f),
                    end = Offset(endX, size.height / 2f),
                    strokeWidth = 4.dp.toPx(),
                )
            }
            lines.forEach { line ->
                val start = line.startMs ?: return@forEach
                val x = (start.toFloat() / durationMs).coerceIn(0f, 1f) * size.width
                drawLine(
                    color = markerColor,
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 1.5.dp.toPx(),
                )
            }
        }
        Slider(
            state = sliderState,
            onValueChange = { sliderState.value = it },
            onValueChangeFinished = { onSeekTo((sliderState.value * durationMs).roundToLong()) },
            enabled = playback.durationMs > 0L,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SeekButtons(onSeekBy: (Long) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalIconButton(
            onClick = { onSeekBy(-5_000L) },
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(Icons.Rounded.Replay5, stringResource(R.string.seek_back_5s))
        }
        SeekTextButton("-2s", stringResource(R.string.seek_back_2s)) { onSeekBy(-2_000L) }
        SeekTextButton("+2s", stringResource(R.string.seek_forward_2s)) { onSeekBy(2_000L) }
        FilledTonalIconButton(
            onClick = { onSeekBy(5_000L) },
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(Icons.Rounded.Forward5, stringResource(R.string.seek_forward_5s))
        }
    }
}

@Composable
private fun SeekTextButton(text: String, description: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        Text(text, style = LocalTextStyle.current.merge(TabularNumbers))
    }
}

@Composable
private fun SpeedChip(speed: Float, onSetSpeed: (Float) -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        ActionChip(
            onClick = { menuOpen = true },
            label = "${speed}×",
            icon = Icons.Rounded.Speed,
            opensMenu = true,
        )
        ActionMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            actions =
                SpeedPresets.map { preset ->
                    MenuAction(
                        text = "${preset}×",
                        icon = Icons.Rounded.Speed,
                        onClick = { onSetSpeed(preset) },
                    )
                },
        )
    }
}

/**
 * The tap reaction compensation. Dragging moves only this slider, and the value is kept once the
 * drag ends.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TapLatency(offsetMs: Int, onChange: (Int) -> Unit) {
    val maxMs = LyricsSync.MAX_TAP_OFFSET_MS
    val steps = maxMs / TapStepMs - 1
    val fraction = (offsetMs.toFloat() / maxMs).coerceIn(0f, 1f)
    val sliderState = rememberSliderState(steps = steps)
    LaunchedEffect(fraction, sliderState.isDragging) {
        if (!sliderState.isDragging) sliderState.value = fraction
    }
    val displayedMs =
        ((sliderState.value * maxMs / TapStepMs).roundToInt() * TapStepMs).coerceIn(0, maxMs)
    val title = stringResource(R.string.sync_tap_latency_title)
    Column(modifier = Modifier.padding(top = Spacing.small)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(R.string.ms_value, displayedMs),
                style = MaterialTheme.typography.titleSmallEmphasized.merge(TabularNumbers),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            stringResource(R.string.sync_tap_latency_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            state = sliderState,
            onValueChange = { sliderState.value = it },
            onValueChangeFinished = { onChange(displayedMs) },
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}

private const val TapStepMs = 10

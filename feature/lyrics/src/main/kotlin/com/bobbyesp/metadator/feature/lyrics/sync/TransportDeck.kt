/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.sync

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.ActionChip
import com.bobbyesp.metadator.core.designsystem.component.ActionMenu
import com.bobbyesp.metadator.core.designsystem.component.MenuAction
import com.bobbyesp.metadator.core.designsystem.component.ToggleChip
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.formatCentiseconds
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import com.bobbyesp.metadator.player.api.PreviewPlaybackState
import kotlin.math.roundToLong

private val SpeedPresets = listOf(0.5f, 0.75f, 1.0f, 1.25f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransportDeck(
    playback: PreviewPlaybackState,
    lines: List<LyricLineEntry>,
    loopActiveLine: Boolean,
    tapOffsetMs: Int,
    compact: Boolean,
    onPlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onToggleLoopLine: () -> Unit,
    onOpenOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var speedMenuOpen by remember { mutableStateOf(false) }

    val durationMs = playback.durationMs.coerceAtLeast(1L)
    val liveMs = playback.positionMs
    val targetFraction = (liveMs.toFloat() / durationMs).coerceIn(0f, 1f)
    val sliderState = rememberSliderState()
    LaunchedEffect(targetFraction, sliderState.isDragging) {
        if (!sliderState.isDragging) sliderState.value = targetFraction
    }
    val displayedMs =
        if (sliderState.isDragging) (sliderState.value * durationMs).roundToLong() else liveMs

    val markerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    val loopColor = MaterialTheme.colorScheme.tertiary

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(
                        horizontal = Spacing.medium,
                        vertical = if (compact) Spacing.small else Spacing.medium,
                    ),
            verticalArrangement =
                Arrangement.spacedBy(if (compact) Spacing.extraSmall else Spacing.small),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    formatCentiseconds(displayedMs),
                    style =
                        MaterialTheme.typography.titleMediumEmphasized.merge(
                            TextStyle(fontFeatureSettings = "tnum")
                        ),
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    formatCentiseconds(playback.durationMs),
                    style =
                        MaterialTheme.typography.labelLarge.merge(
                            TextStyle(fontFeatureSettings = "tnum")
                        ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Box(modifier = Modifier.fillMaxWidth()) {
                Canvas(
                    modifier =
                        Modifier.fillMaxWidth()
                            .height(10.dp)
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = Spacing.small)
                ) {
                    if (playback.durationMs > 0L) {
                        val range = playback.loopRange
                        if (range != null) {
                            val startX =
                                (range.first.toFloat() / durationMs).coerceIn(0f, 1f) * size.width
                            val endX =
                                (range.last.toFloat() / durationMs).coerceIn(0f, 1f) * size.width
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
                }
                Slider(
                    state = sliderState,
                    onValueChange = { sliderState.value = it },
                    onValueChangeFinished = {
                        onSeekTo((sliderState.value * durationMs).roundToLong())
                    },
                    enabled = playback.durationMs > 0L,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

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
                TextButton(onClick = { onSeekBy(-2_000L) }) {
                    Text("-2s")
                }
                FilledIconButton(
                    onClick = onPlayPause,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(if (compact) 48.dp else 56.dp),
                ) {
                    Icon(
                        if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription =
                            stringResource(
                                if (playback.isPlaying) CoreUiR.string.pause
                                else CoreUiR.string.play
                            ),
                    )
                }
                TextButton(onClick = { onSeekBy(2_000L) }) {
                    Text("+2s")
                }
                FilledTonalIconButton(
                    onClick = { onSeekBy(5_000L) },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.Forward5, stringResource(R.string.seek_forward_5s))
                }
            }

            if (!compact) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                    verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
                ) {
                    Box {
                        ActionChip(
                            onClick = { speedMenuOpen = true },
                            label = "${playback.speed}×",
                            icon = Icons.Rounded.Speed,
                            opensMenu = true,
                        )
                        ActionMenu(
                            expanded = speedMenuOpen,
                            onDismissRequest = { speedMenuOpen = false },
                            actions =
                                SpeedPresets.map { speed ->
                                    MenuAction(
                                        text = "${speed}×",
                                        icon = Icons.Rounded.Speed,
                                        onClick = { onSetSpeed(speed) },
                                    )
                                },
                        )
                    }
                    ToggleChip(
                        selected = loopActiveLine,
                        onClick = onToggleLoopLine,
                        label = stringResource(R.string.sync_loop_line),
                        icon = Icons.Rounded.RepeatOne,
                    )
                    ActionChip(
                        onClick = onOpenOptions,
                        label =
                            if (tapOffsetMs > 0)
                                stringResource(R.string.sync_latency_badge, tapOffsetMs)
                            else stringResource(R.string.sync_latency_zero),
                        icon = Icons.Rounded.Tune,
                    )
                }
            }
        }
    }
}

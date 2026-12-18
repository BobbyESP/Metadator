/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.BlurDefaults
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Preview
import com.bobbyesp.metadator.feature.lyrics.state.PreviewTransport
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry

/** The controls only Sync shows, since only there a line is active and taps are timed. */
@Immutable internal class SyncPlayerExtras(val loopActiveLine: Boolean, val tapOffsetMs: Int)

/**
 * The preview player every tab shares. Collapsed it is a thin bar with play, the time and a
 * progress line. Tapping it unfolds the full controls. Without [onExpandedChange] it always shows
 * them, for a side column that has the room.
 */
@Composable
internal fun PreviewPlayer(
    playback: PreviewTransport,
    clock: PreviewPlaybackClock,
    lines: List<LyricLineEntry>,
    expanded: Boolean,
    onExpandedChange: ((Boolean) -> Unit)?,
    onIntent: (LyricsEditorIntent) -> Unit,
    modifier: Modifier = Modifier,
    sync: SyncPlayerExtras? = null,
    compact: Boolean = false,
    floating: Boolean = false,
) {
    val shape = MaterialTheme.shapes.extraLarge
    val motion = MaterialTheme.motionScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = if (floating && !BlurDefaults.isHaloAvailable) FallbackShadow else 0.dp,
    ) {
        Column {
            PlayerHeader(
                playback = playback,
                clock = clock,
                expanded = expanded,
                onExpandedChange = onExpandedChange,
                onPlayPause = { onIntent(Preview.PlayPause) },
            )
            AnimatedVisibility(
                visible = !expanded,
                enter =
                    expandVertically(motion.defaultSpatialSpec()) +
                        fadeIn(motion.defaultEffectsSpec()),
                exit =
                    shrinkVertically(motion.defaultSpatialSpec()) +
                        fadeOut(motion.fastEffectsSpec()),
            ) {
                ProgressLine(playback.durationMs, clock, playback.loopRange)
            }
            AnimatedVisibility(
                visible = expanded,
                enter =
                    expandVertically(motion.defaultSpatialSpec()) +
                        fadeIn(motion.defaultEffectsSpec()),
                exit =
                    shrinkVertically(motion.defaultSpatialSpec()) +
                        fadeOut(motion.fastEffectsSpec()),
            ) {
                TransportControls(
                    playback = playback,
                    clock = clock,
                    lines = lines,
                    sync = sync,
                    compact = compact,
                    onIntent = onIntent,
                    modifier =
                        Modifier.then(
                                if (compact) {
                                    Modifier.heightIn(max = CompactControlsHeight)
                                        .verticalScroll(rememberScrollState())
                                } else Modifier
                            )
                            .padding(
                                start = Spacing.medium,
                                end = Spacing.medium,
                                bottom = if (compact) Spacing.small else Spacing.medium,
                            ),
                )
            }
        }
    }
}

@Composable
private fun PlayerHeader(
    playback: PreviewTransport,
    clock: PreviewPlaybackClock,
    expanded: Boolean,
    onExpandedChange: ((Boolean) -> Unit)?,
    onPlayPause: () -> Unit,
) {
    val toggleLabel =
        stringResource(
            if (expanded) R.string.player_hide_controls else R.string.player_show_controls
        )
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .then(
                    if (onExpandedChange == null) Modifier
                    else
                        Modifier.clickable(onClickLabel = toggleLabel, role = Role.Button) {
                            onExpandedChange(!expanded)
                        }
                )
                .heightIn(min = HeaderHeight)
                .padding(horizontal = Spacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        FilledIconButton(
            onClick = onPlayPause,
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription =
                    stringResource(
                        if (playback.isPlaying) CoreUiR.string.pause else CoreUiR.string.play
                    ),
            )
        }
        val timeStyle = MaterialTheme.typography.titleSmallEmphasized
        PlaybackTimeText(
            positionMs = { clock.positionMs },
            style = timeStyle,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            "/ ${formatCentiseconds(playback.durationMs)}",
            style = MaterialTheme.typography.labelLarge.merge(TabularNumbers),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        if (onExpandedChange != null) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(
                    if (expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                    contentDescription = null,
                )
            }
        }
    }
}

/** Drawn rather than a progress indicator so the moving position never reaches semantics. */
@Composable
internal fun ProgressLine(
    durationMs: Long,
    clock: PreviewPlaybackClock,
    loopRange: LongRange? = null,
    modifier: Modifier = Modifier,
) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val progress = MaterialTheme.colorScheme.primary
    val loopColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)
    Box(
        modifier
            .fillMaxWidth()
            .padding(start = Spacing.large, end = Spacing.large, bottom = Spacing.small)
            .height(ProgressHeight)
            .drawBehind {
                val y = size.height / 2f
                val stroke = size.height
                val start = stroke / 2f
                val end = size.width - stroke / 2f
                drawLine(track, Offset(start, y), Offset(end, y), stroke, StrokeCap.Round)
                if (durationMs <= 0L) return@drawBehind
                val span = (end - start).coerceAtLeast(0f)
                loopRange?.let { range ->
                    val loopStart =
                        start + span * (range.first.toFloat() / durationMs).coerceIn(0f, 1f)
                    val loopEnd =
                        start + span * (range.last.toFloat() / durationMs).coerceIn(0f, 1f)
                    if (loopEnd > loopStart) {
                        drawLine(
                            loopColor,
                            Offset(loopStart, y),
                            Offset(loopEnd, y),
                            stroke,
                            StrokeCap.Round,
                        )
                    }
                }
                val fraction = (clock.positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                if (fraction > 0f) {
                    val x = start + span * fraction
                    drawLine(progress, Offset(start, y), Offset(x, y), stroke, StrokeCap.Round)
                }
            }
    )
}

private val HeaderHeight = 56.dp
private val ProgressHeight = 4.dp
private val FallbackShadow = 3.dp
private val CompactControlsHeight = 200.dp

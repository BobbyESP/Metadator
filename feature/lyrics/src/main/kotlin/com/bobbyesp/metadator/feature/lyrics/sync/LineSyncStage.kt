/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.sync

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.component.PlayingBars
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.editor.LyricsSync
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.PreviewPlaybackClock
import com.bobbyesp.metadator.feature.lyrics.components.Reserve
import com.bobbyesp.metadator.feature.lyrics.components.TabularNumbers
import com.bobbyesp.metadator.feature.lyrics.components.TimePlaceholder
import com.bobbyesp.metadator.feature.lyrics.components.TimeReserve
import com.bobbyesp.metadator.feature.lyrics.components.formatCentiseconds
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import kotlin.math.roundToInt

/**
 * Clean line-by-line sync stage with constant row heights, live audio playhead indicator, and
 * viewport-centered auto-scroll around the active sync cursor.
 */
@Composable
internal fun LineSyncStage(
    lines: List<LyricLineEntry>,
    activeLineIndex: Int,
    clock: PreviewPlaybackClock,
    isPlaybackRunning: Boolean,
    onSelectLine: (Int) -> Unit,
    onSeekTo: (Long) -> Unit,
    blurSource: BlurSource?,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val shapeSet = GroupShapes.listItemShapeSet()
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    val playingLineIndex by
        remember(lines, clock) {
            derivedStateOf { LyricsSync.playingLineIndex(lines, clock.positionMs) }
        }

    LaunchedEffect(activeLineIndex, lines.size) {
        if (activeLineIndex in lines.indices) {
            val offset = -(viewportHeightPx * ScrollFocusFraction).roundToInt()
            listState.animateScrollToItem(activeLineIndex, scrollOffset = offset)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier =
                Modifier.fillMaxSize()
                    .onSizeChanged { viewportHeightPx = it.height }
                    .then(if (blurSource != null) Modifier.blurSource(blurSource) else Modifier),
            contentPadding =
                PaddingValues(
                    start = Spacing.screen,
                    end = Spacing.screen,
                    top = Spacing.small,
                    bottom = bottomPadding,
                ),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            itemsIndexed(
                items = lines,
                key = { _, line -> ItemKey.of("sync-line", line.id.toString()) },
                contentType = { _, _ -> "sync-line" },
            ) { index, line ->
                val active = index == activeLineIndex
                val isPlayingLine = index == playingLineIndex
                SyncLineRow(
                    line = line,
                    active = active,
                    isPlayingLine = isPlayingLine,
                    isPlaybackRunning = isPlaybackRunning,
                    shape = shapeSet.of(index, lines.size).shape,
                    onClick = {
                        onSelectLine(index)
                        line.startMs?.let(onSeekTo)
                    },
                    onSeek = { line.startMs?.let(onSeekTo) },
                    modifier = Modifier.fillMaxWidth().animateItem(),
                )
            }
        }
    }
}

@Composable
private fun SyncLineRow(
    line: LyricLineEntry,
    active: Boolean,
    isPlayingLine: Boolean,
    isPlaybackRunning: Boolean,
    shape: Shape,
    onClick: () -> Unit,
    onSeek: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = shape,
        color =
            when {
                active -> MaterialTheme.colorScheme.primaryContainer
                isPlayingLine -> MaterialTheme.colorScheme.surfaceContainerHigh
                else -> MaterialTheme.colorScheme.surfaceContainerLow
            },
        border =
            when {
                active -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                isPlayingLine ->
                    BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f))
                else -> null
            },
        modifier = modifier,
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(
                        start = Spacing.medium,
                        end = Spacing.extraSmall,
                        top = Spacing.small,
                        bottom = Spacing.small,
                    ),
            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TimestampBadge(
                startMs = line.startMs,
                endMs = line.endMs,
                active = active,
                timed = line.isTimed,
            )
            Text(
                line.text.ifBlank { stringResource(R.string.instrumental_break_label) },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight =
                    if (active || isPlayingLine) FontWeight.SemiBold else FontWeight.Normal,
                color =
                    if (active) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            when {
                isPlayingLine ->
                    Box(Modifier.padding(horizontal = Spacing.small)) {
                        PlayingBars(
                            playing = isPlaybackRunning,
                            color =
                                if (active) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.primary,
                        )
                    }
                line.startMs != null ->
                    IconButton(onClick = onSeek, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.sync_seek_line),
                            tint =
                                if (active) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
            }
        }
    }
}

@Composable
private fun TimestampBadge(startMs: Long?, endMs: Long?, active: Boolean, timed: Boolean) {
    val startStyle = MaterialTheme.typography.labelMedium.merge(TabularNumbers)
    val contentColor =
        when {
            active -> MaterialTheme.colorScheme.onPrimary
            timed -> MaterialTheme.colorScheme.onSecondaryContainer
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color =
            when {
                active -> MaterialTheme.colorScheme.primary
                timed -> MaterialTheme.colorScheme.secondaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = Spacing.small, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Reserve(TimeReserve, startStyle)
                Text(
                    startMs?.let(::formatCentiseconds) ?: TimePlaceholder,
                    style = startStyle,
                    maxLines = 1,
                    color = contentColor,
                )
            }
            if (endMs != null) {
                Text(
                    "→ ${formatCentiseconds(endMs)}",
                    style = MaterialTheme.typography.labelSmall.merge(TabularNumbers),
                    maxLines = 1,
                    color = contentColor.copy(alpha = 0.8f),
                )
            }
        }
    }
}

private const val ScrollFocusFraction = 0.28f

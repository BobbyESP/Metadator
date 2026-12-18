/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.sync

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.component.input.ActionChip
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.editor.LyricsSync
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.PreviewPlaybackClock
import com.bobbyesp.metadator.feature.lyrics.components.SegmentChip
import com.bobbyesp.metadator.feature.lyrics.components.TabularNumbers
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import com.bobbyesp.metadator.lyrics.api.LyricsDocument

/**
 * Word-by-word sync stage showing eager read-only word chips before the first tap and a live audio
 * playhead highlight across words.
 */
@Composable
internal fun WordSyncStage(
    document: LyricsDocument,
    activeLineIndex: Int,
    activeSegmentIndex: Int,
    clock: PreviewPlaybackClock,
    onSelect: (lineIndex: Int, segmentIndex: Int) -> Unit,
    onSeekTo: (Long) -> Unit,
    onEditSyllables: (lineIndex: Int) -> Unit,
    onClearWordTimings: (lineIndex: Int) -> Unit,
    blurSource: BlurSource?,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val lines = document.lines
    val safeLineIdx = if (lines.isEmpty()) 0 else activeLineIndex.coerceIn(lines.indices)
    val line = lines.getOrNull(safeLineIdx)
    val segments = remember(line) { line?.let(LyricsSync::previewSegments).orEmpty() }
    val safeSegIdx =
        if (segments.isEmpty()) 0 else activeSegmentIndex.coerceIn(0, segments.lastIndex)
    val lineEndBound =
        remember(document, safeLineIdx) { LyricsSync.lineEndBound(document, safeLineIdx) }
    val playingSegIndex by
        remember(segments, lineEndBound, clock) {
            derivedStateOf {
                LyricsSync.playingSegmentIndex(segments, clock.positionMs, lineEndBound)
            }
        }
    val prevLineIdx =
        remember(document, safeLineIdx) {
            LyricsSync.adjacentNonBlankLine(document, safeLineIdx, -1)
        }
    val nextLineIdx =
        remember(document, safeLineIdx) {
            LyricsSync.adjacentNonBlankLine(document, safeLineIdx, 1)
        }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .then(if (blurSource != null) Modifier.blurSource(blurSource) else Modifier)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.screen)
                    .padding(top = Spacing.small, bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(Spacing.medium),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { prevLineIdx?.let { onSelect(it, 0) } },
                    enabled = prevLineIdx != null,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.ChevronLeft, stringResource(R.string.sync_prev_line))
                }
                Text(
                    stringResource(
                        R.string.sync_line_counter,
                        if (lines.isEmpty()) 0 else safeLineIdx + 1,
                        lines.size,
                    ),
                    style = MaterialTheme.typography.titleSmallEmphasized.merge(TabularNumbers),
                )
                IconButton(
                    onClick = { nextLineIdx?.let { onSelect(it, 0) } },
                    enabled = nextLineIdx != null,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.ChevronRight, stringResource(R.string.sync_next_line))
                }
            }

            NeighbourLine(
                line = prevLineIdx?.let(lines::getOrNull),
                onClick = prevLineIdx?.let { idx -> { onSelect(idx, 0) } },
            )

            Surface(
                shape = MaterialTheme.shapes.largeIncreased,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(Spacing.large),
                    verticalArrangement = Arrangement.spacedBy(Spacing.medium),
                ) {
                    if (segments.isEmpty()) {
                        Text(
                            line?.text?.ifBlank {
                                stringResource(R.string.instrumental_break_label)
                            } ?: "",
                            style = MaterialTheme.typography.titleLargeEmphasized,
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                            verticalArrangement = Arrangement.spacedBy(Spacing.small),
                        ) {
                            segments.forEachIndexed { idx, seg ->
                                SegmentChip(
                                    text = seg.text.trimEnd().ifEmpty { "␣" },
                                    startMs = seg.startMs,
                                    selected = idx == safeSegIdx,
                                    playing = idx == playingSegIndex,
                                    hasEnd = seg.endMs != null,
                                    onClick = {
                                        onSelect(safeLineIdx, idx)
                                        seg.startMs?.let(onSeekTo)
                                    },
                                )
                            }
                        }
                    }

                    if (line != null) {
                        val hasTimedWords = line.segments.any { it.isTimed }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                            verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
                        ) {
                            ActionChip(
                                onClick = { onEditSyllables(safeLineIdx) },
                                label = stringResource(R.string.action_edit_syllables),
                                icon = Icons.Rounded.AutoFixHigh,
                            )
                            if (hasTimedWords) {
                                ActionChip(
                                    onClick = { onClearWordTimings(safeLineIdx) },
                                    label = stringResource(R.string.sync_clear_line_words),
                                    icon = Icons.Rounded.DeleteOutline,
                                )
                            }
                        }
                    }
                }
            }

            NeighbourLine(
                line = nextLineIdx?.let(lines::getOrNull),
                onClick = nextLineIdx?.let { idx -> { onSelect(idx, 0) } },
            )
        }
    }
}

/** Previous or next line preview, clickable to jump directly while keeping height steady. */
@Composable
private fun NeighbourLine(line: LyricLineEntry?, onClick: (() -> Unit)?) {
    Text(
        line?.text?.ifBlank { "…" }.orEmpty(),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
        minLines = 1,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
            Modifier.fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = Spacing.small, vertical = Spacing.extraSmall),
    )
}

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.sync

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.component.input.ActionChip
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.SegmentChip
import com.bobbyesp.metadator.feature.lyrics.components.TabularNumbers
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry

@Composable
internal fun WordSyncStage(
    lines: List<LyricLineEntry>,
    activeLineIndex: Int,
    activeSegmentIndex: Int,
    onSelect: (lineIndex: Int, segmentIndex: Int) -> Unit,
    onSeekTo: (Long) -> Unit,
    onNudge: (lineIndex: Int, segmentIndex: Int, deltaMs: Long) -> Unit,
    onEditSyllables: (lineIndex: Int) -> Unit,
    onClearWordTimings: (lineIndex: Int) -> Unit,
    blurSource: BlurSource?,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val safeLineIdx = if (lines.isEmpty()) 0 else activeLineIndex.coerceIn(lines.indices)
    val line = lines.getOrNull(safeLineIdx)
    val segments = line?.segments.orEmpty()
    val safeSegIdx =
        if (segments.isEmpty()) 0 else activeSegmentIndex.coerceIn(0, segments.lastIndex)
    val activeSegment = segments.getOrNull(safeSegIdx)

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
                    onClick = { onSelect((safeLineIdx - 1).coerceAtLeast(0), 0) },
                    enabled = safeLineIdx > 0,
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
                    onClick = {
                        onSelect(
                            (safeLineIdx + 1).coerceAtMost(lines.lastIndex.coerceAtLeast(0)),
                            0,
                        )
                    },
                    enabled = safeLineIdx < lines.lastIndex,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.ChevronRight, stringResource(R.string.sync_next_line))
                }
            }

            NeighbourLine(lines.getOrNull(safeLineIdx - 1))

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
                                    onClick = {
                                        onSelect(safeLineIdx, idx)
                                        seg.startMs?.let(onSeekTo)
                                    },
                                )
                            }
                        }
                    }

                    NudgeRow(
                        enabled = activeSegment?.isTimed == true,
                        onNudge = { delta -> onNudge(safeLineIdx, safeSegIdx, delta) },
                    )

                    if (line != null) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                            verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
                        ) {
                            ActionChip(
                                onClick = { onEditSyllables(safeLineIdx) },
                                label = stringResource(R.string.action_edit_syllables),
                                icon = Icons.Rounded.AutoFixHigh,
                            )
                            ActionChip(
                                onClick = { onClearWordTimings(safeLineIdx) },
                                label = stringResource(R.string.sync_clear_line_words),
                                icon = Icons.Rounded.DeleteOutline,
                            )
                        }
                    }
                }
            }

            NeighbourLine(lines.getOrNull(safeLineIdx + 1))
        }
    }
}

/** The line before or after the active one, always one line tall so the card never shifts. */
@Composable
private fun NeighbourLine(line: LyricLineEntry?) {
    Text(
        line?.text?.ifBlank { "…" }.orEmpty(),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
        minLines = 1,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.small),
    )
}

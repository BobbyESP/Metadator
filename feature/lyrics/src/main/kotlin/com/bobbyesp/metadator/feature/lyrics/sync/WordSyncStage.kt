/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.sync

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.blur.rememberBlurSource
import com.bobbyesp.metadator.core.designsystem.component.ActionChip
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.snackbar.bottomControl
import com.bobbyesp.metadator.feature.lyrics.LyricsEditorIntent
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.formatCentiseconds
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry

@Composable
internal fun WordSyncStage(
    lines: List<LyricLineEntry>,
    activeLineIndex: Int,
    activeSegmentIndex: Int,
    onIntent: (LyricsEditorIntent) -> Unit,
    modifier: Modifier = Modifier,
    showBottomPadInline: Boolean = true,
) {
    val blurSource = rememberBlurSource()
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
                    .then(if (showBottomPadInline) Modifier.blurSource(blurSource) else Modifier)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.screen, vertical = Spacing.small)
                    .padding(
                        bottom =
                            if (showBottomPadInline) Spacing.floatingClearance + 24.dp
                            else Spacing.large
                    ),
            verticalArrangement = Arrangement.spacedBy(Spacing.medium),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        onIntent(LyricsEditorIntent.SelectLine((safeLineIdx - 1).coerceAtLeast(0)))
                    },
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
                    style = MaterialTheme.typography.titleSmallEmphasized,
                )
                IconButton(
                    onClick = {
                        onIntent(
                            LyricsEditorIntent.SelectLine(
                                (safeLineIdx + 1).coerceAtMost(lines.lastIndex.coerceAtLeast(0))
                            )
                        )
                    },
                    enabled = safeLineIdx < lines.lastIndex,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.ChevronRight, stringResource(R.string.sync_next_line))
                }
            }

            lines.getOrNull(safeLineIdx - 1)?.let { prev ->
                Text(
                    prev.text.ifBlank { "…" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = Spacing.small),
                )
            }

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
                                val isSelected = idx == safeSegIdx
                                Surface(
                                    onClick = {
                                        onIntent(LyricsEditorIntent.SelectSegment(safeLineIdx, idx))
                                        seg.startMs?.let {
                                            onIntent(LyricsEditorIntent.PreviewSeekTo(it))
                                        }
                                    },
                                    shape = MaterialTheme.shapes.medium,
                                    color =
                                        if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                        else if (seg.isTimed)
                                            MaterialTheme.colorScheme.secondaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border =
                                        if (isSelected) {
                                            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                        } else null,
                                ) {
                                    Column(
                                        modifier =
                                            Modifier.padding(
                                                horizontal = Spacing.medium,
                                                vertical = Spacing.small,
                                            ),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(
                                            seg.text.trimEnd().ifEmpty { "␣" },
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight =
                                                if (isSelected) FontWeight.Bold
                                                else FontWeight.Medium,
                                        )
                                        Text(
                                            seg.startMs?.let(::formatCentiseconds) ?: "--:--.--",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (activeSegment != null && activeSegment.isTimed) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
                        ) {
                            listOf(-100L, -50L, 50L, 100L).forEach { delta ->
                                val label = if (delta > 0) "+${delta}ms" else "${delta}ms"
                                TextButton(
                                    onClick = {
                                        onIntent(
                                            LyricsEditorIntent.SyncNudgeSegment(
                                                safeLineIdx,
                                                safeSegIdx,
                                                delta,
                                            )
                                        )
                                    }
                                ) {
                                    Text(label, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }

                    if (line != null) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                            verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
                        ) {
                            ActionChip(
                                onClick = {
                                    onIntent(LyricsEditorIntent.OpenSyllableEditor(safeLineIdx))
                                },
                                label = stringResource(R.string.action_edit_syllables),
                                icon = Icons.Rounded.AutoFixHigh,
                            )
                            ActionChip(
                                onClick = {
                                    onIntent(LyricsEditorIntent.ClearLineWordTimings(safeLineIdx))
                                },
                                label = stringResource(R.string.sync_clear_line_words),
                                icon = Icons.Rounded.DeleteOutline,
                            )
                        }
                    }
                }
            }

            lines.getOrNull(safeLineIdx + 1)?.let { next ->
                Text(
                    next.text.ifBlank { "…" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = Spacing.small),
                )
            }
        }

        if (showBottomPadInline) {
            val targetWord = activeSegment?.text?.trim().orEmpty()
            SyncPadBar(
                primaryLabel = stringResource(R.string.sync_tap_word),
                targetPreview = targetWord,
                enabled = line != null,
                blurSource = blurSource,
                onTouchDown = { onIntent(LyricsEditorIntent.SyncTouchDown) },
                onTouchUp = { held -> onIntent(LyricsEditorIntent.SyncTouchUp(held)) },
                onStepBack = { onIntent(LyricsEditorIntent.SyncStepBack) },
                onSetEnd = { onIntent(LyricsEditorIntent.SyncSetEndAndAdvance) },
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = Spacing.screen, vertical = Spacing.medium)
                        .bottomControl(),
            )
        }
    }
}

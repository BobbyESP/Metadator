/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.edit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.ActionChip
import com.bobbyesp.metadator.core.designsystem.component.MetadatorBottomSheet
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.TonalFieldDefaults
import com.bobbyesp.metadator.core.designsystem.component.TonalTextField
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.formatCentiseconds
import com.bobbyesp.metadator.feature.lyrics.components.parseTimestampInput
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import com.bobbyesp.metadator.lyrics.api.LyricsTokenizer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SyllableEditorSheet(
    lineIndex: Int,
    line: LyricLineEntry,
    onSplitSegment: (segmentIndex: Int, splitAt: Int) -> Unit,
    onMergeSegments: (firstSegmentIndex: Int) -> Unit,
    onAutoSplitSegment: (segmentIndex: Int) -> Unit,
    onUpdateSegmentTiming: (segmentIndex: Int, startMs: Long?, endMs: Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    var selectedSegment by rememberSaveable(line.id) { mutableIntStateOf(0) }
    val safeIndex =
        if (line.segments.isEmpty()) 0 else selectedSegment.coerceIn(0, line.segments.lastIndex)
    val selected = line.segments.getOrNull(safeIndex)

    var startInput by
        remember(selected?.id, selected?.startMs) {
            mutableStateOf(selected?.startMs?.let(::formatCentiseconds).orEmpty())
        }
    var endInput by
        remember(selected?.id, selected?.endMs) {
            mutableStateOf(selected?.endMs?.let(::formatCentiseconds).orEmpty())
        }
    LaunchedEffect(line.segments.size) {
        if (safeIndex != selectedSegment) selectedSegment = safeIndex
    }

    MetadatorBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.screen)
                    .padding(bottom = Spacing.extraLarge),
            verticalArrangement = Arrangement.spacedBy(Spacing.medium),
        ) {
            Text(
                stringResource(R.string.syllable_editor_title, lineIndex + 1),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.padding(horizontal = Spacing.small),
            )
            Text(
                stringResource(R.string.syllable_editor_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.small),
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                verticalArrangement = Arrangement.spacedBy(Spacing.small),
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.small),
            ) {
                line.segments.forEachIndexed { idx, seg ->
                    val isSelected = idx == safeIndex
                    val displayText = seg.text.replace(' ', '·')
                    Surface(
                        onClick = { selectedSegment = idx },
                        shape = MaterialTheme.shapes.medium,
                        color =
                            if (isSelected) MaterialTheme.colorScheme.primaryContainer
                            else if (seg.isTimed) MaterialTheme.colorScheme.secondaryContainer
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
                                displayText,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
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

            if (selected != null) {
                val core = selected.text.trimEnd()
                SectionHeader(stringResource(R.string.syllable_split_section))
                if (core.length >= 2) {
                    Text(
                        stringResource(R.string.syllable_split_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Spacing.small),
                    )
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = Spacing.small),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        for (i in core.indices) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Text(
                                    core[i].toString(),
                                    style = MaterialTheme.typography.titleLargeEmphasized,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                )
                            }
                            if (i < core.lastIndex) {
                                Surface(
                                    modifier =
                                        Modifier.heightIn(min = 48.dp)
                                            .widthIn(min = 28.dp)
                                            .clickable { onSplitSegment(safeIndex, i + 1) },
                                    shape = CircleShape,
                                    color =
                                        MaterialTheme.colorScheme.primaryContainer.copy(
                                            alpha = 0.5f
                                        ),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            "|",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                    verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
                    modifier = Modifier.padding(horizontal = Spacing.small),
                ) {
                    if (LyricsTokenizer.suggestSyllableBreaks(selected.text).isNotEmpty()) {
                        ActionChip(
                            onClick = { onAutoSplitSegment(safeIndex) },
                            label = stringResource(R.string.syllable_auto_split),
                            icon = Icons.Rounded.AutoFixHigh,
                        )
                    }
                    if (safeIndex < line.segments.lastIndex) {
                        ActionChip(
                            onClick = { onMergeSegments(safeIndex) },
                            label = stringResource(R.string.syllable_merge_next),
                            icon = Icons.AutoMirrored.Rounded.CallMerge,
                        )
                    }
                }

                SectionHeader(stringResource(R.string.syllable_timing_section))
                val parsedStart =
                    if (startInput.isBlank()) null else parseTimestampInput(startInput)
                val parsedEnd = if (endInput.isBlank()) null else parseTimestampInput(endInput)
                val startInvalid = startInput.isNotBlank() && parsedStart == null
                val endInvalid =
                    (endInput.isNotBlank() && parsedEnd == null) ||
                        (parsedStart != null && parsedEnd != null && parsedEnd < parsedStart)

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.small),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                ) {
                    TonalTextField(
                        value = startInput,
                        onValueChange = { startInput = it },
                        label = stringResource(R.string.timing_start_label),
                        placeholder = "00:12.00",
                        isError = startInvalid,
                        colors = TonalFieldDefaults.sheetColors(),
                        modifier = Modifier.weight(1f),
                    )
                    TonalTextField(
                        value = endInput,
                        onValueChange = { endInput = it },
                        label = stringResource(R.string.timing_end_label),
                        placeholder = "00:12.40",
                        isError = endInvalid,
                        colors = TonalFieldDefaults.sheetColors(),
                        modifier = Modifier.weight(1f),
                    )
                }
                ActionChip(
                    onClick = {
                        if (!startInvalid && !endInvalid) {
                            onUpdateSegmentTiming(safeIndex, parsedStart, parsedEnd)
                        }
                    },
                    label = stringResource(R.string.action_apply_timing),
                    icon = Icons.Rounded.Schedule,
                    modifier = Modifier.padding(horizontal = Spacing.small),
                )
            }
        }
    }
}

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.edit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.input.ActionChip
import com.bobbyesp.metadator.core.designsystem.component.input.TonalFieldDefaults
import com.bobbyesp.metadator.core.designsystem.component.input.TonalTextField
import com.bobbyesp.metadator.core.designsystem.component.surface.MetadatorBottomSheet
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.SegmentChip
import com.bobbyesp.metadator.feature.lyrics.components.formatCentiseconds
import com.bobbyesp.metadator.feature.lyrics.components.parseTimestampInput
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import com.bobbyesp.metadator.lyrics.api.edit.LyricsTokenizer

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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

    val motion = MaterialTheme.motionScheme
    MetadatorBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        animateSize = true,
    ) {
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
                    SegmentChip(
                        text = seg.text.replace(' ', '·'),
                        startMs = seg.startMs,
                        selected = idx == safeIndex,
                        onClick = { selectedSegment = idx },
                    )
                }
            }

            if (selected != null) {
                val core = selected.text.trimEnd()
                SectionHeader(stringResource(R.string.syllable_split_section))
                AnimatedVisibility(
                    visible = core.length >= 2,
                    enter =
                        expandVertically(motion.defaultSpatialSpec()) +
                            fadeIn(motion.defaultEffectsSpec()),
                    exit =
                        shrinkVertically(motion.defaultSpatialSpec()) +
                            fadeOut(motion.fastEffectsSpec()),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.medium)) {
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
                                        modifier =
                                            Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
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
                FilledTonalButton(
                    onClick = { onUpdateSegmentTiming(safeIndex, parsedStart, parsedEnd) },
                    enabled = !startInvalid && !endInvalid,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.small),
                ) {
                    Icon(Icons.Rounded.Schedule, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.action_apply_timing))
                }
            }
        }
    }
}

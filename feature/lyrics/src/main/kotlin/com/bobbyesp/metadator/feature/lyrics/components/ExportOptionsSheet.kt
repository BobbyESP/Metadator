/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bobbyesp.metadator.core.designsystem.component.GroupedItemDefaults
import com.bobbyesp.metadator.core.designsystem.component.MetadatorBottomSheet
import com.bobbyesp.metadator.core.designsystem.component.RadioItem
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.SwitchItem
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.lyrics.api.LrcExportOptions
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.TimestampPrecision
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExportOptionsSheet(
    format: LyricsFormat,
    lrcOptions: LrcExportOptions,
    tapOffsetMs: Int,
    onFormatChange: (LyricsFormat) -> Unit,
    onLrcOptionsChange: (LrcExportOptions) -> Unit,
    onTapOffsetChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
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
                stringResource(R.string.options_sheet_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.padding(horizontal = Spacing.small),
            )

            SectionHeader(stringResource(R.string.sync_tap_latency_title))
            Surface(
                shape = MaterialTheme.shapes.largeIncreased,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(Spacing.large),
                    verticalArrangement = Arrangement.spacedBy(Spacing.small),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.sync_tap_latency_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            stringResource(R.string.ms_value, tapOffsetMs),
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    val sliderState =
                        rememberSliderState(
                            value = (tapOffsetMs / 300f).coerceIn(0f, 1f),
                            steps = 29,
                        )
                    LaunchedEffect(tapOffsetMs, sliderState.isDragging) {
                        if (!sliderState.isDragging) {
                            sliderState.value = (tapOffsetMs / 300f).coerceIn(0f, 1f)
                        }
                    }
                    Slider(
                        state = sliderState,
                        onValueChange = { raw ->
                            sliderState.value = raw
                            onTapOffsetChange(((raw * 300f) / 10f).roundToInt() * 10)
                        },
                    )
                }
            }

            SectionHeader(stringResource(R.string.output_format_section))
            val formats =
                listOf(
                    LyricsFormat.EnhancedLrc to CoreUiR.string.lyrics_format_enhanced_lrc,
                    LyricsFormat.StandardLrc to CoreUiR.string.lyrics_format_standard_lrc,
                    LyricsFormat.Ttml to CoreUiR.string.lyrics_format_ttml,
                    LyricsFormat.Lyricsfile to CoreUiR.string.lyrics_format_lyricsfile,
                    LyricsFormat.Plain to CoreUiR.string.lyrics_format_plain,
                )
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                formats.forEachIndexed { idx, (itemFormat, labelId) ->
                    RadioItem(
                        title = stringResource(labelId),
                        supportingText = null,
                        selected = format == itemFormat,
                        onClick = { onFormatChange(itemFormat) },
                        shapes = GroupShapes.listItemShapes(idx, formats.size),
                        colors = GroupedItemDefaults.sheetColors(),
                    )
                }
            }

            if (format == LyricsFormat.EnhancedLrc || format == LyricsFormat.StandardLrc) {
                SectionHeader(stringResource(R.string.lrc_formatting_section))
                val count = if (format == LyricsFormat.EnhancedLrc) 4 else 3
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    SwitchItem(
                        title = stringResource(R.string.lrc_opt_headers),
                        supportingText = stringResource(R.string.lrc_opt_headers_desc),
                        icon = Icons.Rounded.Description,
                        checked = lrcOptions.includeMetadata,
                        onCheckedChange = {
                            onLrcOptionsChange(lrcOptions.copy(includeMetadata = it))
                        },
                        shapes = GroupShapes.listItemShapes(0, count),
                        colors = GroupedItemDefaults.sheetColors(),
                    )
                    SwitchItem(
                        title = stringResource(R.string.lrc_opt_millis),
                        supportingText = stringResource(R.string.lrc_opt_millis_desc),
                        icon = Icons.Rounded.Schedule,
                        checked = lrcOptions.precision == TimestampPrecision.Milliseconds,
                        onCheckedChange = { ms ->
                            onLrcOptionsChange(
                                lrcOptions.copy(
                                    precision =
                                        if (ms) TimestampPrecision.Milliseconds
                                        else TimestampPrecision.Centiseconds
                                )
                            )
                        },
                        shapes = GroupShapes.listItemShapes(1, count),
                        colors = GroupedItemDefaults.sheetColors(),
                    )
                    SwitchItem(
                        title = stringResource(R.string.lrc_opt_gaps),
                        supportingText = stringResource(R.string.lrc_opt_gaps_desc),
                        icon = Icons.Rounded.Lyrics,
                        checked = lrcOptions.includeGapMarkers,
                        onCheckedChange = {
                            onLrcOptionsChange(lrcOptions.copy(includeGapMarkers = it))
                        },
                        shapes = GroupShapes.listItemShapes(2, count),
                        colors = GroupedItemDefaults.sheetColors(),
                    )
                    if (format == LyricsFormat.EnhancedLrc) {
                        SwitchItem(
                            title = stringResource(R.string.lrc_opt_word_end),
                            supportingText = stringResource(R.string.lrc_opt_word_end_desc),
                            icon = Icons.Rounded.Lyrics,
                            checked = lrcOptions.includeWordEndTimes,
                            onCheckedChange = {
                                onLrcOptionsChange(lrcOptions.copy(includeWordEndTimes = it))
                            },
                            shapes = GroupShapes.listItemShapes(3, 4),
                            colors = GroupedItemDefaults.sheetColors(),
                        )
                    }
                }
            }
        }
    }
}

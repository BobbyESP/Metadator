/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.components

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.input.GroupedItemDefaults
import com.bobbyesp.metadator.core.designsystem.component.input.RadioItem
import com.bobbyesp.metadator.core.designsystem.component.input.SwitchItem
import com.bobbyesp.metadator.core.designsystem.component.surface.MetadatorBottomSheet
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.ListItemShapeSet
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.format.LrcExportOptions
import com.bobbyesp.metadator.lyrics.api.format.TimestampPrecision

private class FormatOption(
    val format: LyricsFormat,
    @StringRes val label: Int,
    @StringRes val description: Int,
)

private val FormatOptions =
    listOf(
        FormatOption(
            LyricsFormat.EnhancedLrc,
            CoreUiR.string.lyrics_format_enhanced_lrc,
            R.string.format_desc_enhanced_lrc,
        ),
        FormatOption(
            LyricsFormat.StandardLrc,
            CoreUiR.string.lyrics_format_standard_lrc,
            R.string.format_desc_standard_lrc,
        ),
        FormatOption(
            LyricsFormat.Ttml,
            CoreUiR.string.lyrics_format_ttml,
            R.string.format_desc_ttml,
        ),
        FormatOption(
            LyricsFormat.Lyricsfile,
            CoreUiR.string.lyrics_format_lyricsfile,
            R.string.format_desc_lyricsfile,
        ),
        FormatOption(
            LyricsFormat.Plain,
            CoreUiR.string.lyrics_format_plain,
            R.string.format_desc_plain,
        ),
    )

/** How the lyrics are written out: the format, and for LRC how it is written. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ExportOptionsSheet(
    format: LyricsFormat,
    lrcOptions: LrcExportOptions,
    onFormatChange: (LyricsFormat) -> Unit,
    onLrcOptionsChange: (LrcExportOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    val motion = MaterialTheme.motionScheme
    val shapes = GroupShapes.listItemShapeSet()
    val colors = GroupedItemDefaults.sheetColors()
    val lrc = format == LyricsFormat.EnhancedLrc || format == LyricsFormat.StandardLrc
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
                stringResource(R.string.output_format_section),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.padding(horizontal = Spacing.small).semantics { heading() },
            )
            Column(
                modifier = Modifier.selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                FormatOptions.forEachIndexed { index, option ->
                    RadioItem(
                        title = stringResource(option.label),
                        supportingText = stringResource(option.description),
                        selected = format == option.format,
                        onClick = { onFormatChange(option.format) },
                        shapes = shapes.of(index, FormatOptions.size),
                        colors = colors,
                    )
                }
            }
            AnimatedVisibility(
                visible = lrc,
                enter =
                    expandVertically(motion.defaultSpatialSpec()) +
                        fadeIn(motion.defaultEffectsSpec()),
                exit =
                    shrinkVertically(motion.defaultSpatialSpec()) +
                        fadeOut(motion.fastEffectsSpec()),
            ) {
                LrcOptions(
                    enhanced = format == LyricsFormat.EnhancedLrc,
                    options = lrcOptions,
                    shapes = shapes,
                    colors = colors,
                    onChange = onLrcOptionsChange,
                )
            }
        }
    }
}

@Composable
private fun LrcOptions(
    enhanced: Boolean,
    options: LrcExportOptions,
    shapes: ListItemShapeSet,
    colors: ListItemColors,
    onChange: (LrcExportOptions) -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    val count = if (enhanced) 4 else 3
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.small)) {
        SectionHeader(stringResource(R.string.lrc_formatting_section))
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            SwitchItem(
                title = stringResource(R.string.lrc_opt_headers),
                supportingText = stringResource(R.string.lrc_opt_headers_desc),
                icon = Icons.Rounded.Description,
                checked = options.includeMetadata,
                onCheckedChange = { onChange(options.copy(includeMetadata = it)) },
                shapes = shapes.of(0, count),
                colors = colors,
            )
            SwitchItem(
                title = stringResource(R.string.lrc_opt_millis),
                supportingText = stringResource(R.string.lrc_opt_millis_desc),
                icon = Icons.Rounded.Schedule,
                checked = options.precision == TimestampPrecision.Milliseconds,
                onCheckedChange = { ms ->
                    onChange(
                        options.copy(
                            precision =
                                if (ms) TimestampPrecision.Milliseconds
                                else TimestampPrecision.Centiseconds
                        )
                    )
                },
                shapes = shapes.of(1, count),
                colors = colors,
            )
            SwitchItem(
                title = stringResource(R.string.lrc_opt_gaps),
                supportingText = stringResource(R.string.lrc_opt_gaps_desc),
                icon = Icons.Rounded.Lyrics,
                checked = options.includeGapMarkers,
                onCheckedChange = { onChange(options.copy(includeGapMarkers = it)) },
                shapes = shapes.of(2, count),
                colors = colors,
            )
            AnimatedVisibility(
                visible = enhanced,
                enter =
                    expandVertically(motion.defaultSpatialSpec()) +
                        fadeIn(motion.defaultEffectsSpec()),
                exit =
                    shrinkVertically(motion.defaultSpatialSpec()) +
                        fadeOut(motion.fastEffectsSpec()),
            ) {
                SwitchItem(
                    title = stringResource(R.string.lrc_opt_word_end),
                    supportingText = stringResource(R.string.lrc_opt_word_end_desc),
                    icon = Icons.Rounded.Lyrics,
                    checked = options.includeWordEndTimes,
                    onCheckedChange = { onChange(options.copy(includeWordEndTimes = it)) },
                    shapes = shapes.of(3, 4),
                    colors = colors,
                )
            }
        }
    }
}

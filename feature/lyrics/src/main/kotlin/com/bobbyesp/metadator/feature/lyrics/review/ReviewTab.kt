/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.review

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.ActionChip
import com.bobbyesp.metadator.core.designsystem.component.Choice
import com.bobbyesp.metadator.core.designsystem.component.ConnectedChoices
import com.bobbyesp.metadator.core.designsystem.component.LabelChip
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.lyrics.LyricsEditorIntent
import com.bobbyesp.metadator.feature.lyrics.LyricsEditorState
import com.bobbyesp.metadator.feature.lyrics.LyricsEditorTab
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.formatCentiseconds
import com.bobbyesp.metadator.feature.lyrics.components.rememberPreviewPlaybackClock
import com.bobbyesp.metadator.lyrics.api.DiagnosticSeverity
import com.bobbyesp.metadator.lyrics.api.LyricsDiagnostic
import com.bobbyesp.metadator.lyrics.api.LyricsFormat

private enum class ReviewPane {
    Preview,
    Code,
}

@Composable
internal fun ReviewTab(
    state: LyricsEditorState,
    onIntent: (LyricsEditorIntent) -> Unit,
    onOpenOptions: () -> Unit,
    onCopyOutput: (String) -> Unit,
    onExportFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val songLyrics = remember(state.document) { state.document.toSongLyrics() }
    val clock = rememberPreviewPlaybackClock(state.playback) { state.playback.positionMs }
    var subPane by rememberSaveable { mutableStateOf(ReviewPane.Preview) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val wide = maxWidth >= 760.dp

        if (wide) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = Spacing.extraLarge),
                horizontalArrangement = Arrangement.spacedBy(Spacing.extraLarge),
            ) {
                Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                    MiniPreviewHeader(
                        state = state,
                        onPlayPause = { onIntent(LyricsEditorIntent.PreviewPlayPause) },
                    )
                    LiveLyricsPreview(
                        songLyrics = songLyrics,
                        clock = clock,
                        onSeek = { onIntent(LyricsEditorIntent.PreviewSeekTo(it)) },
                        modifier = Modifier.weight(1f),
                    )
                }

                InspectorAndRawPane(
                    state = state,
                    onIntent = onIntent,
                    onOpenOptions = onOpenOptions,
                    onCopyOutput = onCopyOutput,
                    onExportFile = onExportFile,
                    modifier = Modifier.weight(1f).fillMaxSize(),
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxSize().readableWidth()) {
                val choices =
                    listOf(
                        Choice(
                            ReviewPane.Preview,
                            stringResource(R.string.review_live_preview),
                            Icons.Rounded.Visibility,
                        ),
                        Choice(
                            ReviewPane.Code,
                            stringResource(R.string.review_inspector_raw),
                            Icons.Rounded.Code,
                        ),
                    )
                ConnectedChoices(
                    choices = choices,
                    selected = subPane,
                    onSelect = { subPane = it },
                    fill = true,
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(horizontal = Spacing.screen, vertical = Spacing.small),
                )

                if (subPane == ReviewPane.Preview) {
                    MiniPreviewHeader(
                        state = state,
                        onPlayPause = { onIntent(LyricsEditorIntent.PreviewPlayPause) },
                        modifier = Modifier.padding(horizontal = Spacing.screen),
                    )
                    LiveLyricsPreview(
                        songLyrics = songLyrics,
                        clock = clock,
                        onSeek = { onIntent(LyricsEditorIntent.PreviewSeekTo(it)) },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    InspectorAndRawPane(
                        state = state,
                        onIntent = onIntent,
                        onOpenOptions = onOpenOptions,
                        onCopyOutput = onCopyOutput,
                        onExportFile = onExportFile,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPreviewHeader(
    state: LyricsEditorState,
    onPlayPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(vertical = Spacing.small),
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(horizontal = Spacing.medium, vertical = Spacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
        ) {
            FilledTonalIconButton(
                onClick = onPlayPause,
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    if (state.playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription =
                        stringResource(
                            if (state.playback.isPlaying) CoreUiR.string.pause
                            else CoreUiR.string.play
                        ),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "${formatCentiseconds(state.playback.positionMs)} / ${formatCentiseconds(state.playback.durationMs)}",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                )
                Text(
                    stringResource(R.string.review_tap_line_to_seek),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LabelChip(
                label = stringResource(state.outputFormat.labelRes()),
                icon = Icons.Rounded.Code,
            )
        }
    }
}

@Composable
private fun InspectorAndRawPane(
    state: LyricsEditorState,
    onIntent: (LyricsEditorIntent) -> Unit,
    onOpenOptions: () -> Unit,
    onCopyOutput: (String) -> Unit,
    onExportFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val palette =
        remember(scheme) {
            CodeHighlightPalette(
                keyword = scheme.primary,
                timestamp = scheme.tertiary,
                wordTimestamp = scheme.secondary,
                stringValue = scheme.onSurface,
                numberValue = scheme.primary,
                comment = scheme.onSurfaceVariant,
                tag = scheme.primary,
            )
        }
    val highlighted =
        remember(state.formattedOutput, state.outputFormat, palette) {
            RawCodeHighlight.highlight(state.formattedOutput, state.outputFormat, palette)
        }

    Column(
        modifier =
            modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screen)
                .padding(bottom = Spacing.floatingClearance),
        verticalArrangement = Arrangement.spacedBy(Spacing.medium),
    ) {
        SectionHeader(stringResource(R.string.review_diagnostics_section))
        DiagnosticsCard(
            diagnostics = state.diagnostics,
            onJumpToLine = { lineIndex ->
                onIntent(LyricsEditorIntent.SelectLine(lineIndex))
                onIntent(LyricsEditorIntent.SelectTab(LyricsEditorTab.Edit))
            },
            onAutoSort = { onIntent(LyricsEditorIntent.SortByTimestamp) },
        )

        SectionHeader(stringResource(R.string.review_output_section))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
            verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
        ) {
            ActionChip(
                onClick = onOpenOptions,
                label = stringResource(state.outputFormat.labelRes()),
                icon = Icons.Rounded.Tune,
                opensMenu = true,
            )
            ActionChip(
                onClick = { onCopyOutput(state.formattedOutput) },
                label = stringResource(R.string.action_copy),
                icon = Icons.Rounded.ContentCopy,
            )
            ActionChip(
                onClick = onExportFile,
                label = stringResource(R.string.action_export_file),
                icon = Icons.Rounded.FileDownload,
            )
        }

        FilledTonalButton(
            onClick = { onIntent(LyricsEditorIntent.OpenPublishSheet) },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.CloudUpload, null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.action_publish_lrclib))
        }

        Surface(
            shape = MaterialTheme.shapes.largeIncreased,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(Spacing.large)
            ) {
                Text(
                    text =
                        if (highlighted.isEmpty()) {
                            androidx.compose.ui.text.AnnotatedString(
                                stringResource(R.string.review_empty_output)
                            )
                        } else {
                            highlighted
                        },
                    style =
                        MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun DiagnosticsCard(
    diagnostics: List<LyricsDiagnostic>,
    onJumpToLine: (Int) -> Unit,
    onAutoSort: () -> Unit,
) {
    if (diagnostics.isEmpty()) {
        Surface(
            shape = MaterialTheme.shapes.largeIncreased,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(Spacing.large),
                horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    stringResource(R.string.diagnostics_all_clean),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        return
    }

    val hasOutOfOrder = diagnostics.any {
        it is LyricsDiagnostic.OutOfOrderLine || it is LyricsDiagnostic.OutOfOrderWord
    }

    Surface(
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(Spacing.large),
            verticalArrangement = Arrangement.spacedBy(Spacing.small),
        ) {
            diagnostics.forEach { diag ->
                val isWarn = diag.severity == DiagnosticSeverity.Warning
                val targetLine = diag.targetLineIndex()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                ) {
                    Icon(
                        if (isWarn) Icons.Rounded.Warning else Icons.Rounded.Info,
                        contentDescription = null,
                        tint =
                            if (isWarn) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        diagnosticText(diag),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (targetLine != null) {
                        TextButton(onClick = { onJumpToLine(targetLine) }) {
                            Text(stringResource(R.string.action_jump))
                        }
                    }
                }
            }
            if (hasOutOfOrder) {
                ActionChip(
                    onClick = onAutoSort,
                    label = stringResource(R.string.diagnostics_sort_order),
                    icon = Icons.Rounded.AutoFixHigh,
                )
            }
        }
    }
}

private fun LyricsDiagnostic.targetLineIndex(): Int? =
    when (this) {
        is LyricsDiagnostic.UnsyncedLines -> lineIndices.firstOrNull()
        is LyricsDiagnostic.PartiallySyncedWords -> lineIndex
        is LyricsDiagnostic.OutOfOrderLine -> lineIndex
        is LyricsDiagnostic.OutOfOrderWord -> lineIndex
        is LyricsDiagnostic.InvalidTimeRange -> lineIndex
        is LyricsDiagnostic.ExceedsTrackDuration -> lineIndex
        is LyricsDiagnostic.OverlappingLines -> lineIndex
        is LyricsDiagnostic.FormatDowngrade -> null
    }

@Composable
private fun diagnosticText(diag: LyricsDiagnostic): String =
    when (diag) {
        is LyricsDiagnostic.UnsyncedLines ->
            stringResource(R.string.diag_unsynced_lines, diag.lineIndices.size)
        is LyricsDiagnostic.PartiallySyncedWords ->
            stringResource(
                R.string.diag_partial_words,
                diag.lineIndex + 1,
                diag.unsyncedCount,
            )
        is LyricsDiagnostic.OutOfOrderLine ->
            stringResource(R.string.diag_out_of_order_line, diag.lineIndex + 1)
        is LyricsDiagnostic.OutOfOrderWord ->
            stringResource(
                R.string.diag_out_of_order_word,
                diag.wordIndex + 1,
                diag.lineIndex + 1,
            )
        is LyricsDiagnostic.InvalidTimeRange ->
            stringResource(R.string.diag_invalid_range, diag.lineIndex + 1)
        is LyricsDiagnostic.ExceedsTrackDuration ->
            stringResource(R.string.diag_exceeds_duration, diag.lineIndex + 1)
        is LyricsDiagnostic.OverlappingLines ->
            stringResource(R.string.diag_overlapping_lines, diag.lineIndex + 1)
        is LyricsDiagnostic.FormatDowngrade ->
            stringResource(
                R.string.diag_format_downgrade,
                stringResource(diag.targetFormat.labelRes()),
            )
    }

internal fun LyricsFormat.labelRes(): Int =
    when (this) {
        LyricsFormat.Plain -> CoreUiR.string.lyrics_format_plain
        LyricsFormat.StandardLrc -> CoreUiR.string.lyrics_format_standard_lrc
        LyricsFormat.EnhancedLrc -> CoreUiR.string.lyrics_format_enhanced_lrc
        LyricsFormat.Ttml -> CoreUiR.string.lyrics_format_ttml
        LyricsFormat.Lyricsfile -> CoreUiR.string.lyrics_format_lyricsfile
    }

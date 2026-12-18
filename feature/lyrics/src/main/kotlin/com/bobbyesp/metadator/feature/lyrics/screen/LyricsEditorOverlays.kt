/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.blurBehindDialogProperties
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.ExportOptionsSheet
import com.bobbyesp.metadator.feature.lyrics.components.OffsetShiftDialog
import com.bobbyesp.metadator.feature.lyrics.components.labelRes
import com.bobbyesp.metadator.feature.lyrics.edit.LineTimingDialog
import com.bobbyesp.metadator.feature.lyrics.edit.SyllableEditorSheet
import com.bobbyesp.metadator.feature.lyrics.review.PublishSheet
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Document
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Output
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Publish
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorState
import com.bobbyesp.metadator.lyrics.api.edit.LyricsDiagnostic

/** The dialogs and sheets the screen opens on its own, one at a time. */
internal sealed interface EditorOverlay {
    data class LineTiming(val lineIndex: Int) : EditorOverlay

    data class Syllables(val lineIndex: Int) : EditorOverlay

    data object OffsetShift : EditorOverlay

    data object Options : EditorOverlay

    data object ClearTimings : EditorOverlay

    data object Discard : EditorOverlay

    data object ConfirmSave : EditorOverlay

    companion object {
        val Saver: Saver<EditorOverlay?, String> =
            Saver(
                save = { overlay ->
                    when (overlay) {
                        is LineTiming -> "timing:${overlay.lineIndex}"
                        is Syllables -> "syllables:${overlay.lineIndex}"
                        OffsetShift -> "offset"
                        Options -> "options"
                        ClearTimings -> "clear"
                        Discard -> "discard"
                        ConfirmSave -> "confirm_save"
                        null -> null
                    }
                },
                restore = { saved ->
                    val line = saved.substringAfter(':', "").toIntOrNull()
                    when (saved.substringBefore(':')) {
                        "timing" -> line?.let(::LineTiming)
                        "syllables" -> line?.let(::Syllables)
                        "offset" -> OffsetShift
                        "options" -> Options
                        "clear" -> ClearTimings
                        "discard" -> Discard
                        "confirm_save" -> ConfirmSave
                        else -> null
                    }
                },
            )
    }
}

@Composable
internal fun LyricsEditorOverlays(
    overlayState: State<EditorOverlay?>,
    state: LyricsEditorState,
    positionMs: () -> Long,
    onIntent: (LyricsEditorIntent) -> Unit,
    onOpenOverlay: (EditorOverlay) -> Unit,
    onDismiss: () -> Unit,
    onDiscard: () -> Unit,
) {
    val lines = state.document.current.lines
    when (val overlay = overlayState.value) {
        is EditorOverlay.Syllables ->
            lines.getOrNull(overlay.lineIndex)?.let { line ->
                val lineIndex = overlay.lineIndex
                SyllableEditorSheet(
                    lineIndex = lineIndex,
                    line = line,
                    onSplitSegment = { segment, splitAt ->
                        onIntent(Document.SplitSegment(lineIndex, segment, splitAt))
                    },
                    onMergeSegments = { first ->
                        onIntent(Document.MergeSegments(lineIndex, first))
                    },
                    onAutoSplitSegment = { segment ->
                        onIntent(Document.AutoSplitSegment(lineIndex, segment))
                    },
                    onUpdateSegmentTiming = { segment, startMs, endMs ->
                        onIntent(Document.UpdateSegmentTiming(lineIndex, segment, startMs, endMs))
                    },
                    onDismiss = onDismiss,
                )
            }
        is EditorOverlay.LineTiming ->
            lines.getOrNull(overlay.lineIndex)?.let { line ->
                val lineIndex = overlay.lineIndex
                LineTimingDialog(
                    lineIndex = lineIndex,
                    line = line,
                    currentPositionMs = positionMs,
                    onSave = { startMs, endMs ->
                        onIntent(Document.UpdateLineTiming(lineIndex, startMs, endMs))
                    },
                    onClear = { onIntent(Document.ClearLineTiming(lineIndex)) },
                    onDismiss = onDismiss,
                )
            }
        EditorOverlay.OffsetShift ->
            OffsetShiftDialog(
                activeLineIndex = state.sync.cursor.line,
                hasActiveLine = lines.isNotEmpty(),
                onApply = { delta, fromLine ->
                    onIntent(Document.ShiftTimestamps(delta, fromLine))
                },
                onDismiss = onDismiss,
            )
        EditorOverlay.Options ->
            ExportOptionsSheet(
                format = state.output.format,
                lrcOptions = state.output.lrcOptions,
                onFormatChange = { onIntent(Output.SetFormat(it)) },
                onLrcOptionsChange = { onIntent(Output.SetLrcOptions(it)) },
                onDismiss = onDismiss,
            )
        EditorOverlay.ClearTimings ->
            ConfirmDialog(
                icon = Icons.Rounded.DeleteSweep,
                title = stringResource(R.string.clear_timings_title),
                text = stringResource(R.string.clear_timings_desc),
                confirmText = stringResource(R.string.action_clear),
                dismissText = stringResource(R.string.action_cancel),
                onConfirm = { onIntent(Document.ClearAllTimings) },
                onDismiss = onDismiss,
            )
        EditorOverlay.Discard ->
            ConfirmDialog(
                icon = Icons.Rounded.Warning,
                title = stringResource(R.string.discard_lyrics_title),
                text = stringResource(R.string.discard_lyrics_desc),
                confirmText = stringResource(R.string.action_discard),
                dismissText = stringResource(R.string.action_keep_editing),
                onConfirm = onDiscard,
                onDismiss = onDismiss,
            )
        EditorOverlay.ConfirmSave ->
            ConfirmSaveDialog(
                state = state,
                onChangeFormat = { onOpenOverlay(EditorOverlay.Options) },
                onConfirm = { onIntent(LyricsEditorIntent.SaveOrApply) },
                onDismiss = onDismiss,
            )
        null -> Unit
    }

    if (state.publish.open) {
        PublishSheet(
            document = state.document.current,
            publishState = state.publish,
            onPublish = { onIntent(Publish.Start) },
            onCancel = { onIntent(Publish.Cancel) },
            onDismiss = { onIntent(Publish.CloseSheet) },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfirmSaveDialog(
    state: LyricsEditorState,
    onChangeFormat: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val instrumental = state.document.current.metadata.instrumental
    val songName = state.title.ifBlank { stringResource(R.string.save_confirm_unnamed_track) }
    val typeLabel = stringResource(state.document.current.type.labelRes())
    val formatLabel = stringResource(state.output.format.labelRes())
    val downgrade =
        state.output.diagnostics.filterIsInstance<LyricsDiagnostic.FormatDowngrade>().firstOrNull()

    val bodyText =
        when {
            instrumental && state.returnToEditor ->
                stringResource(R.string.apply_confirm_instrumental_desc, songName)
            instrumental -> stringResource(R.string.save_confirm_instrumental_desc, songName)
            state.returnToEditor ->
                stringResource(R.string.apply_confirm_desc, typeLabel, formatLabel, songName)
            else -> stringResource(R.string.save_confirm_desc, typeLabel, formatLabel, songName)
        }

    BasicAlertDialog(
        onDismissRequest = onDismiss,
        properties = blurBehindDialogProperties(),
    ) {
        Surface(
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation,
        ) {
            Column(
                modifier = Modifier.padding(Spacing.large).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.medium),
            ) {
                Icon(
                    if (state.returnToEditor) Icons.Rounded.Check else Icons.Rounded.Save,
                    contentDescription = null,
                    tint = AlertDialogDefaults.iconContentColor,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Text(
                    stringResource(
                        if (state.returnToEditor) R.string.apply_confirm_title
                        else R.string.save_confirm_title
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                    color = AlertDialogDefaults.titleContentColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    bodyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AlertDialogDefaults.textContentColor,
                )
                if (downgrade != null) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(Spacing.medium),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Rounded.Warning,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                stringResource(
                                    R.string.diag_format_downgrade,
                                    stringResource(downgrade.targetFormat.labelRes()),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.small),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onChangeFormat) {
                        Text(stringResource(R.string.save_confirm_change_format))
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    TextButton(
                        onClick = {
                            onDismiss()
                            onConfirm()
                        }
                    ) {
                        Text(
                            stringResource(
                                if (state.returnToEditor) R.string.action_apply
                                else R.string.action_save
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfirmDialog(
    icon: ImageVector,
    title: String,
    text: String,
    confirmText: String,
    dismissText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = blurBehindDialogProperties(),
        icon = { Icon(icon, contentDescription = null) },
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onConfirm()
                }
            ) {
                Text(confirmText)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismissText) } },
    )
}

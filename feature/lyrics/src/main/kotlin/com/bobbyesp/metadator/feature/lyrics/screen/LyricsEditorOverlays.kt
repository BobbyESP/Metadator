/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.screen

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.bobbyesp.metadator.core.designsystem.blur.blurBehindDialogProperties
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.ExportOptionsSheet
import com.bobbyesp.metadator.feature.lyrics.components.OffsetShiftDialog
import com.bobbyesp.metadator.feature.lyrics.edit.LineTimingDialog
import com.bobbyesp.metadator.feature.lyrics.edit.SyllableEditorSheet
import com.bobbyesp.metadator.feature.lyrics.review.PublishSheet
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Document
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Output
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Publish
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorState

/** The dialogs and sheets the screen opens on its own, one at a time. */
internal sealed interface EditorOverlay {
    data class LineTiming(val lineIndex: Int) : EditorOverlay

    data class Syllables(val lineIndex: Int) : EditorOverlay

    data object OffsetShift : EditorOverlay

    data object Options : EditorOverlay

    data object ClearTimings : EditorOverlay

    data object Discard : EditorOverlay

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
                        else -> null
                    }
                },
            )
    }
}

@Composable
internal fun LyricsEditorOverlays(
    overlay: EditorOverlay?,
    state: LyricsEditorState,
    positionMs: () -> Long,
    onIntent: (LyricsEditorIntent) -> Unit,
    onDismiss: () -> Unit,
    onDiscard: () -> Unit,
) {
    val lines = state.document.current.lines
    when (overlay) {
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

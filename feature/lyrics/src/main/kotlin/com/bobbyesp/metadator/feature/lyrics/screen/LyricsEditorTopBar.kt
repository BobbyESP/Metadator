/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.bobbyesp.metadator.core.designsystem.component.surface.ActionMenu
import com.bobbyesp.metadator.core.designsystem.component.surface.MenuAction
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Document
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Publish
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Transfer
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorState
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorStatus
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorTab

@Composable
internal fun LyricsEditorTopBar(
    state: LyricsEditorState,
    showClose: Boolean,
    onClose: () -> Unit,
    onIntent: (LyricsEditorIntent) -> Unit,
    onPasteFromClipboard: () -> Unit,
    onCopyOutput: (String) -> Unit,
    onPickImportFile: () -> Unit,
    onPickExportFile: () -> Unit,
    onOpenOverlay: (EditorOverlay) -> Unit,
) {
    TopAppBar(
        title = {
            Column {
                Text(
                    if (state.status == LyricsEditorStatus.Ready && state.title.isNotBlank()) {
                        state.title
                    } else {
                        stringResource(CoreUiR.string.lyrics_editor)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                state.artist
                    ?.takeIf { it.isNotBlank() }
                    ?.let { artist ->
                        Text(
                            artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
            }
        },
        navigationIcon = {
            IconButton(onClick = onClose, shapes = IconButtonDefaults.shapes()) {
                Icon(
                    if (showClose) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(CoreUiR.string.close),
                )
            }
        },
        actions = {
            if (state.status == LyricsEditorStatus.Ready) {
                if (state.activeTab == LyricsEditorTab.Sync) {
                    IconButton(
                        onClick = { onOpenOverlay(EditorOverlay.ConfirmSave) },
                        enabled = !state.saving && (state.isDirty || state.returnToEditor),
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            if (state.returnToEditor) Icons.Rounded.Check else Icons.Rounded.Save,
                            contentDescription =
                                stringResource(
                                    if (state.returnToEditor) R.string.action_apply
                                    else R.string.action_save
                                ),
                        )
                    }
                }
                IconButton(
                    onClick = { onIntent(LyricsEditorIntent.Undo) },
                    enabled = state.document.history.canUndo,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = stringResource(R.string.action_undo),
                    )
                }
                IconButton(
                    onClick = { onIntent(LyricsEditorIntent.Redo) },
                    enabled = state.document.history.canRedo,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Redo,
                        contentDescription = stringResource(R.string.action_redo),
                    )
                }
                OverflowMenu(
                    state = state,
                    onIntent = onIntent,
                    onPasteFromClipboard = onPasteFromClipboard,
                    onCopyOutput = onCopyOutput,
                    onPickImportFile = onPickImportFile,
                    onPickExportFile = onPickExportFile,
                    onOpenOverlay = onOpenOverlay,
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(),
    )
}

@Composable
private fun OverflowMenu(
    state: LyricsEditorState,
    onIntent: (LyricsEditorIntent) -> Unit,
    onPasteFromClipboard: () -> Unit,
    onCopyOutput: (String) -> Unit,
    onPickImportFile: () -> Unit,
    onPickExportFile: () -> Unit,
    onOpenOverlay: (EditorOverlay) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val output = state.output.text
    val instrumental = state.document.current.metadata.instrumental
    Box {
        IconButton(onClick = { menuOpen = true }, shapes = IconButtonDefaults.shapes()) {
            Icon(
                Icons.Rounded.MoreVert,
                contentDescription = stringResource(CoreUiR.string.more_options),
            )
        }
        ActionMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            actions =
                listOf(
                    MenuAction(
                        stringResource(CoreUiR.string.lyrics_find),
                        Icons.Rounded.Lyrics,
                        enabled = !state.findingOnline,
                        onClick = { onIntent(Transfer.FindOnline) },
                    ),
                    MenuAction(
                        stringResource(R.string.action_import_file),
                        Icons.Rounded.FileOpen,
                        onClick = onPickImportFile,
                    ),
                    MenuAction(
                        stringResource(R.string.action_paste),
                        Icons.Rounded.ContentPaste,
                        onClick = onPasteFromClipboard,
                    ),
                    MenuAction(
                        stringResource(R.string.action_export_file),
                        Icons.Rounded.FileDownload,
                        enabled = output.isNotBlank(),
                        onClick = onPickExportFile,
                    ),
                    MenuAction(
                        stringResource(R.string.action_copy),
                        Icons.Rounded.ContentCopy,
                        enabled = output.isNotBlank(),
                        onClick = { onCopyOutput(output) },
                    ),
                    MenuAction(
                        stringResource(R.string.offset_shift_title),
                        Icons.Rounded.Schedule,
                        enabled = state.syncedLinesCount > 0,
                        onClick = { onOpenOverlay(EditorOverlay.OffsetShift) },
                    ),
                    MenuAction(
                        stringResource(R.string.output_format_section),
                        Icons.Rounded.Tune,
                        onClick = { onOpenOverlay(EditorOverlay.Options) },
                    ),
                    MenuAction(
                        stringResource(
                            if (instrumental) R.string.instrumental_unmark
                            else R.string.instrumental_mark
                        ),
                        Icons.Rounded.MusicNote,
                        onClick = { onIntent(Document.SetInstrumental(!instrumental)) },
                    ),
                    MenuAction(
                        stringResource(R.string.action_publish_lrclib),
                        Icons.Rounded.CloudUpload,
                        onClick = { onIntent(Publish.OpenSheet) },
                    ),
                    MenuAction(
                        stringResource(R.string.clear_timings_title),
                        Icons.Rounded.DeleteSweep,
                        enabled = state.syncedLinesCount > 0,
                        onClick = { onOpenOverlay(EditorOverlay.ClearTimings) },
                    ),
                ),
        )
    }
}

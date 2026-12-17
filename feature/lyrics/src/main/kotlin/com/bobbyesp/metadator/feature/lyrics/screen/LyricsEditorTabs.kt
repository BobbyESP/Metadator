/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.bobbyesp.metadator.core.designsystem.component.input.Choice
import com.bobbyesp.metadator.core.designsystem.component.input.ConnectedChoices
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.PreviewPlaybackClock
import com.bobbyesp.metadator.feature.lyrics.edit.EditTab
import com.bobbyesp.metadator.feature.lyrics.review.ReviewTab
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Document
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorState
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorTab
import com.bobbyesp.metadator.feature.lyrics.sync.SyncTab

@Composable
internal fun LyricsEditorTabChoices(
    selected: LyricsEditorTab,
    onSelect: (LyricsEditorTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    ConnectedChoices(
        choices =
            listOf(
                Choice(
                    LyricsEditorTab.Edit,
                    stringResource(R.string.mode_edit),
                    Icons.Rounded.EditNote,
                ),
                Choice(
                    LyricsEditorTab.Sync,
                    stringResource(R.string.mode_sync),
                    Icons.Rounded.Timer,
                ),
                Choice(
                    LyricsEditorTab.Review,
                    stringResource(R.string.mode_review),
                    Icons.Rounded.Visibility,
                ),
            ),
        selected = selected,
        onSelect = onSelect,
        fill = true,
        modifier = modifier.fillMaxWidth(),
    )
}

/** The open tab, given only the parts of the state it shows. */
@Composable
internal fun LyricsEditorTabContent(
    state: LyricsEditorState,
    clock: PreviewPlaybackClock,
    bottomClearance: Dp,
    playerExpanded: Boolean,
    onPlayerExpandedChange: (Boolean) -> Unit,
    onIntent: (LyricsEditorIntent) -> Unit,
    onOpenOverlay: (EditorOverlay) -> Unit,
    onPasteFromClipboard: () -> Unit,
    onCopyOutput: (String) -> Unit,
    onPickImportFile: () -> Unit,
    onPickExportFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val openSyllables = { line: Int ->
        onIntent(Document.MakeWordSynced)
        onOpenOverlay(EditorOverlay.Syllables(line))
    }
    val openOptions = { onOpenOverlay(EditorOverlay.Options) }
    Box(modifier) {
        when (state.activeTab) {
            LyricsEditorTab.Edit ->
                EditTab(
                    document = state.document.current,
                    edit = state.edit,
                    bottomClearance = bottomClearance,
                    onIntent = onIntent,
                    onOpenTiming = { onOpenOverlay(EditorOverlay.LineTiming(it)) },
                    onOpenSyllables = openSyllables,
                    onPasteFromClipboard = onPasteFromClipboard,
                    onPickImportFile = onPickImportFile,
                )
            LyricsEditorTab.Sync ->
                SyncTab(
                    document = state.document.current,
                    sync = state.sync,
                    finished = state.syncFinished,
                    playback = state.playback,
                    clock = clock,
                    playerExpanded = playerExpanded,
                    onPlayerExpandedChange = onPlayerExpandedChange,
                    onIntent = onIntent,
                    onOpenSyllables = openSyllables,
                )
            LyricsEditorTab.Review ->
                ReviewTab(
                    document = state.document.current,
                    output = state.output,
                    clock = clock,
                    bottomClearance = bottomClearance,
                    onIntent = onIntent,
                    onOpenOptions = openOptions,
                    onCopyOutput = onCopyOutput,
                    onExportFile = onPickExportFile,
                )
        }
    }
}

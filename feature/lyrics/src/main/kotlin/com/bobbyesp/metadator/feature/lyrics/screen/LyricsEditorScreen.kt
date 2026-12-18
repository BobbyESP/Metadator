/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.blur.rememberBlurSource
import com.bobbyesp.metadator.core.designsystem.component.LoadingScreen
import com.bobbyesp.metadator.core.designsystem.component.input.isShortcut
import com.bobbyesp.metadator.core.designsystem.component.sidesOf
import com.bobbyesp.metadator.core.designsystem.component.surface.FloatingActionToolbarDefaults
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.lyrics.components.BottomDock
import com.bobbyesp.metadator.feature.lyrics.components.PreviewPlayer
import com.bobbyesp.metadator.feature.lyrics.components.rememberPreviewPlaybackClock
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Preview
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Transfer
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorState
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorStatus
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorTab

@Composable
internal fun LyricsEditorScreen(
    state: LyricsEditorState,
    positionMs: () -> Long,
    onIntent: (LyricsEditorIntent) -> Unit,
    onClose: () -> Unit,
    showClose: Boolean,
    modifier: Modifier = Modifier,
    onPasteFromClipboard: () -> Unit = {},
    onCopyOutput: (String) -> Unit = {},
    onPickImportFile: () -> Unit = {},
    onPickExportFile: () -> Unit = {},
) {
    val overlayState =
        rememberSaveable(stateSaver = EditorOverlay.Saver) { mutableStateOf<EditorOverlay?>(null) }
    val openOverlay = remember { { opened: EditorOverlay -> overlayState.value = opened } }
    val dismissOverlay = remember { { overlayState.value = null } }

    val isDirty = state.isDirty
    val leave = { if (isDirty) overlayState.value = EditorOverlay.Discard else onClose() }

    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = isDirty,
        onBackCompleted = { overlayState.value = EditorOverlay.Discard },
    )

    val screenModifier =
        (if (state.playback.isPlaying) modifier.keepScreenOn() else modifier).onPreviewKeyEvent {
            event ->
            if (state.status != LyricsEditorStatus.Ready) return@onPreviewKeyEvent false
            when {
                event.isShortcut(Key.S, ctrl = true) &&
                    !state.saving &&
                    (state.isDirty || state.returnToEditor) -> {
                    openOverlay(EditorOverlay.ConfirmSave)
                    true
                }
                state.activeTab != LyricsEditorTab.Edit &&
                    event.isShortcut(Key.Z, ctrl = true) &&
                    state.document.history.canUndo -> {
                    onIntent(LyricsEditorIntent.Undo)
                    true
                }
                state.activeTab != LyricsEditorTab.Edit &&
                    event.isShortcut(Key.Z, ctrl = true, shift = true) &&
                    state.document.history.canRedo -> {
                    onIntent(LyricsEditorIntent.Redo)
                    true
                }
                state.activeTab != LyricsEditorTab.Edit &&
                    event.isShortcut(Key.Spacebar) &&
                    state.playback.isLoaded -> {
                    onIntent(Preview.PlayPause)
                    true
                }
                else -> false
            }
        }

    Scaffold(
        modifier = screenModifier,
        topBar = {
            LyricsEditorTopBar(
                state = state,
                showClose = showClose,
                onClose = leave,
                onIntent = onIntent,
                onPasteFromClipboard = onPasteFromClipboard,
                onCopyOutput = onCopyOutput,
                onPickImportFile = onPickImportFile,
                onPickExportFile = onPickExportFile,
                onOpenOverlay = openOverlay,
            )
        },
    ) { padding ->
        when (state.status) {
            LyricsEditorStatus.Loading -> LoadingScreen(Modifier.padding(padding))
            LyricsEditorStatus.Ready -> {
                BoxWithConstraints(
                    modifier =
                        Modifier.fillMaxSize()
                            .padding(top = padding.calculateTopPadding())
                            .sidesOf(padding)
                ) {
                    LyricsEditorWorkspace(
                        state = state,
                        positionMs = positionMs,
                        compactHeight = maxHeight < 480.dp,
                        headerInOneRow = maxHeight < 480.dp && maxWidth >= 600.dp,
                        onIntent = onIntent,
                        onOpenOverlay = openOverlay,
                        onPasteFromClipboard = onPasteFromClipboard,
                        onCopyOutput = onCopyOutput,
                        onPickImportFile = onPickImportFile,
                        onPickExportFile = onPickExportFile,
                    )
                }
            }
            else ->
                LyricsEditorProblem(
                    status = state.status,
                    onRetry = { onIntent(LyricsEditorIntent.Reload) },
                    onClose = onClose,
                    modifier = Modifier.padding(padding),
                )
        }
    }

    LyricsEditorOverlays(
        overlayState = overlayState,
        state = state,
        positionMs = positionMs,
        onIntent = onIntent,
        onOpenOverlay = openOverlay,
        onDismiss = dismissOverlay,
        onDiscard = onClose,
    )
}

/**
 * The header, the open tab and the bottom dock. Only the tab makes room for the keyboard, so the
 * player and the toolbar stay behind it instead of riding up with it. The tab already keeps its end
 * clear of the dock, so it gives the keyboard only the part of its height the dock does not cover.
 */
@Composable
private fun LyricsEditorWorkspace(
    state: LyricsEditorState,
    positionMs: () -> Long,
    compactHeight: Boolean,
    headerInOneRow: Boolean,
    onIntent: (LyricsEditorIntent) -> Unit,
    onOpenOverlay: (EditorOverlay) -> Unit,
    onPasteFromClipboard: () -> Unit,
    onCopyOutput: (String) -> Unit,
    onPickImportFile: () -> Unit,
    onPickExportFile: () -> Unit,
) {
    val blurSource = rememberBlurSource()
    val clock = rememberPreviewPlaybackClock(state.playback, positionMs)
    var playerExpanded by rememberSaveable { mutableStateOf(false) }
    var dockHeight by remember { mutableStateOf(Spacing.floatingClearance) }
    val docked = state.activeTab != LyricsEditorTab.Sync
    val bottomClearance = dockHeight + Spacing.small
    val keyboard =
        if (docked) WindowInsets.ime.exclude(WindowInsets(bottom = bottomClearance))
        else WindowInsets.ime
    Box(Modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .windowInsetsPadding(keyboard)
                    .then(if (docked) Modifier.blurSource(blurSource) else Modifier)
        ) {
            LyricsEditorHeader(state = state, oneRow = headerInOneRow, onIntent = onIntent)
            LyricsEditorTabContent(
                state = state,
                clock = clock,
                bottomClearance = bottomClearance,
                playerExpanded = playerExpanded,
                onPlayerExpandedChange = { playerExpanded = it },
                onIntent = onIntent,
                onOpenOverlay = onOpenOverlay,
                onPasteFromClipboard = onPasteFromClipboard,
                onCopyOutput = onCopyOutput,
                onPickImportFile = onPickImportFile,
                onPickExportFile = onPickExportFile,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }

        if (docked) {
            BottomDock(
                onHeightChange = { dockHeight = it },
                blurSource = blurSource,
                topShape = MaterialTheme.shapes.extraLarge,
                bottomShape = FloatingActionToolbarDefaults.HaloShape,
                modifier = Modifier.align(Alignment.BottomCenter),
                top = {
                    PreviewPlayer(
                        playback = state.playback,
                        clock = clock,
                        lines = state.document.current.lines,
                        expanded = playerExpanded,
                        onExpandedChange = { playerExpanded = it },
                        onIntent = onIntent,
                        compact = compactHeight,
                        floating = true,
                    )
                },
                bottom = {
                    LyricsEditorToolbar(
                        dirty = state.isDirty,
                        saving = state.saving,
                        findingOnline = state.findingOnline,
                        returnToEditor = state.returnToEditor,
                        canUndo = state.document.history.canUndo,
                        onSaveOrApply = { onOpenOverlay(EditorOverlay.ConfirmSave) },
                        onFindOnline = { onIntent(Transfer.FindOnline) },
                        onOpenOptions = { onOpenOverlay(EditorOverlay.Options) },
                        onUndo = { onIntent(LyricsEditorIntent.Undo) },
                    )
                },
            )
        }
    }
}

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.bobbyesp.metadator.core.designsystem.blur.blurBehindDialogProperties
import com.bobbyesp.metadator.core.designsystem.blur.blurHalo
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.blur.rememberBlurSource
import com.bobbyesp.metadator.core.designsystem.component.ActionMenu
import com.bobbyesp.metadator.core.designsystem.component.Choice
import com.bobbyesp.metadator.core.designsystem.component.ConnectedChoices
import com.bobbyesp.metadator.core.designsystem.component.FloatingActionToolbar
import com.bobbyesp.metadator.core.designsystem.component.FloatingActionToolbarDefaults
import com.bobbyesp.metadator.core.designsystem.component.LoadingScreen
import com.bobbyesp.metadator.core.designsystem.component.MenuAction
import com.bobbyesp.metadator.core.designsystem.component.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.component.sidesOf
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.snackbar.bottomControl
import com.bobbyesp.metadator.feature.lyrics.components.ExportOptionsSheet
import com.bobbyesp.metadator.feature.lyrics.components.OffsetShiftDialog
import com.bobbyesp.metadator.feature.lyrics.edit.EditTab
import com.bobbyesp.metadator.feature.lyrics.edit.LineTimingDialog
import com.bobbyesp.metadator.feature.lyrics.edit.SyllableEditorSheet
import com.bobbyesp.metadator.feature.lyrics.review.PublishSheet
import com.bobbyesp.metadator.feature.lyrics.review.ReviewTab
import com.bobbyesp.metadator.feature.lyrics.sync.SyncTab

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LyricsEditorScreen(
    state: LyricsEditorState,
    onIntent: (LyricsEditorIntent) -> Unit,
    onPasteFromClipboard: () -> Unit,
    onCopyOutput: (String) -> Unit,
    onPickImportFile: () -> Unit,
    onPickExportFile: () -> Unit,
    onClose: () -> Unit,
    showClose: Boolean,
    modifier: Modifier = Modifier,
) {
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var showOffsetDialog by rememberSaveable { mutableStateOf(false) }
    var showOptionsSheet by rememberSaveable { mutableStateOf(false) }
    var confirmClearTimings by rememberSaveable { mutableStateOf(false) }

    val isDirty = state.isDirty
    val leave = {
        if (isDirty) confirmDiscard = true else onClose()
    }

    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = isDirty,
        onBackCompleted = { confirmDiscard = true },
    )

    val blurSource = rememberBlurSource()

    val screenModifier = if (state.playback.isPlaying) modifier.keepScreenOn() else modifier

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
                onOpenOffsetDialog = { showOffsetDialog = true },
                onOpenOptionsSheet = { showOptionsSheet = true },
                onRequestClearTimings = { confirmClearTimings = true },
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
                            .imePadding()
                ) {
                    val compactHeight = maxHeight < 480.dp
                    Box(Modifier.fillMaxSize()) {
                        Column(modifier = Modifier.fillMaxSize().blurSource(blurSource)) {
                            val tabChoices =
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
                                )
                            ConnectedChoices(
                                choices = tabChoices,
                                selected = state.activeTab,
                                onSelect = { onIntent(LyricsEditorIntent.SelectTab(it)) },
                                fill = true,
                                modifier =
                                    Modifier.readableWidth()
                                        .padding(
                                            horizontal = Spacing.screen,
                                            vertical =
                                                if (compactHeight) Spacing.extraSmall
                                                else Spacing.small,
                                        ),
                            )

                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                when (state.activeTab) {
                                    LyricsEditorTab.Edit ->
                                        EditTab(
                                            state = state,
                                            onIntent = onIntent,
                                            onPasteFromClipboard = onPasteFromClipboard,
                                            onPickImportFile = onPickImportFile,
                                        )

                                    LyricsEditorTab.Sync ->
                                        SyncTab(
                                            state = state,
                                            onIntent = onIntent,
                                            onOpenOptions = { showOptionsSheet = true },
                                        )

                                    LyricsEditorTab.Review ->
                                        ReviewTab(
                                            state = state,
                                            onIntent = onIntent,
                                            onOpenOptions = { showOptionsSheet = true },
                                            onCopyOutput = onCopyOutput,
                                            onExportFile = onPickExportFile,
                                        )
                                }
                            }
                        }

                        if (state.activeTab != LyricsEditorTab.Sync) {
                            LyricsEditorToolbar(
                                dirty = isDirty,
                                saving = state.saving,
                                findingOnline = state.findingOnline,
                                returnToEditor = state.returnToEditor,
                                canUndo = state.history.canUndo,
                                onSaveOrApply = { onIntent(LyricsEditorIntent.SaveOrApply) },
                                onFindOnline = { onIntent(LyricsEditorIntent.FindOnline) },
                                onOpenOptions = { showOptionsSheet = true },
                                onUndo = { onIntent(LyricsEditorIntent.Undo) },
                                modifier =
                                    Modifier.align(Alignment.BottomCenter)
                                        .navigationBarsPadding()
                                        .padding(bottom = Spacing.large)
                                        .bottomControl()
                                        .blurHalo(
                                            blurSource,
                                            FloatingActionToolbarDefaults.HaloShape,
                                        ),
                            )
                        }
                    }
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

    state.syllableEditorLineIndex?.let { lineIdx ->
        state.document.lines.getOrNull(lineIdx)?.let { line ->
            SyllableEditorSheet(
                lineIndex = lineIdx,
                line = line,
                onSplitSegment = { segIdx, splitAt ->
                    onIntent(LyricsEditorIntent.SplitSegment(lineIdx, segIdx, splitAt))
                },
                onMergeSegments = { firstIdx ->
                    onIntent(LyricsEditorIntent.MergeSegments(lineIdx, firstIdx))
                },
                onAutoSplitSegment = { segIdx ->
                    onIntent(LyricsEditorIntent.AutoSplitSegment(lineIdx, segIdx))
                },
                onUpdateSegmentTiming = { segIdx, startMs, endMs ->
                    onIntent(
                        LyricsEditorIntent.UpdateSegmentTiming(lineIdx, segIdx, startMs, endMs)
                    )
                },
                onDismiss = { onIntent(LyricsEditorIntent.CloseSyllableEditor) },
            )
        }
    }

    state.timingDialogLineIndex?.let { lineIdx ->
        state.document.lines.getOrNull(lineIdx)?.let { line ->
            LineTimingDialog(
                lineIndex = lineIdx,
                line = line,
                currentPlaybackMs = state.playback.positionMs,
                onSave = { startMs, endMs ->
                    onIntent(LyricsEditorIntent.UpdateLineTiming(lineIdx, startMs, endMs))
                },
                onClear = { onIntent(LyricsEditorIntent.ClearLineTiming(lineIdx)) },
                onDismiss = { onIntent(LyricsEditorIntent.CloseTimingDialog) },
            )
        }
    }

    if (showOffsetDialog) {
        OffsetShiftDialog(
            activeLineIndex = state.activeLineIndex,
            hasActiveLine = state.document.lines.isNotEmpty(),
            onApply = { delta, fromLine ->
                onIntent(LyricsEditorIntent.ShiftTimestamps(delta, fromLine))
            },
            onDismiss = { showOffsetDialog = false },
        )
    }

    if (showOptionsSheet) {
        ExportOptionsSheet(
            format = state.outputFormat,
            lrcOptions = state.lrcOptions,
            tapOffsetMs = state.tapOffsetMs,
            onFormatChange = { onIntent(LyricsEditorIntent.SetOutputFormat(it)) },
            onLrcOptionsChange = { onIntent(LyricsEditorIntent.SetLrcOptions(it)) },
            onTapOffsetChange = { onIntent(LyricsEditorIntent.SetTapOffsetMs(it)) },
            onDismiss = { showOptionsSheet = false },
        )
    }

    if (state.publish.open) {
        PublishSheet(
            document = state.document,
            publishState = state.publish,
            onPublish = { onIntent(LyricsEditorIntent.PublishToLrcLib) },
            onCancel = { onIntent(LyricsEditorIntent.CancelPublish) },
            onDismiss = { onIntent(LyricsEditorIntent.ClosePublishSheet) },
        )
    }

    if (confirmClearTimings) {
        AlertDialog(
            onDismissRequest = { confirmClearTimings = false },
            properties = blurBehindDialogProperties(),
            icon = { Icon(Icons.Rounded.DeleteSweep, contentDescription = null) },
            title = { Text(stringResource(R.string.clear_timings_title)) },
            text = { Text(stringResource(R.string.clear_timings_desc)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearTimings = false
                        onIntent(LyricsEditorIntent.ClearAllTimings)
                    }
                ) {
                    Text(stringResource(R.string.action_clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearTimings = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            properties = blurBehindDialogProperties(),
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null) },
            title = { Text(stringResource(R.string.discard_lyrics_title)) },
            text = { Text(stringResource(R.string.discard_lyrics_desc)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDiscard = false
                        onClose()
                    }
                ) {
                    Text(stringResource(R.string.action_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) {
                    Text(stringResource(R.string.action_keep_editing))
                }
            },
        )
    }
}

@Composable
private fun LyricsEditorTopBar(
    state: LyricsEditorState,
    showClose: Boolean,
    onClose: () -> Unit,
    onIntent: (LyricsEditorIntent) -> Unit,
    onPasteFromClipboard: () -> Unit,
    onCopyOutput: (String) -> Unit,
    onPickImportFile: () -> Unit,
    onPickExportFile: () -> Unit,
    onOpenOffsetDialog: () -> Unit,
    onOpenOptionsSheet: () -> Unit,
    onRequestClearTimings: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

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
                        onClick = { onIntent(LyricsEditorIntent.SaveOrApply) },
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
                    enabled = state.history.canUndo,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = stringResource(R.string.action_undo),
                    )
                }
                IconButton(
                    onClick = { onIntent(LyricsEditorIntent.Redo) },
                    enabled = state.history.canRedo,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Redo,
                        contentDescription = stringResource(R.string.action_redo),
                    )
                }
                Box {
                    IconButton(
                        onClick = { menuOpen = true },
                        shapes = IconButtonDefaults.shapes(),
                    ) {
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
                                    onClick = { onIntent(LyricsEditorIntent.FindOnline) },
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
                                    enabled = state.formattedOutput.isNotBlank(),
                                    onClick = onPickExportFile,
                                ),
                                MenuAction(
                                    stringResource(R.string.action_copy),
                                    Icons.Rounded.ContentCopy,
                                    enabled = state.formattedOutput.isNotBlank(),
                                    onClick = { onCopyOutput(state.formattedOutput) },
                                ),
                                MenuAction(
                                    stringResource(R.string.offset_shift_title),
                                    Icons.Rounded.Schedule,
                                    enabled = state.syncedLinesCount > 0,
                                    onClick = onOpenOffsetDialog,
                                ),
                                MenuAction(
                                    stringResource(R.string.options_sheet_title),
                                    Icons.Rounded.Tune,
                                    onClick = onOpenOptionsSheet,
                                ),
                                MenuAction(
                                    stringResource(R.string.action_publish_lrclib),
                                    Icons.Rounded.CloudUpload,
                                    onClick = { onIntent(LyricsEditorIntent.OpenPublishSheet) },
                                ),
                                MenuAction(
                                    stringResource(R.string.clear_timings_title),
                                    Icons.Rounded.DeleteSweep,
                                    enabled = state.syncedLinesCount > 0,
                                    onClick = onRequestClearTimings,
                                ),
                            ),
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LyricsEditorToolbar(
    dirty: Boolean,
    saving: Boolean,
    findingOnline: Boolean,
    returnToEditor: Boolean,
    canUndo: Boolean,
    onSaveOrApply: () -> Unit,
    onFindOnline: () -> Unit,
    onOpenOptions: () -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val savingLabel = stringResource(R.string.saving_label)
    FloatingActionToolbar(
        onPrimaryAction = {
            if (!saving && (dirty || returnToEditor)) onSaveOrApply()
        },
        primaryAction = {
            if (saving) {
                LoadingIndicator(
                    modifier = Modifier.semantics { contentDescription = savingLabel },
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            } else {
                Icon(
                    if (returnToEditor) Icons.Rounded.Check else Icons.Rounded.Save,
                    contentDescription =
                        stringResource(
                            if (returnToEditor) R.string.action_apply else R.string.action_save
                        ),
                )
            }
        },
        modifier = modifier,
    ) {
        IconButton(
            onClick = onFindOnline,
            enabled = !findingOnline,
            shapes = IconButtonDefaults.shapes(),
        ) {
            if (findingOnline) LoadingIndicator()
            else Icon(Icons.Rounded.Lyrics, stringResource(CoreUiR.string.lyrics_find))
        }
        IconButton(onClick = onOpenOptions, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.Tune, stringResource(R.string.options_sheet_title))
        }
        IconButton(onClick = onUndo, enabled = canUndo, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.action_undo))
        }
    }
}

@Composable
private fun LyricsEditorProblem(
    status: LyricsEditorStatus,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title: String
    val desc: String
    val icon: androidx.compose.ui.graphics.vector.ImageVector
    when (status) {
        LyricsEditorStatus.NotFound -> {
            title = stringResource(R.string.problem_not_found_title)
            desc = stringResource(R.string.problem_not_found_desc)
            icon = Icons.Rounded.SearchOff
        }
        LyricsEditorStatus.AccessDenied -> {
            title = stringResource(R.string.problem_denied_title)
            desc = stringResource(R.string.problem_denied_desc)
            icon = Icons.Rounded.Error
        }
        LyricsEditorStatus.Unsupported -> {
            title = stringResource(R.string.problem_unsupported_title)
            desc = stringResource(R.string.problem_unsupported_desc)
            icon = Icons.Rounded.Error
        }
        is LyricsEditorStatus.Failed -> {
            title = stringResource(R.string.problem_failed_title)
            desc = status.message.ifBlank { stringResource(R.string.problem_failed_desc) }
            icon = Icons.Rounded.Error
        }
        else -> return
    }
    Box(modifier.fillMaxSize().padding(Spacing.screen), contentAlignment = Alignment.Center) {
        PlaceholderCard(
            title = title,
            description = desc,
            icon = icon,
            isError = true,
            actionText = stringResource(R.string.action_retry),
            onAction = onRetry,
            secondaryActionText = stringResource(CoreUiR.string.close),
            onSecondaryAction = onClose,
        )
    }
}

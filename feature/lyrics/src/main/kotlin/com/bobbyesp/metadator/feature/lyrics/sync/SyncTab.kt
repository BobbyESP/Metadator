/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.rememberBlurSource
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.component.surface.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.editor.LyricsSync
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.BottomDock
import com.bobbyesp.metadator.feature.lyrics.components.PreviewPlaybackClock
import com.bobbyesp.metadator.feature.lyrics.components.PreviewPlayer
import com.bobbyesp.metadator.feature.lyrics.components.SyncPlayerExtras
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Document
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Preview
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Sync
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorTab
import com.bobbyesp.metadator.feature.lyrics.state.PreviewTransport
import com.bobbyesp.metadator.feature.lyrics.state.SyncUiState
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsType

/**
 * Taps along with the song. A word-synced document is synced word by word and any other line by
 * line, so the type picked above the tabs decides what a tap times.
 */
@Composable
internal fun SyncTab(
    document: LyricsDocument,
    sync: SyncUiState,
    canSetEnd: Boolean,
    playback: PreviewTransport,
    clock: PreviewPlaybackClock,
    onIntent: (LyricsEditorIntent) -> Unit,
    onOpenSyllables: (lineIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lines = document.lines
    if (lines.isEmpty() || document.metadata.instrumental) {
        Box(modifier.fillMaxSize().padding(Spacing.screen), contentAlignment = Alignment.Center) {
            PlaceholderCard(
                title = stringResource(R.string.sync_no_lines_title),
                description = stringResource(R.string.sync_no_lines_desc),
                icon = Icons.Rounded.Lyrics,
                actionText = stringResource(R.string.mode_edit),
                actionIcon = Icons.Rounded.Lyrics,
                onAction = { onIntent(LyricsEditorIntent.SelectTab(LyricsEditorTab.Edit)) },
            )
        }
        return
    }

    val words = document.type == LyricsType.WordSynced
    val activeLine = lines.getOrNull(sync.cursor.line)
    val previewSegments =
        remember(words, activeLine) {
            if (words && activeLine != null) LyricsSync.previewSegments(activeLine) else emptyList()
        }
    val canNudge =
        if (words) {
            activeLine?.segments?.getOrNull(sync.cursor.segment)?.isTimed == true
        } else {
            activeLine?.isTimed == true
        }
    val primaryLabel = stringResource(if (words) R.string.sync_tap_word else R.string.sync_tap_line)
    val targetPreview =
        if (words) {
            previewSegments.getOrNull(sync.cursor.segment)?.text?.trim().orEmpty()
        } else {
            activeLine?.text.orEmpty()
        }
    val hasTarget = activeLine != null
    val canStepBack = hasTarget && (sync.cursor.line > 0 || (words && sync.cursor.segment > 0))
    val extras =
        remember(sync.loopActiveLine, sync.tapOffsetMs) {
            SyncPlayerExtras(sync.loopActiveLine, sync.tapOffsetMs)
        }
    val actions =
        remember(onIntent, words, sync.cursor) {
            SyncDeckActions(
                onTouchDown = { onIntent(Sync.TouchDown) },
                onTouchUp = { held -> onIntent(Sync.TouchUp(held)) },
                onStepBack = { onIntent(Sync.StepBack) },
                onSetEnd = { onIntent(Sync.SetEndAndAdvance) },
                onNudge = { delta ->
                    if (words) {
                        onIntent(
                            Document.NudgeSegment(sync.cursor.line, sync.cursor.segment, delta)
                        )
                    } else {
                        onIntent(Document.NudgeLine(sync.cursor.line, delta))
                    }
                },
                onClearTiming = {
                    if (words) {
                        onIntent(
                            Document.UpdateSegmentTiming(
                                sync.cursor.line,
                                sync.cursor.segment,
                                null,
                                null,
                            )
                        )
                    } else {
                        onIntent(Document.ClearLineTiming(sync.cursor.line))
                    }
                },
            )
        }

    var showSettings by rememberSaveable { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val compact = maxHeight < 480.dp
        if (maxWidth >= 760.dp) {
            val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val sideWidth = (maxWidth * 0.4f).coerceIn(340.dp, 440.dp)
            val pausedAtStart by
                remember(playback.isPlaying, clock) {
                    derivedStateOf { !playback.isPlaying && clock.positionMs == 0L }
                }
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = Spacing.extraLarge),
                horizontalArrangement = Arrangement.spacedBy(Spacing.extraLarge),
            ) {
                Column(
                    modifier =
                        Modifier.width(sideWidth)
                            .verticalScroll(rememberScrollState())
                            .navigationBarsPadding()
                            .padding(vertical = Spacing.medium),
                    verticalArrangement = Arrangement.spacedBy(Spacing.medium),
                ) {
                    PreviewPlayer(
                        playback = playback,
                        clock = clock,
                        lines = lines,
                        expanded = true,
                        onExpandedChange = null,
                        onIntent = onIntent,
                        sync = extras,
                        compact = compact,
                    )
                    NudgeStrip(
                        enabled = canNudge,
                        onNudge = actions.onNudge,
                        onClearTiming = actions.onClearTiming,
                    )
                    SyncPadRow(
                        primaryLabel = primaryLabel,
                        targetPreview = targetPreview,
                        enabled = hasTarget,
                        pausedAtStart = pausedAtStart,
                        stepBackEnabled = canStepBack,
                        setEndEnabled = canSetEnd,
                        actions = actions,
                    )
                }
                SyncStage(
                    document = document,
                    words = words,
                    sync = sync,
                    clock = clock,
                    isPlaybackRunning = playback.isPlaying && !playback.isBuffering,
                    blurSource = null,
                    bottomPadding = navBar + Spacing.large,
                    onIntent = onIntent,
                    onOpenSyllables = onOpenSyllables,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            val source = rememberBlurSource()
            var dockHeight by remember { mutableStateOf(DockEstimate) }
            SyncStage(
                document = document,
                words = words,
                sync = sync,
                clock = clock,
                isPlaybackRunning = playback.isPlaying && !playback.isBuffering,
                blurSource = source,
                bottomPadding = dockHeight + Spacing.small,
                onIntent = onIntent,
                onOpenSyllables = onOpenSyllables,
                modifier = Modifier.readableWidth(),
            )
            BottomDock(
                onHeightChange = { dockHeight = it },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                SyncDeck(
                    playback = playback,
                    clock = clock,
                    sync = sync,
                    primaryLabel = primaryLabel,
                    targetPreview = targetPreview,
                    hasTarget = hasTarget,
                    canSetEnd = canSetEnd,
                    canNudge = canNudge,
                    canStepBack = canStepBack,
                    blurSource = source,
                    actions = actions,
                    onIntent = onIntent,
                    onOpenSettings = { showSettings = true },
                )
            }
            if (showSettings) {
                SyncSettingsSheet(
                    playback = playback,
                    clock = clock,
                    lines = lines,
                    extras = extras,
                    onIntent = onIntent,
                    onDismiss = { showSettings = false },
                )
            }
        }
    }
}

@Composable
private fun SyncStage(
    document: LyricsDocument,
    words: Boolean,
    sync: SyncUiState,
    clock: PreviewPlaybackClock,
    isPlaybackRunning: Boolean,
    blurSource: BlurSource?,
    bottomPadding: Dp,
    onIntent: (LyricsEditorIntent) -> Unit,
    onOpenSyllables: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val seekTo = { positionMs: Long -> onIntent(Preview.SeekTo(positionMs)) }
    if (words) {
        WordSyncStage(
            document = document,
            activeLineIndex = sync.cursor.line,
            activeSegmentIndex = sync.cursor.segment,
            clock = clock,
            onSelect = { line, segment -> onIntent(Sync.Select(line, segment)) },
            onSeekTo = seekTo,
            onEditSyllables = onOpenSyllables,
            onClearWordTimings = { onIntent(Document.ClearLineWordTimings(it)) },
            blurSource = blurSource,
            bottomPadding = bottomPadding,
            modifier = modifier,
        )
    } else {
        LineSyncStage(
            lines = document.lines,
            activeLineIndex = sync.cursor.line,
            clock = clock,
            isPlaybackRunning = isPlaybackRunning,
            onSelectLine = { onIntent(Sync.Select(it)) },
            onSeekTo = seekTo,
            blurSource = blurSource,
            bottomPadding = bottomPadding,
            modifier = modifier,
        )
    }
}

/** The dock's height before it is first measured: transport, nudge strip, and sync pad. */
private val DockEstimate = 210.dp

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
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
    finished: Boolean,
    playback: PreviewTransport,
    clock: PreviewPlaybackClock,
    playerExpanded: Boolean,
    onPlayerExpandedChange: (Boolean) -> Unit,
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
    val extras =
        remember(sync.loopActiveLine, sync.tapOffsetMs) {
            SyncPlayerExtras(sync.loopActiveLine, sync.tapOffsetMs)
        }
    val pad =
        remember(onIntent) {
            SyncPadActions(
                onTouchDown = { onIntent(Sync.TouchDown) },
                onTouchUp = { held -> onIntent(Sync.TouchUp(held)) },
                onStepBack = { onIntent(Sync.StepBack) },
                onSetEnd = { onIntent(Sync.SetEndAndAdvance) },
            )
        }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val compact = maxHeight < 480.dp
        if (maxWidth >= 760.dp) {
            val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val sideWidth = (maxWidth * 0.4f).coerceIn(340.dp, 440.dp)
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
                    SyncPad(lines, words, sync, finished, pad, blurSource = null)
                }
                SyncStage(
                    lines = lines,
                    words = words,
                    sync = sync,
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
                lines = lines,
                words = words,
                sync = sync,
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
                PreviewPlayer(
                    playback = playback,
                    clock = clock,
                    lines = lines,
                    expanded = playerExpanded,
                    onExpandedChange = onPlayerExpandedChange,
                    onIntent = onIntent,
                    sync = extras,
                    compact = compact,
                    blurSource = source,
                )
                SyncPad(lines, words, sync, finished, pad, blurSource = source)
            }
        }
    }
}

@Composable
private fun SyncPad(
    lines: List<LyricLineEntry>,
    words: Boolean,
    sync: SyncUiState,
    finished: Boolean,
    pad: SyncPadActions,
    blurSource: BlurSource?,
) {
    val activeLine = lines.getOrNull(sync.cursor.line)
    SyncPadBar(
        primaryLabel =
            stringResource(if (words) R.string.sync_tap_word else R.string.sync_tap_line),
        targetPreview =
            if (words) {
                activeLine?.segments?.getOrNull(sync.cursor.segment)?.text?.trim().orEmpty()
            } else {
                activeLine?.text.orEmpty()
            },
        enabled = activeLine != null,
        setEndEnabled = activeLine != null && !finished,
        blurSource = blurSource,
        actions = pad,
    )
}

@Composable
private fun SyncStage(
    lines: List<LyricLineEntry>,
    words: Boolean,
    sync: SyncUiState,
    blurSource: BlurSource?,
    bottomPadding: Dp,
    onIntent: (LyricsEditorIntent) -> Unit,
    onOpenSyllables: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val seekTo = { positionMs: Long -> onIntent(Preview.SeekTo(positionMs)) }
    if (words) {
        WordSyncStage(
            lines = lines,
            activeLineIndex = sync.cursor.line,
            activeSegmentIndex = sync.cursor.segment,
            onSelect = { line, segment -> onIntent(Sync.Select(line, segment)) },
            onSeekTo = seekTo,
            onNudge = { line, segment, delta ->
                onIntent(Document.NudgeSegment(line, segment, delta))
            },
            onEditSyllables = onOpenSyllables,
            onClearWordTimings = { onIntent(Document.ClearLineWordTimings(it)) },
            blurSource = blurSource,
            bottomPadding = bottomPadding,
            modifier = modifier,
        )
    } else {
        LineSyncStage(
            lines = lines,
            activeLineIndex = sync.cursor.line,
            onSelectLine = { onIntent(Sync.Select(it)) },
            onSeekTo = seekTo,
            onNudge = { line, delta -> onIntent(Document.NudgeLine(line, delta)) },
            blurSource = blurSource,
            bottomPadding = bottomPadding,
            modifier = modifier,
        )
    }
}

/** The dock's height before it is first measured: a collapsed player above the sync pad. */
private val DockEstimate = 200.dp

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.Choice
import com.bobbyesp.metadator.core.designsystem.component.ConnectedChoices
import com.bobbyesp.metadator.core.designsystem.component.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.lyrics.LyricsEditorIntent
import com.bobbyesp.metadator.feature.lyrics.LyricsEditorState
import com.bobbyesp.metadator.feature.lyrics.LyricsEditorTab
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.SyncGranularity

@Composable
internal fun SyncTab(
    state: LyricsEditorState,
    onIntent: (LyricsEditorIntent) -> Unit,
    onOpenOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lines = state.document.lines
    if (lines.isEmpty() || state.document.metadata.instrumental) {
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

    val granularityChoices =
        listOf(
            Choice(
                SyncGranularity.Lines,
                stringResource(R.string.sync_granularity_lines),
                Icons.Rounded.Schedule,
            ),
            Choice(
                SyncGranularity.Words,
                stringResource(R.string.sync_granularity_words),
                Icons.Rounded.Subtitles,
            ),
        )

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val availableWidth = maxWidth
        val wide = availableWidth >= 760.dp
        val compactHeight = maxHeight < 480.dp

        if (wide) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = Spacing.extraLarge),
                horizontalArrangement = Arrangement.spacedBy(Spacing.extraLarge),
            ) {
                Column(
                    modifier =
                        Modifier.width((availableWidth * 0.4f).coerceIn(340.dp, 440.dp))
                            .padding(vertical = Spacing.medium),
                    verticalArrangement = Arrangement.spacedBy(Spacing.medium),
                ) {
                    ConnectedChoices(
                        choices = granularityChoices,
                        selected = state.syncGranularity,
                        onSelect = { onIntent(LyricsEditorIntent.SetSyncGranularity(it)) },
                        fill = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TransportDeck(
                        playback = state.playback,
                        lines = lines,
                        loopActiveLine = state.loopActiveLine,
                        tapOffsetMs = state.tapOffsetMs,
                        compact = compactHeight,
                        onPlayPause = { onIntent(LyricsEditorIntent.PreviewPlayPause) },
                        onSeekTo = { onIntent(LyricsEditorIntent.PreviewSeekTo(it)) },
                        onSeekBy = { onIntent(LyricsEditorIntent.PreviewSeekBy(it)) },
                        onSetSpeed = { onIntent(LyricsEditorIntent.PreviewSetSpeed(it)) },
                        onToggleLoopLine = { onIntent(LyricsEditorIntent.ToggleLoopActiveLine) },
                        onOpenOptions = onOpenOptions,
                    )
                    val activeLine = lines.getOrNull(state.activeLineIndex)
                    val previewText =
                        if (state.syncGranularity == SyncGranularity.Words) {
                            activeLine
                                ?.segments
                                ?.getOrNull(state.activeSegmentIndex)
                                ?.text
                                ?.trim()
                                .orEmpty()
                        } else {
                            activeLine?.text.orEmpty()
                        }
                    SyncPadBar(
                        primaryLabel =
                            stringResource(
                                if (state.syncGranularity == SyncGranularity.Words)
                                    R.string.sync_tap_word
                                else R.string.sync_tap_line
                            ),
                        targetPreview = previewText,
                        enabled = true,
                        blurSource = null,
                        onTouchDown = { onIntent(LyricsEditorIntent.SyncTouchDown) },
                        onTouchUp = { held -> onIntent(LyricsEditorIntent.SyncTouchUp(held)) },
                        onStepBack = { onIntent(LyricsEditorIntent.SyncStepBack) },
                        onSetEnd = { onIntent(LyricsEditorIntent.SyncSetEndAndAdvance) },
                    )
                }

                Box(Modifier.weight(1f)) {
                    if (state.syncGranularity == SyncGranularity.Lines) {
                        LineSyncStage(
                            lines = lines,
                            activeLineIndex = state.activeLineIndex,
                            onIntent = onIntent,
                            showBottomPadInline = false,
                        )
                    } else {
                        WordSyncStage(
                            lines = lines,
                            activeLineIndex = state.activeLineIndex,
                            activeSegmentIndex = state.activeSegmentIndex,
                            onIntent = onIntent,
                            showBottomPadInline = false,
                        )
                    }
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .readableWidth()
                            .padding(horizontal = Spacing.screen, vertical = Spacing.small),
                    verticalArrangement = Arrangement.spacedBy(Spacing.small),
                ) {
                    ConnectedChoices(
                        choices = granularityChoices,
                        selected = state.syncGranularity,
                        onSelect = { onIntent(LyricsEditorIntent.SetSyncGranularity(it)) },
                        fill = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TransportDeck(
                        playback = state.playback,
                        lines = lines,
                        loopActiveLine = state.loopActiveLine,
                        tapOffsetMs = state.tapOffsetMs,
                        compact = compactHeight,
                        onPlayPause = { onIntent(LyricsEditorIntent.PreviewPlayPause) },
                        onSeekTo = { onIntent(LyricsEditorIntent.PreviewSeekTo(it)) },
                        onSeekBy = { onIntent(LyricsEditorIntent.PreviewSeekBy(it)) },
                        onSetSpeed = { onIntent(LyricsEditorIntent.PreviewSetSpeed(it)) },
                        onToggleLoopLine = { onIntent(LyricsEditorIntent.ToggleLoopActiveLine) },
                        onOpenOptions = onOpenOptions,
                    )
                }

                Box(Modifier.weight(1f).readableWidth()) {
                    if (state.syncGranularity == SyncGranularity.Lines) {
                        LineSyncStage(
                            lines = lines,
                            activeLineIndex = state.activeLineIndex,
                            onIntent = onIntent,
                            showBottomPadInline = true,
                        )
                    } else {
                        WordSyncStage(
                            lines = lines,
                            activeLineIndex = state.activeLineIndex,
                            activeSegmentIndex = state.activeSegmentIndex,
                            onIntent = onIntent,
                            showBottomPadInline = true,
                        )
                    }
                }
            }
        }
    }
}

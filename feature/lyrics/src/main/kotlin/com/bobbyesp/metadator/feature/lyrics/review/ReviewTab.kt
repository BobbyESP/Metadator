/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.bobbyesp.metadator.core.designsystem.component.input.Choice
import com.bobbyesp.metadator.core.designsystem.component.input.ConnectedChoices
import com.bobbyesp.metadator.core.designsystem.component.input.LabelChip
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.PreviewPlaybackClock
import com.bobbyesp.metadator.feature.lyrics.components.labelRes
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Preview
import com.bobbyesp.metadator.feature.lyrics.state.OutputUiState
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.SongLyrics

private enum class ReviewPane {
    Preview,
    Code,
}

@Composable
internal fun ReviewTab(
    document: LyricsDocument,
    output: OutputUiState,
    clock: PreviewPlaybackClock,
    bottomClearance: Dp,
    onIntent: (LyricsEditorIntent) -> Unit,
    onOpenOptions: () -> Unit,
    onCopyOutput: (String) -> Unit,
    onExportFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val songLyrics = remember(document) { document.toSongLyrics() }
    var subPane by rememberSaveable { mutableStateOf(ReviewPane.Preview) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val wide = maxWidth >= 760.dp

        if (wide) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = Spacing.extraLarge),
                horizontalArrangement = Arrangement.spacedBy(Spacing.extraLarge),
            ) {
                PreviewPane(
                    songLyrics = songLyrics,
                    format = output.format,
                    clock = clock,
                    bottomClearance = bottomClearance,
                    onIntent = onIntent,
                    modifier = Modifier.weight(1f).fillMaxSize(),
                )
                InspectorAndRawPane(
                    output = output,
                    onIntent = onIntent,
                    onOpenOptions = onOpenOptions,
                    onCopyOutput = onCopyOutput,
                    onExportFile = onExportFile,
                    bottomClearance = bottomClearance,
                    modifier = Modifier.weight(1f).fillMaxSize(),
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxSize().readableWidth()) {
                ConnectedChoices(
                    choices =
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
                        ),
                    selected = subPane,
                    onSelect = { subPane = it },
                    fill = true,
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(horizontal = Spacing.screen, vertical = Spacing.small),
                )

                if (subPane == ReviewPane.Preview) {
                    PreviewPane(
                        songLyrics = songLyrics,
                        format = output.format,
                        clock = clock,
                        bottomClearance = bottomClearance,
                        onIntent = onIntent,
                        headerModifier = Modifier.padding(horizontal = Spacing.screen),
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    InspectorAndRawPane(
                        output = output,
                        onIntent = onIntent,
                        onOpenOptions = onOpenOptions,
                        onCopyOutput = onCopyOutput,
                        onExportFile = onExportFile,
                        bottomClearance = bottomClearance,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewPane(
    songLyrics: SongLyrics?,
    format: LyricsFormat,
    clock: PreviewPlaybackClock,
    bottomClearance: Dp,
    onIntent: (LyricsEditorIntent) -> Unit,
    modifier: Modifier = Modifier,
    headerModifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        PreviewHint(format = format, modifier = headerModifier)
        LiveLyricsPreview(
            songLyrics = songLyrics,
            clock = clock,
            onSeek = { onIntent(Preview.SeekTo(it)) },
            bottomClearance = bottomClearance,
            modifier = Modifier.weight(1f),
        )
    }
}

/** The preview's format, and how to check a line's timing against the audio. */
@Composable
private fun PreviewHint(format: LyricsFormat, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = Spacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
    ) {
        Text(
            stringResource(R.string.review_tap_line_to_seek),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        LabelChip(label = stringResource(format.labelRes()), icon = Icons.Rounded.Code)
    }
}

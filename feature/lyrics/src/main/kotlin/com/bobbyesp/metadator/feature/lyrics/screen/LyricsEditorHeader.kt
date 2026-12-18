/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import com.bobbyesp.metadator.core.designsystem.component.input.Choice
import com.bobbyesp.metadator.core.designsystem.component.input.ConnectedIconChoices
import com.bobbyesp.metadator.core.designsystem.component.input.LabelChip
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.labelRes
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Document
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorState
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorTab
import com.bobbyesp.metadator.lyrics.api.LyricsType

/**
 * The lyrics type and the tabs. The type belongs to the whole document, so it sits above the tabs
 * on every one of them. A short window puts both in one row to leave room for the content.
 */
@Composable
internal fun LyricsEditorHeader(
    state: LyricsEditorState,
    oneRow: Boolean,
    onIntent: (LyricsEditorIntent) -> Unit,
) {
    val selectTab = { tab: LyricsEditorTab -> onIntent(LyricsEditorIntent.SelectTab(tab)) }
    val selectType = { type: LyricsType -> onIntent(Document.ConvertType(type)) }
    val document = state.document.current
    if (oneRow) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.extraSmall),
            horizontalArrangement = Arrangement.spacedBy(Spacing.large),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LyricsEditorTabChoices(state.activeTab, selectTab, Modifier.weight(1f))
            LyricsTypeRow(
                document.type,
                state.syncedLinesCount,
                document.lines.size,
                selectType,
                Modifier.weight(1f, fill = false),
            )
        }
    } else {
        Column(
            modifier =
                Modifier.readableWidth()
                    .padding(horizontal = Spacing.screen, vertical = Spacing.small),
            verticalArrangement = Arrangement.spacedBy(Spacing.small),
        ) {
            LyricsTypeRow(
                document.type,
                state.syncedLinesCount,
                document.lines.size,
                selectType,
                Modifier.fillMaxWidth(),
            )
            LyricsEditorTabChoices(state.activeTab, selectTab)
        }
    }
}

@Composable
private fun LyricsTypeRow(
    type: LyricsType,
    syncedLines: Int,
    totalLines: Int,
    onSelect: (LyricsType) -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ConnectedIconChoices(
            choices =
                listOf(
                    Choice(
                        LyricsType.Plain,
                        stringResource(LyricsType.Plain.labelRes()),
                        Icons.Rounded.Description,
                    ),
                    Choice(
                        LyricsType.LineSynced,
                        stringResource(LyricsType.LineSynced.labelRes()),
                        Icons.Rounded.Schedule,
                    ),
                    Choice(
                        LyricsType.WordSynced,
                        stringResource(LyricsType.WordSynced.labelRes()),
                        Icons.Rounded.Subtitles,
                    ),
                ),
            selected = type,
            onSelect = onSelect,
            modifier = Modifier.weight(1f, fill = false),
            labelOverflow = TextOverflow.StartEllipsis,
        )
        AnimatedVisibility(
            visible = type != LyricsType.Plain && totalLines > 0,
            enter = fadeIn(motion.defaultEffectsSpec()),
            exit = fadeOut(motion.fastEffectsSpec()),
        ) {
            val description =
                stringResource(R.string.synced_lines_count_desc, syncedLines, totalLines)
            LabelChip(
                label = stringResource(R.string.synced_lines_count, syncedLines, totalLines),
                icon = Icons.Rounded.Schedule,
                modifier =
                    Modifier.padding(start = Spacing.small).clearAndSetSemantics {
                        contentDescription = description
                    },
            )
        }
    }
}

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.bobbyesp.metadator.core.designsystem.component.input.ActionButtonGroup
import com.bobbyesp.metadator.core.designsystem.component.input.GroupAction
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.component.surface.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.lyrics.R

@Composable
internal fun InstrumentalPlaceholder(bottomClearance: Dp, onTurnOff: () -> Unit) {
    PlaceholderBox(bottomClearance) {
        PlaceholderCard(
            title = stringResource(R.string.instrumental_track_title),
            description = stringResource(R.string.instrumental_track_desc),
            icon = Icons.Rounded.MusicNote,
            actionText = stringResource(R.string.instrumental_turn_off),
            actionIcon = Icons.Rounded.EditNote,
            onAction = onTurnOff,
        )
    }
}

@Composable
internal fun EmptyLyricsPlaceholder(
    bottomClearance: Dp,
    onFindOnline: () -> Unit,
    onStartTyping: () -> Unit,
    onPaste: () -> Unit,
    onImportFile: () -> Unit,
    onBulkEdit: () -> Unit,
) {
    PlaceholderBox(bottomClearance) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.large),
        ) {
            PlaceholderCard(
                title = stringResource(R.string.empty_lyrics_title),
                description = stringResource(R.string.empty_lyrics_desc),
                icon = Icons.Rounded.Lyrics,
                actionText = stringResource(CoreUiR.string.lyrics_find),
                actionIcon = Icons.Rounded.Lyrics,
                onAction = onFindOnline,
                secondaryActionText = stringResource(R.string.action_start_typing),
                onSecondaryAction = onStartTyping,
            )
            ActionButtonGroup(
                primary =
                    GroupAction(
                        label = stringResource(R.string.action_paste),
                        icon = Icons.Rounded.ContentPaste,
                        onClick = onPaste,
                    ),
                secondary =
                    listOf(
                        GroupAction(
                            label = stringResource(R.string.action_import_file),
                            icon = Icons.Rounded.FileOpen,
                            onClick = onImportFile,
                        ),
                        GroupAction(
                            label = stringResource(R.string.action_bulk_edit),
                            icon = Icons.Rounded.Description,
                            onClick = onBulkEdit,
                        ),
                    ),
                prominent = false,
                modifier = Modifier.readableWidth(),
            )
        }
    }
}

@Composable
private fun PlaceholderBox(bottomClearance: Dp, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.screen)
            .padding(top = Spacing.screen, bottom = bottomClearance),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

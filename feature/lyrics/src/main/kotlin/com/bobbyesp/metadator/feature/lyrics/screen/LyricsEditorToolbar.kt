/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.screen

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.bobbyesp.metadator.core.designsystem.component.TooltipIconButton
import com.bobbyesp.metadator.core.designsystem.component.surface.FloatingActionToolbar
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.lyrics.R

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LyricsEditorToolbar(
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
    val saveLabel =
        stringResource(if (returnToEditor) R.string.action_apply else R.string.action_save)
    val findLabel = stringResource(CoreUiR.string.lyrics_find)
    val optionsLabel = stringResource(R.string.output_format_section)
    val undoLabel = stringResource(R.string.action_undo)
    FloatingActionToolbar(
        onPrimaryAction = {
            if (!saving && (dirty || returnToEditor)) onSaveOrApply()
        },
        primaryTooltip = saveLabel,
        primaryAction = {
            if (saving) {
                LoadingIndicator(
                    modifier = Modifier.semantics { contentDescription = savingLabel },
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            } else {
                Icon(
                    if (returnToEditor) Icons.Rounded.Check else Icons.Rounded.Save,
                    contentDescription = saveLabel,
                )
            }
        },
        modifier = modifier,
    ) {
        TooltipIconButton(
            label = findLabel,
            onClick = onFindOnline,
            enabled = !findingOnline,
        ) {
            if (findingOnline) LoadingIndicator() else Icon(Icons.Rounded.Lyrics, findLabel)
        }
        TooltipIconButton(label = optionsLabel, onClick = onOpenOptions) {
            Icon(Icons.Rounded.Tune, optionsLabel)
        }
        TooltipIconButton(label = undoLabel, onClick = onUndo, enabled = canUndo) {
            Icon(Icons.AutoMirrored.Rounded.Undo, undoLabel)
        }
    }
}

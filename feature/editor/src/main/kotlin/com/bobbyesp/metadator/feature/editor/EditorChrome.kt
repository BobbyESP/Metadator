/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.bobbyesp.metadator.core.designsystem.component.TooltipIconButton
import com.bobbyesp.metadator.core.designsystem.component.surface.ActionMenu
import com.bobbyesp.metadator.core.designsystem.component.surface.FloatingActionToolbar
import com.bobbyesp.metadator.core.designsystem.component.surface.MenuAction
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.lyrics.api.LyricsFormat

@Composable
internal fun EditorTopBar(
    title: String,
    showClose: Boolean,
    canRevert: Boolean,
    canOpenHistory: Boolean,
    onClose: () -> Unit,
    onRevertAll: () -> Unit,
    onOpenHistory: () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val closeLabel = stringResource(if (showClose) CoreUiR.string.close else CoreUiR.string.back)
    val moreLabel = stringResource(CoreUiR.string.more_options)
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            TooltipIconButton(label = closeLabel, onClick = onClose) {
                Icon(
                    if (showClose) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = closeLabel,
                )
            }
        },
        actions = {
            Box {
                TooltipIconButton(label = moreLabel, onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, moreLabel)
                }
                ActionMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    actions =
                        listOf(
                            MenuAction(
                                stringResource(R.string.revert_all),
                                Icons.AutoMirrored.Rounded.Undo,
                                enabled = canRevert,
                                onClick = onRevertAll,
                            ),
                            MenuAction(
                                stringResource(R.string.history_title),
                                Icons.Rounded.History,
                                enabled = canOpenHistory,
                                onClick = onOpenHistory,
                            ),
                        ),
                )
            }
        },
        scrollBehavior = scrollBehavior,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EditorToolbar(
    dirty: Boolean,
    saving: Boolean,
    findingLyrics: Boolean,
    onSave: () -> Unit,
    onFindMetadata: () -> Unit,
    onFindLyrics: () -> Unit,
    onRevertAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val savingLabel = stringResource(R.string.saving)
    val saveLabel = stringResource(R.string.save)
    val findMetadataLabel = stringResource(R.string.lookup_find)
    val findLyricsLabel = stringResource(CoreUiR.string.lyrics_find)
    val revertAllLabel = stringResource(R.string.revert_all)
    FloatingActionToolbar(
        onPrimaryAction = { if (dirty && !saving) onSave() },
        primaryTooltip = saveLabel,
        primaryAction = {
            if (saving) {
                LoadingIndicator(
                    modifier = Modifier.semantics { contentDescription = savingLabel },
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            } else {
                Icon(Icons.Rounded.Save, contentDescription = saveLabel)
            }
        },
        modifier = modifier,
    ) {
        TooltipIconButton(label = findMetadataLabel, onClick = onFindMetadata) {
            Icon(Icons.Rounded.TravelExplore, findMetadataLabel)
        }
        TooltipIconButton(
            label = findLyricsLabel,
            onClick = onFindLyrics,
            enabled = !findingLyrics,
        ) {
            if (findingLyrics) LoadingIndicator() else Icon(Icons.Rounded.Lyrics, findLyricsLabel)
        }
        TooltipIconButton(label = revertAllLabel, onClick = onRevertAll, enabled = dirty) {
            Icon(Icons.AutoMirrored.Rounded.Undo, revertAllLabel)
        }
    }
}

@Composable
internal fun lyricsFormatLabel(format: LyricsFormat): String =
    when (format) {
        LyricsFormat.Plain -> stringResource(CoreUiR.string.lyrics_format_plain)
        LyricsFormat.StandardLrc -> stringResource(CoreUiR.string.lyrics_format_standard_lrc)
        LyricsFormat.EnhancedLrc -> stringResource(CoreUiR.string.lyrics_format_enhanced_lrc)
        LyricsFormat.Ttml -> stringResource(CoreUiR.string.lyrics_format_ttml)
        LyricsFormat.Lyricsfile -> stringResource(CoreUiR.string.lyrics_format_lyricsfile)
    }

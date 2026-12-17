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
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            IconButton(onClick = onClose, shapes = IconButtonDefaults.shapes()) {
                Icon(
                    if (showClose) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(CoreUiR.string.close),
                )
            }
        },
        actions = {
            Box {
                IconButton(onClick = { menuOpen = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.MoreVert, stringResource(CoreUiR.string.more_options))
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
    FloatingActionToolbar(
        onPrimaryAction = { if (dirty && !saving) onSave() },
        primaryAction = {
            if (saving) {
                LoadingIndicator(
                    modifier = Modifier.semantics { contentDescription = savingLabel },
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            } else {
                Icon(Icons.Rounded.Save, contentDescription = stringResource(R.string.save))
            }
        },
        modifier = modifier,
    ) {
        IconButton(onClick = onFindMetadata, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.TravelExplore, stringResource(R.string.lookup_find))
        }
        IconButton(
            onClick = onFindLyrics,
            enabled = !findingLyrics,
            shapes = IconButtonDefaults.shapes(),
        ) {
            if (findingLyrics) LoadingIndicator()
            else Icon(Icons.Rounded.Lyrics, stringResource(CoreUiR.string.lyrics_find))
        }
        IconButton(onClick = onRevertAll, enabled = dirty, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.revert_all))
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

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.wide

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.bobbyesp.metadator.core.designsystem.component.input.Choice
import com.bobbyesp.metadator.core.designsystem.component.input.ConnectedChoices
import com.bobbyesp.metadator.core.designsystem.component.surface.PopupMenu
import com.bobbyesp.metadator.core.designsystem.component.surface.PopupMenuGroup
import com.bobbyesp.metadator.core.model.ImmersiveLyricsInfo
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.player.R

/**
 * The pane switcher, and the full-screen and overflow actions. It floats over the pane, so that
 * hiding it in full screen moves none of the lyrics.
 *
 * @param showEdit whether editing has no other place, where the controls float over the lyrics
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SidePanelTopBar(
    state: WidePlayerState,
    canEnterFullscreen: Boolean,
    layout: ImmersiveLyricsInfo,
    showEdit: Boolean,
    onLayoutChange: (ImmersiveLyricsInfo) -> Unit,
    onEdit: () -> Unit,
    onEditLyrics: () -> Unit = onEdit,
    modifier: Modifier = Modifier,
) {
    val lyricsLabel = stringResource(R.string.lyrics)
    val upNextLabel = stringResource(R.string.up_next)
    val panes =
        remember(lyricsLabel, upNextLabel) {
            listOf(
                Choice(SidePane.Lyrics, lyricsLabel, Icons.Rounded.Lyrics),
                Choice(SidePane.UpNext, upNextLabel, Icons.AutoMirrored.Rounded.QueueMusic),
            )
        }
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        ConnectedChoices(choices = panes, selected = state.pane, onSelect = state::selectPane)
        Spacer(Modifier.weight(1f))
        if (state.pane == SidePane.Lyrics) {
            IconButton(onClick = onEditLyrics, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.EditNote, stringResource(CoreUiR.string.edit_lyrics))
            }
        }
        if (canEnterFullscreen) {
            IconButton(onClick = state.immersive::enter, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Fullscreen, stringResource(R.string.enter_fullscreen))
            }
            OptionsMenuButton(
                selected = layout,
                showEdit = showEdit,
                expanded = state.layoutMenuOpen,
                onExpandedChange = state::showLayoutMenu,
                onSelectLayout = onLayoutChange,
                onEdit = onEdit,
            )
        } else if (showEdit) {
            IconButton(onClick = onEdit, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Edit, stringResource(CoreUiR.string.edit_tags))
            }
        }
    }
}

/** Overflow menu for choosing the fullscreen lyrics layout, plus tag editing in compact mode. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OptionsMenuButton(
    selected: ImmersiveLyricsInfo,
    showEdit: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelectLayout: (ImmersiveLyricsInfo) -> Unit,
    onEdit: () -> Unit,
) {
    val groupCount = if (showEdit) 2 else 1
    Box {
        IconButton(onClick = { onExpandedChange(true) }, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.MoreVert, stringResource(CoreUiR.string.more_options))
        }
        PopupMenu(expanded = expanded, onDismissRequest = { onExpandedChange(false) }) {
            PopupMenuGroup(index = 0, count = groupCount) {
                val entries = ImmersiveLyricsInfo.entries
                entries.forEachIndexed { index, option ->
                    SelectableDropdownMenuItem(
                        selected = option == selected,
                        onClick = {
                            onExpandedChange(false)
                            onSelectLayout(option)
                        },
                        text = { Text(stringResource(option.labelRes)) },
                        shapes = MenuDefaults.itemShape(index, entries.size),
                        leadingIcon = { Icon(option.icon, contentDescription = null) },
                        selectedLeadingIcon = {
                            Icon(Icons.Rounded.Check, contentDescription = null)
                        },
                    )
                }
            }
            if (showEdit) {
                Spacer(Modifier.height(MenuDefaults.GroupSpacing))
                PopupMenuGroup(index = 1, count = groupCount) {
                    DropdownMenuItem(
                        onClick = {
                            onExpandedChange(false)
                            onEdit()
                        },
                        text = { Text(stringResource(CoreUiR.string.edit_tags)) },
                        shape = MenuDefaults.itemShape(0, 1).shape,
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                    )
                }
            }
        }
    }
}

private val ImmersiveLyricsInfo.labelRes: Int
    get() =
        when (this) {
            ImmersiveLyricsInfo.Side -> CoreUiR.string.immersive_info_side
            ImmersiveLyricsInfo.Top -> CoreUiR.string.immersive_info_top
            ImmersiveLyricsInfo.Hidden -> CoreUiR.string.immersive_info_hidden
        }

private val ImmersiveLyricsInfo.icon: ImageVector
    get() =
        when (this) {
            ImmersiveLyricsInfo.Side -> Icons.Rounded.ViewColumn
            ImmersiveLyricsInfo.Top -> Icons.Rounded.ViewAgenda
            ImmersiveLyricsInfo.Hidden -> Icons.Rounded.Lyrics
        }

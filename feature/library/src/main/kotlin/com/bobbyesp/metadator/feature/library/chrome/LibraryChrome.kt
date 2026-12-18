/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library.chrome

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.blurHalo
import com.bobbyesp.metadator.core.designsystem.component.TooltipIconButton
import com.bobbyesp.metadator.core.designsystem.component.input.keepFocusOnTap
import com.bobbyesp.metadator.core.designsystem.component.surface.ActionMenu
import com.bobbyesp.metadator.core.designsystem.component.surface.FloatingActionToolbar
import com.bobbyesp.metadator.core.designsystem.component.surface.FloatingActionToolbarDefaults
import com.bobbyesp.metadator.core.designsystem.component.surface.MenuAction
import com.bobbyesp.metadator.core.designsystem.component.surface.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.snackbar.bottomControl
import com.bobbyesp.metadator.feature.library.R
import com.bobbyesp.metadator.feature.library.list.selectionToolbarLift

/**
 * Search bar with the overflow menu embedded inside the pill on compact layouts, or a direct rescan
 * button when the navigation rail hosts Settings and Open file. Width is capped to Material's
 * maximum search bar width on large screens.
 */
@Composable
internal fun SearchTopBar(
    query: String,
    onQueryChange: (String) -> Unit,
    enabled: Boolean,
    onOpenSettings: () -> Unit,
    onOpenFile: () -> Unit,
    onRescan: () -> Unit,
    showMenu: Boolean = true,
    centerOnWide: Boolean = false,
    excludeStartInset: Boolean = false,
    searchFocusRequester: FocusRequester? = null,
) {
    val focusManager = LocalFocusManager.current
    var menuOpen by remember { mutableStateOf(false) }
    val insets =
        if (excludeStartInset) {
            TopAppBarDefaults.windowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.End)
        } else {
            TopAppBarDefaults.windowInsets
        }
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .windowInsetsPadding(insets)
                .padding(horizontal = Spacing.screen, vertical = Spacing.small),
        contentAlignment = if (centerOnWide) Alignment.Center else Alignment.CenterStart,
    ) {
        TextField(
            value = query,
            onValueChange = onQueryChange,
            enabled = enabled,
            modifier =
                Modifier.widthIn(max = SearchBarMaxWidth)
                    .fillMaxWidth()
                    .then(
                        if (searchFocusRequester != null) {
                            Modifier.focusRequester(searchFocusRequester)
                        } else Modifier
                    )
                    .keepFocusOnTap(),
            placeholder = {
                Text(
                    stringResource(R.string.search_library),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedVisibility(
                        visible = query.isNotEmpty(),
                        enter = fadeIn() + scaleIn(),
                        exit = fadeOut() + scaleOut(),
                    ) {
                        val clearLabel = stringResource(R.string.clear_search)
                        TooltipIconButton(
                            label = clearLabel,
                            onClick = {
                                onQueryChange("")
                                focusManager.clearFocus()
                            },
                        ) {
                            Icon(Icons.Rounded.Clear, contentDescription = clearLabel)
                        }
                    }
                    if (showMenu) {
                        Box {
                            val moreLabel = stringResource(CoreUiR.string.more_options)
                            TooltipIconButton(label = moreLabel, onClick = { menuOpen = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = moreLabel)
                            }
                            ActionMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false },
                                actions =
                                    listOfNotNull(
                                        MenuAction(
                                            stringResource(R.string.open_file),
                                            Icons.Rounded.AudioFile,
                                            onClick = onOpenFile,
                                        ),
                                        MenuAction(
                                                stringResource(R.string.rescan_library),
                                                Icons.Rounded.Refresh,
                                                onClick = onRescan,
                                            )
                                            .takeIf { enabled },
                                        MenuAction(
                                            stringResource(CoreUiR.string.settings),
                                            Icons.Rounded.Settings,
                                            onClick = onOpenSettings,
                                        ),
                                    ),
                            )
                        }
                    } else if (enabled) {
                        val rescanLabel = stringResource(R.string.rescan_library)
                        TooltipIconButton(label = rescanLabel, onClick = onRescan) {
                            Icon(Icons.Rounded.Refresh, contentDescription = rescanLabel)
                        }
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            shape = CircleShape,
            colors =
                TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    // Keep the overflow icon active when search is disabled so users can still open
                    // files or settings.
                    disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
        )
    }
}

/** Maximum width recommended by Material for a search bar. */
private val SearchBarMaxWidth = 720.dp

@Composable
internal fun SelectionTopBar(
    count: Int,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    excludeStartInset: Boolean = false,
) {
    val closeLabel = stringResource(R.string.close_selection)
    val selectAllLabel = stringResource(CoreUiR.string.select_all)
    val insets =
        if (excludeStartInset) {
            TopAppBarDefaults.windowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.End)
        } else {
            TopAppBarDefaults.windowInsets
        }
    TopAppBar(
        title = { Text(pluralStringResource(R.plurals.selected_count, count, count)) },
        windowInsets = insets,
        navigationIcon = {
            TooltipIconButton(label = closeLabel, onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = closeLabel)
            }
        },
        actions = {
            TooltipIconButton(label = selectAllLabel, onClick = onSelectAll) {
                Icon(Icons.Rounded.SelectAll, contentDescription = selectAllLabel)
            }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SelectionToolbar(
    selecting: Boolean,
    selectedCount: Int,
    playerActive: Boolean,
    source: BlurSource,
    haloed: Boolean,
    haloStrength: () -> Float,
    onEdit: () -> Unit,
    onFindLyrics: () -> Unit,
    onEditLyrics: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val editLabel = stringResource(R.string.edit_together)
    val playLabel = stringResource(CoreUiR.string.play)
    val findLyricsLabel = stringResource(CoreUiR.string.lyrics_find)
    val editLyricsLabel = stringResource(CoreUiR.string.edit_lyrics)
    AnimatedVisibility(
        visible = selecting,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier =
            modifier
                .navigationBarsPadding()
                .padding(bottom = selectionToolbarLift(playerActive))
                .then(
                    if (haloed) {
                        Modifier.blurHalo(
                            source = source,
                            shape = FloatingActionToolbarDefaults.HaloShape,
                            strength = haloStrength,
                        )
                    } else Modifier
                ),
    ) {
        FloatingActionToolbar(
            onPrimaryAction = onEdit,
            primaryTooltip = editLabel,
            modifier = Modifier.bottomControl(),
            primaryAction = { Icon(Icons.Rounded.Edit, contentDescription = editLabel) },
        ) {
            TooltipIconButton(label = playLabel, onClick = onPlay) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = playLabel)
            }
            TooltipIconButton(label = findLyricsLabel, onClick = onFindLyrics) {
                Icon(Icons.Rounded.Lyrics, contentDescription = findLyricsLabel)
            }
            if (selectedCount == 1) {
                TooltipIconButton(label = editLyricsLabel, onClick = onEditLyrics) {
                    Icon(Icons.Rounded.EditNote, contentDescription = editLyricsLabel)
                }
            }
        }
    }
}

@Composable
internal fun PermissionNeeded(
    permanentlyDenied: Boolean,
    onGrant: () -> Unit,
    onOpenFile: () -> Unit,
) {
    Box(
        Modifier.fillMaxSize().padding(Spacing.extraLarge),
        contentAlignment = Alignment.Center,
    ) {
        PlaceholderCard(
            title = stringResource(R.string.permission_title),
            description =
                stringResource(
                    if (permanentlyDenied) R.string.permission_denied_description
                    else R.string.permission_description
                ),
            icon = Icons.Rounded.LibraryMusic,
            actionText =
                stringResource(
                    if (permanentlyDenied) R.string.permission_open_settings
                    else R.string.permission_grant
                ),
            onAction = onGrant,
            secondaryActionText = stringResource(R.string.open_file),
            onSecondaryAction = onOpenFile,
        )
    }
}

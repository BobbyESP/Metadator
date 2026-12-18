/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.blur.rememberBlurSource
import com.bobbyesp.metadator.core.designsystem.component.LoadingScreen
import com.bobbyesp.metadator.core.designsystem.component.input.isShortcut
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.feature.library.chrome.LibraryRail
import com.bobbyesp.metadator.feature.library.chrome.PermissionNeeded
import com.bobbyesp.metadator.feature.library.chrome.PermissionStatus
import com.bobbyesp.metadator.feature.library.chrome.SearchTopBar
import com.bobbyesp.metadator.feature.library.chrome.SelectionToolbar
import com.bobbyesp.metadator.feature.library.chrome.SelectionTopBar
import com.bobbyesp.metadator.feature.library.chrome.rememberAudioPermissionState
import com.bobbyesp.metadator.feature.library.chrome.reported
import com.bobbyesp.metadator.feature.library.list.LibraryContent
import com.bobbyesp.metadator.feature.library.list.listBottomClearance
import com.bobbyesp.metadator.feature.library.list.rememberLibraryLists

@Composable
internal fun LibraryScreen(
    state: LibraryState,
    activeTrackUri: String?,
    onIntent: (LibraryIntent) -> Unit,
    onOpenTrack: (Track) -> Unit,
    onOpenCollection: (TrackCollection) -> Unit,
    onEditTracks: (List<Track>) -> Unit,
    onFindLyrics: (List<Track>) -> Unit,
    onEditLyrics: (Track) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLibrarySettings: () -> Unit,
    onOpenFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val permission = rememberAudioPermissionState { answer ->
        onIntent(LibraryIntent.PermissionAnswered(answer.reported()))
    }
    LaunchedEffect(permission.status) {
        if (permission.status == PermissionStatus.Granted) onIntent(LibraryIntent.Start)
    }
    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = state.selecting,
        onBackCompleted = { onIntent(LibraryIntent.ClearSelection) },
    )

    val source = rememberBlurSource()
    val latestState by rememberUpdatedState(state)
    val lists = rememberLibraryLists()
    val motion = MaterialTheme.motionScheme
    val searchFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val selectionHalo =
        animateFloatAsState(
            targetValue = if (state.selecting) 1f else 0f,
            animationSpec = motion.defaultEffectsSpec(),
            label = "SelectionToolbarHalo",
        )
    // Detach both the selection blur halo and its full-screen blur source whenever the toolbar is
    // gone so normal library scrolling does not record an unused graphics layer.
    val selectionHaloed by
        remember(state.selecting) {
            computedStateOf { state.selecting || selectionHalo.value > 0f }
        }
    val permissionGranted = permission.status == PermissionStatus.Granted
    val body =
        when {
            !permissionGranted -> LibraryBody.Permission
            state.loading -> LibraryBody.Loading
            else -> LibraryBody.Ready
        }

    BoxWithConstraints(
        modifier.fillMaxSize().onPreviewKeyEvent { event ->
            when {
                event.isShortcut(Key.F, ctrl = true) && permissionGranted -> {
                    searchFocus.requestFocus()
                    true
                }
                (event.isShortcut(Key.R, ctrl = true) || event.isShortcut(Key.F5)) &&
                    permissionGranted -> {
                    onIntent(LibraryIntent.Refresh)
                    true
                }
                event.isShortcut(Key.O, ctrl = true) -> {
                    onOpenFile()
                    true
                }
                event.isShortcut(Key.One, ctrl = true) && permissionGranted -> {
                    onIntent(LibraryIntent.SelectTab(LibraryTab.Songs))
                    true
                }
                event.isShortcut(Key.Two, ctrl = true) && permissionGranted -> {
                    onIntent(LibraryIntent.SelectTab(LibraryTab.Albums))
                    true
                }
                event.isShortcut(Key.Three, ctrl = true) && permissionGranted -> {
                    onIntent(LibraryIntent.SelectTab(LibraryTab.Artists))
                    true
                }
                event.isShortcut(Key.Four, ctrl = true) && permissionGranted -> {
                    onIntent(LibraryIntent.SelectTab(LibraryTab.Folders))
                    true
                }
                event.isShortcut(Key.Escape) ->
                    when {
                        state.selecting -> {
                            onIntent(LibraryIntent.ClearSelection)
                            true
                        }
                        state.filter.search.isNotEmpty() -> {
                            onIntent(LibraryIntent.Search(""))
                            focusManager.clearFocus()
                            true
                        }
                        else -> false
                    }
                else -> false
            }
        }
    ) {
        val showRail = maxWidth >= RailBreakpoint
        val scaffoldInsets =
            if (showRail) {
                ScaffoldDefaults.contentWindowInsets.only(
                    WindowInsetsSides.End + WindowInsetsSides.Top
                )
            } else {
                ScaffoldDefaults.contentWindowInsets.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Top
                )
            }

        Row(Modifier.fillMaxSize()) {
            if (showRail) {
                LibraryRail(
                    selectedTab = state.tab,
                    tabsEnabled = permissionGranted && !state.loading,
                    onSelectTab = { onIntent(LibraryIntent.SelectTab(it)) },
                    onOpenFile = onOpenFile,
                    onOpenSettings = onOpenSettings,
                )
            }

            Scaffold(
                modifier = Modifier.weight(1f).fillMaxSize(),
                // Exclude bottom insets so lists can scroll behind the navigation bar and add their
                // own clearance.
                contentWindowInsets = scaffoldInsets,
                topBar = {
                    AnimatedContent(targetState = state.selecting, label = "LibraryTopBar") {
                        selecting ->
                        if (selecting) {
                            SelectionTopBar(
                                count = state.selection.size,
                                onClose = { onIntent(LibraryIntent.ClearSelection) },
                                onSelectAll = { onIntent(LibraryIntent.SelectAll) },
                                excludeStartInset = showRail,
                            )
                        } else {
                            SearchTopBar(
                                query = state.filter.search,
                                onQueryChange = { onIntent(LibraryIntent.Search(it)) },
                                enabled = permissionGranted,
                                showMenu = !showRail,
                                centerOnWide = showRail,
                                excludeStartInset = showRail,
                                searchFocusRequester = searchFocus,
                                onOpenSettings = onOpenSettings,
                                onOpenFile = onOpenFile,
                                onRescan = { onIntent(LibraryIntent.Refresh) },
                            )
                        }
                    }
                },
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                    Box(
                        Modifier.fillMaxSize()
                            .then(if (selectionHaloed) Modifier.blurSource(source) else Modifier)
                    ) {
                        AnimatedContent(
                            targetState = body,
                            transitionSpec = {
                                fadeIn(motion.defaultEffectsSpec()) togetherWith
                                    fadeOut(motion.fastEffectsSpec()) using
                                    null
                            },
                            label = "LibraryBody",
                        ) { stage ->
                            when (stage) {
                                LibraryBody.Permission ->
                                    PermissionNeeded(
                                        permanentlyDenied =
                                            permission.status == PermissionStatus.PermanentlyDenied,
                                        onGrant = permission::request,
                                        onOpenFile = onOpenFile,
                                    )

                                LibraryBody.Loading -> LoadingScreen()
                                LibraryBody.Ready ->
                                    LibraryContent(
                                        state = state,
                                        lists = lists,
                                        showTabs = !showRail,
                                        activeTrackUri = activeTrackUri,
                                        bottomClearance = listBottomClearance(state),
                                        onIntent = onIntent,
                                        onOpenTrack = onOpenTrack,
                                        onOpenCollection = onOpenCollection,
                                        onOpenLibrarySettings = onOpenLibrarySettings,
                                    )
                            }
                        }
                    }

                    SelectionToolbar(
                        selecting = state.selecting,
                        selectedCount = state.selection.size,
                        playerActive = state.playerActive,
                        source = source,
                        haloed = selectionHaloed,
                        haloStrength = { selectionHalo.value },
                        onEdit = {
                            latestState.selectedTracks.takeIf { it.isNotEmpty() }?.let(onEditTracks)
                        },
                        onFindLyrics = {
                            latestState.selectedTracks.takeIf { it.isNotEmpty() }?.let(onFindLyrics)
                        },
                        onEditLyrics = {
                            latestState.selectedTracks.singleOrNull()?.let(onEditLyrics)
                        },
                        onPlay = { onIntent(LibraryIntent.PlaySelection) },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }
}

private val RailBreakpoint = 600.dp

private enum class LibraryBody {
    Permission,
    Loading,
    Ready,
}

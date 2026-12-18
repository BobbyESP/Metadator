/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library.list

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import com.bobbyesp.metadator.core.designsystem.component.input.Choice
import com.bobbyesp.metadator.core.designsystem.component.input.ConnectedChoices
import com.bobbyesp.metadator.core.designsystem.component.surface.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.feature.library.LibraryIntent
import com.bobbyesp.metadator.feature.library.LibraryState
import com.bobbyesp.metadator.feature.library.LibraryTab
import com.bobbyesp.metadator.feature.library.R
import com.bobbyesp.metadator.feature.library.chrome.rememberQuickReturnHeader
import kotlin.math.min
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryContent(
    state: LibraryState,
    lists: LibraryLists,
    showTabs: Boolean,
    activeTrackUri: String?,
    bottomClearance: Dp,
    onIntent: (LibraryIntent) -> Unit,
    onOpenTrack: (Track) -> Unit,
    onOpenCollection: (TrackCollection) -> Unit,
    onOpenLibrarySettings: () -> Unit,
) {
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val tabLabels = LibraryTab.entries.map { stringResource(it.label) }
    val tabs =
        remember(tabLabels) {
            LibraryTab.entries.mapIndexed { index, tab -> Choice(tab, tabLabels[index], tab.icon) }
        }
    val currentTab by rememberUpdatedState(state.tab)
    val header = rememberQuickReturnHeader { heightPx -> lists.scrolledPast(currentTab, heightPx) }
    // Reveal the header whenever the tab, filter, or sort changes so it does not cover the top of
    // the new list.
    LaunchedEffect(state.tab, state.filter, state.sort) { header.show() }
    val density = LocalDensity.current
    // Read header.heightPx lazily during list measurement instead of composition so measuring the
    // header first in the Layout below gives the list its final top padding on frame 1.
    val listPadding =
        remember(header, density, bottomClearance) {
            object : PaddingValues {
                override fun calculateLeftPadding(layoutDirection: LayoutDirection) = Spacing.screen

                override fun calculateTopPadding() = with(density) { header.heightPx.toDp() }

                override fun calculateRightPadding(layoutDirection: LayoutDirection) =
                    Spacing.screen

                override fun calculateBottomPadding() = bottomClearance
            }
        }
    val pullState = rememberPullToRefreshState()
    val surface = MaterialTheme.colorScheme.surface
    val topFadePx = with(density) { TopFade.toPx() }
    val bottomFadePx = with(density) { bottomClearance.toPx() }
    Layout(
        modifier = Modifier.fillMaxSize().clipToBounds().nestedScroll(header.connection),
        content = {
            PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = { onIntent(LibraryIntent.Refresh) },
                modifier = Modifier.fillMaxSize(),
                state = pullState,
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullState,
                        isRefreshing = state.refreshing,
                        modifier =
                            Modifier.align(Alignment.TopCenter).offset {
                                IntOffset(0, header.visiblePx)
                            },
                    )
                },
            ) {
                when {
                    state.totalTracks == 0 && state.allFoldersHidden ->
                        CenteredPlaceholder(listPadding) {
                            PlaceholderCard(
                                title = stringResource(R.string.all_folders_hidden_title),
                                description =
                                    stringResource(R.string.all_folders_hidden_description),
                                icon = Icons.Rounded.FolderOff,
                                actionText = stringResource(R.string.show_folders),
                                actionIcon = Icons.Rounded.Settings,
                                onAction = onOpenLibrarySettings,
                            )
                        }

                    state.totalTracks == 0 ->
                        CenteredPlaceholder(listPadding) {
                            PlaceholderCard(
                                title = stringResource(R.string.empty_library_title),
                                description = stringResource(R.string.empty_library_description),
                                icon = Icons.Rounded.LibraryMusic,
                                actionText = stringResource(R.string.rescan_library),
                                actionIcon = Icons.Rounded.Refresh,
                                onAction = { onIntent(LibraryIntent.Refresh) },
                            )
                        }

                    state.tracks.isEmpty() ->
                        CenteredPlaceholder(listPadding) {
                            PlaceholderCard(
                                title = stringResource(R.string.no_results_title),
                                description = stringResource(R.string.no_results_description),
                                icon = Icons.Rounded.SearchOff,
                                actionText = stringResource(R.string.clear_filters),
                                onAction = {
                                    onIntent(LibraryIntent.Search(""))
                                    onIntent(LibraryIntent.ClearFilters)
                                },
                            )
                        }

                    else ->
                        AnimatedContent(
                            targetState = state.tab,
                            transitionSpec = {
                                // Slide the incoming tab from the direction of its tab button.
                                val travel =
                                    if (targetState.ordinal > initialState.ordinal) 1 else -1
                                (slideInHorizontally(spatial) { travel * it / 6 } + fadeIn(effects))
                                    .togetherWith(
                                        slideOutHorizontally(spatial) { -travel * it / 6 } +
                                            fadeOut(effects)
                                    )
                            },
                            label = "LibraryTab",
                        ) { tab ->
                            when (tab) {
                                LibraryTab.Songs ->
                                    SongList(
                                        listState = lists.songs,
                                        contentPadding = listPadding,
                                        tracks = state.tracks,
                                        selection = state.selection,
                                        activeTrackUri = activeTrackUri,
                                        playingId = state.playingId,
                                        playbackRunning = state.playbackRunning,
                                        showFileNames = state.showFileNames,
                                        onIntent = onIntent,
                                        onOpenTrack = onOpenTrack,
                                    )

                                LibraryTab.Albums ->
                                    AlbumGrid(
                                        state.albums,
                                        lists.albums,
                                        listPadding,
                                        onOpenCollection,
                                    )
                                LibraryTab.Artists ->
                                    CollectionList(
                                        state.artists,
                                        lists.artists,
                                        lists.artistsGrid,
                                        listPadding,
                                        Icons.Rounded.Person,
                                        onWideChanged = { lists.wideCollections = it },
                                        onOpenCollection,
                                    )

                                LibraryTab.Folders ->
                                    CollectionList(
                                        state.folders,
                                        lists.folders,
                                        lists.foldersGrid,
                                        listPadding,
                                        Icons.Rounded.FolderOpen,
                                        onWideChanged = { lists.wideCollections = it },
                                        onOpenCollection,
                                    )
                            }
                        }
                }
            }

            // Fade list items smoothly above the navigation bar while more items remain below the
            // viewport, avoiding a full-screen blur pass on every scroll frame.
            Box(
                Modifier.fillMaxWidth()
                    .layout { measurable, constraints ->
                        val height =
                            min(bottomFadePx, constraints.maxHeight * BottomFadeMaxFraction)
                                .roundToInt()
                        val placeable =
                            measurable.measure(
                                constraints.copy(minHeight = height, maxHeight = height)
                            )
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    }
                    .drawWithCache {
                        val brush =
                            Brush.verticalGradient(listOf(surface.copy(alpha = 0f), surface))
                        onDrawBehind {
                            drawRect(brush, alpha = lists.fromEnd(currentTab, bottomFadePx))
                        }
                    }
            )
            // Fade list items under the header once scrolled, leaving the first row crisp when at
            // the top.
            Box(
                Modifier.fillMaxWidth()
                    .height(TopFade)
                    .offset { IntOffset(0, header.heightPx + header.offsetPx.roundToInt()) }
                    .drawWithCache {
                        val brush =
                            Brush.verticalGradient(listOf(surface, surface.copy(alpha = 0f)))
                        onDrawBehind {
                            drawRect(brush, alpha = lists.fromTop(currentTab, topFadePx))
                        }
                    }
            )
            // Overlay the quick-return header above the list and shift it during placement as the
            // list scrolls.
            Column(
                Modifier.fillMaxWidth()
                    .offset { IntOffset(0, header.offsetPx.roundToInt()) }
                    .background(surface)
                    // Reveal the header if keyboard navigation or TalkBack moves focus into it
                    // while hidden.
                    .onFocusChanged { if (it.hasFocus) header.show() }
            ) {
                if (showTabs) {
                    ConnectedChoices(
                        choices = tabs,
                        selected = state.tab,
                        onSelect = { onIntent(LibraryIntent.SelectTab(it)) },
                        modifier =
                            Modifier.fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = Spacing.screen),
                    )
                }
                FilterRow(
                    sort = state.sort,
                    needsAttention = state.filter.needsAttention,
                    needsAttentionCount = state.needsAttentionCount,
                    formats = state.formats,
                    selectedFormats = state.filter.formats,
                    onIntent = onIntent,
                )
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        // Measure the header first so the list reads its final top padding in the same layout pass
        // instead of writing heightPx after composition and jumping on frame 2.
        val headerPlaceable = measurables[3].measure(loose)
        header.heightPx = headerPlaceable.height
        val bodyPlaceable = measurables[0].measure(loose)
        val bottomFadePlaceable = measurables[1].measure(loose)
        val topFadePlaceable = measurables[2].measure(loose)
        val width = bodyPlaceable.width
        val height = bodyPlaceable.height
        layout(width, height) {
            bodyPlaceable.placeRelative(0, 0)
            bottomFadePlaceable.placeRelative(0, height - bottomFadePlaceable.height)
            topFadePlaceable.placeRelative(0, 0)
            headerPlaceable.placeRelative(0, 0)
        }
    }
}

@Composable
private fun CenteredPlaceholder(listPadding: PaddingValues, content: @Composable () -> Unit) {
    // Keep the placeholder inside a scrollable container so pull-to-refresh still works on an empty
    // library, and keep top padding lazy so header.heightPx is not read during composition.
    val contentPadding =
        remember(listPadding) {
            object : PaddingValues {
                override fun calculateLeftPadding(layoutDirection: LayoutDirection) =
                    Spacing.extraLarge

                override fun calculateTopPadding() =
                    listPadding.calculateTopPadding() + Spacing.extraLarge

                override fun calculateRightPadding(layoutDirection: LayoutDirection) =
                    Spacing.extraLarge

                override fun calculateBottomPadding() = listPadding.calculateBottomPadding()
            }
        }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        item(key = "placeholder", contentType = "placeholder") { content() }
    }
}

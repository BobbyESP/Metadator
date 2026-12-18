/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library.collection

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.blur.rememberBlurSource
import com.bobbyesp.metadator.core.designsystem.component.LoadingScreen
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.input.isShortcut
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.component.sidesOf
import com.bobbyesp.metadator.core.designsystem.component.surface.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.CollectionType
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.library.R
import com.bobbyesp.metadator.feature.library.chrome.SelectionToolbar
import com.bobbyesp.metadator.feature.library.list.BottomFadeMaxFraction
import com.bobbyesp.metadator.feature.library.list.listBottomClearance
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/**
 * Displays an album, artist, or folder collection with an adaptive editorial header,
 * collection-wide actions, multi-selection, and type-aware track listing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CollectionScreen(
    header: CollectionHeaderData,
    state: CollectionState,
    activeTrackUri: String?,
    onIntent: (CollectionIntent) -> Unit,
    onBack: () -> Unit,
    onOpenTrack: (Track) -> Unit,
    onOpenAlbum: (TrackCollection.Album) -> Unit,
    onEditAll: (List<Track>) -> Unit,
    onFindLyrics: (List<Track>) -> Unit,
    onEditSelection: (List<Track>) -> Unit,
    onFindSelectionLyrics: (List<Track>) -> Unit,
    onEditLyrics: (Track) -> Unit,
) {
    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = state.selecting,
        onBackCompleted = { onIntent(CollectionIntent.ClearSelection) },
    )

    val listState = rememberLazyListState()
    val latestState by rememberUpdatedState(state)
    val motion = MaterialTheme.motionScheme
    val source = rememberBlurSource()
    val selectionHalo =
        animateFloatAsState(
            targetValue = if (state.selecting) 1f else 0f,
            animationSpec = motion.defaultEffectsSpec(),
            label = "CollectionSelectionHalo",
        )
    val selectionHaloed by
        remember(state.selecting) {
            computedStateOf { state.selecting || selectionHalo.value > 0f }
        }

    val missing = state.page is CollectionPage.Missing
    // A fresh page can read the library before tag completion finishes, so only report missing once
    // it stays missing.
    val missingConfirmed by
        produceState(false, missing) {
            value = false
            if (missing) {
                delay(MissingGrace)
                value = true
            }
        }
    val unavailable = missing && missingConfirmed
    val bottomClearance =
        listBottomClearance(selecting = state.selecting, playerActive = state.playerActive)

    Scaffold(
        modifier =
            Modifier.onPreviewKeyEvent { event ->
                if (state.selecting && event.isShortcut(Key.Escape)) {
                    onIntent(CollectionIntent.ClearSelection)
                    true
                } else false
            },
        contentWindowInsets =
            ScaffoldDefaults.contentWindowInsets.only(
                WindowInsetsSides.Horizontal + WindowInsetsSides.Top
            ),
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().sidesOf(padding)) {
            val availableWidth = maxWidth
            val isTwoColumn = availableWidth >= TwoColumnWidth
            val isCompactHeight = maxHeight < ShortHeight
            var heroHeightPx by remember { mutableIntStateOf(0) }
            val barFadePx = with(LocalDensity.current) { BarFadeDistance.toPx() }
            val topBarClearance =
                padding.calculateTopPadding() + TopAppBarDefaults.TopAppBarExpandedHeight

            val barProgress =
                remember(listState, barFadePx, unavailable) {
                    {
                        if (unavailable || listState.firstVisibleItemIndex > 0) 1f
                        else (listState.firstVisibleItemScrollOffset / barFadePx).coerceIn(0f, 1f)
                    }
                }
            val titleProgress =
                remember(listState, isTwoColumn, unavailable) {
                    {
                        when {
                            unavailable -> 1f
                            isTwoColumn -> 0f
                            listState.firstVisibleItemIndex > 0 -> 1f
                            heroHeightPx <= 0 -> 0f
                            else -> {
                                val fadeStart = heroHeightPx * TitleFadeStartFraction
                                val fadeRange =
                                    (heroHeightPx * TitleFadeRangeFraction).coerceAtLeast(1f)
                                ((listState.firstVisibleItemScrollOffset - fadeStart) / fadeRange)
                                    .coerceIn(0f, 1f)
                            }
                        }
                    }
                }

            val allTracks = state.allTracks
            val actionsEnabled = allTracks.isNotEmpty()

            Box(
                Modifier.fillMaxSize()
                    .then(if (selectionHaloed) Modifier.blurSource(source) else Modifier)
            ) {
                AnimatedContent(
                    targetState = unavailable,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        fadeIn(motion.defaultEffectsSpec()) togetherWith
                            fadeOut(motion.fastEffectsSpec()) using
                            null
                    },
                    label = "CollectionBody",
                ) { gone ->
                    if (gone) {
                        MissingCollection(onBack = onBack, modifier = Modifier.padding(padding))
                    } else if (isTwoColumn) {
                        TwoColumnCollectionBody(
                            availableWidth = availableWidth,
                            topBarClearance = topBarClearance,
                            bottomClearance = bottomClearance,
                            header = header,
                            state = state,
                            activeTrackUri = activeTrackUri,
                            listState = listState,
                            actionsEnabled = actionsEnabled,
                            onIntent = onIntent,
                            onOpenTrack = onOpenTrack,
                            onOpenAlbum = onOpenAlbum,
                            onEditAll = { if (allTracks.isNotEmpty()) onEditAll(allTracks) },
                            onFindLyrics = { if (allTracks.isNotEmpty()) onFindLyrics(allTracks) },
                        )
                    } else {
                        SingleColumnCollectionBody(
                            topBarClearance = topBarClearance,
                            bottomClearance = bottomClearance,
                            compact = isCompactHeight,
                            header = header,
                            state = state,
                            activeTrackUri = activeTrackUri,
                            listState = listState,
                            actionsEnabled = actionsEnabled,
                            onHeroMeasured = { heroHeightPx = it },
                            onIntent = onIntent,
                            onOpenTrack = onOpenTrack,
                            onOpenAlbum = onOpenAlbum,
                            onEditAll = { if (allTracks.isNotEmpty()) onEditAll(allTracks) },
                            onFindLyrics = { if (allTracks.isNotEmpty()) onFindLyrics(allTracks) },
                        )
                    }
                }

                if (!unavailable) {
                    BottomListFade(
                        listState = listState,
                        bottomClearance = bottomClearance,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }

                CollectionTopBar(
                    title = header.title,
                    selecting = state.selecting,
                    selectedCount = state.selection.size,
                    actionsEnabled = actionsEnabled,
                    barProgress = barProgress,
                    titleProgress = titleProgress,
                    onBack = onBack,
                    onClearSelection = { onIntent(CollectionIntent.ClearSelection) },
                    onSelectAll = { onIntent(CollectionIntent.SelectAll) },
                    onEditAll = { if (allTracks.isNotEmpty()) onEditAll(allTracks) },
                    onFindLyrics = { if (allTracks.isNotEmpty()) onFindLyrics(allTracks) },
                    onShuffle = { onIntent(CollectionIntent.PlayAll(shuffle = true)) },
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }

            SelectionOverlay(
                state = state,
                latestState = { latestState },
                source = source,
                haloed = selectionHaloed,
                haloStrength = { selectionHalo.value },
                onIntent = onIntent,
                onEditSelection = onEditSelection,
                onFindSelectionLyrics = onFindSelectionLyrics,
                onEditLyrics = onEditLyrics,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun SingleColumnCollectionBody(
    topBarClearance: Dp,
    bottomClearance: Dp,
    compact: Boolean,
    header: CollectionHeaderData,
    state: CollectionState,
    activeTrackUri: String?,
    listState: LazyListState,
    actionsEnabled: Boolean,
    onHeroMeasured: (Int) -> Unit,
    onIntent: (CollectionIntent) -> Unit,
    onOpenTrack: (Track) -> Unit,
    onOpenAlbum: (TrackCollection.Album) -> Unit,
    onEditAll: () -> Unit,
    onFindLyrics: () -> Unit,
) {
    val shapes = GroupShapes.listItemShapeSet()
    val context = LocalContext.current
    val rowModifier = Modifier.readableWidth().padding(horizontal = Spacing.screen)
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomClearance),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item(key = "hero", contentType = "hero") {
            CollectionHero(
                header = header,
                actionsEnabled = actionsEnabled,
                compact = compact,
                wideColumn = false,
                topPadding = topBarClearance,
                onPlay = { onIntent(CollectionIntent.PlayAll(shuffle = false)) },
                onShuffle = { onIntent(CollectionIntent.PlayAll(shuffle = true)) },
                onEditAll = onEditAll,
                onFindLyrics = onFindLyrics,
                modifier = Modifier.onSizeChanged { onHeroMeasured(it.height) },
            )
        }
        collectionBodyItems(
            header = header,
            state = state,
            activeTrackUri = activeTrackUri,
            shapes = shapes,
            context = context,
            rowModifier = rowModifier,
            onIntent = onIntent,
            onOpenTrack = onOpenTrack,
            onOpenAlbum = onOpenAlbum,
        )
    }
}

@Composable
private fun TwoColumnCollectionBody(
    availableWidth: Dp,
    topBarClearance: Dp,
    bottomClearance: Dp,
    header: CollectionHeaderData,
    state: CollectionState,
    activeTrackUri: String?,
    listState: LazyListState,
    actionsEnabled: Boolean,
    onIntent: (CollectionIntent) -> Unit,
    onOpenTrack: (Track) -> Unit,
    onOpenAlbum: (TrackCollection.Album) -> Unit,
    onEditAll: () -> Unit,
    onFindLyrics: () -> Unit,
) {
    val sideWidth = (availableWidth * 0.38f).coerceIn(300.dp, 380.dp)
    val shapes = GroupShapes.listItemShapeSet()
    val context = LocalContext.current
    val rowModifier = Modifier.fillMaxWidth().padding(end = Spacing.screen)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Row(
            modifier =
                Modifier.fillMaxHeight()
                    .widthIn(
                        max =
                            sideWidth +
                                Spacing.extraLarge +
                                Spacing.contentMaxWidth +
                                Spacing.screen * 2
                    )
        ) {
            Column(
                modifier =
                    Modifier.width(sideWidth)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = Spacing.screen,
                            top = topBarClearance + Spacing.medium,
                            bottom = bottomClearance,
                        )
            ) {
                CollectionHero(
                    header = header,
                    actionsEnabled = actionsEnabled,
                    compact = false,
                    wideColumn = true,
                    topPadding = Spacing.large,
                    onPlay = { onIntent(CollectionIntent.PlayAll(shuffle = false)) },
                    onShuffle = { onIntent(CollectionIntent.PlayAll(shuffle = true)) },
                    onEditAll = onEditAll,
                    onFindLyrics = onFindLyrics,
                )
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxHeight().padding(start = Spacing.extraLarge),
                contentPadding =
                    PaddingValues(top = topBarClearance + Spacing.small, bottom = bottomClearance),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                collectionBodyItems(
                    header = header,
                    state = state,
                    activeTrackUri = activeTrackUri,
                    shapes = shapes,
                    context = context,
                    rowModifier = rowModifier,
                    onIntent = onIntent,
                    onOpenTrack = onOpenTrack,
                    onOpenAlbum = onOpenAlbum,
                )
            }
        }
    }
}

private fun LazyListScope.collectionBodyItems(
    header: CollectionHeaderData,
    state: CollectionState,
    activeTrackUri: String?,
    shapes: com.bobbyesp.metadator.core.designsystem.theme.ListItemShapeSet,
    context: android.content.Context,
    rowModifier: Modifier,
    onIntent: (CollectionIntent) -> Unit,
    onOpenTrack: (Track) -> Unit,
    onOpenAlbum: (TrackCollection.Album) -> Unit,
) {
    val view = state.view
    if (view == null) {
        item(key = "loading", contentType = "loading") {
            LoadingScreen(Modifier.fillMaxWidth().height(LoadingHeight))
        }
        return
    }

    if (header.type == CollectionType.Artist && view.artistAlbums.isNotEmpty()) {
        item(key = "artist-albums", contentType = "artist-albums") {
            ArtistAlbumsRow(
                albums = view.artistAlbums,
                context = context,
                onOpenAlbum = onOpenAlbum,
                modifier = Modifier.readableWidth().padding(bottom = Spacing.small),
            )
        }
        item(key = "songs-header", contentType = "section-header") {
            SectionHeader(title = stringResource(R.string.tab_songs), modifier = rowModifier)
        }
    }

    val hasControls = state.canSort || state.needsAttentionCount > 0 || state.needsAttentionOnly
    if (hasControls) {
        item(key = "controls", contentType = "controls") {
            CollectionControlsRow(
                canSort = state.canSort,
                sort = state.sort,
                needsAttentionOnly = state.needsAttentionOnly,
                needsAttentionCount = state.needsAttentionCount,
                onIntent = onIntent,
                modifier = Modifier.readableWidth(),
            )
        }
    }

    if (view.visibleTracks.isEmpty()) {
        item(key = "no-results", contentType = "placeholder") {
            Box(
                modifier = rowModifier.padding(vertical = Spacing.extraLarge),
                contentAlignment = Alignment.Center,
            ) {
                PlaceholderCard(
                    title = stringResource(R.string.no_results_title),
                    description = stringResource(R.string.no_results_description),
                    icon = Icons.Rounded.SearchOff,
                    actionText = stringResource(R.string.clear_filters),
                    onAction = { onIntent(CollectionIntent.ClearFilters) },
                )
            }
        }
        return
    }

    val isAlbum = header.type == CollectionType.Album
    collectionTrackItems(
        view = view,
        isAlbum = isAlbum,
        albumArtist = if (isAlbum) header.subtitle else null,
        shapes = shapes,
        selection = state.selection,
        activeTrackUri = activeTrackUri,
        playingId = state.playingId,
        playbackRunning = state.playbackRunning,
        showFileNames = state.showFileNames,
        context = context,
        rowModifier = rowModifier,
        onIntent = onIntent,
        onOpenTrack = onOpenTrack,
    )
    item(key = "end-spacer", contentType = "spacer") { Spacer(Modifier.height(Spacing.small)) }
}

@Composable
private fun SelectionOverlay(
    state: CollectionState,
    latestState: () -> CollectionState,
    source: BlurSource,
    haloed: Boolean,
    haloStrength: () -> Float,
    onIntent: (CollectionIntent) -> Unit,
    onEditSelection: (List<Track>) -> Unit,
    onFindSelectionLyrics: (List<Track>) -> Unit,
    onEditLyrics: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    SelectionToolbar(
        selecting = state.selecting,
        selectedCount = state.selection.size,
        playerActive = state.playerActive,
        source = source,
        haloed = haloed,
        haloStrength = haloStrength,
        onEdit = { latestState().selectedTracks.takeIf { it.isNotEmpty() }?.let(onEditSelection) },
        onFindLyrics = {
            latestState().selectedTracks.takeIf { it.isNotEmpty() }?.let(onFindSelectionLyrics)
        },
        onEditLyrics = { latestState().selectedTracks.singleOrNull()?.let(onEditLyrics) },
        onPlay = { onIntent(CollectionIntent.PlaySelection) },
        modifier = modifier,
    )
}

@Composable
private fun BottomListFade(
    listState: LazyListState,
    bottomClearance: Dp,
    modifier: Modifier = Modifier,
) {
    val surface = MaterialTheme.colorScheme.surface
    val bottomFadePx = with(LocalDensity.current) { bottomClearance.toPx() }
    Box(
        modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val height =
                    min(bottomFadePx, constraints.maxHeight * BottomFadeMaxFraction).roundToInt()
                val placeable =
                    measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .drawWithCache {
                val brush = Brush.verticalGradient(listOf(surface.copy(alpha = 0f), surface))
                onDrawBehind {
                    drawRect(brush, alpha = remainingScrollAlpha(listState, bottomFadePx))
                }
            }
    )
}

private fun remainingScrollAlpha(listState: LazyListState, fadePx: Float): Float {
    if (fadePx <= 0f) return 0f
    val info = listState.layoutInfo
    val last = info.visibleItemsInfo.lastOrNull() ?: return 0f
    if (last.index < info.totalItemsCount - 1) return 1f
    val hidden = last.offset + last.size - (info.viewportEndOffset - info.afterContentPadding)
    return (hidden / fadePx).coerceIn(0f, 1f)
}

@Composable
private fun MissingCollection(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxSize().padding(Spacing.extraLarge),
        contentAlignment = Alignment.Center,
    ) {
        PlaceholderCard(
            title = stringResource(R.string.collection_missing_title),
            description = stringResource(R.string.collection_missing_description),
            icon = Icons.Rounded.SearchOff,
            actionText = stringResource(CoreUiR.string.back),
            actionIcon = Icons.AutoMirrored.Rounded.ArrowBack,
            onAction = onBack,
        )
    }
}

private val MissingGrace = 600.milliseconds
private val LoadingHeight = 160.dp
private val TwoColumnWidth = 760.dp
private val ShortHeight = 480.dp
private val BarFadeDistance = 24.dp
private const val TitleFadeStartFraction = 0.58f
private const val TitleFadeRangeFraction = 0.18f

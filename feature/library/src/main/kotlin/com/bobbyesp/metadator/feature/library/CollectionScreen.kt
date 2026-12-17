/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.PolygonShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.LoadingScreen
import com.bobbyesp.metadator.core.designsystem.component.ShapedIcon
import com.bobbyesp.metadator.core.designsystem.component.input.ActionButtonGroup
import com.bobbyesp.metadator.core.designsystem.component.input.GroupAction
import com.bobbyesp.metadator.core.designsystem.component.sidesOf
import com.bobbyesp.metadator.core.designsystem.component.surface.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.theme.ExpressiveShapes
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.designsystem.theme.clipMorphing
import com.bobbyesp.metadator.core.designsystem.theme.rememberEntranceMorph
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.navigation.motion.isDestinationSettled
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.ArtworkImage
import com.bobbyesp.metadator.core.ui.component.TrackListItem
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/** Shows the songs of an album, artist, or folder along with collection-wide actions. */
@Composable
internal fun CollectionScreen(
    title: String,
    page: CollectionPage,
    playingId: TrackId?,
    isPlaybackRunning: Boolean,
    showFileNames: Boolean,
    showBack: Boolean,
    onBack: () -> Unit,
    onOpenTrack: (Track) -> Unit,
    onPlay: (tracks: List<Track>, index: Int, shuffle: Boolean) -> Unit,
    onEditAll: (List<Track>) -> Unit,
    onFindLyrics: (List<Track>) -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val listState = rememberLazyListState()
    val entrance = remember { RowEntrance() }
    val motion = MaterialTheme.motionScheme
    val missing = page is CollectionPage.Missing
    // A fresh page can read the library before its tags are completed, so a missing collection is
    // only reported once it stays missing.
    val missingConfirmed by
        produceState(false, missing) {
            value = false
            if (missing) {
                delay(MissingGrace)
                value = true
            }
        }
    val stage =
        when (page) {
            is CollectionPage.Ready -> CollectionStage.Ready
            CollectionPage.Missing ->
                if (missingConfirmed) CollectionStage.Missing else CollectionStage.Loading
            CollectionPage.Loading -> CollectionStage.Loading
        }
    val ready = page as? CollectionPage.Ready
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                // The slot stays even before the count is known so the bar keeps its height and the
                // content below does not jump when the page loads.
                subtitle = {
                    Text(
                        ready?.let {
                            pluralStringResource(
                                R.plurals.song_count,
                                it.collection.tracks.size,
                                it.collection.tracks.size,
                            )
                        } ?: ""
                    )
                },
                navigationIcon = {
                    if (showBack) {
                        IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                stringResource(CoreUiR.string.back),
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        AnimatedContent(
            targetState = stage,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                fadeIn(motion.defaultEffectsSpec()) togetherWith
                    fadeOut(motion.fastEffectsSpec()) using
                    null
            },
            label = "CollectionBody",
        ) { current ->
            when (current) {
                CollectionStage.Loading -> LoadingScreen(Modifier.padding(padding))
                CollectionStage.Missing ->
                    MissingCollection(onBack = onBack, modifier = Modifier.padding(padding))
                CollectionStage.Ready ->
                    // Leaving the stage while the page turns missing draws nothing for the
                    // duration of the fade.
                    ready?.let { loaded ->
                        CollectionTracks(
                            collection = loaded.collection,
                            listState = listState,
                            entrance = entrance,
                            padding = padding,
                            playingId = playingId,
                            isPlaybackRunning = isPlaybackRunning,
                            showFileNames = showFileNames,
                            onOpenTrack = onOpenTrack,
                            onPlay = onPlay,
                            onEditAll = onEditAll,
                            onFindLyrics = onFindLyrics,
                        )
                    }
            }
        }
    }
}

private enum class CollectionStage {
    Loading,
    Missing,
    Ready,
}

private val MissingGrace = 800.milliseconds

@Composable
private fun CollectionTracks(
    collection: TrackCollection,
    listState: LazyListState,
    entrance: RowEntrance,
    padding: PaddingValues,
    playingId: TrackId?,
    isPlaybackRunning: Boolean,
    showFileNames: Boolean,
    onOpenTrack: (Track) -> Unit,
    onPlay: (tracks: List<Track>, index: Int, shuffle: Boolean) -> Unit,
    onEditAll: (List<Track>) -> Unit,
    onFindLyrics: (List<Track>) -> Unit,
) {
    val tracks = collection.tracks
    val shapes = GroupShapes.listItemShapeSet()
    val context = LocalContext.current
    val coverPx = with(LocalDensity.current) { CoverSize.toPx() }
    val scrolled =
        remember(listState, coverPx) {
            {
                if (listState.firstVisibleItemIndex > 0) 1f
                else (listState.firstVisibleItemScrollOffset / coverPx).coerceIn(0f, 1f)
            }
        }
    LaunchedEffect(entrance) {
        delay(EntranceWindow)
        entrance.open = false
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().sidesOf(padding),
        contentPadding =
            PaddingValues(
                top = padding.calculateTopPadding(),
                start = Spacing.screen,
                end = Spacing.screen,
                // Let the list scroll behind the navigation bar while clearing both it and the
                // player at the end.
                bottom = padding.calculateBottomPadding() + Spacing.floatingClearance,
            ),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        item(key = "header", contentType = "header") {
            CollectionHeader(
                collection = collection,
                scrolled = scrolled,
                onPlay = { onPlay(tracks, 0, false) },
                onShuffle = { onPlay(tracks, 0, true) },
                onEditAll = { onEditAll(tracks) },
                onFindLyrics = { onFindLyrics(tracks) },
            )
        }
        itemsIndexed(tracks, key = { _, it -> it.id.value }, contentType = { _, _ -> "track" }) {
            index,
            track ->
            val isPlaying = track.id == playingId
            TrackListItem(
                track = track,
                onClick = { onOpenTrack(track) },
                onPlay = { onPlay(tracks, index, false) },
                shapes = shapes.of(index, tracks.size),
                modifier = Modifier.animateItem().rowEntrance(index, entrance),
                isPlaying = isPlaying,
                isPlaybackRunning = isPlaying && isPlaybackRunning,
                showFileName = showFileNames,
                context = context,
            )
        }
    }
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

@Composable
private fun CollectionHeader(
    collection: TrackCollection,
    scrolled: () -> Float,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onEditAll: () -> Unit,
    onFindLyrics: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.large),
    ) {
        when (collection) {
            is TrackCollection.Folder ->
                ShapedIcon(
                    Icons.Rounded.FolderOpen,
                    modifier = Modifier.coverScroll(scrolled),
                    size = FolderBadgeSize,
                )

            is TrackCollection.Artist ->
                ArtistPicture(
                    model = collection.artworkRef?.uri,
                    cacheKey = collection.coverKey(),
                    modifier =
                        Modifier.sharedCover(collection).size(CoverSize).coverScroll(scrolled),
                )

            is TrackCollection.Album ->
                ArtworkImage(
                    model = collection.artworkRef?.uri,
                    contentDescription = null,
                    modifier =
                        Modifier.sharedCover(collection).size(CoverSize).coverScroll(scrolled),
                    shape = MaterialTheme.shapes.extraLarge,
                    cacheKey = collection.coverKey(),
                )
        }
        ActionButtonGroup(
            primary =
                GroupAction(
                    label = stringResource(CoreUiR.string.play),
                    icon = Icons.Rounded.PlayArrow,
                    onClick = onPlay,
                ),
            secondary =
                listOf(
                    GroupAction(
                        label = stringResource(R.string.collection_edit_all),
                        icon = Icons.Rounded.Edit,
                        onClick = onEditAll,
                    ),
                    GroupAction(
                        label = stringResource(CoreUiR.string.lyrics_find),
                        icon = Icons.Rounded.Lyrics,
                        labeled = false,
                        onClick = onFindLyrics,
                    ),
                    GroupAction(
                        label = stringResource(CoreUiR.string.shuffle),
                        icon = Icons.Rounded.Shuffle,
                        labeled = false,
                        onClick = onShuffle,
                    ),
                ),
            // Match the track list width on phones, but cap it on wide screens so the buttons stay
            // grouped.
            modifier = Modifier.widthIn(max = ActionsMaxWidth),
        )
    }
}

private val ActionsMaxWidth = 520.dp
private val CoverSize = 220.dp
private val FolderBadgeSize = 160.dp

/**
 * Displays an artist's artwork, morphing it from a circle into a cookie shape to distinguish artist
 * pages from albums. Falls back to a plain circle when smooth polygon clipping is unavailable.
 */
@Composable
private fun ArtistPicture(model: Any?, cacheKey: String, modifier: Modifier) {
    if (!ExpressiveShapes.isPictureClipSmooth) {
        ArtworkImage(
            model,
            contentDescription = null,
            modifier = modifier,
            shape = CircleShape,
            cacheKey = cacheKey,
        )
        return
    }
    val circle = remember { PolygonShape.circle() }
    val cookie = remember { ExpressiveShapes.cookie(12) }
    // The morph waits for the page to arrive so it does not run under the shared cover.
    val shape = rememberEntranceMorph(circle, cookie, enabled = isDestinationSettled())
    ArtworkImage(
        model,
        contentDescription = null,
        modifier = modifier.clipMorphing(shape),
        shape = RectangleShape,
        cacheKey = cacheKey,
    )
}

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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.LoadingScreen
import com.bobbyesp.metadator.core.designsystem.component.input.ActionButtonGroup
import com.bobbyesp.metadator.core.designsystem.component.input.GroupAction
import com.bobbyesp.metadator.core.designsystem.component.sidesOf
import com.bobbyesp.metadator.core.designsystem.component.surface.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.navigation.motion.isDestinationSettled
import com.bobbyesp.metadator.core.navigation.motion.overSharedElements
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.TrackListItem
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/** Shows the songs of an album, artist, or folder along with collection-wide actions. */
@Composable
internal fun CollectionScreen(
    header: CollectionHeaderData,
    page: CollectionPage,
    playingId: TrackId?,
    isPlaybackRunning: Boolean,
    showFileNames: Boolean,
    onBack: () -> Unit,
    onOpenTrack: (Track) -> Unit,
    onPlay: (tracks: List<Track>, index: Int, shuffle: Boolean) -> Unit,
    onEditAll: (List<Track>) -> Unit,
    onFindLyrics: (List<Track>) -> Unit,
) {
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
    val unavailable = missing && missingConfirmed
    Scaffold { padding ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val barPx =
                with(LocalDensity.current) { (padding.calculateTopPadding() + TopBarRow).toPx() }
            val titleProgress =
                remember(listState, barPx, unavailable) {
                    { if (unavailable) 1f else heroCollapse(listState, barPx) }
                }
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
                } else {
                    CollectionList(
                        header = header,
                        page = page,
                        heroHeight =
                            minOf(maxWidth, maxHeight * HeroHeightShare)
                                .coerceIn(MinHero, MaxHero) + padding.calculateTopPadding(),
                        listState = listState,
                        entrance = entrance,
                        padding = padding,
                        playingId = playingId,
                        isPlaybackRunning = isPlaybackRunning,
                        showFileNames = showFileNames,
                        onPlay = onPlay,
                        onOpenTrack = onOpenTrack,
                        onEditAll = onEditAll,
                        onFindLyrics = onFindLyrics,
                    )
                }
            }
            CollectionTopBar(
                modifier = Modifier.overSharedElements(),
                title = header.title,
                padding = padding,
                progress = titleProgress,
                onBack = onBack,
            )
        }
    }
}

private val MissingGrace = 800.milliseconds
private const val HeroHeightShare = 0.6f
private val MinHero = 260.dp
private val MaxHero = 460.dp
private val ActionsMaxWidth = 520.dp
private val LoadingHeight = 160.dp
private val WashLength = 560.dp
private const val WashStrength = 0.45f

/** How far the header has collapsed into the top bar, from 0 to 1. */
private fun heroCollapse(listState: LazyListState, barPx: Float): Float {
    val first = listState.layoutInfo.visibleItemsInfo.firstOrNull() ?: return 0f
    if (first.index > 0) return 1f
    val hidden = listState.firstVisibleItemScrollOffset
    return ((hidden - (first.size - barPx * 2f)) / barPx).coerceIn(0f, 1f)
}

@Composable
private fun CollectionList(
    header: CollectionHeaderData,
    page: CollectionPage,
    heroHeight: Dp,
    listState: LazyListState,
    entrance: RowEntrance,
    padding: PaddingValues,
    playingId: TrackId?,
    isPlaybackRunning: Boolean,
    showFileNames: Boolean,
    onPlay: (tracks: List<Track>, index: Int, shuffle: Boolean) -> Unit,
    onOpenTrack: (Track) -> Unit,
    onEditAll: (List<Track>) -> Unit,
    onFindLyrics: (List<Track>) -> Unit,
) {
    val tracks = (page as? CollectionPage.Ready)?.collection?.tracks
    val shapes = GroupShapes.listItemShapeSet()
    val context = LocalContext.current
    val inset = Modifier.sidesOf(padding).padding(horizontal = Spacing.screen)
    val density = LocalDensity.current
    val background = MaterialTheme.colorScheme.background
    val wash = lerp(background, MaterialTheme.colorScheme.primaryContainer, WashStrength)
    val heroPx = with(density) { heroHeight.toPx() }
    val washPx = with(density) { WashLength.toPx() }
    val offset =
        remember(listState) {
            {
                if (listState.firstVisibleItemIndex == 0) {
                    listState.firstVisibleItemScrollOffset.toFloat()
                } else {
                    0f
                }
            }
        }
    LaunchedEffect(entrance, tracks != null) {
        if (tracks != null) {
            delay(EntranceWindow)
            entrance.open = false
        }
    }
    LazyColumn(
        state = listState,
        modifier =
            Modifier.fillMaxSize().drawBehind {
                // The wash starts at the header's bottom edge and moves with the content.
                val top =
                    if (listState.firstVisibleItemIndex == 0) {
                        heroPx - listState.firstVisibleItemScrollOffset
                    } else {
                        -washPx
                    }
                drawRect(Brush.verticalGradient(listOf(wash, background), top, top + washPx))
            },
        contentPadding =
            PaddingValues(
                // Let the list scroll behind the navigation bar while clearing both it and the
                // player at the end.
                bottom = padding.calculateBottomPadding() + Spacing.floatingClearance
            ),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        item(key = "header", contentType = "header") {
            CollectionHero(
                header = header,
                height = heroHeight,
                topInset = padding.calculateTopPadding(),
                offset = offset,
                fadeTo = wash,
            )
        }
        item(key = "actions", contentType = "actions") {
            Box(
                inset
                    .fillMaxWidth()
                    .padding(vertical = Spacing.large)
                    .popIn(enabled = isDestinationSettled()),
                contentAlignment = Alignment.Center,
            ) {
                CollectionActions(
                    onPlay = { tracks?.let { onPlay(it, 0, false) } },
                    onShuffle = { tracks?.let { onPlay(it, 0, true) } },
                    onEditAll = { tracks?.let(onEditAll) },
                    onFindLyrics = { tracks?.let(onFindLyrics) },
                )
            }
        }
        if (tracks == null) {
            item(key = "loading", contentType = "loading") {
                LoadingScreen(Modifier.fillMaxWidth().height(LoadingHeight))
            }
        } else {
            itemsIndexed(
                tracks,
                key = { _, it -> it.id.value },
                contentType = { _, _ -> "track" },
            ) { index, track ->
                val isPlaying = track.id == playingId
                TrackListItem(
                    track = track,
                    onClick = { onOpenTrack(track) },
                    onPlay = { onPlay(tracks, index, false) },
                    shapes = shapes.of(index, tracks.size),
                    modifier = inset.animateItem().rowEntrance(index, entrance),
                    isPlaying = isPlaying,
                    isPlaybackRunning = isPlaying && isPlaybackRunning,
                    showFileName = showFileNames,
                    context = context,
                )
            }
        }
    }
}

@Composable
private fun CollectionActions(
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onEditAll: () -> Unit,
    onFindLyrics: () -> Unit,
) {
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

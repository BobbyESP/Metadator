/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library.collection

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.input.ToggleChip
import com.bobbyesp.metadator.core.designsystem.theme.ListItemShapeSet
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.core.model.SortOrder
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.ui.component.CollectionCard
import com.bobbyesp.metadator.core.ui.component.TrackListItem
import com.bobbyesp.metadator.feature.library.R
import com.bobbyesp.metadator.feature.library.list.SortMenuChip

/** Horizontal album carousel displayed on Artist pages. */
@Composable
internal fun ArtistAlbumsRow(
    albums: List<TrackCollection.Album>,
    context: Context,
    onOpenAlbum: (TrackCollection.Album) -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.foundation.layout.Column(modifier = modifier.fillMaxWidth()) {
        SectionHeader(
            title = stringResource(R.string.tab_albums),
            modifier = Modifier.padding(horizontal = Spacing.screen),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = Spacing.screen),
            horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
        ) {
            items(albums, key = { it.key }, contentType = { "artist-album" }) { album ->
                val songsLabel =
                    pluralStringResource(R.plurals.song_count, album.tracks.size, album.tracks.size)
                val subtitle =
                    remember(album.year, songsLabel) {
                        listOfNotNull(album.year?.toString(), songsLabel).joinToString(" · ")
                    }
                CollectionCard(
                    title = album.title,
                    subtitle = subtitle,
                    artwork = album.artworkRef?.uri,
                    onClick = { onOpenAlbum(album) },
                    context = context,
                    modifier = Modifier.width(AlbumCardWidth),
                )
            }
        }
    }
}

/** Sort and filter strip shared across collection pages when applicable. */
@Composable
internal fun CollectionControlsRow(
    canSort: Boolean,
    sort: SortOrder,
    needsAttentionOnly: Boolean,
    needsAttentionCount: Int,
    onIntent: (CollectionIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screen, vertical = Spacing.small),
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canSort) {
            SortMenuChip(
                sort = sort,
                onSelectSort = { onIntent(CollectionIntent.Sort(it)) },
                onToggleDirection = { onIntent(CollectionIntent.ToggleSortDirection) },
            )
        }
        if (needsAttentionCount > 0 || needsAttentionOnly) {
            ToggleChip(
                selected = needsAttentionOnly,
                onClick = { onIntent(CollectionIntent.ToggleNeedsAttention) },
                label = stringResource(R.string.needs_attention_filter, needsAttentionCount),
                icon = Icons.Rounded.Warning,
            )
        }
    }
}

/** Emits disc-grouped (for multi-disc albums) or flat track rows into a [LazyListScope]. */
internal fun LazyListScope.collectionTrackItems(
    view: CollectionView,
    isAlbum: Boolean,
    albumArtist: String?,
    shapes: ListItemShapeSet,
    selection: Set<TrackId>,
    activeTrackUri: String?,
    playingId: TrackId?,
    playbackRunning: Boolean,
    showFileNames: Boolean,
    context: Context,
    rowModifier: Modifier,
    onIntent: (CollectionIntent) -> Unit,
    onOpenTrack: (Track) -> Unit,
) {
    if (isAlbum && view.discGroups.isNotEmpty()) {
        view.discGroups.forEach { group ->
            val discKey = ItemKey.of("disc", group.discNumber?.toString() ?: "other")
            item(key = discKey, contentType = "disc-header") {
                SectionHeader(
                    title =
                        group.discNumber?.let { stringResource(R.string.collection_disc, it) }
                            ?: stringResource(R.string.collection_disc_other),
                    modifier = rowModifier,
                )
            }
            trackRows(
                tracks = group.tracks,
                isAlbum = true,
                albumArtist = albumArtist,
                shapes = shapes,
                selection = selection,
                activeTrackUri = activeTrackUri,
                playingId = playingId,
                playbackRunning = playbackRunning,
                showFileNames = showFileNames,
                context = context,
                rowModifier = rowModifier,
                onIntent = onIntent,
                onOpenTrack = onOpenTrack,
            )
        }
    } else {
        trackRows(
            tracks = view.visibleTracks,
            isAlbum = isAlbum,
            albumArtist = albumArtist,
            shapes = shapes,
            selection = selection,
            activeTrackUri = activeTrackUri,
            playingId = playingId,
            playbackRunning = playbackRunning,
            showFileNames = showFileNames,
            context = context,
            rowModifier = rowModifier,
            onIntent = onIntent,
            onOpenTrack = onOpenTrack,
        )
    }
}

private fun LazyListScope.trackRows(
    tracks: List<Track>,
    isAlbum: Boolean,
    albumArtist: String?,
    shapes: ListItemShapeSet,
    selection: Set<TrackId>,
    activeTrackUri: String?,
    playingId: TrackId?,
    playbackRunning: Boolean,
    showFileNames: Boolean,
    context: Context,
    rowModifier: Modifier,
    onIntent: (CollectionIntent) -> Unit,
    onOpenTrack: (Track) -> Unit,
) {
    val selecting = selection.isNotEmpty()
    itemsIndexed(
        items = tracks,
        key = { _, track -> track.id.value },
        contentType = { _, _ -> "track" },
    ) { index, track ->
        val isPlaying = track.id == playingId
        val selected = track.id in selection
        val subtitleText =
            if (isAlbum) remember(track, albumArtist) { albumTrackSubtitle(track, albumArtist) }
            else null
        TrackListItem(
            track = track,
            onClick = {
                if (selecting) onIntent(CollectionIntent.ToggleSelection(track.id))
                else onOpenTrack(track)
            },
            onLongClick = { onIntent(CollectionIntent.ToggleSelection(track.id)) },
            onPlay = { onIntent(CollectionIntent.PlayTrack(track)) },
            shapes = shapes.of(index, tracks.size),
            modifier = rowModifier.animateItem(),
            selected = selected,
            selecting = selecting,
            active = track.ref.uri == activeTrackUri,
            isPlaying = isPlaying,
            isPlaybackRunning = isPlaying && playbackRunning,
            showFileName = showFileNames,
            showTrackNumber = isAlbum,
            subtitleText = subtitleText,
            context = context,
        )
    }
}

private val AlbumCardWidth = 148.dp

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library.list

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.input.ActionChip
import com.bobbyesp.metadator.core.designsystem.component.input.ItemIcon
import com.bobbyesp.metadator.core.designsystem.component.input.ToggleChip
import com.bobbyesp.metadator.core.designsystem.component.surface.PopupMenu
import com.bobbyesp.metadator.core.designsystem.component.surface.PopupMenuGroup
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.SortOrder
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.TrackSort
import com.bobbyesp.metadator.core.ui.component.ArtworkImage
import com.bobbyesp.metadator.core.ui.component.CollectionCard
import com.bobbyesp.metadator.core.ui.component.TrackListItem
import com.bobbyesp.metadator.feature.library.LibraryIntent
import com.bobbyesp.metadator.feature.library.LibraryTab
import com.bobbyesp.metadator.feature.library.R
import com.bobbyesp.metadator.feature.library.coverKey
import com.bobbyesp.metadator.feature.library.sharedCover
import com.bobbyesp.metadator.feature.library.subtitle

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FilterRow(
    sort: SortOrder,
    needsAttention: Boolean,
    needsAttentionCount: Int,
    formats: List<String>,
    selectedFormats: Set<String>,
    onIntent: (LibraryIntent) -> Unit,
) {
    var sortMenuOpen by remember { mutableStateOf(false) }
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screen, vertical = Spacing.small),
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            // Use an action chip rather than a toggle chip because sort opens a menu instead of
            // toggling a filter.
            ActionChip(
                onClick = { sortMenuOpen = true },
                label = stringResource(sort.sort.label),
                icon = Icons.AutoMirrored.Rounded.Sort,
                opensMenu = true,
            )
            PopupMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                PopupMenuGroup(index = 0, count = 2) {
                    TrackSort.entries.forEachIndexed { index, option ->
                        SelectableDropdownMenuItem(
                            selected = sort.sort == option,
                            onClick = {
                                onIntent(LibraryIntent.Sort(option))
                                sortMenuOpen = false
                            },
                            text = { Text(stringResource(option.label)) },
                            shapes = MenuDefaults.itemShape(index, TrackSort.entries.size),
                            selectedLeadingIcon = { Icon(Icons.Rounded.Check, null) },
                        )
                    }
                }
                Spacer(Modifier.height(MenuDefaults.GroupSpacing))
                PopupMenuGroup(index = 1, count = 2) {
                    DropdownMenuItem(
                        onClick = {
                            onIntent(LibraryIntent.ToggleSortDirection)
                            sortMenuOpen = false
                        },
                        text = {
                            Text(
                                stringResource(
                                    if (sort.ascending) R.string.sort_descending
                                    else R.string.sort_ascending
                                )
                            )
                        },
                        shape = MenuDefaults.itemShape(0, 1).shape,
                        leadingIcon = {
                            Icon(
                                if (sort.ascending) Icons.Rounded.ArrowDownward
                                else Icons.Rounded.ArrowUpward,
                                null,
                            )
                        },
                    )
                }
            }
        }
        if (needsAttentionCount > 0 || needsAttention) {
            ToggleChip(
                selected = needsAttention,
                onClick = { onIntent(LibraryIntent.ToggleNeedsAttention) },
                label = stringResource(R.string.needs_attention_filter, needsAttentionCount),
                icon = Icons.Rounded.Warning,
            )
        }
        if (formats.size > 1) {
            formats.forEach { format ->
                ToggleChip(
                    selected = format in selectedFormats,
                    onClick = { onIntent(LibraryIntent.ToggleFormat(format)) },
                    label = format.uppercase(),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun SongList(
    listState: LazyListState,
    contentPadding: PaddingValues,
    tracks: List<Track>,
    selection: Set<TrackId>,
    playingId: TrackId?,
    playbackRunning: Boolean,
    showFileNames: Boolean,
    onIntent: (LibraryIntent) -> Unit,
    onOpenTrack: (Track) -> Unit,
) {
    val selecting = selection.isNotEmpty()
    val shapes = GroupShapes.listItemShapeSet()
    val context = LocalContext.current
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        item(key = "header", contentType = "header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    pluralStringResource(R.plurals.song_count, tracks.size, tracks.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = { onIntent(LibraryIntent.PlayAll(shuffle = true)) },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.Shuffle, null, Modifier.size(ButtonDefaults.IconSize))
                    Text(
                        stringResource(R.string.shuffle_all),
                        Modifier.padding(start = ButtonDefaults.IconSpacing),
                    )
                }
                FilledIconButton(
                    onClick = { onIntent(LibraryIntent.PlayAll(shuffle = false)) },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.padding(start = Spacing.small),
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.play_all),
                    )
                }
            }
        }
        itemsIndexed(
            tracks,
            key = { _, track -> track.id.value },
            contentType = { _, _ -> "track" },
        ) { index, track ->
            val isPlaying = track.id == playingId
            TrackListItem(
                track = track,
                selected = track.id in selection,
                selecting = selecting,
                isPlaying = isPlaying,
                isPlaybackRunning = isPlaying && playbackRunning,
                showFileName = showFileNames,
                shapes = shapes.of(index, tracks.size),
                onClick = {
                    if (selecting) onIntent(LibraryIntent.ToggleSelection(track.id))
                    else onOpenTrack(track)
                },
                onLongClick = { onIntent(LibraryIntent.ToggleSelection(track.id)) },
                onPlay = { onIntent(LibraryIntent.Play(track)) },
                context = context,
                modifier = Modifier.animateItem(),
            )
        }
    }
}

@Composable
internal fun AlbumGrid(
    albums: List<TrackCollection.Album>,
    gridState: LazyGridState,
    contentPadding: PaddingValues,
    onOpen: (TrackCollection) -> Unit,
) {
    val context = LocalContext.current
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 156.dp),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
        verticalArrangement = Arrangement.spacedBy(Spacing.medium),
    ) {
        items(albums, key = { it.key }, contentType = { "album" }) { album ->
            CollectionCard(
                title = album.title,
                subtitle = album.subtitle(),
                artwork = album.artworkRef?.uri,
                onClick = { onOpen(album) },
                context = context,
                modifier = Modifier.animateItem(),
                artworkModifier = Modifier.sharedCover(album.coverKey()),
                artworkCacheKey = album.coverKey(),
            )
        }
        item(key = "end", span = { GridItemSpan(maxLineSpan) }, contentType = "end") {
            Spacer(Modifier.height(Spacing.small))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CollectionList(
    collections: List<TrackCollection>,
    listState: LazyListState,
    contentPadding: PaddingValues,
    icon: ImageVector,
    onOpen: (TrackCollection) -> Unit,
) {
    val shapes = GroupShapes.listItemShapeSet()
    val context = LocalContext.current
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        itemsIndexed(
            collections,
            key = { _, it -> it.key },
            contentType = { _, _ -> "collection" },
        ) { index, collection ->
            SegmentedListItem(
                onClick = { onOpen(collection) },
                modifier = Modifier.animateItem(),
                shapes = shapes.of(index, collections.size),
                verticalAlignment = Alignment.CenterVertically,
                colors =
                    ListItemDefaults.segmentedColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                leadingContent = {
                    if (collection.artworkRef != null && collection !is TrackCollection.Folder) {
                        ArtworkImage(
                            model = collection.artworkRef?.uri,
                            contentDescription = null,
                            modifier =
                                (if (collection is TrackCollection.Artist) Modifier
                                    else Modifier.sharedCover(collection.coverKey()))
                                    .size(52.dp),
                            shape =
                                if (collection is TrackCollection.Artist) CircleShape
                                else MaterialTheme.shapes.medium,
                            cacheKey = collection.coverKey(),
                            context = context,
                        )
                    } else {
                        ItemIcon(icon, Modifier.size(52.dp))
                    }
                },
                supportingContent = {
                    Text(
                        pluralStringResource(
                            R.plurals.song_count,
                            collection.tracks.size,
                            collection.tracks.size,
                        ),
                        maxLines = 1,
                    )
                },
            ) {
                Text(
                    collection.title,
                    style = MaterialTheme.typography.bodyLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal val LibraryTab.label: Int
    get() =
        when (this) {
            LibraryTab.Songs -> R.string.tab_songs
            LibraryTab.Albums -> R.string.tab_albums
            LibraryTab.Artists -> R.string.tab_artists
            LibraryTab.Folders -> R.string.tab_folders
        }

internal val LibraryTab.icon: ImageVector
    get() =
        when (this) {
            LibraryTab.Songs -> Icons.Rounded.MusicNote
            LibraryTab.Albums -> Icons.Rounded.Album
            LibraryTab.Artists -> Icons.Rounded.Person
            LibraryTab.Folders -> Icons.Rounded.FolderOpen
        }

internal val TrackSort.label: Int
    get() =
        when (this) {
            TrackSort.Title -> R.string.sort_title
            TrackSort.Artist -> R.string.sort_artist
            TrackSort.Album -> R.string.sort_album
            TrackSort.FileName -> R.string.sort_file_name
            TrackSort.DateAdded -> R.string.sort_date_added
            TrackSort.DateModified -> R.string.sort_date_modified
            TrackSort.Duration -> R.string.sort_duration
        }

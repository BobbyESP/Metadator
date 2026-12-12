/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.ArtworkImage
import com.bobbyesp.metadator.core.ui.component.artworkModel
import com.bobbyesp.metadator.feature.player.R
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController

internal val PlaybackState.hasUpNext: Boolean
    get() = currentIndex < queue.lastIndex

/**
 * What plays after the current song, as one group of rows; tapping one jumps to it. A queue can
 * hold a song twice, so a row is told apart by its place too.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun LazyListScope.upNextItems(
    playback: PlaybackState,
    player: PlayerController,
    itemModifier: Modifier = Modifier,
) {
    val upNext = playback.queue.drop(playback.currentIndex + 1).take(MAX_UP_NEXT)
    itemsIndexed(
        upNext,
        key = { index, it -> ItemKey.of("queued", it.id.value.toString(), index.toString()) },
        contentType = { _, _ -> "queued" },
    ) { index, next ->
        SegmentedListItem(
            onClick = { player.skipToQueueItem(playback.currentIndex + 1 + index) },
            shapes = GroupShapes.listItemShapes(index, upNext.size),
            modifier = itemModifier,
            verticalAlignment = Alignment.CenterVertically,
            colors =
                ListItemDefaults.segmentedColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
            leadingContent = {
                ArtworkImage(
                    next.artworkModel(),
                    null,
                    Modifier.size(44.dp),
                    cacheKey = "track:${next.ref.uri}:${next.dateModifiedEpochSeconds}",
                )
            },
            supportingContent = {
                Text(next.artist ?: stringResource(CoreUiR.string.unknown_artist), maxLines = 1)
            },
        ) {
            Text(next.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The queue on its own, beside the song, with room kept for what floats over it. */
@Composable
internal fun UpNextPane(
    playback: PlaybackState,
    player: PlayerController,
    topClearance: Dp,
    bottomClearance: Dp,
    modifier: Modifier = Modifier,
) {
    if (!playback.hasUpNext) {
        Box(modifier.padding(top = topClearance, bottom = bottomClearance), Alignment.Center) {
            Text(
                stringResource(R.string.queue_empty),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        return
    }
    LazyColumn(
        modifier = modifier,
        contentPadding =
            PaddingValues(
                top = topClearance + Spacing.small,
                bottom = Spacing.extraLarge + bottomClearance,
            ),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        upNextItems(playback, player)
    }
}

private const val MAX_UP_NEXT = 30

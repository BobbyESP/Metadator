/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.lyrics

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.batch.ExistingLyrics
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsEntry
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsOutcome
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsStatus
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.ArtworkImage
import com.bobbyesp.metadator.feature.batch.R
import com.bobbyesp.metadator.feature.batch.edit.SongArtSize
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun LazyListScope.songs(
    state: LyricsBatchState,
    shown: List<IndexedValue<LyricsEntry>>,
    reviewing: Boolean,
    expanded: Int?,
    onExpand: (Int) -> Unit,
    onIntent: (LyricsBatchIntent) -> Unit,
    loadLyrics: suspend (Int) -> String?,
) {
    val selectionEnabled = !state.preparingSave
    item(key = "songs-header", contentType = "header-text") {
        val search = state.search
        SectionHeader(
            pluralStringResource(R.plurals.batch_review_songs, shown.size, shown.size),
            Modifier.readableWidth(),
            trailing =
                if (reviewing && search.foundCount > 0) {
                    {
                        val all = state.chosen.size == search.foundCount
                        TextButton(
                            onClick = { onIntent(LyricsBatchIntent.SetAllChosen(!all)) },
                            enabled = selectionEnabled,
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(
                                stringResource(
                                    if (all) R.string.lyrics_batch_select_none
                                    else CoreUiR.string.select_all
                                )
                            )
                        }
                    }
                } else null,
        )
    }
    itemsIndexed(
        shown,
        key = { _, (index, entry) ->
            ItemKey.of("lyrics-song", index.toString(), entry.target.item.ref.uri)
        },
        contentType = { _, _ -> "song" },
    ) { position, (index, entry) ->
        SongRow(
            index = index,
            entry = entry,
            position = position,
            count = shown.size,
            checked = if (reviewing && entry.found != null) index in state.chosen else null,
            selectionEnabled = selectionEnabled,
            expanded = expanded == index,
            onExpand = { onExpand(index) },
            onToggle = { onIntent(LyricsBatchIntent.ToggleChosen(index)) },
            loadLyrics = loadLyrics,
            modifier =
                Modifier.readableWidth()
                    .padding(bottom = ListItemDefaults.SegmentedGap)
                    .animateItem(),
        )
    }
}

/**
 * Displays a single song's lookup status. Songs with found lyrics expand to preview their first
 * lines and show a selection checkbox during review.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SongRow(
    index: Int,
    entry: LyricsEntry,
    position: Int,
    count: Int,
    checked: Boolean?,
    selectionEnabled: Boolean,
    expanded: Boolean,
    onExpand: () -> Unit,
    onToggle: () -> Unit,
    loadLyrics: suspend (Int) -> String?,
    modifier: Modifier = Modifier,
) {
    val found = entry.found
    val replaces = found != null && entry.target.hasLyrics
    val status =
        listOfNotNull(
                entry.target.artist,
                statusText(entry),
                stringResource(R.string.lyrics_status_replaces).takeIf { replaces },
            )
            .joinToString(" · ")
    val leading: @Composable () -> Unit = {
        ArtworkImage(
            entry.target.artwork?.uri,
            null,
            Modifier.size(SongArtSize),
            MaterialTheme.shapes.small,
        )
    }
    val trailing: @Composable () -> Unit = {
        if (checked != null) {
            Checkbox(
                checked = checked,
                onCheckedChange = { onToggle() },
                enabled = selectionEnabled,
            )
        } else {
            StatusIcon(entry.status)
        }
    }
    val headline: @Composable () -> Unit = {
        Text(
            entry.target.title,
            style = MaterialTheme.typography.bodyLargeEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (found == null) {
        ListItem(
            modifier = modifier.clip(GroupShapes.itemShape(position, count)),
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = { Text(status, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            colors =
                ListItemDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
            content = headline,
        )
        return
    }
    SegmentedListItem(
        onClick = onExpand,
        shapes = GroupShapes.listItemShapes(position, count),
        modifier = modifier,
        // Pin artwork and checkbox to the top when expanded so they stay aligned with the title.
        verticalAlignment = if (expanded) Alignment.Top else Alignment.CenterVertically,
        colors =
            ListItemDefaults.segmentedColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
        leadingContent = leading,
        trailingContent = trailing,
        supportingContent = {
            Column(
                Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
                verticalArrangement = Arrangement.spacedBy(Spacing.small),
            ) {
                Text(
                    status,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (expanded) LyricsPreview(index, loadLyrics)
            }
        },
        content = headline,
    )
}

/**
 * Loads and displays the first lines of found lyrics without timestamps when a row expands, so the
 * batch search does not retain lyrics text in memory.
 */
@Composable
private fun LyricsPreview(index: Int, loadLyrics: suspend (Int) -> String?) {
    val lines by
        produceState<List<String>?>(initialValue = null, index) {
            value =
                withContext(Dispatchers.Default) {
                    val text = loadLyrics(index).orEmpty()
                    when (val parsed = SongLyrics.parse(text)) {
                            is SongLyrics.Synced -> parsed.lines.asSequence().map { it.text }
                            is SongLyrics.Plain -> parsed.text.lineSequence()
                            null -> emptySequence()
                        }
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .take(PreviewLines + 1)
                        .toList()
                }
        }
    val shown = lines ?: return
    Text(
        (shown.take(PreviewLines) + listOfNotNull("…".takeIf { shown.size > PreviewLines }))
            .joinToString("\n"),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private const val PreviewLines = 6

@Composable
private fun StatusIcon(status: LyricsStatus) {
    val colors = MaterialTheme.colorScheme
    when (status) {
        LyricsStatus.Searching -> CircularWavyProgressIndicator(modifier = Modifier.size(24.dp))
        LyricsStatus.Waiting -> StatusGlyph(Icons.Rounded.Schedule, colors.onSurfaceVariant)
        is LyricsStatus.Done ->
            when (status.outcome) {
                is LyricsOutcome.Found -> StatusGlyph(Icons.Rounded.CheckCircle, colors.primary)
                LyricsOutcome.Unchanged -> StatusGlyph(Icons.Rounded.Check, colors.onSurfaceVariant)
                LyricsOutcome.Instrumental ->
                    StatusGlyph(Icons.Rounded.MusicOff, colors.onSurfaceVariant)

                LyricsOutcome.KeptSynced ->
                    StatusGlyph(Icons.Rounded.Lyrics, colors.onSurfaceVariant)

                LyricsOutcome.NotFound ->
                    StatusGlyph(Icons.Rounded.SearchOff, colors.onSurfaceVariant)

                LyricsOutcome.Offline -> StatusGlyph(Icons.Rounded.CloudOff, colors.error)
                is LyricsOutcome.Failed -> StatusGlyph(Icons.Rounded.Error, colors.error)
                LyricsOutcome.HasLyrics -> StatusGlyph(Icons.Rounded.Lyrics, colors.primary)
                LyricsOutcome.MissingInfo -> StatusGlyph(Icons.Rounded.Warning, colors.error)
                LyricsOutcome.NotSearched ->
                    StatusGlyph(Icons.Rounded.Remove, colors.onSurfaceVariant)
            }
    }
}

@Composable
private fun StatusGlyph(icon: ImageVector, tint: Color) {
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
}

@Composable
private fun statusText(entry: LyricsEntry): String =
    stringResource(
        when (val status = entry.status) {
            LyricsStatus.Waiting -> R.string.lyrics_status_waiting
            LyricsStatus.Searching -> R.string.lyrics_status_searching
            is LyricsStatus.Done ->
                when (status.outcome) {
                    LyricsOutcome.FoundSynced -> R.string.lyrics_status_synced
                    LyricsOutcome.FoundPlain -> R.string.lyrics_status_plain
                    LyricsOutcome.Unchanged -> R.string.lyrics_status_same
                    LyricsOutcome.Instrumental -> R.string.lyrics_status_instrumental
                    LyricsOutcome.KeptSynced -> R.string.lyrics_status_kept_synced
                    LyricsOutcome.NotFound -> R.string.lyrics_status_not_found
                    LyricsOutcome.Offline -> R.string.lyrics_status_offline
                    is LyricsOutcome.Failed -> R.string.lyrics_status_failed
                    LyricsOutcome.HasLyrics ->
                        if (entry.target.existing == ExistingLyrics.Synced) {
                            R.string.lyrics_status_has_synced
                        } else {
                            R.string.lyrics_status_has_lyrics
                        }
                    LyricsOutcome.MissingInfo -> R.string.lyrics_status_missing_info
                    LyricsOutcome.NotSearched -> R.string.lyrics_status_not_searched
                }
        }
    )

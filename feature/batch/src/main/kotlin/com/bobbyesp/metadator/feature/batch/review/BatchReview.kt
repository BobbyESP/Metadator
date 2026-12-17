/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.RemoveDone
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.input.Choice
import com.bobbyesp.metadator.core.designsystem.component.input.ConnectedChoices
import com.bobbyesp.metadator.core.designsystem.component.input.GroupedItemDefaults
import com.bobbyesp.metadator.core.designsystem.component.input.LabelChip
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.batch.BatchSummary
import com.bobbyesp.metadator.core.domain.batch.FieldChange
import com.bobbyesp.metadator.core.domain.batch.preview
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.ArtworkImage
import com.bobbyesp.metadator.core.ui.component.fieldLabel
import com.bobbyesp.metadator.feature.batch.BatchColumns
import com.bobbyesp.metadator.feature.batch.BatchLayout
import com.bobbyesp.metadator.feature.batch.R
import com.bobbyesp.metadator.feature.batch.edit.SongArtSize
import com.bobbyesp.metadator.feature.batch.lyrics.songs
import com.bobbyesp.metadator.feature.batch.state.BatchIntent
import com.bobbyesp.metadator.feature.batch.state.BatchState
import com.bobbyesp.metadator.feature.batch.state.ReviewFilter
import com.bobbyesp.metadator.feature.batch.state.ReviewRow
import com.bobbyesp.metadator.tags.api.model.ArtworkChange
import com.bobbyesp.metadator.tags.api.model.TagField

/**
 * Lists every selected song and its pending changes. Each visible row computes its own diff preview
 * lazily so large selections open immediately.
 */
@Composable
internal fun BatchReviewContent(
    state: BatchState,
    layout: BatchLayout,
    onIntent: (BatchIntent) -> Unit,
) {
    val progress = state.progress
    if (progress != null && !progress.isRunning) {
        ResultContent(
            progress = progress,
            layout = layout,
            onFinish = { onIntent(BatchIntent.Dismiss) },
            onUndoAll = { onIntent(BatchIntent.UndoAll) },
            undoing = state.undoing,
        )
        return
    }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val summary = state.summary?.takeIf { it.changed.size == state.targets.size }
    val rows = state.reviewRows
    val edit = state.edit
    val count = state.targets.size

    BatchColumns(
        layout = layout,
        lead = {
            item(key = "summary", contentType = "summary") {
                SummaryCard(
                    summary = summary,
                    hasChanges = state.hasChanges,
                    modifier = Modifier.readableWidth().padding(vertical = Spacing.medium),
                )
            }
            item(key = "filter", contentType = "filter") {
                ConnectedChoices(
                    choices =
                        listOf(
                            Choice(
                                ReviewFilter.All,
                                stringResource(R.string.batch_filter_all),
                                Icons.Rounded.DoneAll,
                            ),
                            Choice(
                                ReviewFilter.Changing,
                                stringResource(R.string.batch_filter_changing),
                                Icons.Rounded.SwapHoriz,
                            ),
                            Choice(
                                ReviewFilter.Unchanged,
                                stringResource(R.string.batch_filter_unchanged),
                                Icons.Rounded.RemoveDone,
                            ),
                        ),
                    selected = state.reviewFilter,
                    onSelect = { onIntent(BatchIntent.SetReviewFilter(it)) },
                    fill = true,
                    modifier = Modifier.readableWidth(),
                )
            }
        },
        main = {
            item(key = "songs-header", contentType = "header-text") {
                SectionHeader(
                    pluralStringResource(R.plurals.batch_review_songs, rows.size, rows.size),
                    Modifier.readableWidth(),
                    trailing = {
                        val all = state.excluded.isEmpty()
                        androidx.compose.material3.TextButton(
                            onClick = { onIntent(BatchIntent.IncludeAll(!all)) }
                        ) {
                            Text(
                                stringResource(
                                    if (all) R.string.batch_include_none
                                    else R.string.batch_include_all
                                )
                            )
                        }
                    },
                )
            }
            itemsIndexed(
                rows,
                key = { _, row -> ItemKey.of("batch-review", row.file.key) },
                contentType = { _, _ -> "song" },
            ) { position, row ->
                val key = row.file.key
                ReviewSongRow(
                    row = row,
                    changes =
                        if (row.index < 0) null
                        else
                            remember(edit, row.file, row.index, count) {
                                edit.preview(row.file.item, row.index, count, row.file.tags)
                            },
                    separator = state.separator,
                    coverChanges = state.cover != ArtworkChange.Unchanged,
                    expanded = expanded == key,
                    onExpand = { expanded = if (expanded == key) null else key },
                    onInclude = { onIntent(BatchIntent.SetExcluded(key, excluded = !it)) },
                    index = position,
                    size = rows.size,
                    modifier =
                        Modifier.readableWidth()
                            .padding(bottom = ListItemDefaults.SegmentedGap)
                            .animateItem(),
                )
            }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SummaryCard(
    summary: BatchSummary?,
    hasChanges: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(Spacing.large),
            verticalArrangement = Arrangement.spacedBy(Spacing.medium),
        ) {
            when {
                !hasChanges ->
                    Text(
                        stringResource(R.string.batch_summary_nothing),
                        style = MaterialTheme.typography.titleLarge,
                    )

                summary == null ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
                    ) {
                        LoadingIndicator(Modifier.size(Spacing.huge))
                        Text(stringResource(R.string.batch_summary_working))
                    }

                else -> {
                    Text(
                        pluralStringResource(
                            R.plurals.batch_summary_changes,
                            summary.changedSongs,
                            summary.changedSongs,
                            summary.songs,
                        ),
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                    )
                    val perField = remember(summary) { perField(summary) }
                    if (perField.isNotEmpty() || summary.coverSongs > 0) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                            verticalArrangement = Arrangement.spacedBy(Spacing.small),
                        ) {
                            perField.forEach { (key, songs) ->
                                LabelChip("${fieldLabel(key)} · $songs", Icons.Rounded.Sell)
                            }
                            if (summary.coverSongs > 0) {
                                LabelChip(
                                    "${stringResource(CoreUiR.string.cover)} · ${summary.coverSongs}",
                                    Icons.Rounded.Image,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Merges track and disc totals into their parent number keys so summary chips do not duplicate
 * them.
 */
private fun perField(summary: BatchSummary): List<Pair<String, Int>> {
    val merged = linkedMapOf<String, Int>()
    summary.perKey.forEach { (key, songs) ->
        val shown =
            when (key) {
                in TagField.TrackTotalKeys -> TagField.TrackNumber.key
                in TagField.DiscTotalKeys -> TagField.DiscNumber.key
                else -> key
            }
        merged[shown] = maxOf(merged[shown] ?: 0, songs)
    }
    return merged.toList()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReviewSongRow(
    row: ReviewRow,
    changes: List<FieldChange>?,
    separator: String,
    coverChanges: Boolean,
    expanded: Boolean,
    onExpand: () -> Unit,
    onInclude: (Boolean) -> Unit,
    index: Int,
    size: Int,
    modifier: Modifier = Modifier,
) {
    val included = row.index >= 0
    SegmentedListItem(
        onClick = onExpand,
        shapes = GroupShapes.listItemShapes(index, size),
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        colors = GroupedItemDefaults.colors(),
        leadingContent = {
            ArtworkImage(
                row.file.artwork,
                null,
                Modifier.size(SongArtSize),
                MaterialTheme.shapes.small,
            )
        },
        trailingContent = { Checkbox(checked = included, onCheckedChange = onInclude) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall)) {
                val keys = changes?.map { it.key }.orEmpty()
                Text(
                    when {
                        !included -> stringResource(R.string.batch_song_left_out)
                        keys.isEmpty() && !coverChanges ->
                            stringResource(R.string.batch_preview_no_change)
                        else ->
                            (keys.map { fieldLabel(totalOwner(it)) }.distinct() +
                                    listOfNotNull(
                                        stringResource(CoreUiR.string.cover).takeIf { coverChanges }
                                    ))
                                .joinToString(", ")
                    },
                    maxLines = if (expanded) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis,
                    color =
                        if (keys.isEmpty() && !coverChanges)
                            MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.primary,
                )
                if (expanded) {
                    Text(
                        row.file.item.displayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (changes != null) ChangeLines(changes, separator)
                }
            }
        },
    ) {
        Text(row.file.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

internal fun totalOwner(key: String): String =
    when (key) {
        in TagField.TrackTotalKeys -> TagField.TrackNumber.key
        in TagField.DiscTotalKeys -> TagField.DiscNumber.key
        else -> key
    }

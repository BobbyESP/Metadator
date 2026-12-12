/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.RemoveDone
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItem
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.ActionButtonGroup
import com.bobbyesp.metadator.core.designsystem.component.Choice
import com.bobbyesp.metadator.core.designsystem.component.ConnectedChoices
import com.bobbyesp.metadator.core.designsystem.component.GroupAction
import com.bobbyesp.metadator.core.designsystem.component.GroupedItemDefaults
import com.bobbyesp.metadator.core.designsystem.component.LabelChip
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.ShapedIcon
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.batch.BatchItemResult
import com.bobbyesp.metadator.core.domain.batch.BatchProgress
import com.bobbyesp.metadator.core.domain.batch.BatchSummary
import com.bobbyesp.metadator.core.domain.batch.FieldChange
import com.bobbyesp.metadator.core.domain.batch.preview
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.ArtworkImage
import com.bobbyesp.metadator.core.ui.component.fieldLabel
import com.bobbyesp.metadator.tags.api.ArtworkChange
import com.bobbyesp.metadator.tags.api.TagField

private enum class ReviewFilter {
    Changing,
    Unchanged,
    All,
}

/** Review list entry where [index] is the song's write order, or -1 when excluded. */
private class ReviewRow(val file: BatchFile, val index: Int, val changes: Boolean?)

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
        )
        return
    }
    var filter by rememberSaveable { mutableStateOf(ReviewFilter.All) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val summary = state.summary?.takeIf { it.changed.size == state.targets.size }
    val rows =
        remember(state.targets, state.excluded, state.files, summary, filter) {
            val targets =
                state.targets
                    .filter { it.key !in state.excluded }
                    .mapIndexed { index, file ->
                        ReviewRow(file, index, summary?.changed?.getOrNull(index))
                    }
            val targetKeys = targets.mapTo(HashSet(targets.size)) { it.file.key }
            val excluded =
                if (state.excluded.isEmpty()) emptyList()
                else
                    state.files
                        .filter { it.key in state.excluded && it.key !in targetKeys }
                        .map { ReviewRow(it, -1, null) }
            when (filter) {
                ReviewFilter.Changing -> targets.filter { it.changes != false }
                ReviewFilter.Unchanged -> targets.filter { it.changes == false } + excluded
                ReviewFilter.All -> targets + excluded
            }
        }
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
                    selected = filter,
                    onSelect = { filter = it },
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

private fun totalOwner(key: String): String =
    when (key) {
        in TagField.TrackTotalKeys -> TagField.TrackNumber.key
        in TagField.DiscTotalKeys -> TagField.DiscNumber.key
        else -> key
    }

/** Renders one "Field: before → after" summary line for each modified field. */
@Composable
internal fun ChangeLines(changes: List<FieldChange>, separator: String) {
    if (changes.isEmpty()) {
        Text(
            stringResource(R.string.batch_preview_no_change),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val empty = stringResource(R.string.batch_value_none)
    mergedPositions(changes).forEach { change ->
        val before = change.before.joinToString(separator).ifEmpty { empty }
        val after = change.after.joinToString(separator).ifEmpty { empty }
        Text(
            "${fieldLabel(change.key)}: $before → $after",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Combines track or disc total changes with their corresponding number field as "n/total". */
private fun mergedPositions(changes: List<FieldChange>): List<FieldChange> {
    val totals = changes.filter { totalOwner(it.key) != it.key }.associateBy { totalOwner(it.key) }
    fun joined(number: List<String>, total: List<String>): List<String> {
        val n = number.firstOrNull().orEmpty()
        val t = total.firstOrNull().orEmpty()
        return listOfNotNull(
            when {
                t.isEmpty() -> n.ifEmpty { null }
                '/' in n -> n
                else -> "$n/$t"
            }
        )
    }
    val merged =
        changes
            .filter { totalOwner(it.key) == it.key }
            .map { change ->
                val total = totals[change.key] ?: return@map change
                FieldChange(
                    change.key,
                    joined(change.before, total.before),
                    joined(change.after, total.after),
                )
            }
    // Include total-only changes whose track or disc number did not change.
    val alone =
        totals.values
            .filter { total -> merged.none { it.key == totalOwner(total.key) } }
            .map { FieldChange(totalOwner(it.key), it.before, it.after) }
    return merged + alone
}

/** Displays batch completion counts, grouped failure reasons, and any failed files. */
@Composable
internal fun ResultContent(
    progress: BatchProgress,
    layout: BatchLayout,
    onFinish: () -> Unit,
    onUndoAll: () -> Unit,
) {
    val failed = progress.failed
    val partial = progress.partiallyStored
    val hasDetails = failed.isNotEmpty() || partial.isNotEmpty()
    val reasons =
        remember(failed) {
            failed
                .groupingBy { reason(it.outcome) }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
        }
    // Collapse to a single centered column when there are no failed or partially stored files to
    // list beside the summary.
    BatchColumns(
        layout = if (!hasDetails) layout.copy(sideWidth = null) else layout,
        lead = {
            item(key = "result", contentType = "result") {
                Column(
                    Modifier.readableWidth().padding(vertical = Spacing.extraLarge),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.medium),
                ) {
                    val allFailed = progress.saved.isEmpty() && failed.isNotEmpty()
                    ShapedIcon(
                        icon = if (allFailed) Icons.Rounded.Error else Icons.Rounded.CheckCircle,
                        containerColor =
                            if (allFailed) MaterialTheme.colorScheme.errorContainer
                            else MaterialTheme.colorScheme.primaryContainer,
                        contentColor =
                            if (allFailed) MaterialTheme.colorScheme.onErrorContainer
                            else MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        pluralStringResource(
                            R.plurals.batch_saved,
                            progress.saved.size,
                            progress.saved.size,
                        ),
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                    )
                    if (progress.wasCancelled) {
                        Text(
                            stringResource(R.string.batch_cancelled),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (partial.isNotEmpty()) {
                        Text(
                            pluralStringResource(
                                R.plurals.batch_partially_stored,
                                partial.size,
                                partial.size,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (failed.isNotEmpty()) {
                        Text(
                            pluralStringResource(R.plurals.batch_failed, failed.size, failed.size),
                            color = MaterialTheme.colorScheme.error,
                        )
                        FlowRow(
                            horizontalArrangement =
                                Arrangement.spacedBy(Spacing.small, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(Spacing.small),
                        ) {
                            reasons.forEach { (reason, songs) ->
                                LabelChip(
                                    "${stringResource(reason)} · $songs",
                                    Icons.Rounded.Warning,
                                )
                            }
                        }
                    }
                    ActionButtonGroup(
                        primary =
                            GroupAction(stringResource(R.string.batch_finish), Icons.Rounded.Done) {
                                onFinish()
                            },
                        secondary =
                            listOfNotNull(
                                GroupAction(
                                        stringResource(R.string.batch_undo_all),
                                        Icons.AutoMirrored.Rounded.Undo,
                                    ) {
                                        onUndoAll()
                                    }
                                    .takeIf { progress.backups.isNotEmpty() }
                            ),
                        modifier = Modifier.widthIn(max = 520.dp).padding(top = Spacing.small),
                    )
                }
            }
        },
        main = {
            if (partial.isNotEmpty()) {
                item(key = "partial-header", contentType = "header-text") {
                    SectionHeader(
                        stringResource(R.string.batch_partially_stored_section),
                        Modifier.readableWidth(),
                    )
                }
                itemsIndexed(
                    partial,
                    key = { _, result -> ItemKey.of("batch-partial", result.item.ref.uri) },
                    contentType = { _, _ -> "partial" },
                ) { index, result ->
                    PartialRow(
                        result,
                        index,
                        partial.size,
                        Modifier.readableWidth().padding(bottom = ListItemDefaults.SegmentedGap),
                    )
                }
            }
            if (failed.isNotEmpty()) {
                item(key = "failed-header", contentType = "header-text") {
                    SectionHeader(
                        stringResource(R.string.batch_failed_section),
                        Modifier.readableWidth(),
                    )
                }
                itemsIndexed(
                    failed,
                    key = { _, result -> ItemKey.of("batch-failed", result.item.ref.uri) },
                    contentType = { _, _ -> "failed" },
                ) { index, result ->
                    FailedRow(
                        result,
                        index,
                        failed.size,
                        Modifier.readableWidth().padding(bottom = ListItemDefaults.SegmentedGap),
                    )
                }
            }
        },
    )
}

@Composable
private fun PartialRow(
    result: BatchItemResult,
    index: Int,
    size: Int,
    modifier: Modifier = Modifier,
) {
    val saved = result.outcome as? com.bobbyesp.metadator.core.domain.save.SaveOutcome.Saved
    val coverLabel = stringResource(CoreUiR.string.cover)
    val labels = buildList {
        saved?.notStored?.sorted()?.forEach { add(fieldLabel(it)) }
        if (saved?.coverNotStored == true) add(coverLabel)
    }
    ListItem(
        modifier = modifier.clip(GroupShapes.itemShape(index, size)),
        colors =
            ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        supportingContent = {
            Text(
                stringResource(R.string.batch_not_stored_fields, labels.joinToString(", ")),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    ) {
        Text(result.item.displayName, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    }
}

@Composable
private fun FailedRow(
    result: BatchItemResult,
    index: Int,
    size: Int,
    modifier: Modifier = Modifier,
) {
    ListItem(
        modifier = modifier.clip(GroupShapes.itemShape(index, size)),
        colors =
            ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        supportingContent = {
            Text(stringResource(reason(result.outcome)), color = MaterialTheme.colorScheme.error)
        },
    ) {
        Text(result.item.displayName, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    }
}

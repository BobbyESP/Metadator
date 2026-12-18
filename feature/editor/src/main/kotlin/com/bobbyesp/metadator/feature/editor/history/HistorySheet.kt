/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.history

import android.text.format.DateUtils
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.surface.MetadatorBottomSheet
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.save.EditHistoryEntry
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.core.ui.component.ArtworkImage
import com.bobbyesp.metadator.core.ui.component.fieldLabel
import com.bobbyesp.metadator.feature.editor.HistoryState
import com.bobbyesp.metadator.feature.editor.R
import com.bobbyesp.metadator.feature.editor.components.StateMessage
import com.bobbyesp.metadator.tags.api.backup.BackupId
import java.time.ZoneId

/**
 * Bottom sheet listing a song's previous saves grouped by day, newest first, with expandable field
 * diffs and a confirmation dialog before restoring because restoring rewrites the file.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistorySheet(
    history: HistoryState?,
    hasUnsavedChanges: Boolean,
    onRestore: (BackupId) -> Unit,
    onDismiss: () -> Unit,
    sheetState: SheetState,
) {
    var confirming by rememberSaveable { mutableStateOf<Long?>(null) }
    MetadatorBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        HistoryList(history = history, onRestore = { confirming = it.id.value })
    }

    val entry = history?.entries?.firstOrNull { it.id.value == confirming }
    if (entry != null) {
        RestoreDialog(
            savedAtMillis = entry.savedAtMillis,
            hasUnsavedChanges = hasUnsavedChanges,
            onConfirm = {
                confirming = null
                onRestore(entry.id)
            },
            onDismiss = { confirming = null },
        )
    }
}

/** Creates a sheet state that skips the half-expanded detent so history entries have full room. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberHistorySheetState(): SheetState =
    rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

/** List item within a day's group, representing either a save row or its expanded diff panel. */
private data class Segment(val entry: EditHistoryEntry, val isChanges: Boolean)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HistoryList(history: HistoryState?, onRestore: (EditHistoryEntry) -> Unit) {
    val entries = history?.entries
    val restoring = history?.restoring
    var expanded by rememberSaveable { mutableStateOf<Long?>(null) }
    val days = remember(entries) { entries?.byDay(ZoneId.systemDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(min = 400.dp),
        contentPadding =
            PaddingValues(start = Spacing.screen, end = Spacing.screen, bottom = Spacing.huge),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        item(key = "header", contentType = "header") { Header() }
        when {
            history?.failed == true ->
                item(key = "state", contentType = "state") {
                    StateMessage(
                        Icons.Rounded.ErrorOutline,
                        stringResource(R.string.history_loading_failed),
                        itemMotion(),
                        isError = true,
                    )
                }

            days == null ->
                item(key = "loading", contentType = "loading") {
                    ContainedLoadingIndicator(
                        itemMotion()
                            .fillMaxWidth()
                            .padding(Spacing.huge)
                            .wrapContentWidth(Alignment.CenterHorizontally)
                    )
                }

            days.isEmpty() ->
                item(key = "state", contentType = "state") {
                    StateMessage(
                        Icons.Rounded.History,
                        stringResource(R.string.history_empty),
                        itemMotion(),
                    )
                }

            else ->
                days.forEach { (day, dayEntries) ->
                    item(key = ItemKey.of("day", day.toString()), contentType = "day") {
                        SectionHeader(dayLabel(day, dayEntries.first().savedAtMillis), itemMotion())
                    }
                    val segments = dayEntries.flatMap { entry ->
                        if (entry.id.value == expanded) {
                            listOf(Segment(entry, false), Segment(entry, true))
                        } else listOf(Segment(entry, false))
                    }
                    segments.forEachIndexed { index, (entry, isChanges) ->
                        val id = entry.id.value.toString()
                        if (isChanges) {
                            item(key = ItemKey.of("changes", id), contentType = "changes") {
                                Changes(
                                    entry = entry,
                                    restoring = restoring == entry.id,
                                    enabled = restoring == null,
                                    shape = GroupShapes.itemShape(index, segments.size),
                                    onRestore = { onRestore(entry) },
                                    modifier = itemMotion(),
                                )
                            }
                        } else {
                            item(key = ItemKey.of("version", id), contentType = "version") {
                                val isExpanded = entry.id.value == expanded
                                Version(
                                    entry = entry,
                                    expanded = isExpanded,
                                    enabled = restoring == null,
                                    shapes = GroupShapes.listItemShapes(index, segments.size),
                                    onClick = {
                                        expanded = if (isExpanded) null else entry.id.value
                                    },
                                    modifier = itemMotion(),
                                )
                            }
                        }
                    }
                }
        }
    }
}

/** Applies the theme's expressive item enter, placement, and exit animations. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LazyItemScope.itemMotion(): Modifier {
    val motion = MaterialTheme.motionScheme
    return Modifier.animateItem(
        fadeInSpec = motion.defaultEffectsSpec(),
        placementSpec = motion.defaultSpatialSpec(),
        fadeOutSpec = motion.fastEffectsSpec(),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Header() {
    Column(
        modifier = Modifier.padding(bottom = Spacing.small),
        verticalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        Text(
            stringResource(R.string.history_title),
            style = MaterialTheme.typography.headlineSmallEmphasized,
        )
        Text(
            stringResource(R.string.history_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Collapsible row summarizing a single backup with its prior artwork, timestamp, and changed
 * fields.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Version(
    entry: EditHistoryEntry,
    expanded: Boolean,
    enabled: Boolean,
    shapes: ListItemShapes,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val time =
        remember(context, entry.savedAtMillis) {
            DateUtils.formatDateTime(context, entry.savedAtMillis, DateUtils.FORMAT_SHOW_TIME)
        }
    val state =
        stringResource(if (expanded) R.string.history_expanded else R.string.history_collapsed)
    val rotation by
        animateFloatAsState(
            targetValue = if (expanded) 180f else 0f,
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            label = "VersionChevron",
        )
    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        modifier = modifier.semantics { stateDescription = state },
        enabled = enabled,
        verticalAlignment = Alignment.CenterVertically,
        colors =
            ListItemDefaults.segmentedColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            ),
        leadingContent = {
            ArtworkImage(
                model = entry.cover?.data,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
            )
        },
        overlineContent = { Text(time) },
        trailingContent = {
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = null,
                modifier = Modifier.graphicsLayer { rotationZ = rotation },
            )
        },
    ) {
        Text(
            entry.summary(),
            style = MaterialTheme.typography.bodyLargeEmphasized,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Formats a compact summary of modified fields, truncating extras into an overflow count. */
@Composable
private fun EditHistoryEntry.summary(): String {
    val labels =
        fields.map { fieldLabel(it.key) } +
            listOfNotNull(coverChange?.let { stringResource(R.string.history_cover) })
    return when {
        labels.isEmpty() -> stringResource(R.string.history_no_changes)
        labels.size <= SUMMARY_LABELS + 1 -> labels.joinToString(", ")
        else ->
            stringResource(
                R.string.history_more,
                labels.take(SUMMARY_LABELS).joinToString(", "),
                labels.size - SUMMARY_LABELS,
            )
    }
}

private const val SUMMARY_LABELS = 2

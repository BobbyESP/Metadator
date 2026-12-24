/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.ShapedIcon
import com.bobbyesp.metadator.core.designsystem.component.input.ActionButtonGroup
import com.bobbyesp.metadator.core.designsystem.component.input.GroupAction
import com.bobbyesp.metadator.core.designsystem.component.input.LabelChip
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.batch.BatchItemResult
import com.bobbyesp.metadator.core.domain.batch.BatchProgress
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.fieldLabel
import com.bobbyesp.metadator.feature.batch.BatchColumns
import com.bobbyesp.metadator.feature.batch.BatchLayout
import com.bobbyesp.metadator.feature.batch.R
import com.bobbyesp.metadator.feature.batch.reason

/** Displays batch completion counts, grouped failure reasons, and any failed files. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ResultContent(
    progress: BatchProgress,
    layout: BatchLayout,
    onFinish: () -> Unit,
    onUndoAll: () -> Unit,
    undoing: Boolean = false,
) {
    val failed = progress.failed
    val partial = progress.partiallyStored
    val undoable = progress.backups.size
    val dropped = progress.droppedBackups.size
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
                    if (dropped > 0) {
                        Text(
                            pluralStringResource(R.plurals.batch_undo_dropped, dropped, dropped),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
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
                    if (undoing) {
                        LoadingIndicator(Modifier.padding(top = Spacing.small))
                    } else {
                        ActionButtonGroup(
                            primary =
                                GroupAction(
                                    stringResource(R.string.batch_finish),
                                    Icons.Rounded.Done,
                                ) {
                                    onFinish()
                                },
                            secondary =
                                listOfNotNull(
                                    GroupAction(
                                            if (dropped == 0) {
                                                stringResource(R.string.batch_undo_all)
                                            } else {
                                                pluralStringResource(
                                                    R.plurals.batch_undo_some,
                                                    undoable,
                                                    undoable,
                                                )
                                            },
                                            Icons.AutoMirrored.Rounded.Undo,
                                        ) {
                                            onUndoAll()
                                        }
                                        .takeIf { undoable > 0 }
                                ),
                            modifier = Modifier.widthIn(max = 520.dp).padding(top = Spacing.small),
                        )
                    }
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

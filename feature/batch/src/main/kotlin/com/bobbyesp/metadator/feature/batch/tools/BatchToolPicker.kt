/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.tools

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.input.CheckItem
import com.bobbyesp.metadator.core.designsystem.component.input.GroupedItemDefaults
import com.bobbyesp.metadator.core.designsystem.component.input.RadioItem
import com.bobbyesp.metadator.core.designsystem.component.input.SelectorItem
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.batch.NumberingOrder
import com.bobbyesp.metadator.core.domain.batch.preview
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.fieldLabel
import com.bobbyesp.metadator.feature.batch.R
import com.bobbyesp.metadator.feature.batch.review.ChangeLines
import com.bobbyesp.metadator.feature.batch.state.BatchState
import com.bobbyesp.metadator.feature.batch.state.BatchTools

/** Selector row summarizing the target fields for a transform and opening the field picker. */
@Composable
internal fun FieldsSelector(
    keys: Set<String>,
    onOpen: (ToolPage) -> Unit,
    shapes: androidx.compose.material3.ListItemShapes,
) {
    val chosen = ToolKeys.filter { it in keys }
    val value =
        when {
            chosen.isEmpty() -> stringResource(R.string.batch_fields_none)
            chosen.size == ToolKeys.size -> stringResource(R.string.batch_fields_all)
            else -> {
                val named = chosen.take(2).map { fieldLabel(it) }.joinToString()
                if (chosen.size > 2) "$named +${chosen.size - 2}" else named
            }
        }
    SelectorItem(
        label = stringResource(R.string.batch_tool_fields),
        value = value,
        icon = Icons.Rounded.Sell,
        onClick = { onOpen(ToolPage.Fields) },
        shapes = shapes,
        colors = GroupedItemDefaults.sheetColors(),
    )
}

/** Side-by-side source and destination field pickers with a swap button between them. */
@Composable
internal fun FromTo(
    from: String,
    to: String,
    onFrom: () -> Unit,
    onTo: () -> Unit,
    onSwap: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        FieldCell(
            label = stringResource(R.string.batch_copy_from),
            value = fieldLabel(from),
            onClick = onFrom,
            shape = GroupShapes.cellShape(first = true, last = true, end = false),
            modifier = Modifier.weight(1f),
        )
        FilledTonalIconButton(onClick = onSwap, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.SwapHoriz, stringResource(R.string.batch_copy_swap))
        }
        FieldCell(
            label = stringResource(R.string.batch_copy_to),
            value = fieldLabel(to),
            onClick = onTo,
            shape = GroupShapes.cellShape(first = true, last = true, start = false),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun FieldCell(
    label: String,
    value: String,
    onClick: () -> Unit,
    shape: androidx.compose.ui.graphics.Shape,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier =
            modifier.semantics {
                role = Role.DropdownList
                stateDescription = value
            },
    ) {
        Column(Modifier.padding(horizontal = Spacing.large, vertical = Spacing.medium)) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    value,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Rounded.UnfoldMore, contentDescription = null)
            }
        }
    }
}

/**
 * Secondary picker page inside the tool sheet for selecting ordering, copy endpoints, or target
 * fields.
 */
@Composable
internal fun ToolPicker(
    page: ToolPage,
    tool: BatchTool,
    tools: BatchTools,
    set: (BatchTools) -> Unit,
    onBack: () -> Unit,
) {
    val title =
        when (page) {
            ToolPage.Order -> R.string.batch_numbering_order
            ToolPage.CopyFrom -> R.string.batch_copy_from
            ToolPage.CopyTo -> R.string.batch_copy_to
            else -> R.string.batch_tool_fields
        }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(CoreUiR.string.back))
        }
        Text(
            stringResource(title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(start = Spacing.small),
        )
    }
    when (page) {
        ToolPage.Order -> {
            val numbering = tools.numbering ?: return
            Group {
                NumberingOrder.entries.forEachIndexed { index, order ->
                    RadioItem(
                        title = stringResource(order.label),
                        supportingText = stringResource(order.description),
                        selected = numbering.order == order,
                        onClick = {
                            set(tools.copy(numbering = numbering.copy(order = order)))
                            onBack()
                        },
                        shapes = GroupShapes.listItemShapes(index, NumberingOrder.entries.size),
                        colors = GroupedItemDefaults.sheetColors(),
                    )
                }
            }
        }

        ToolPage.CopyFrom,
        ToolPage.CopyTo -> {
            val copy = tools.copyField ?: return
            val choosingFrom = page == ToolPage.CopyFrom
            val options = if (choosingFrom) ToolKeys else ToolKeys.filter { it != copy.from }
            Group {
                options.forEachIndexed { index, key ->
                    RadioItem(
                        title = fieldLabel(key),
                        supportingText = null,
                        selected = key == if (choosingFrom) copy.from else copy.to,
                        onClick = {
                            val next =
                                if (!choosingFrom) copy.copy(to = key)
                                // Swap source and destination when the user picks the current
                                // destination as the source.
                                else if (key == copy.to) copy.copy(from = key, to = copy.from)
                                else copy.copy(from = key)
                            set(tools.copy(copyField = next))
                            onBack()
                        },
                        shapes = GroupShapes.listItemShapes(index, options.size),
                        colors = GroupedItemDefaults.sheetColors(),
                    )
                }
            }
        }

        else -> {
            val keys = tools.keysOf(tool) ?: return
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.small)) {
                TextButton(onClick = { set(tools.withKeys(tool, ToolKeys.toSet())) }) {
                    Text(stringResource(R.string.batch_select_all))
                }
                TextButton(onClick = { set(tools.withKeys(tool, emptySet())) }) {
                    Text(stringResource(R.string.batch_select_none))
                }
            }
            Group {
                ToolKeys.forEachIndexed { index, key ->
                    CheckItem(
                        title = fieldLabel(key),
                        supportingText = null,
                        checked = key in keys,
                        onCheckedChange = { on ->
                            set(tools.withKeys(tool, if (on) keys + key else keys - key))
                        },
                        shapes = GroupShapes.listItemShapes(index, ToolKeys.size),
                        colors = GroupedItemDefaults.sheetColors(),
                    )
                }
            }
            Button(
                onClick = onBack,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.large),
            ) {
                Text(stringResource(R.string.batch_tool_done))
            }
        }
    }
}

private val NumberingOrder.description: Int
    get() =
        when (this) {
            NumberingOrder.Current -> R.string.batch_order_current_description
            NumberingOrder.FileName -> R.string.batch_order_file_name_description
            NumberingOrder.TrackNumber -> R.string.batch_order_track_description
            NumberingOrder.Title -> R.string.batch_order_title_description
        }

private fun BatchTools.keysOf(tool: BatchTool): Set<String>? =
    when (tool) {
        BatchTool.FindReplace -> findReplace?.keys
        BatchTool.ChangeCase -> changeCase?.keys
        BatchTool.CleanUp -> cleanUp?.keys
        else -> null
    }

private fun BatchTools.withKeys(tool: BatchTool, keys: Set<String>): BatchTools =
    when (tool) {
        BatchTool.FindReplace -> copy(findReplace = findReplace?.copy(keys = keys))
        BatchTool.ChangeCase -> copy(changeCase = changeCase?.copy(keys = keys))
        BatchTool.CleanUp -> copy(cleanUp = cleanUp?.copy(keys = keys))
        else -> this
    }

/** Previews how all active edits and tools affect the first few songs. */
@Composable
internal fun ToolPreview(state: BatchState) {
    SectionHeader(stringResource(R.string.batch_preview))
    val edit = state.edit
    val shown = state.targets.take(PreviewSongs)
    val motion = MaterialTheme.motionScheme
    Group {
        shown.forEachIndexed { index, file ->
            val changes =
                remember(edit, file, index, state.targets.size) {
                    edit.preview(file.item, index, state.targets.size, file.tags)
                }
            Surface(
                shape = GroupShapes.itemShape(index, shown.size),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(
                    Modifier.fillMaxWidth()
                        .animateContentSize(motion.defaultSpatialSpec())
                        .padding(horizontal = Spacing.large, vertical = Spacing.medium)
                ) {
                    Text(
                        file.item.displayName,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                    ChangeLines(changes, state.separator)
                }
            }
        }
    }
}

private const val PreviewSongs = 3

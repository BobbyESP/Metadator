/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.bobbyesp.metadator.core.designsystem.component.input.GroupedItemDefaults
import com.bobbyesp.metadator.core.designsystem.component.input.SelectorItem
import com.bobbyesp.metadator.core.designsystem.component.input.SwitchItem
import com.bobbyesp.metadator.core.designsystem.component.input.TonalFieldDefaults
import com.bobbyesp.metadator.core.designsystem.component.input.TonalTextField
import com.bobbyesp.metadator.core.designsystem.component.surface.PopupMenu
import com.bobbyesp.metadator.core.designsystem.component.surface.PopupMenuGroup
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.batch.FieldTransform
import com.bobbyesp.metadator.core.domain.batch.FileNamePattern
import com.bobbyesp.metadator.core.domain.batch.TrackNumbering
import com.bobbyesp.metadator.core.domain.editor.Position
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.batch.R
import com.bobbyesp.metadator.feature.batch.state.BatchTools

/**
 * Toggle and collapsible settings for a field transform, preserving the last configuration while
 * turned off so re-enabling restores it.
 */
@Composable
internal fun <T : FieldTransform> TransformTool(
    current: T?,
    default: () -> T,
    onChange: (T?) -> Unit,
    settings: @Composable ColumnScope.(draft: T, update: (T) -> Unit) -> Unit,
) {
    val draft = rememberKept(current, default)
    SwitchItem(
        title = stringResource(R.string.batch_tool_use),
        supportingText = null,
        icon = Icons.Rounded.Tune,
        checked = current != null,
        onCheckedChange = { onChange(if (it) draft else null) },
        colors = GroupedItemDefaults.sheetColors(),
    )
    Revealed(current != null) { settings(draft) { onChange(it) } }
}

@Composable
internal fun NumberingTool(
    tools: BatchTools,
    count: Int,
    set: (BatchTools) -> Unit,
    onOpen: (ToolPage) -> Unit,
) {
    val numbering = rememberKept(tools.numbering) { TrackNumbering() }
    SwitchItem(
        title = stringResource(R.string.batch_numbering),
        supportingText = stringResource(R.string.batch_numbering_order_note),
        icon = Icons.Rounded.FormatListNumbered,
        checked = tools.numbering != null,
        onCheckedChange = { set(tools.copy(numbering = if (it) numbering else null)) },
        colors = GroupedItemDefaults.sheetColors(),
    )
    Revealed(tools.numbering != null) {
        Group {
            NumberField(
                value = numbering.startAt,
                label = stringResource(R.string.batch_numbering_start),
                shape = GroupShapes.itemShape(0, 3),
                onChange = { set(tools.copy(numbering = numbering.copy(startAt = it))) },
            )
            SwitchItem(
                title = stringResource(R.string.batch_numbering_total, count),
                supportingText = null,
                icon = Icons.Rounded.Numbers,
                checked = numbering.writeTotal,
                onCheckedChange = {
                    set(tools.copy(numbering = numbering.copy(writeTotal = it)))
                },
                shapes = GroupShapes.listItemShapes(1, 3),
                colors = GroupedItemDefaults.sheetColors(),
            )
            SelectorItem(
                label = stringResource(R.string.batch_numbering_order),
                value = stringResource(numbering.order.label),
                icon = Icons.AutoMirrored.Rounded.Sort,
                onClick = { onOpen(ToolPage.Order) },
                shapes = GroupShapes.listItemShapes(2, 3),
                colors = GroupedItemDefaults.sheetColors(),
            )
        }
    }
    val disc = rememberKept(tools.disc) { Position("1") }
    SwitchItem(
        title = stringResource(R.string.batch_disc),
        supportingText = stringResource(R.string.batch_disc_description),
        icon = Icons.Rounded.Album,
        checked = tools.disc != null,
        onCheckedChange = { set(tools.copy(disc = if (it) disc else null)) },
        colors = GroupedItemDefaults.sheetColors(),
        modifier = Modifier.padding(top = Spacing.medium),
    )
    Revealed(tools.disc != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            TonalTextField(
                value = disc.number,
                onValueChange = {
                    set(tools.copy(disc = disc.copy(number = it.filter(Char::isDigit))))
                },
                label = stringResource(R.string.batch_disc_number),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = TonalFieldDefaults.sheetColors(),
                shape = GroupShapes.cellShape(first = true, last = true, end = false),
                modifier = Modifier.weight(1f),
            )
            TonalTextField(
                value = disc.total,
                onValueChange = {
                    set(tools.copy(disc = disc.copy(total = it.filter(Char::isDigit))))
                },
                label = stringResource(CoreUiR.string.field_of),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = TonalFieldDefaults.sheetColors(),
                shape = GroupShapes.cellShape(first = true, last = true, start = false),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun NumberField(
    value: Int,
    label: String,
    shape: androidx.compose.ui.graphics.Shape,
    onChange: (Int) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(value.toString()) }
    TonalTextField(
        value = text,
        onValueChange = { typed ->
            text = typed.filter(Char::isDigit).take(3)
            text.toIntOrNull()?.let(onChange)
        },
        label = label,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        colors = TonalFieldDefaults.sheetColors(),
        shape = shape,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun PatternTool(tools: BatchTools, set: (BatchTools) -> Unit) {
    SwitchItem(
        title = stringResource(R.string.batch_tool_use),
        supportingText = null,
        icon = Icons.Rounded.Tune,
        checked = tools.usePattern,
        onCheckedChange = { set(tools.copy(usePattern = it)) },
        colors = GroupedItemDefaults.sheetColors(),
    )
    Revealed(tools.usePattern) {
        val valid = remember(tools.pattern) { FileNamePattern(tools.pattern).isValid }
        TonalTextField(
            value = tools.pattern,
            onValueChange = { set(tools.copy(pattern = it)) },
            label = stringResource(R.string.batch_pattern_field),
            isError = !valid,
            supportingText =
                stringResource(
                    if (valid) R.string.batch_pattern_description
                    else R.string.batch_pattern_invalid
                ),
            trailingIcon = {
                PatternExamples(onPick = { set(tools.copy(pattern = it)) })
            },
            colors = TonalFieldDefaults.sheetColors(),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Trailing menu offering preset filename patterns. */
@Composable
private fun PatternExamples(onPick: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, shapes = IconButtonDefaults.shapes()) {
            Icon(
                Icons.AutoMirrored.Rounded.ListAlt,
                stringResource(R.string.batch_pattern_examples),
            )
        }
        PopupMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            PopupMenuGroup {
                val examples = FileNamePattern.Suggestions
                examples.forEachIndexed { index, example ->
                    DropdownMenuItem(
                        onClick = {
                            expanded = false
                            onPick(example)
                        },
                        text = { Text(example) },
                        shape = MenuDefaults.itemShape(index, examples.size).shape,
                    )
                }
            }
        }
    }
}

@Composable
internal fun FindReplaceSettings(
    draft: FieldTransform.FindReplace,
    update: (FieldTransform.FindReplace) -> Unit,
    onOpen: (ToolPage) -> Unit,
) {
    val broken = draft.regex && draft.find.isNotEmpty() && !draft.isValid && draft.keys.isNotEmpty()
    Group {
        FieldsSelector(draft.keys, onOpen, GroupShapes.listItemShapes(0, 3))
        TonalTextField(
            value = draft.find,
            onValueChange = { update(draft.copy(find = it)) },
            label = stringResource(R.string.batch_find),
            isError = broken,
            supportingText = if (broken) stringResource(R.string.batch_regex_invalid) else null,
            colors = TonalFieldDefaults.sheetColors(),
            shape = GroupShapes.itemShape(1, 3),
            modifier = Modifier.fillMaxWidth(),
        )
        TonalTextField(
            value = draft.replace,
            onValueChange = { update(draft.copy(replace = it)) },
            label = stringResource(R.string.batch_replace),
            supportingText =
                if (draft.regex) stringResource(R.string.batch_replace_groups) else null,
            colors = TonalFieldDefaults.sheetColors(),
            shape = GroupShapes.itemShape(2, 3),
            modifier = Modifier.fillMaxWidth(),
        )
    }
    Group {
        SwitchItem(
            title = stringResource(R.string.batch_match_case),
            supportingText = null,
            icon = Icons.Rounded.TextFields,
            checked = draft.matchCase,
            onCheckedChange = { update(draft.copy(matchCase = it)) },
            shapes = GroupShapes.listItemShapes(0, 2),
            colors = GroupedItemDefaults.sheetColors(),
        )
        SwitchItem(
            title = stringResource(R.string.batch_regex),
            supportingText = null,
            icon = Icons.Rounded.Code,
            checked = draft.regex,
            onCheckedChange = { update(draft.copy(regex = it)) },
            shapes = GroupShapes.listItemShapes(1, 2),
            colors = GroupedItemDefaults.sheetColors(),
        )
    }
}

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.edit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import com.bobbyesp.metadator.core.designsystem.blur.blurBehindDialogProperties
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.input.NavigationItem
import com.bobbyesp.metadator.core.designsystem.component.input.TonalFieldDefaults
import com.bobbyesp.metadator.core.designsystem.component.input.TonalTextField
import com.bobbyesp.metadator.core.designsystem.component.input.clearFocusOnTapOutside
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.component.surface.PopupMenu
import com.bobbyesp.metadator.core.designsystem.component.surface.PopupMenuGroup
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.component.TagChipsField
import com.bobbyesp.metadator.core.ui.component.TagTextField
import com.bobbyesp.metadator.core.ui.component.fieldLabel
import com.bobbyesp.metadator.feature.batch.R
import com.bobbyesp.metadator.feature.batch.lyrics.songs
import com.bobbyesp.metadator.feature.batch.state.BatchIntent
import com.bobbyesp.metadator.feature.batch.state.BatchState
import com.bobbyesp.metadator.feature.batch.state.CommonValue
import com.bobbyesp.metadator.feature.batch.tools.label
import com.bobbyesp.metadator.tags.api.model.FieldKind
import com.bobbyesp.metadator.tags.api.model.TagField

/** Emits the grouped tag fields matching the single-track editor, followed by custom keys. */
internal fun LazyListScope.fieldGroups(
    state: BatchState,
    onIntent: (BatchIntent) -> Unit,
    onAddTag: () -> Unit,
) {
    val rowModifier = Modifier.readableWidth().padding(bottom = ListItemDefaults.SegmentedGap)
    FieldGroups.forEachIndexed { groupIndex, group ->
        item(key = "group-${group.title}", contentType = "header-text") {
            SectionHeader(stringResource(group.title), Modifier.readableWidth())
        }
        if (groupIndex == 0) {
            item(key = "fields-note", contentType = "note") {
                GroupNote(
                    stringResource(R.string.batch_fields_description),
                    Modifier.readableWidth(),
                )
            }
        }
        itemsIndexed(
            group.fields,
            key = { _, field -> "field-${field.key}" },
            contentType = { _, field -> if (field.multiValue) "field-chips" else "field-text" },
        ) { index, field ->
            BatchFieldRow(
                key = field.key,
                multiValue = field.multiValue,
                singleLine = field.kind != FieldKind.LongText,
                edited = state.edits[field.key],
                common = state.common[field.key],
                separator = state.separator,
                shape = GroupShapes.itemShape(index, group.fields.size),
                onIntent = onIntent,
                modifier = rowModifier,
            )
        }
    }

    item(key = "group-custom", contentType = "header-text") {
        SectionHeader(stringResource(R.string.batch_group_custom), Modifier.readableWidth())
    }
    val size = state.customKeys.size + 1
    itemsIndexed(
        state.customKeys,
        key = { _, key -> "custom-$key" },
        contentType = { _, _ -> "field-chips" },
    ) { index, key ->
        BatchFieldRow(
            key = key,
            multiValue = true,
            singleLine = true,
            edited = state.edits[key],
            common = state.common[key],
            separator = state.separator,
            shape = GroupShapes.itemShape(index, size),
            onIntent = onIntent,
            modifier = rowModifier,
        )
    }
    item(key = "custom-add", contentType = "navigation") {
        NavigationItem(
            title = stringResource(R.string.batch_add_tag),
            supportingText = stringResource(R.string.batch_add_tag_description),
            icon = Icons.Rounded.Add,
            onClick = onAddTag,
            shapes = GroupShapes.listItemShapes(size - 1, size),
            showChevron = false,
            modifier = Modifier.readableWidth(),
        )
    }
}

/**
 * Renders one tag field across the selection, showing either the shared value or a count of
 * differing values until edited, with a menu to pick common values or clear the field.
 */
@Composable
private fun BatchFieldRow(
    key: String,
    multiValue: Boolean,
    singleLine: Boolean,
    edited: List<String>?,
    common: CommonValue?,
    separator: String,
    shape: RoundedCornerShape,
    onIntent: (BatchIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = fieldLabel(key)
    val values = edited ?: (common as? CommonValue.Same)?.values.orEmpty()
    val cleared = edited != null && edited.isEmpty()
    val placeholder =
        when {
            cleared -> stringResource(R.string.batch_will_remove)
            edited == null && common is CommonValue.Mixed ->
                pluralStringResource(R.plurals.batch_mixed_values, common.distinct, common.distinct)
            else -> null
        }
    val menu: (@Composable () -> Unit)? =
        if (common == null || common == CommonValue.Empty) null
        else {
            {
                ValuesMenu(
                    label = label,
                    common = common,
                    separator = separator,
                    onPick = { onIntent(BatchIntent.SetField(key, it)) },
                    onClear = { onIntent(BatchIntent.SetField(key, emptyList())) },
                )
            }
        }
    val revertDescription = stringResource(R.string.batch_reset_field, label)
    if (multiValue) {
        TagChipsField(
            label = label,
            values = values,
            onValuesChange = { onIntent(BatchIntent.SetField(key, it)) },
            changed = edited != null,
            onRevert = { onIntent(BatchIntent.ResetField(key)) },
            separator = separator,
            modifier = modifier,
            shape = shape,
            placeholder = placeholder,
            revertDescription = revertDescription,
            trailingIcon = menu,
        )
    } else {
        // Text fields only show placeholders when focused, so include the status in the resting
        // label.
        TagTextField(
            label = if (placeholder != null && values.isEmpty()) "$label · $placeholder" else label,
            value = values.joinToString(separator),
            onValueChange = { text ->
                onIntent(
                    when {
                        text.isNotEmpty() -> BatchIntent.SetField(key, listOf(text))
                        // Clearing a shared value removes it from all songs, whereas clearing a
                        // mixed field restores per-song values.
                        common is CommonValue.Same -> BatchIntent.SetField(key, emptyList())
                        else -> BatchIntent.ResetField(key)
                    }
                )
            },
            changed = edited != null,
            onRevert = { onIntent(BatchIntent.ResetField(key)) },
            modifier = modifier,
            singleLine = singleLine,
            minLines = if (singleLine) 1 else 2,
            placeholder = placeholder,
            capitalization =
                if (key == TagField.Comment.key) KeyboardCapitalization.Sentences
                else KeyboardCapitalization.Words,
            shape = shape,
            revertDescription = revertDescription,
            trailingIcon = menu,
        )
    }
}

@Composable
private fun ValuesMenu(
    label: String,
    common: CommonValue,
    separator: String,
    onPick: (List<String>) -> Unit,
    onClear: () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.UnfoldMore, stringResource(R.string.batch_values_menu, label))
        }
        PopupMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            val mixed = common as? CommonValue.Mixed
            val groups = if (mixed != null) 2 else 1
            if (mixed != null) {
                PopupMenuGroup(index = 0, count = groups) {
                    val hidden = mixed.distinct - mixed.top.size
                    val rows = mixed.top.size + (if (hidden > 0) 1 else 0)
                    mixed.top.forEachIndexed { index, value ->
                        DropdownMenuItem(
                            onClick = {
                                expanded = false
                                onPick(value.values)
                            },
                            text = {
                                Column {
                                    Text(
                                        value.values.joinToString(separator),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        pluralStringResource(
                                            R.plurals.batch_value_songs,
                                            value.songs,
                                            value.songs,
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                            shape = MenuDefaults.itemShape(index, rows).shape,
                        )
                    }
                    if (hidden > 0) {
                        DropdownMenuItem(
                            onClick = {},
                            enabled = false,
                            text = {
                                Text(
                                    pluralStringResource(R.plurals.batch_value_more, hidden, hidden)
                                )
                            },
                            shape = MenuDefaults.itemShape(rows - 1, rows).shape,
                        )
                    }
                }
            }
            PopupMenuGroup(index = groups - 1, count = groups) {
                DropdownMenuItem(
                    onClick = {
                        expanded = false
                        onClear()
                    },
                    text = { Text(stringResource(R.string.batch_clear_for_all)) },
                    leadingIcon = { Icon(Icons.Rounded.DeleteSweep, contentDescription = null) },
                    shape = MenuDefaults.itemShape(0, 1).shape,
                )
            }
        }
    }
}

/**
 * Prompts the user for a custom tag key not listed among standard fields, such as MOOD or
 * RELEASETYPE.
 */
@Composable
internal fun AddTagDialog(onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.clearFocusOnTapOutside(),
        properties = blurBehindDialogProperties(),
        title = { Text(stringResource(R.string.batch_add_tag)) },
        text = {
            TonalTextField(
                value = name,
                onValueChange = { name = it },
                label = stringResource(R.string.batch_add_tag_field),
                supportingText = stringResource(R.string.batch_add_tag_hint),
                colors = TonalFieldDefaults.dialogColors(),
                keyboardOptions =
                    androidx.compose.foundation.text.KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters
                    ),
                modifier = Modifier.padding(top = Spacing.small),
            )
        },
        confirmButton = {
            TextButton(onClick = { onAdd(name) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.batch_add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.batch_dismiss)) }
        },
    )
}

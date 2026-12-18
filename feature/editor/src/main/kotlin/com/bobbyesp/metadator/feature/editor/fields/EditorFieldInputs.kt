/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.fields

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import com.bobbyesp.metadator.core.designsystem.blur.blurBehindDialogProperties
import com.bobbyesp.metadator.core.designsystem.component.input.TonalFieldDefaults
import com.bobbyesp.metadator.core.designsystem.component.input.TonalTextField
import com.bobbyesp.metadator.core.designsystem.component.input.clearFocusOnTapOutside
import com.bobbyesp.metadator.core.designsystem.component.surface.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.editor.TagDraft
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.TagChipsField
import com.bobbyesp.metadator.core.ui.component.TagTextField
import com.bobbyesp.metadator.core.ui.component.fieldLabel
import com.bobbyesp.metadator.feature.editor.EditorIntent
import com.bobbyesp.metadator.feature.editor.EditorStatus
import com.bobbyesp.metadator.feature.editor.FieldsContent
import com.bobbyesp.metadator.feature.editor.R
import com.bobbyesp.metadator.tags.api.model.FieldKind
import com.bobbyesp.metadator.tags.api.model.TagField

internal val GroupGap = Modifier.padding(bottom = ListItemDefaults.SegmentedGap)

internal fun LazyListScope.fieldGroup(
    fields: List<TagField>,
    draft: TagDraft,
    separator: String,
    onIntent: (EditorIntent) -> Unit,
) {
    fields.forEachIndexed { index, field ->
        item(
            key = field.key,
            contentType = if (field.multiValue) FieldsContent.Chips else FieldsContent.Text,
        ) {
            FieldInput(
                field = field,
                values = draft.tags[field.key],
                changed = draft.isChanged(field.key),
                separator = separator,
                shape = GroupShapes.itemShape(index, fields.size),
                onIntent = onIntent,
            )
        }
    }
}

@Composable
private fun FieldInput(
    field: TagField,
    values: List<String>,
    changed: Boolean,
    separator: String,
    shape: RoundedCornerShape,
    onIntent: (EditorIntent) -> Unit,
) {
    val label = fieldLabel(field.key)
    val revert = { onIntent(EditorIntent.Revert(listOf(field.key))) }
    if (field.multiValue) {
        TagChipsField(
            label = label,
            values = values,
            onValuesChange = { onIntent(EditorIntent.SetField(field.key, it)) },
            changed = changed,
            onRevert = revert,
            separator = separator,
            modifier = GroupGap,
            shape = shape,
        )
    } else {
        TagTextField(
            label = label,
            value = values.firstOrNull().orEmpty(),
            onValueChange = { onIntent(EditorIntent.SetField(field.key, listOf(it))) },
            changed = changed,
            onRevert = revert,
            singleLine = field.kind != FieldKind.LongText,
            maxLines = if (field.kind == FieldKind.LongText) 6 else 1,
            placeholder =
                if (field.kind == FieldKind.Date) stringResource(CoreUiR.string.field_date_hint)
                else null,
            keyboardType =
                if (field.kind == FieldKind.Number) KeyboardType.Number else KeyboardType.Text,
            capitalization =
                if (field == TagField.Isrc) KeyboardCapitalization.Characters
                else KeyboardCapitalization.Sentences,
            modifier = GroupGap,
            shape = shape,
        )
    }
}

@Composable
internal fun AddFieldDialog(onAdd: (key: String, value: String) -> Unit, onDismiss: () -> Unit) {
    var key by rememberSaveable { mutableStateOf("") }
    var value by rememberSaveable { mutableStateOf("") }
    val normalized = key.trim().uppercase().replace(' ', '_')
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.clearFocusOnTapOutside(),
        properties = blurBehindDialogProperties(),
        title = { Text(stringResource(R.string.add_field)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.small)) {
                TonalTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = stringResource(R.string.add_field_name),
                    placeholder = stringResource(R.string.add_field_name_hint),
                    keyboardOptions =
                        KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Next,
                        ),
                    colors = TonalFieldDefaults.dialogColors(),
                )
                TonalTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = stringResource(R.string.add_field_value),
                    colors = TonalFieldDefaults.dialogColors(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(normalized, value.trim()) },
                enabled = normalized.isNotEmpty() && value.isNotBlank(),
            ) {
                Text(stringResource(R.string.add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
internal fun EditorProblem(
    status: EditorStatus,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier.fillMaxSize().padding(Spacing.extraLarge),
        contentAlignment = Alignment.Center,
    ) {
        when (status) {
            EditorStatus.NotFound ->
                PlaceholderCard(
                    title = stringResource(R.string.file_gone_title),
                    description = stringResource(R.string.file_gone_description),
                    icon = Icons.Rounded.SearchOff,
                    isError = true,
                    actionText = stringResource(R.string.retry),
                    onAction = onRetry,
                    secondaryActionText = stringResource(R.string.go_back),
                    onSecondaryAction = onClose,
                )

            EditorStatus.AccessDenied ->
                PlaceholderCard(
                    title = stringResource(R.string.access_denied_title),
                    description = stringResource(R.string.access_denied_description),
                    icon = Icons.Rounded.Error,
                    isError = true,
                    actionText = stringResource(R.string.go_back),
                    onAction = onClose,
                )

            EditorStatus.Unsupported ->
                PlaceholderCard(
                    title = stringResource(R.string.unsupported_title),
                    description = stringResource(R.string.unsupported_description),
                    icon = Icons.Rounded.Error,
                    isError = true,
                    actionText = stringResource(R.string.go_back),
                    onAction = onClose,
                )

            is EditorStatus.Failed ->
                PlaceholderCard(
                    title = stringResource(R.string.failed_title),
                    description = status.message,
                    icon = Icons.Rounded.Error,
                    isError = true,
                    actionText = stringResource(R.string.retry),
                    onAction = onRetry,
                    secondaryActionText = stringResource(R.string.go_back),
                    onSecondaryAction = onClose,
                )

            else -> Unit
        }
    }
}

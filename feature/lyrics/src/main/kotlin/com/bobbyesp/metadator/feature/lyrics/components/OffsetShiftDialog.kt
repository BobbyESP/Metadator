/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.bobbyesp.metadator.core.designsystem.blur.blurBehindDialogProperties
import com.bobbyesp.metadator.core.designsystem.component.ActionChip
import com.bobbyesp.metadator.core.designsystem.component.GroupedItemDefaults
import com.bobbyesp.metadator.core.designsystem.component.RadioItem
import com.bobbyesp.metadator.core.designsystem.component.TonalFieldDefaults
import com.bobbyesp.metadator.core.designsystem.component.TonalTextField
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.lyrics.R

@Composable
internal fun OffsetShiftDialog(
    activeLineIndex: Int,
    hasActiveLine: Boolean,
    onApply: (deltaMs: Long, fromLineIndex: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var input by rememberSaveable { mutableStateOf("") }
    var fromCurrentLine by rememberSaveable { mutableStateOf(false) }
    val parsedDelta = input.trim().toLongOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = blurBehindDialogProperties(),
        icon = { Icon(Icons.Rounded.Schedule, contentDescription = null) },
        title = { Text(stringResource(R.string.offset_shift_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.medium)) {
                Text(
                    stringResource(R.string.offset_shift_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TonalTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = stringResource(R.string.offset_shift_label),
                    placeholder = "250",
                    isError = input.isNotBlank() && parsedDelta == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = TonalFieldDefaults.dialogColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                    verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
                ) {
                    listOf(-500L, -100L, 100L, 500L).forEach { preset ->
                        val label = if (preset > 0) "+${preset}ms" else "${preset}ms"
                        ActionChip(
                            onClick = {
                                val next = (parsedDelta ?: 0L) + preset
                                input = next.toString()
                            },
                            label = label,
                            icon = Icons.Rounded.Schedule,
                        )
                    }
                }
                if (hasActiveLine && activeLineIndex > 0) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                    ) {
                        RadioItem(
                            title = stringResource(R.string.offset_scope_all),
                            supportingText = null,
                            selected = !fromCurrentLine,
                            onClick = { fromCurrentLine = false },
                            shapes = GroupShapes.listItemShapes(0, 2),
                            colors = GroupedItemDefaults.sheetColors(),
                        )
                        RadioItem(
                            title =
                                stringResource(
                                    R.string.offset_scope_from_line,
                                    activeLineIndex + 1,
                                ),
                            supportingText = null,
                            selected = fromCurrentLine,
                            onClick = { fromCurrentLine = true },
                            shapes = GroupShapes.listItemShapes(1, 2),
                            colors = GroupedItemDefaults.sheetColors(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val delta = parsedDelta ?: return@TextButton
                    onApply(delta, if (fromCurrentLine) activeLineIndex else 0)
                    onDismiss()
                },
                enabled = parsedDelta != null && parsedDelta != 0L,
            ) {
                Text(stringResource(R.string.action_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

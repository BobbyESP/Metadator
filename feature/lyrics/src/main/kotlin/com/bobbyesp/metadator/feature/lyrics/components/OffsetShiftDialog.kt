/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.bobbyesp.metadator.core.designsystem.blur.blurBehindDialogProperties
import com.bobbyesp.metadator.core.designsystem.component.input.GroupedItemDefaults
import com.bobbyesp.metadator.core.designsystem.component.input.RadioItem
import com.bobbyesp.metadator.core.designsystem.component.input.TonalFieldDefaults
import com.bobbyesp.metadator.core.designsystem.component.input.TonalTextField
import com.bobbyesp.metadator.core.designsystem.component.input.clearFocusOnTapOutside
import com.bobbyesp.metadator.core.designsystem.component.surface.ActionMenu
import com.bobbyesp.metadator.core.designsystem.component.surface.MenuAction
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.lyrics.R

private val OffsetPresets = listOf(-500L, -100L, 100L, 500L)

@Composable
internal fun OffsetShiftDialog(
    activeLineIndex: Int,
    hasActiveLine: Boolean,
    onApply: (deltaMs: Long, fromLineIndex: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var input by rememberSaveable { mutableStateOf("") }
    var fromCurrentLine by rememberSaveable { mutableStateOf(false) }
    var presetsOpen by remember { mutableStateOf(false) }
    val parsedDelta = input.trim().toLongOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.clearFocusOnTapOutside(),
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
                    trailingIcon = {
                        Box {
                            IconButton(
                                onClick = { presetsOpen = true },
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    Icons.Rounded.Tune,
                                    contentDescription = stringResource(R.string.offset_presets),
                                )
                            }
                            ActionMenu(
                                expanded = presetsOpen,
                                onDismissRequest = { presetsOpen = false },
                                actions =
                                    OffsetPresets.map { preset ->
                                        MenuAction(
                                            text = stringResource(R.string.ms_signed, preset),
                                            icon =
                                                if (preset > 0) Icons.Rounded.Add
                                                else Icons.Rounded.Remove,
                                            onClick = {
                                                input = ((parsedDelta ?: 0L) + preset).toString()
                                            },
                                        )
                                    },
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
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
                            colors = GroupedItemDefaults.colors(),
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
                            colors = GroupedItemDefaults.colors(),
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

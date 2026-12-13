/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import com.bobbyesp.metadator.core.designsystem.blur.blurBehindDialogProperties
import com.bobbyesp.metadator.core.designsystem.component.ActionChip
import com.bobbyesp.metadator.core.designsystem.component.TonalFieldDefaults
import com.bobbyesp.metadator.core.designsystem.component.TonalTextField
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.formatCentiseconds
import com.bobbyesp.metadator.feature.lyrics.components.parseTimestampInput
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry

@Composable
internal fun LineTimingDialog(
    lineIndex: Int,
    line: LyricLineEntry,
    currentPlaybackMs: Long,
    onSave: (startMs: Long?, endMs: Long?) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var startText by
        rememberSaveable(line.id) {
            mutableStateOf(line.startMs?.let(::formatCentiseconds).orEmpty())
        }
    var endText by
        rememberSaveable(line.id) {
            mutableStateOf(line.endMs?.let(::formatCentiseconds).orEmpty())
        }

    val parsedStart = if (startText.isBlank()) null else parseTimestampInput(startText)
    val parsedEnd = if (endText.isBlank()) null else parseTimestampInput(endText)
    val startInvalid = startText.isNotBlank() && parsedStart == null
    val endInvalid =
        (endText.isNotBlank() && parsedEnd == null) ||
            (parsedStart != null && parsedEnd != null && parsedEnd < parsedStart)

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = blurBehindDialogProperties(),
        icon = { Icon(Icons.Rounded.Schedule, contentDescription = null) },
        title = { Text(stringResource(R.string.line_timing_title, lineIndex + 1)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.medium)) {
                Text(
                    line.text.ifBlank { stringResource(R.string.instrumental_break_label) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
                TonalTextField(
                    value = startText,
                    onValueChange = { startText = it },
                    label = stringResource(R.string.timing_start_label),
                    placeholder = "00:12.40",
                    isError = startInvalid,
                    colors = TonalFieldDefaults.dialogColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                TonalTextField(
                    value = endText,
                    onValueChange = { endText = it },
                    label = stringResource(R.string.timing_end_label),
                    placeholder = "00:15.75",
                    isError = endInvalid,
                    colors = TonalFieldDefaults.dialogColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                    verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
                ) {
                    ActionChip(
                        onClick = { startText = formatCentiseconds(currentPlaybackMs) },
                        label = stringResource(R.string.timing_use_now_start),
                        icon = Icons.Rounded.Schedule,
                    )
                    ActionChip(
                        onClick = { endText = formatCentiseconds(currentPlaybackMs) },
                        label = stringResource(R.string.timing_use_now_end),
                        icon = Icons.Rounded.Schedule,
                    )
                    ActionChip(
                        onClick = {
                            onClear()
                            onDismiss()
                        },
                        label = stringResource(R.string.timing_clear),
                        icon = Icons.Rounded.DeleteOutline,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(parsedStart, parsedEnd)
                    onDismiss()
                },
                enabled = !startInvalid && !endInvalid,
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

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextAlign
import com.bobbyesp.metadator.core.designsystem.blur.blurBehindDialogProperties
import com.bobbyesp.metadator.core.designsystem.component.input.TonalFieldDefaults
import com.bobbyesp.metadator.core.designsystem.component.input.TonalTextField
import com.bobbyesp.metadator.core.designsystem.component.input.clearFocusOnTapOutside
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.formatCentiseconds
import com.bobbyesp.metadator.feature.lyrics.components.parseTimestampInput
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry

/**
 * Start and end of one line. Uses [BasicAlertDialog] because the stock dialog has no room for a
 * third action. Clear sits apart on the leading side so it is not mistaken for Apply.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LineTimingDialog(
    lineIndex: Int,
    line: LyricLineEntry,
    currentPositionMs: () -> Long,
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

    BasicAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.clearFocusOnTapOutside(),
        properties = blurBehindDialogProperties(),
    ) {
        Surface(
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation,
        ) {
            Column(
                modifier = Modifier.padding(Spacing.large).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.medium),
            ) {
                Icon(
                    Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = AlertDialogDefaults.iconContentColor,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Text(
                    stringResource(R.string.line_timing_title, lineIndex + 1),
                    style = MaterialTheme.typography.headlineSmall,
                    color = AlertDialogDefaults.titleContentColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    line.text.ifBlank { stringResource(R.string.instrumental_break_label) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = AlertDialogDefaults.textContentColor,
                    maxLines = 2,
                )
                TimeField(
                    value = startText,
                    onValueChange = { startText = it },
                    label = stringResource(R.string.timing_start_label),
                    placeholder = "00:12.40",
                    isError = startInvalid,
                    useNowDescription = stringResource(R.string.timing_use_now_start),
                    onUseNow = { startText = formatCentiseconds(currentPositionMs()) },
                )
                TimeField(
                    value = endText,
                    onValueChange = { endText = it },
                    label = stringResource(R.string.timing_end_label),
                    placeholder = "00:15.75",
                    isError = endInvalid,
                    useNowDescription = stringResource(R.string.timing_use_now_end),
                    onUseNow = { endText = formatCentiseconds(currentPositionMs()) },
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.small),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (line.isTimed) {
                        TextButton(
                            onClick = {
                                onClear()
                                onDismiss()
                            },
                            colors =
                                ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                        ) {
                            Text(stringResource(R.string.timing_clear))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    TextButton(
                        onClick = {
                            onSave(parsedStart, parsedEnd)
                            onDismiss()
                        },
                        enabled = !startInvalid && !endInvalid,
                    ) {
                        Text(stringResource(R.string.action_apply))
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    isError: Boolean,
    useNowDescription: String,
    onUseNow: () -> Unit,
) {
    TonalTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        placeholder = placeholder,
        isError = isError,
        colors = TonalFieldDefaults.dialogColors(),
        trailingIcon = {
            IconButton(onClick = onUseNow, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.MyLocation, contentDescription = useNowDescription)
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

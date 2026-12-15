/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.history

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.bobbyesp.metadator.core.designsystem.blur.blurBehindDialogProperties
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.save.EditHistoryEntry
import com.bobbyesp.metadator.feature.editor.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RestoreButton(
    restoring: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val restoringLabel = stringResource(R.string.history_restoring)
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shapes = ButtonDefaults.shapes(),
        modifier = modifier,
    ) {
        if (restoring) {
            LoadingIndicator(
                Modifier.size(ButtonDefaults.IconSize).semantics {
                    contentDescription = restoringLabel
                }
            )
        } else {
            Icon(Icons.Rounded.Restore, null, Modifier.size(ButtonDefaults.IconSize))
        }
        Text(
            stringResource(R.string.history_restore),
            Modifier.padding(start = ButtonDefaults.IconSpacing),
        )
    }
}

@Composable
internal fun RestoreDialog(
    savedAtMillis: Long,
    hasUnsavedChanges: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val savedAt =
        remember(context, savedAtMillis) {
            DateUtils.formatDateTime(
                context,
                savedAtMillis,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME,
            )
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = blurBehindDialogProperties(),
        icon = { Icon(Icons.Rounded.Restore, null) },
        title = { Text(stringResource(R.string.history_restore_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.medium)) {
                Text(stringResource(R.string.history_restore_description, savedAt))
                if (hasUnsavedChanges) {
                    Text(
                        stringResource(R.string.history_restore_unsaved),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.history_restore_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

internal fun List<EditHistoryEntry>.byDay(
    zone: ZoneId
): List<Pair<LocalDate, List<EditHistoryEntry>>> = groupBy {
    Instant.ofEpochMilli(it.savedAtMillis).atZone(zone).toLocalDate()
}
    .toList()

@Composable
internal fun dayLabel(day: LocalDate, anyMillisOfDay: Long): String {
    val today = LocalDate.now()
    return when (day) {
        today -> stringResource(R.string.history_today)
        today.minusDays(1) -> stringResource(R.string.history_yesterday)
        else -> {
            val context = LocalContext.current
            remember(context, day) { context.formatDay(anyMillisOfDay, day.year == today.year) }
        }
    }
}

private fun Context.formatDay(millis: Long, thisYear: Boolean): String =
    DateUtils.formatDateTime(
        this,
        millis,
        DateUtils.FORMAT_SHOW_WEEKDAY or
            DateUtils.FORMAT_SHOW_DATE or
            if (thisYear) DateUtils.FORMAT_NO_YEAR else DateUtils.FORMAT_SHOW_YEAR,
    )

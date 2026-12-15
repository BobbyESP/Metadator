/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.input.LabelChip
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.save.CoverChange
import com.bobbyesp.metadator.core.domain.save.EditHistoryEntry
import com.bobbyesp.metadator.core.domain.save.FieldChange
import com.bobbyesp.metadator.core.ui.component.fieldLabel
import com.bobbyesp.metadator.feature.editor.R

/**
 * Expanded detail panel listing each field change and a restore button, styled as part of the
 * save's segmented group.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Changes(
    entry: EditHistoryEntry,
    restoring: Boolean,
    enabled: Boolean,
    shape: Shape,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(Spacing.large),
            verticalArrangement = Arrangement.spacedBy(Spacing.large),
        ) {
            entry.coverChange?.let { change ->
                LabelChip(label = stringResource(change.label), icon = Icons.Rounded.Image)
            }
            entry.fields.forEach { FieldChangeRow(it) }
            if (entry.fields.isEmpty() && entry.coverChange == null) {
                Text(
                    stringResource(R.string.history_no_changes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RestoreButton(
                restoring = restoring,
                enabled = enabled,
                onClick = onRestore,
                modifier = Modifier.align(Alignment.End),
            )
        }
    }
}

private val CoverChange.label: Int
    get() =
        when (this) {
            CoverChange.Added -> R.string.history_cover_added
            CoverChange.Replaced -> R.string.history_cover_replaced
            CoverChange.Removed -> R.string.history_cover_removed
        }

/**
 * Displays a field's before and after values, merged for accessibility so screen readers read it as
 * one phrase.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FieldChangeRow(change: FieldChange, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
    ) {
        Text(
            fieldLabel(change.key),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
            verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            FieldValue(change.before, emphasized = false)
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = stringResource(R.string.history_changed_to),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            FieldValue(change.after, emphasized = true)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FieldValue(values: List<String>, emphasized: Boolean) {
    val typography = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    if (values.isEmpty()) {
        Text(
            stringResource(R.string.lookup_empty_value),
            style = typography.bodyMedium,
            fontStyle = FontStyle.Italic,
            color = colors.onSurfaceVariant,
        )
    } else {
        Text(
            values.joinToString(", "),
            style = if (emphasized) typography.bodyMediumEmphasized else typography.bodyMedium,
            color = if (emphasized) colors.onSurface else colors.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

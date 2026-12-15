/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.review

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.bobbyesp.metadator.core.domain.batch.FieldChange
import com.bobbyesp.metadator.core.ui.component.fieldLabel
import com.bobbyesp.metadator.feature.batch.R

/** Renders one "Field: before → after" summary line for each modified field. */
@Composable
internal fun ChangeLines(changes: List<FieldChange>, separator: String) {
    if (changes.isEmpty()) {
        Text(
            stringResource(R.string.batch_preview_no_change),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val empty = stringResource(R.string.batch_value_none)
    mergedPositions(changes).forEach { change ->
        val before = change.before.joinToString(separator).ifEmpty { empty }
        val after = change.after.joinToString(separator).ifEmpty { empty }
        Text(
            "${fieldLabel(change.key)}: $before → $after",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Combines track or disc total changes with their corresponding number field as "n/total". */
private fun mergedPositions(changes: List<FieldChange>): List<FieldChange> {
    val totals = changes.filter { totalOwner(it.key) != it.key }.associateBy { totalOwner(it.key) }
    fun joined(number: List<String>, total: List<String>): List<String> {
        val n = number.firstOrNull().orEmpty()
        val t = total.firstOrNull().orEmpty()
        return listOfNotNull(
            when {
                t.isEmpty() -> n.ifEmpty { null }
                '/' in n -> n
                else -> "$n/$t"
            }
        )
    }
    val merged =
        changes
            .filter { totalOwner(it.key) == it.key }
            .map { change ->
                val total = totals[change.key] ?: return@map change
                FieldChange(
                    change.key,
                    joined(change.before, total.before),
                    joined(change.after, total.after),
                )
            }
    // Include total-only changes whose track or disc number did not change.
    val alone =
        totals.values
            .filter { total -> merged.none { it.key == totalOwner(total.key) } }
            .map { FieldChange(totalOwner(it.key), it.before, it.after) }
    return merged + alone
}

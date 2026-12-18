/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library.list

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bobbyesp.metadator.core.designsystem.component.input.ActionChip
import com.bobbyesp.metadator.core.designsystem.component.input.ToggleChip
import com.bobbyesp.metadator.core.designsystem.component.surface.PopupMenu
import com.bobbyesp.metadator.core.designsystem.component.surface.PopupMenuGroup
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.SortOrder
import com.bobbyesp.metadator.core.model.TrackSort
import com.bobbyesp.metadator.feature.library.LibraryIntent
import com.bobbyesp.metadator.feature.library.R

@Composable
internal fun SortMenuChip(
    sort: SortOrder,
    onSelectSort: (TrackSort) -> Unit,
    onToggleDirection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var sortMenuOpen by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        // Use an action chip rather than a toggle chip because sort opens a menu instead of
        // toggling a filter.
        ActionChip(
            onClick = { sortMenuOpen = true },
            label = stringResource(sort.sort.label),
            icon = Icons.AutoMirrored.Rounded.Sort,
            opensMenu = true,
        )
        PopupMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
            PopupMenuGroup(index = 0, count = 2) {
                TrackSort.entries.forEachIndexed { index, option ->
                    SelectableDropdownMenuItem(
                        selected = sort.sort == option,
                        onClick = {
                            onSelectSort(option)
                            sortMenuOpen = false
                        },
                        text = { Text(stringResource(option.label)) },
                        shapes = MenuDefaults.itemShape(index, TrackSort.entries.size),
                        selectedLeadingIcon = { Icon(Icons.Rounded.Check, null) },
                    )
                }
            }
            Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            PopupMenuGroup(index = 1, count = 2) {
                DropdownMenuItem(
                    onClick = {
                        onToggleDirection()
                        sortMenuOpen = false
                    },
                    text = {
                        Text(
                            stringResource(
                                if (sort.ascending) R.string.sort_descending
                                else R.string.sort_ascending
                            )
                        )
                    },
                    shape = MenuDefaults.itemShape(0, 1).shape,
                    leadingIcon = {
                        Icon(
                            if (sort.ascending) Icons.Rounded.ArrowDownward
                            else Icons.Rounded.ArrowUpward,
                            null,
                        )
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FilterRow(
    sort: SortOrder,
    needsAttention: Boolean,
    needsAttentionCount: Int,
    formats: List<String>,
    selectedFormats: Set<String>,
    onIntent: (LibraryIntent) -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screen, vertical = Spacing.small),
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SortMenuChip(
            sort = sort,
            onSelectSort = { onIntent(LibraryIntent.Sort(it)) },
            onToggleDirection = { onIntent(LibraryIntent.ToggleSortDirection) },
        )
        if (needsAttentionCount > 0 || needsAttention) {
            ToggleChip(
                selected = needsAttention,
                onClick = { onIntent(LibraryIntent.ToggleNeedsAttention) },
                label = stringResource(R.string.needs_attention_filter, needsAttentionCount),
                icon = Icons.Rounded.Warning,
            )
        }
        if (formats.size > 1) {
            formats.forEach { format ->
                ToggleChip(
                    selected = format in selectedFormats,
                    onClick = { onIntent(LibraryIntent.ToggleFormat(format)) },
                    label = format.uppercase(),
                )
            }
        }
    }
}

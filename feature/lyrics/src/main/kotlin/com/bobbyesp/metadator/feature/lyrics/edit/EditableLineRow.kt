/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.input.TonalTextField
import com.bobbyesp.metadator.core.designsystem.component.surface.ActionMenu
import com.bobbyesp.metadator.core.designsystem.component.surface.MenuAction
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.formatCentiseconds
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import com.bobbyesp.metadator.lyrics.api.LyricsType

@Composable
internal fun EditableLineRow(
    index: Int,
    total: Int,
    line: LyricLineEntry,
    type: LyricsType,
    shape: Shape,
    onTextChange: (String) -> Unit,
    onOpenTiming: () -> Unit,
    onOpenSyllables: () -> Unit,
    onInsertAbove: () -> Unit,
    onInsertBelow: () -> Unit,
    onDuplicate: () -> Unit,
    onMergeNext: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onClearTiming: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(horizontal = Spacing.small, vertical = Spacing.extraSmall),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
        ) {
            if (type != LyricsType.Plain) {
                Surface(
                    onClick = onOpenTiming,
                    shape = CircleShape,
                    color =
                        if (line.isTimed) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = Spacing.medium, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            line.startMs?.let(::formatCentiseconds) ?: "--:--.--",
                            style = MaterialTheme.typography.labelMedium,
                            color =
                                if (line.isTimed) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                        if (type == LyricsType.WordSynced) {
                            val timedCount = line.segments.count { it.isTimed }
                            val totalSeg = line.segments.size
                            Text(
                                "$timedCount/$totalSeg",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                Text(
                    "${index + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = Spacing.small),
                )
            }

            TonalTextField(
                value = line.text,
                onValueChange = onTextChange,
                label = stringResource(R.string.line_label, index + 1),
                placeholder = stringResource(R.string.instrumental_break_label),
                singleLine = false,
                maxLines = 3,
                modifier = Modifier.weight(1f),
            )

            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = stringResource(CoreUiR.string.more_options),
                    )
                }
                ActionMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    actions =
                        buildList {
                            if (type == LyricsType.WordSynced) {
                                add(
                                    MenuAction(
                                        stringResource(R.string.action_edit_syllables),
                                        Icons.Rounded.AutoFixHigh,
                                        onClick = onOpenSyllables,
                                    )
                                )
                            }
                            if (type != LyricsType.Plain) {
                                add(
                                    MenuAction(
                                        stringResource(R.string.action_edit_timing),
                                        Icons.Rounded.Schedule,
                                        onClick = onOpenTiming,
                                    )
                                )
                            }
                            add(
                                MenuAction(
                                    stringResource(R.string.action_insert_above),
                                    Icons.Rounded.Add,
                                    onClick = onInsertAbove,
                                )
                            )
                            add(
                                MenuAction(
                                    stringResource(R.string.action_insert_below),
                                    Icons.Rounded.Add,
                                    onClick = onInsertBelow,
                                )
                            )
                            add(
                                MenuAction(
                                    stringResource(R.string.action_duplicate_line),
                                    Icons.Rounded.ContentCopy,
                                    onClick = onDuplicate,
                                )
                            )
                            if (index < total - 1) {
                                add(
                                    MenuAction(
                                        stringResource(R.string.action_merge_next),
                                        Icons.AutoMirrored.Rounded.CallMerge,
                                        onClick = onMergeNext,
                                    )
                                )
                            }
                            if (index > 0) {
                                add(
                                    MenuAction(
                                        stringResource(R.string.action_move_up),
                                        Icons.Rounded.ArrowUpward,
                                        onClick = onMoveUp,
                                    )
                                )
                            }
                            if (index < total - 1) {
                                add(
                                    MenuAction(
                                        stringResource(R.string.action_move_down),
                                        Icons.Rounded.ArrowDownward,
                                        onClick = onMoveDown,
                                    )
                                )
                            }
                            if (line.isTimed) {
                                add(
                                    MenuAction(
                                        stringResource(R.string.timing_clear),
                                        Icons.Rounded.Schedule,
                                        onClick = onClearTiming,
                                    )
                                )
                            }
                            add(
                                MenuAction(
                                    stringResource(R.string.action_delete_line),
                                    Icons.Rounded.DeleteOutline,
                                    onClick = onDelete,
                                )
                            )
                        },
                )
            }
        }
    }
}

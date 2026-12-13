/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.ActionButtonGroup
import com.bobbyesp.metadator.core.designsystem.component.ActionMenu
import com.bobbyesp.metadator.core.designsystem.component.Choice
import com.bobbyesp.metadator.core.designsystem.component.ConnectedChoices
import com.bobbyesp.metadator.core.designsystem.component.GroupAction
import com.bobbyesp.metadator.core.designsystem.component.MenuAction
import com.bobbyesp.metadator.core.designsystem.component.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.component.ToggleChip
import com.bobbyesp.metadator.core.designsystem.component.TonalTextField
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.lyrics.EditInputMode
import com.bobbyesp.metadator.feature.lyrics.LyricsEditorIntent
import com.bobbyesp.metadator.feature.lyrics.LyricsEditorState
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.formatCentiseconds
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import com.bobbyesp.metadator.lyrics.api.LyricsType

@Composable
internal fun EditTab(
    state: LyricsEditorState,
    onIntent: (LyricsEditorIntent) -> Unit,
    onPasteFromClipboard: () -> Unit,
    onPickImportFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val doc = state.document

    Column(modifier = modifier.fillMaxSize()) {
        EditControlsHeader(state = state, onIntent = onIntent)

        when {
            doc.metadata.instrumental -> {
                Box(
                    Modifier.fillMaxSize().padding(Spacing.screen),
                    contentAlignment = Alignment.Center,
                ) {
                    PlaceholderCard(
                        title = stringResource(R.string.instrumental_track_title),
                        description = stringResource(R.string.instrumental_track_desc),
                        icon = Icons.Rounded.MusicNote,
                        actionText = stringResource(R.string.instrumental_turn_off),
                        actionIcon = Icons.Rounded.EditNote,
                        onAction = { onIntent(LyricsEditorIntent.SetInstrumental(false)) },
                    )
                }
            }

            state.editInputMode == EditInputMode.Bulk -> {
                Column(
                    modifier =
                        Modifier.fillMaxSize()
                            .readableWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = Spacing.screen)
                            .padding(bottom = Spacing.floatingClearance),
                    verticalArrangement = Arrangement.spacedBy(Spacing.medium),
                ) {
                    if (state.bulkHasSyncedSyntax) {
                        Surface(
                            shape = MaterialTheme.shapes.largeIncreased,
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(Spacing.medium),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
                            ) {
                                Text(
                                    stringResource(R.string.bulk_synced_detected),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                FilledTonalButton(
                                    onClick = { onIntent(LyricsEditorIntent.ParseRawFromBulk) },
                                    shapes = ButtonDefaults.shapes(),
                                ) {
                                    Text(stringResource(R.string.bulk_parse_timings))
                                }
                            }
                        }
                    }

                    TonalTextField(
                        value = state.bulkTextDraft.orEmpty(),
                        onValueChange = { onIntent(LyricsEditorIntent.UpdateBulkText(it)) },
                        label = stringResource(R.string.bulk_text_label),
                        placeholder = stringResource(R.string.bulk_text_placeholder),
                        singleLine = false,
                        minLines = 12,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            doc.lines.isEmpty() -> {
                Box(
                    Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(Spacing.screen),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Spacing.large),
                    ) {
                        PlaceholderCard(
                            title = stringResource(R.string.empty_lyrics_title),
                            description = stringResource(R.string.empty_lyrics_desc),
                            icon = Icons.Rounded.Lyrics,
                            actionText = stringResource(CoreUiR.string.lyrics_find),
                            actionIcon = Icons.Rounded.Lyrics,
                            onAction = { onIntent(LyricsEditorIntent.FindOnline) },
                            secondaryActionText = stringResource(R.string.action_start_typing),
                            onSecondaryAction = { onIntent(LyricsEditorIntent.InsertLine(0, "")) },
                        )
                        ActionButtonGroup(
                            primary =
                                GroupAction(
                                    label = stringResource(R.string.action_paste),
                                    icon = Icons.Rounded.ContentPaste,
                                    onClick = onPasteFromClipboard,
                                ),
                            secondary =
                                listOf(
                                    GroupAction(
                                        label = stringResource(R.string.action_import_file),
                                        icon = Icons.Rounded.FileOpen,
                                        onClick = onPickImportFile,
                                    ),
                                    GroupAction(
                                        label = stringResource(R.string.action_bulk_edit),
                                        icon = Icons.Rounded.Description,
                                        onClick = {
                                            onIntent(
                                                LyricsEditorIntent.SetEditInputMode(
                                                    EditInputMode.Bulk
                                                )
                                            )
                                        },
                                    ),
                                ),
                            prominent = false,
                            modifier = Modifier.readableWidth(),
                        )
                    }
                }
            }

            else -> {
                val shapeSet = GroupShapes.listItemShapeSet()
                val totalCount = doc.lines.size
                LazyColumn(
                    modifier = Modifier.fillMaxSize().readableWidth(),
                    contentPadding =
                        PaddingValues(
                            start = Spacing.screen,
                            end = Spacing.screen,
                            top = Spacing.small,
                            bottom = Spacing.floatingClearance,
                        ),
                    verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
                ) {
                    itemsIndexed(
                        items = doc.lines,
                        key = { _, line -> ItemKey.of("edit-line", line.id.toString()) },
                        contentType = { _, _ -> "line" },
                    ) { index, line ->
                        EditableLineRow(
                            index = index,
                            total = totalCount,
                            line = line,
                            type = doc.type,
                            shape = shapeSet.of(index, totalCount).shape,
                            onTextChange = { text ->
                                onIntent(LyricsEditorIntent.UpdateLineText(index, text))
                            },
                            onOpenTiming = { onIntent(LyricsEditorIntent.OpenTimingDialog(index)) },
                            onOpenSyllables = {
                                onIntent(LyricsEditorIntent.OpenSyllableEditor(index))
                            },
                            onInsertAbove = { onIntent(LyricsEditorIntent.InsertLine(index, "")) },
                            onInsertBelow = {
                                onIntent(LyricsEditorIntent.InsertLine(index + 1, ""))
                            },
                            onDuplicate = { onIntent(LyricsEditorIntent.DuplicateLine(index)) },
                            onMergeNext = { onIntent(LyricsEditorIntent.MergeWithNext(index)) },
                            onMoveUp = { onIntent(LyricsEditorIntent.MoveLine(index, index - 1)) },
                            onMoveDown = {
                                onIntent(LyricsEditorIntent.MoveLine(index, index + 1))
                            },
                            onClearTiming = {
                                onIntent(LyricsEditorIntent.ClearLineTiming(index))
                            },
                            onDelete = { onIntent(LyricsEditorIntent.DeleteLine(index)) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                    item(key = "add-line-footer", contentType = "footer") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = Spacing.small),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                        ) {
                            Button(
                                onClick = {
                                    onIntent(LyricsEditorIntent.InsertLine(doc.lines.size, ""))
                                },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    Icons.Rounded.Add,
                                    null,
                                    Modifier.size(ButtonDefaults.IconSize),
                                )
                                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                                Text(stringResource(R.string.action_add_line))
                            }
                            if (doc.type != LyricsType.Plain) {
                                FilledTonalButton(
                                    onClick = {
                                        onIntent(LyricsEditorIntent.InsertLine(doc.lines.size, ""))
                                    },
                                    shapes = ButtonDefaults.shapes(),
                                ) {
                                    Text(stringResource(R.string.action_add_gap))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditControlsHeader(
    state: LyricsEditorState,
    onIntent: (LyricsEditorIntent) -> Unit,
) {
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .readableWidth()
                .padding(horizontal = Spacing.screen, vertical = Spacing.small),
        verticalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        val typeChoices =
            listOf(
                Choice(
                    LyricsType.Plain,
                    stringResource(CoreUiR.string.lyrics_type_plain),
                    Icons.Rounded.Description,
                ),
                Choice(
                    LyricsType.LineSynced,
                    stringResource(CoreUiR.string.lyrics_type_line_synced),
                    Icons.Rounded.Schedule,
                ),
                Choice(
                    LyricsType.WordSynced,
                    stringResource(CoreUiR.string.lyrics_type_word_synced),
                    Icons.Rounded.Subtitles,
                ),
            )
        ConnectedChoices(
            choices = typeChoices,
            selected = state.document.type,
            onSelect = { onIntent(LyricsEditorIntent.ConvertType(it)) },
            fill = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToggleChip(
                selected = state.editInputMode == EditInputMode.Bulk,
                onClick = {
                    val target =
                        if (state.editInputMode == EditInputMode.Bulk) EditInputMode.Lines
                        else EditInputMode.Bulk
                    onIntent(LyricsEditorIntent.SetEditInputMode(target))
                },
                label = stringResource(R.string.action_bulk_edit),
                icon = Icons.Rounded.EditNote,
            )
            ToggleChip(
                selected = state.document.metadata.instrumental,
                onClick = {
                    onIntent(
                        LyricsEditorIntent.SetInstrumental(!state.document.metadata.instrumental)
                    )
                },
                label = stringResource(R.string.instrumental_label),
                icon = Icons.Rounded.MusicNote,
            )
        }
    }
}

@Composable
private fun EditableLineRow(
    index: Int,
    total: Int,
    line: LyricLineEntry,
    type: LyricsType,
    shape: androidx.compose.ui.graphics.Shape,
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

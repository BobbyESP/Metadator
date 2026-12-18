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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.bobbyesp.metadator.core.designsystem.component.input.ToggleChip
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.state.EditInputMode
import com.bobbyesp.metadator.feature.lyrics.state.EditUiState
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Document
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Edit
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Transfer
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsType

@Composable
internal fun EditTab(
    document: LyricsDocument,
    edit: EditUiState,
    bottomClearance: Dp,
    onIntent: (LyricsEditorIntent) -> Unit,
    onOpenTiming: (lineIndex: Int) -> Unit,
    onOpenSyllables: (lineIndex: Int) -> Unit,
    onPasteFromClipboard: () -> Unit,
    onPickImportFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        if (!document.metadata.instrumental) {
            BulkTextToggle(inputMode = edit.inputMode, onIntent = onIntent)
        }

        when {
            document.metadata.instrumental ->
                InstrumentalPlaceholder(
                    bottomClearance = bottomClearance,
                    onTurnOff = { onIntent(Document.SetInstrumental(false)) },
                )

            edit.inputMode == EditInputMode.Bulk ->
                BulkEditor(
                    text = edit.bulkDraft.orEmpty(),
                    hasSyncedSyntax = edit.bulkHasSyncedSyntax,
                    bottomClearance = bottomClearance,
                    onTextChange = { onIntent(Edit.UpdateBulkText(it)) },
                    onParseTimings = { onIntent(Edit.ParseBulkText) },
                )

            document.lines.isEmpty() ->
                EmptyLyricsPlaceholder(
                    bottomClearance = bottomClearance,
                    onFindOnline = { onIntent(Transfer.FindOnline) },
                    onStartTyping = { onIntent(Document.InsertLine(0, "")) },
                    onPaste = onPasteFromClipboard,
                    onImportFile = onPickImportFile,
                    onBulkEdit = { onIntent(Edit.SetInputMode(EditInputMode.Bulk)) },
                )

            else ->
                LineList(
                    document = document,
                    bottomClearance = bottomClearance,
                    onIntent = onIntent,
                    onOpenTiming = onOpenTiming,
                    onOpenSyllables = onOpenSyllables,
                )
        }
    }
}

@Composable
private fun LineList(
    document: LyricsDocument,
    bottomClearance: Dp,
    onIntent: (LyricsEditorIntent) -> Unit,
    onOpenTiming: (Int) -> Unit,
    onOpenSyllables: (Int) -> Unit,
) {
    val shapeSet = GroupShapes.listItemShapeSet()
    val totalCount = document.lines.size
    LazyColumn(
        modifier = Modifier.fillMaxSize().readableWidth(),
        contentPadding =
            PaddingValues(
                start = Spacing.screen,
                end = Spacing.screen,
                top = Spacing.small,
                bottom = bottomClearance,
            ),
        verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
    ) {
        itemsIndexed(
            items = document.lines,
            key = { _, line -> ItemKey.of("edit-line", line.id.toString()) },
            contentType = { _, _ -> "line" },
        ) { index, line ->
            EditableLineRow(
                index = index,
                total = totalCount,
                line = line,
                type = document.type,
                shape = shapeSet.of(index, totalCount).shape,
                onTextChange = { text -> onIntent(Document.UpdateLineText(index, text)) },
                onOpenTiming = { onOpenTiming(index) },
                onOpenSyllables = { onOpenSyllables(index) },
                onInsertAbove = { onIntent(Document.InsertLine(index, "")) },
                onInsertBelow = { onIntent(Document.InsertLine(index + 1, "")) },
                onDuplicate = { onIntent(Document.DuplicateLine(index)) },
                onMergeNext = { onIntent(Document.MergeWithNext(index)) },
                onMoveUp = { onIntent(Document.MoveLine(index, index - 1)) },
                onMoveDown = { onIntent(Document.MoveLine(index, index + 1)) },
                onClearTiming = { onIntent(Document.ClearLineTiming(index)) },
                onDelete = { onIntent(Document.DeleteLine(index)) },
                modifier = Modifier.animateItem(),
            )
        }
        item(key = "add-line-footer", contentType = "footer") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.small),
                horizontalArrangement = Arrangement.spacedBy(Spacing.small),
            ) {
                Button(
                    onClick = { onIntent(Document.InsertLine(document.lines.size, "")) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.action_add_line))
                }
                if (document.type != LyricsType.Plain) {
                    FilledTonalButton(
                        onClick = { onIntent(Document.InsertLine(document.lines.size, "")) },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(stringResource(R.string.action_add_gap))
                    }
                }
            }
        }
    }
}

@Composable
private fun BulkTextToggle(inputMode: EditInputMode, onIntent: (LyricsEditorIntent) -> Unit) {
    val bulk = inputMode == EditInputMode.Bulk
    Box(Modifier.readableWidth().padding(horizontal = Spacing.screen, vertical = Spacing.small)) {
        ToggleChip(
            selected = bulk,
            onClick = {
                val target = if (bulk) EditInputMode.Lines else EditInputMode.Bulk
                onIntent(Edit.SetInputMode(target))
            },
            label = stringResource(R.string.action_bulk_edit),
            icon = Icons.Rounded.EditNote,
        )
    }
}

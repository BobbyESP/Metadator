/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.state

import com.bobbyesp.metadator.core.domain.lyrics.editor.SyncCursor
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Document
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsType
import com.bobbyesp.metadator.lyrics.api.edit.LyricsDocumentEditor
import com.bobbyesp.metadator.lyrics.api.edit.LyricsSegmentEditor
import com.bobbyesp.metadator.lyrics.api.edit.LyricsTimingEditor

internal fun Document.applyTo(doc: LyricsDocument): LyricsDocument =
    when (this) {
        is Document.ConvertType -> LyricsDocumentEditor.convertType(doc, type)
        Document.MakeWordSynced ->
            if (doc.type == LyricsType.WordSynced) doc
            else LyricsDocumentEditor.convertType(doc, LyricsType.WordSynced)
        is Document.SetInstrumental ->
            doc.copy(metadata = doc.metadata.copy(instrumental = instrumental))
        is Document.UpdateLineText -> LyricsDocumentEditor.updateLineText(doc, index, text)
        is Document.InsertLine -> LyricsDocumentEditor.insertLine(doc, index, text)
        is Document.DeleteLine -> LyricsDocumentEditor.deleteLine(doc, index)
        is Document.DuplicateLine -> LyricsDocumentEditor.duplicateLine(doc, index)
        is Document.SplitLine -> LyricsDocumentEditor.splitLine(doc, index, cursor)
        is Document.MergeWithNext -> LyricsDocumentEditor.mergeWithNext(doc, index)
        is Document.MoveLine -> LyricsDocumentEditor.moveLine(doc, from, to)
        is Document.SplitSegment ->
            LyricsSegmentEditor.splitSegment(doc, lineIndex, segmentIndex, splitAt)
        is Document.MergeSegments ->
            LyricsSegmentEditor.mergeSegments(doc, lineIndex, firstSegmentIndex)
        is Document.AutoSplitSegment ->
            LyricsSegmentEditor.autoSplitSegment(doc, lineIndex, segmentIndex)
        is Document.UpdateLineTiming ->
            LyricsTimingEditor.setLineTiming(doc, lineIndex, startMs, endMs)
        is Document.UpdateSegmentTiming ->
            LyricsTimingEditor.setSegmentTiming(doc, lineIndex, segmentIndex, startMs, endMs)
        is Document.NudgeLine -> LyricsTimingEditor.nudgeLine(doc, lineIndex, deltaMs)
        is Document.NudgeSegment ->
            LyricsTimingEditor.nudgeSegment(doc, lineIndex, segmentIndex, deltaMs)
        is Document.ClearLineTiming -> LyricsTimingEditor.clearLineTiming(doc, lineIndex)
        is Document.ClearLineWordTimings -> LyricsTimingEditor.clearLineWordTimings(doc, lineIndex)
        Document.ClearAllTimings -> LyricsTimingEditor.clearAllTimings(doc)
        is Document.ShiftTimestamps ->
            LyricsTimingEditor.shiftAllTimestamps(doc, deltaMs, fromLineIndex)
        Document.SortByTimestamp -> LyricsTimingEditor.sortByTimestamp(doc)
    }

/** Where the sync cursor goes once [doc] is the result of this edit, or null when it stays. */
internal fun Document.cursorAfter(cursor: SyncCursor, doc: LyricsDocument): SyncCursor? {
    val lastLine = doc.lines.lastIndex.coerceAtLeast(0)
    return when (this) {
        is Document.InsertLine -> SyncCursor(index.coerceIn(0, lastLine), 0)
        is Document.DeleteLine -> SyncCursor(cursor.line.coerceIn(0, lastLine), 0)
        is Document.DuplicateLine ->
            cursor.copy(line = (index + 1).coerceAtMost(doc.lines.lastIndex))
        is Document.MoveLine -> cursor.copy(line = to.coerceIn(0, lastLine))
        is Document.ClearLineWordTimings ->
            if (cursor.line == lineIndex) cursor.copy(segment = 0) else null
        else -> null
    }
}

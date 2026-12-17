/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.state

import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.LyricsType
import com.bobbyesp.metadator.lyrics.api.format.LrcExportOptions

sealed interface LyricsEditorIntent {
    data object Reload : LyricsEditorIntent

    data class SelectTab(val tab: LyricsEditorTab) : LyricsEditorIntent

    data object Undo : LyricsEditorIntent

    data object Redo : LyricsEditorIntent

    data object SaveOrApply : LyricsEditorIntent

    /** Edits of the lyrics themselves, each one a step that can be undone. */
    sealed interface Document : LyricsEditorIntent {
        data class ConvertType(val type: LyricsType) : Document

        /** Word timing is what the syllable editor edits, so it is turned on before it opens. */
        data object MakeWordSynced : Document

        data class SetInstrumental(val instrumental: Boolean) : Document

        data class UpdateLineText(val index: Int, val text: String) : Document

        data class InsertLine(val index: Int, val text: String = "") : Document

        data class DeleteLine(val index: Int) : Document

        data class DuplicateLine(val index: Int) : Document

        data class SplitLine(val index: Int, val cursor: Int) : Document

        data class MergeWithNext(val index: Int) : Document

        data class MoveLine(val from: Int, val to: Int) : Document

        data class SplitSegment(val lineIndex: Int, val segmentIndex: Int, val splitAt: Int) :
            Document

        data class MergeSegments(val lineIndex: Int, val firstSegmentIndex: Int) : Document

        data class AutoSplitSegment(val lineIndex: Int, val segmentIndex: Int) : Document

        data class UpdateLineTiming(val lineIndex: Int, val startMs: Long?, val endMs: Long?) :
            Document

        data class UpdateSegmentTiming(
            val lineIndex: Int,
            val segmentIndex: Int,
            val startMs: Long?,
            val endMs: Long?,
        ) : Document

        data class NudgeLine(val lineIndex: Int, val deltaMs: Long) : Document

        data class NudgeSegment(val lineIndex: Int, val segmentIndex: Int, val deltaMs: Long) :
            Document

        data class ClearLineTiming(val lineIndex: Int) : Document

        data class ClearLineWordTimings(val lineIndex: Int) : Document

        data object ClearAllTimings : Document

        data class ShiftTimestamps(val deltaMs: Long, val fromLineIndex: Int) : Document

        data object SortByTimestamp : Document
    }

    sealed interface Edit : LyricsEditorIntent {
        data class SetInputMode(val mode: EditInputMode) : Edit

        data class UpdateBulkText(val rawText: String) : Edit

        data object ParseBulkText : Edit
    }

    sealed interface Sync : LyricsEditorIntent {
        data class Select(val lineIndex: Int, val segmentIndex: Int = 0) : Sync

        data object TouchDown : Sync

        data class TouchUp(val heldMs: Long) : Sync

        data object StepBack : Sync

        data object SetEndAndAdvance : Sync

        data object ToggleLoopActiveLine : Sync

        data class SetTapOffsetMs(val offsetMs: Int) : Sync
    }

    sealed interface Preview : LyricsEditorIntent {
        data object PlayPause : Preview

        data class SeekTo(val positionMs: Long) : Preview

        data class SeekBy(val deltaMs: Long) : Preview

        data class SetSpeed(val speed: Float) : Preview
    }

    sealed interface Output : LyricsEditorIntent {
        data class SetFormat(val format: LyricsFormat) : Output

        data class SetLrcOptions(val options: LrcExportOptions) : Output
    }

    /** Lyrics coming in from LRCLIB, a file or the clipboard, and going out to a file. */
    sealed interface Transfer : LyricsEditorIntent {
        data object FindOnline : Transfer

        data class ImportText(val rawText: String) : Transfer

        data class ImportFromUri(val uri: String) : Transfer

        data class ExportToUri(val uri: String) : Transfer
    }

    sealed interface Publish : LyricsEditorIntent {
        data object OpenSheet : Publish

        data object CloseSheet : Publish

        data object Start : Publish

        data object Cancel : Publish
    }
}

sealed interface LyricsEditorEffect {
    data object Close : LyricsEditorEffect
}

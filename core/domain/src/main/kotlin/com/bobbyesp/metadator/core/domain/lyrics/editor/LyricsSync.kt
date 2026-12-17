/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics.editor

import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsType
import com.bobbyesp.metadator.lyrics.api.edit.LyricsSegmentEditor
import com.bobbyesp.metadator.lyrics.api.edit.LyricsTimingEditor

/** The line, and the word within it, that the next tap times. */
data class SyncCursor(val line: Int = 0, val segment: Int = 0)

/**
 * What one sync action did. [stamped] is the step it timed, if it timed one, and [finished] is true
 * when there was no step left to move on to.
 */
data class SyncStep(
    val document: LyricsDocument,
    val cursor: SyncCursor,
    val stamped: SyncCursor? = null,
    val finished: Boolean = false,
)

/**
 * The tap-and-hold sync. A word-synced document is synced word by word, any other line by line. A
 * touch times the start of the step under the cursor. Releasing it after a hold of
 * [HOLD_END_THRESHOLD_MS] also times its end, and the cursor moves on to the next step, skipping
 * lines without text.
 */
object LyricsSync {
    const val HOLD_END_THRESHOLD_MS = 220L
    const val STEP_BACK_MS = 2_000L
    const val DEFAULT_LOOP_SPAN_MS = 4_000L
    const val MAX_TAP_OFFSET_MS = 300
    private const val MIN_LOOP_SPAN_MS = 300L

    fun select(doc: LyricsDocument, line: Int, segment: Int = 0): SyncCursor {
        val lineIndex = line.coerceIn(0, doc.lines.lastIndex.coerceAtLeast(0))
        val count = doc.lines.getOrNull(lineIndex)?.segments?.size ?: 0
        return SyncCursor(lineIndex, if (count == 0) 0 else segment.coerceIn(0, count - 1))
    }

    /** True once the last step already has its end, so setting the end again would do nothing. */
    fun isFinished(doc: LyricsDocument, cursor: SyncCursor): Boolean {
        val lastLine = doc.lines.indexOfLast { it.text.isNotBlank() }
        if (lastLine < 0 || cursor.line != lastLine) return false
        val line = doc.lines[lastLine]
        return if (!syncsWords(doc)) line.endMs != null
        else
            cursor.segment >= line.segments.lastIndex &&
                (line.segments.isEmpty() || line.segments.last().endMs != null)
    }

    /** Splits the line under the cursor into words before its first word is timed. */
    fun prepareTouchDown(doc: LyricsDocument, cursor: SyncCursor): LyricsDocument {
        if (!syncsWords(doc) || doc.lines.isEmpty()) return doc
        return LyricsSegmentEditor.ensureSegments(doc, cursor.line.coerceIn(doc.lines.indices))
    }

    fun touchDown(
        doc: LyricsDocument,
        cursor: SyncCursor,
        nowMs: Long,
        tapOffsetMs: Int,
    ): SyncStep? {
        if (doc.lines.isEmpty()) return null
        val line = cursor.line.coerceIn(doc.lines.indices)
        return when {
            !syncsWords(doc) ->
                SyncStep(
                    LyricsTimingEditor.stampLineStart(doc, line, nowMs, tapOffsetMs),
                    cursor,
                    stamped = SyncCursor(line, 0),
                )
            else -> {
                val count = doc.lines[line].segments.size
                if (count == 0) return null
                val segment = cursor.segment.coerceIn(0, count - 1)
                SyncStep(
                    LyricsTimingEditor.stampSegmentStart(doc, line, segment, nowMs, tapOffsetMs),
                    cursor,
                    stamped = SyncCursor(line, segment),
                )
            }
        }
    }

    fun touchUp(
        doc: LyricsDocument,
        cursor: SyncCursor,
        heldMs: Long,
        nowMs: Long,
        tapOffsetMs: Int,
    ): SyncStep? {
        if (doc.lines.isEmpty()) return null
        val line = cursor.line.coerceIn(doc.lines.indices)
        val held = heldMs >= HOLD_END_THRESHOLD_MS
        return when {
            !syncsWords(doc) -> {
                val timed =
                    if (held) LyricsTimingEditor.stampLineEnd(doc, line, nowMs, tapOffsetMs)
                    else doc
                nextLine(timed, cursor, line)
            }
            else -> {
                val count = doc.lines[line].segments.size
                if (count == 0) return nextLine(doc, cursor, line)
                val segment = cursor.segment.coerceIn(0, count - 1)
                val timed =
                    if (held) {
                        LyricsTimingEditor.stampSegmentEnd(doc, line, segment, nowMs, tapOffsetMs)
                    } else doc
                nextSegment(timed, cursor, line, segment)
            }
        }
    }

    fun setEndAndAdvance(
        doc: LyricsDocument,
        cursor: SyncCursor,
        nowMs: Long,
        tapOffsetMs: Int,
    ): SyncStep? {
        if (doc.lines.isEmpty() || isFinished(doc, cursor)) return null
        val line = cursor.line.coerceIn(doc.lines.indices)
        return when {
            !syncsWords(doc) ->
                nextLine(
                        LyricsTimingEditor.stampLineEnd(doc, line, nowMs, tapOffsetMs),
                        cursor,
                        line,
                    )
                    .copy(stamped = SyncCursor(line, 0))
            else -> {
                val count = doc.lines[line].segments.size
                if (count == 0) return nextLine(doc, cursor, line)
                val segment = cursor.segment.coerceIn(0, count - 1)
                val timed =
                    LyricsTimingEditor.stampSegmentEnd(doc, line, segment, nowMs, tapOffsetMs)
                nextSegment(timed, cursor, line, segment).copy(stamped = SyncCursor(line, segment))
            }
        }
    }

    /** The range a loop over [lineIndex] plays, or null while the line has no start. */
    fun loopRange(doc: LyricsDocument, lineIndex: Int): LongRange? {
        val line = doc.lines.getOrNull(lineIndex) ?: return null
        val start = line.startMs ?: return null
        val end =
            line.endMs
                ?: doc.lines.getOrNull(lineIndex + 1)?.startMs?.takeIf { it > start }
                ?: (start + DEFAULT_LOOP_SPAN_MS)
        return start..end.coerceAtLeast(start + MIN_LOOP_SPAN_MS)
    }

    private fun syncsWords(doc: LyricsDocument) = doc.type == LyricsType.WordSynced

    private fun nextLine(doc: LyricsDocument, cursor: SyncCursor, from: Int): SyncStep {
        var next = from + 1
        while (next < doc.lines.size && doc.lines[next].text.isBlank()) next++
        return if (next < doc.lines.size) SyncStep(doc, SyncCursor(next, 0))
        else SyncStep(doc, cursor, finished = true)
    }

    private fun nextSegment(
        doc: LyricsDocument,
        cursor: SyncCursor,
        line: Int,
        segment: Int,
    ): SyncStep {
        val count = doc.lines.getOrNull(line)?.segments?.size ?: 0
        return if (segment + 1 < count) SyncStep(doc, cursor.copy(segment = segment + 1))
        else nextLine(doc, cursor, line)
    }
}

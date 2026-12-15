/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api.edit

import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsType

/**
 * Pure operations on the timings of a [LyricsDocument]: stamping, setting, nudging and clearing.
 */
object LyricsTimingEditor {

    fun stampLineStart(
        doc: LyricsDocument,
        lineIndex: Int,
        rawTimeMs: Long,
        tapOffsetMs: Int = 0,
    ): LyricsDocument {
        val line = doc.lines.getOrNull(lineIndex) ?: return doc
        val adjusted = (rawTimeMs - tapOffsetMs).coerceAtLeast(0L)
        val updated = doc.lines.toMutableList()
        val keptEnd = line.endMs?.takeIf { it >= adjusted }
        updated[lineIndex] = line.copy(startMs = adjusted, endMs = keptEnd)
        val nextType = if (doc.type == LyricsType.Plain) LyricsType.LineSynced else doc.type
        return doc.copy(lines = updated, type = nextType)
    }

    fun stampLineEnd(
        doc: LyricsDocument,
        lineIndex: Int,
        rawTimeMs: Long,
        tapOffsetMs: Int = 0,
    ): LyricsDocument {
        val line = doc.lines.getOrNull(lineIndex) ?: return doc
        val adjusted = (rawTimeMs - tapOffsetMs).coerceAtLeast(0L)
        val start = line.startMs ?: adjusted
        val end = adjusted.coerceAtLeast(start)
        val updated = doc.lines.toMutableList()
        updated[lineIndex] = line.copy(startMs = start, endMs = end)
        val nextType = if (doc.type == LyricsType.Plain) LyricsType.LineSynced else doc.type
        return doc.copy(lines = updated, type = nextType)
    }

    fun stampSegmentStart(
        doc: LyricsDocument,
        lineIndex: Int,
        segmentIndex: Int,
        rawTimeMs: Long,
        tapOffsetMs: Int = 0,
    ): LyricsDocument {
        val line = doc.lines.getOrNull(lineIndex) ?: return doc
        val segment = line.segments.getOrNull(segmentIndex) ?: return doc
        val adjusted = (rawTimeMs - tapOffsetMs).coerceAtLeast(0L)
        val updatedSegs = line.segments.toMutableList()
        updatedSegs[segmentIndex] =
            segment.copy(
                startMs = adjusted,
                endMs = segment.endMs?.takeIf { it >= adjusted },
            )
        // Automatically anchor line start when stamping the first timed segment or an earlier time.
        val newLineStart =
            if (segmentIndex == 0 || line.startMs == null || adjusted < line.startMs) adjusted
            else line.startMs
        val newLineEnd = line.endMs?.takeIf { it >= newLineStart }
        val updatedLines = doc.lines.toMutableList()
        updatedLines[lineIndex] =
            line.copy(startMs = newLineStart, endMs = newLineEnd, segments = updatedSegs)
        return doc.copy(lines = updatedLines, type = LyricsType.WordSynced)
    }

    fun stampSegmentEnd(
        doc: LyricsDocument,
        lineIndex: Int,
        segmentIndex: Int,
        rawTimeMs: Long,
        tapOffsetMs: Int = 0,
    ): LyricsDocument {
        val line = doc.lines.getOrNull(lineIndex) ?: return doc
        val segment = line.segments.getOrNull(segmentIndex) ?: return doc
        val adjusted = (rawTimeMs - tapOffsetMs).coerceAtLeast(0L)
        val segStart = segment.startMs ?: adjusted
        val segEnd = adjusted.coerceAtLeast(segStart)
        val updatedSegs = line.segments.toMutableList()
        updatedSegs[segmentIndex] = segment.copy(startMs = segStart, endMs = segEnd)
        val newLineStart = line.startMs ?: segStart
        val newLineEnd =
            if (segmentIndex == line.segments.lastIndex) segEnd.coerceAtLeast(newLineStart)
            else line.endMs?.coerceAtLeast(newLineStart)
        val updatedLines = doc.lines.toMutableList()
        updatedLines[lineIndex] =
            line.copy(startMs = newLineStart, endMs = newLineEnd, segments = updatedSegs)
        return doc.copy(lines = updatedLines, type = LyricsType.WordSynced)
    }

    fun setLineTiming(
        doc: LyricsDocument,
        lineIndex: Int,
        startMs: Long?,
        endMs: Long?,
    ): LyricsDocument {
        val line = doc.lines.getOrNull(lineIndex) ?: return doc
        val safeStart = startMs?.coerceAtLeast(0L)
        val safeEnd = if (safeStart == null) null else endMs?.coerceAtLeast(safeStart)
        val updated = doc.lines.toMutableList()
        updated[lineIndex] = line.copy(startMs = safeStart, endMs = safeEnd)
        return doc.copy(lines = updated)
    }

    fun setSegmentTiming(
        doc: LyricsDocument,
        lineIndex: Int,
        segmentIndex: Int,
        startMs: Long?,
        endMs: Long?,
    ): LyricsDocument {
        val line = doc.lines.getOrNull(lineIndex) ?: return doc
        val seg = line.segments.getOrNull(segmentIndex) ?: return doc
        val safeStart = startMs?.coerceAtLeast(0L)
        val safeEnd = if (safeStart == null) null else endMs?.coerceAtLeast(safeStart)
        val updatedSegs = line.segments.toMutableList()
        updatedSegs[segmentIndex] = seg.copy(startMs = safeStart, endMs = safeEnd)
        val updatedLines = doc.lines.toMutableList()
        updatedLines[lineIndex] = line.copy(segments = updatedSegs)
        return doc.copy(lines = updatedLines)
    }

    fun nudgeLine(
        doc: LyricsDocument,
        lineIndex: Int,
        deltaMs: Long,
        shiftWords: Boolean = true,
    ): LyricsDocument {
        val line = doc.lines.getOrNull(lineIndex) ?: return doc
        val start = line.startMs ?: return doc
        val newStart = (start + deltaMs).coerceAtLeast(0L)
        val actualDelta = newStart - start
        val newEnd = line.endMs?.let { (it + actualDelta).coerceAtLeast(newStart) }
        val newSegments =
            if (!shiftWords) line.segments
            else
                line.segments.map { seg ->
                    val s = seg.startMs?.let { (it + actualDelta).coerceAtLeast(0L) }
                    val e =
                        if (s == null) null
                        else seg.endMs?.let { (it + actualDelta).coerceAtLeast(s) }
                    seg.copy(startMs = s, endMs = e)
                }
        val updated = doc.lines.toMutableList()
        updated[lineIndex] = line.copy(startMs = newStart, endMs = newEnd, segments = newSegments)
        return doc.copy(lines = updated)
    }

    fun nudgeSegment(
        doc: LyricsDocument,
        lineIndex: Int,
        segmentIndex: Int,
        deltaMs: Long,
    ): LyricsDocument {
        val line = doc.lines.getOrNull(lineIndex) ?: return doc
        val seg = line.segments.getOrNull(segmentIndex) ?: return doc
        val start = seg.startMs ?: return doc
        val newStart = (start + deltaMs).coerceAtLeast(0L)
        val actualDelta = newStart - start
        val newEnd = seg.endMs?.let { (it + actualDelta).coerceAtLeast(newStart) }
        val updatedSegs = line.segments.toMutableList()
        updatedSegs[segmentIndex] = seg.copy(startMs = newStart, endMs = newEnd)
        val updatedLines = doc.lines.toMutableList()
        updatedLines[lineIndex] = line.copy(segments = updatedSegs)
        return doc.copy(lines = updatedLines)
    }

    fun shiftAllTimestamps(
        doc: LyricsDocument,
        deltaMs: Long,
        fromLineIndex: Int = 0,
    ): LyricsDocument {
        if (deltaMs == 0L) return doc
        val startIdx = fromLineIndex.coerceAtLeast(0)
        val updated =
            doc.lines.mapIndexed { idx, line ->
                if (idx < startIdx) return@mapIndexed line
                val newStart = line.startMs?.let { (it + deltaMs).coerceAtLeast(0L) }
                val newEnd =
                    if (newStart == null) null
                    else line.endMs?.let { (it + deltaMs).coerceAtLeast(newStart) }
                val newSegments =
                    line.segments.map { seg ->
                        val s = seg.startMs?.let { (it + deltaMs).coerceAtLeast(0L) }
                        val e =
                            if (s == null) null
                            else seg.endMs?.let { (it + deltaMs).coerceAtLeast(s) }
                        seg.copy(startMs = s, endMs = e)
                    }
                line.copy(startMs = newStart, endMs = newEnd, segments = newSegments)
            }
        return doc.copy(lines = updated)
    }

    fun clearLineTiming(doc: LyricsDocument, lineIndex: Int): LyricsDocument {
        val line = doc.lines.getOrNull(lineIndex) ?: return doc
        val updated = doc.lines.toMutableList()
        updated[lineIndex] =
            line.copy(
                startMs = null,
                endMs = null,
                segments = line.segments.map { it.copy(startMs = null, endMs = null) },
            )
        return doc.copy(lines = updated)
    }

    fun clearLineWordTimings(doc: LyricsDocument, lineIndex: Int): LyricsDocument {
        val line = doc.lines.getOrNull(lineIndex) ?: return doc
        val updated = doc.lines.toMutableList()
        updated[lineIndex] =
            line.copy(segments = line.segments.map { it.copy(startMs = null, endMs = null) })
        return doc.copy(lines = updated)
    }

    fun clearAllTimings(doc: LyricsDocument): LyricsDocument =
        doc.copy(
            lines =
                doc.lines.map { line ->
                    line.copy(
                        startMs = null,
                        endMs = null,
                        segments = line.segments.map { it.copy(startMs = null, endMs = null) },
                    )
                }
        )

    fun sortByTimestamp(doc: LyricsDocument): LyricsDocument {
        val timed = doc.lines.filter { it.startMs != null }.sortedBy { it.startMs }
        val untimed = doc.lines.filter { it.startMs == null }
        val sorted =
            (timed + untimed).map { line ->
                val timedSegs = line.segments.filter { it.startMs != null }.sortedBy { it.startMs }
                val untimedSegs = line.segments.filter { it.startMs == null }
                line.copy(segments = timedSegs + untimedSegs)
            }
        return syncPlainFallback(doc.copy(lines = sorted))
    }
}

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api.edit

import com.bobbyesp.metadator.lyrics.api.LyricSegment
import com.bobbyesp.metadator.lyrics.api.LyricsDocument

/** Pure operations on the words and syllables of a line in a [LyricsDocument]. */
object LyricsSegmentEditor {

    fun updateLineSegments(
        doc: LyricsDocument,
        lineIndex: Int,
        segments: List<LyricSegment>,
    ): LyricsDocument {
        val line = doc.lines.getOrNull(lineIndex) ?: return doc
        val rebuiltText = segments.joinToString(separator = "") { it.text }
        val updated = doc.lines.toMutableList()
        updated[lineIndex] = line.copy(text = rebuiltText, segments = segments)
        return syncPlainFallback(doc.copy(lines = updated))
    }

    /**
     * Where a word with no end of its own is taken to end when it is split. That is the next timed
     * word of its line, else the line's end, else the start of the next timed line.
     */
    fun segmentFallbackEndMs(doc: LyricsDocument, lineIndex: Int, segmentIndex: Int): Long? {
        val line = doc.lines.getOrNull(lineIndex) ?: return null
        return line.segments.drop(segmentIndex + 1).firstNotNullOfOrNull { it.startMs }
            ?: line.endMs
            ?: doc.lines.drop(lineIndex + 1).firstNotNullOfOrNull { it.startMs }
    }

    fun splitSegment(
        doc: LyricsDocument,
        lineIndex: Int,
        segmentIndex: Int,
        splitAt: Int,
    ): LyricsDocument {
        val line = doc.lines.getOrNull(lineIndex) ?: return doc
        val segment = line.segments.getOrNull(segmentIndex) ?: return doc
        var nextId = doc.nextId()
        val fallbackEnd = segmentFallbackEndMs(doc, lineIndex, segmentIndex)
        val (first, second) =
            LyricsTokenizer.splitSegment(segment, splitAt, fallbackEnd) { nextId++ }
        val updated = line.segments.toMutableList()
        updated[segmentIndex] = first
        updated.add(segmentIndex + 1, second)
        return updateLineSegments(doc, lineIndex, updated)
    }

    fun mergeSegments(doc: LyricsDocument, lineIndex: Int, firstSegmentIndex: Int): LyricsDocument {
        val line = doc.lines.getOrNull(lineIndex) ?: return doc
        val first = line.segments.getOrNull(firstSegmentIndex) ?: return doc
        val second = line.segments.getOrNull(firstSegmentIndex + 1) ?: return doc
        val updated = line.segments.toMutableList()
        updated[firstSegmentIndex] = LyricsTokenizer.mergeSegments(first, second)
        updated.removeAt(firstSegmentIndex + 1)
        return updateLineSegments(doc, lineIndex, updated)
    }

    /** Splits a segment at every break [LyricsTokenizer.suggestSyllableBreaks] suggests. */
    fun autoSplitSegment(doc: LyricsDocument, lineIndex: Int, segmentIndex: Int): LyricsDocument {
        val line = doc.lines.getOrNull(lineIndex) ?: return doc
        val segment = line.segments.getOrNull(segmentIndex) ?: return doc
        val breaks = LyricsTokenizer.suggestSyllableBreaks(segment.text)
        if (breaks.isEmpty()) return doc
        var nextId = doc.nextId()
        val fallbackEnd = segment.endMs ?: segmentFallbackEndMs(doc, lineIndex, segmentIndex)
        var current = segment
        val built = mutableListOf<LyricSegment>()
        var consumed = 0
        for (b in breaks) {
            val localSplit = (b - consumed).coerceAtLeast(1)
            if (localSplit >= current.text.trimEnd().length) break
            val (left, right) =
                LyricsTokenizer.splitSegment(current, localSplit, fallbackEnd) { nextId++ }
            built += left
            current = right
            consumed += left.text.length
        }
        built += current
        val updated = line.segments.toMutableList()
        updated.removeAt(segmentIndex)
        updated.addAll(segmentIndex, built)
        return updateLineSegments(doc, lineIndex, updated)
    }

    /** Splits a line without segments into its words, so they can be timed one by one. */
    fun ensureSegments(doc: LyricsDocument, lineIndex: Int): LyricsDocument {
        val line = doc.lines.getOrNull(lineIndex) ?: return doc
        if (line.segments.isNotEmpty()) return doc
        var nextId = doc.nextId()
        val tokens = LyricsTokenizer.tokenizeLine(line.text) { nextId++ }
        return updateLineSegments(doc, lineIndex, tokens)
    }
}

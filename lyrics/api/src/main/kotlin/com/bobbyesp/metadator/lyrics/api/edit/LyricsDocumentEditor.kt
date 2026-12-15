/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api.edit

import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import com.bobbyesp.metadator.lyrics.api.LyricSegment
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsType

/** Pure line, bulk-text and type-conversion operations on [LyricsDocument]. */
object LyricsDocumentEditor {
    fun updateLineText(doc: LyricsDocument, index: Int, newText: String): LyricsDocument {
        val line = doc.lines.getOrNull(index) ?: return doc
        if (line.text == newText) return doc
        val clean = newText.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
        var nextId = doc.nextId()
        val updatedSegments =
            if (keepsSegments(doc, line)) {
                reconcileSegments(line.segments, clean) { nextId++ }
            } else {
                emptyList()
            }
        val updated = doc.lines.toMutableList()
        updated[index] = line.copy(text = clean, segments = updatedSegments)
        return syncPlainFallback(doc.copy(lines = updated))
    }

    fun insertLine(doc: LyricsDocument, index: Int, text: String = ""): LyricsDocument {
        val safeIndex = index.coerceIn(0, doc.lines.size)
        var nextId = doc.nextId()
        val segments =
            if (doc.type == LyricsType.WordSynced && text.isNotEmpty()) {
                LyricsTokenizer.tokenizeLine(text) { nextId++ }
            } else {
                emptyList()
            }
        val updated = doc.lines.toMutableList()
        updated.add(safeIndex, LyricLineEntry(id = nextId, text = text, segments = segments))
        return syncPlainFallback(doc.copy(lines = updated))
    }

    fun deleteLine(doc: LyricsDocument, index: Int): LyricsDocument {
        if (index !in doc.lines.indices) return doc
        val updated = doc.lines.toMutableList().apply { removeAt(index) }
        return syncPlainFallback(doc.copy(lines = updated))
    }

    fun duplicateLine(doc: LyricsDocument, index: Int): LyricsDocument {
        val source = doc.lines.getOrNull(index) ?: return doc
        var nextId = doc.nextId()
        val copyLine =
            LyricLineEntry(
                id = nextId++,
                text = source.text,
                startMs = null,
                endMs = null,
                segments =
                    if (keepsSegments(doc, source)) {
                        source.segments.map {
                            LyricSegment(
                                id = nextId++,
                                text = it.text,
                                startMs = null,
                                endMs = null,
                            )
                        }
                    } else {
                        emptyList()
                    },
            )
        val updated = doc.lines.toMutableList().apply { add(index + 1, copyLine) }
        return syncPlainFallback(doc.copy(lines = updated))
    }

    fun splitLine(doc: LyricsDocument, index: Int, cursor: Int): LyricsDocument {
        val source = doc.lines.getOrNull(index) ?: return doc
        val pos = cursor.coerceIn(0, source.text.length)
        val leftText = source.text.substring(0, pos).trimEnd()
        val rightText = source.text.substring(pos).trimStart()
        var nextId = doc.nextId()
        val leftSegs: List<LyricSegment>
        val rightSegs: List<LyricSegment>
        if (keepsSegments(doc, source)) {
            val (leftOld, rightOld) = segmentsAround(source.segments, pos)
            leftSegs = reconcileSegments(leftOld, leftText) { nextId++ }
            rightSegs = reconcileSegments(rightOld, rightText) { nextId++ }
        } else {
            leftSegs = emptyList()
            rightSegs = emptyList()
        }
        val updated = doc.lines.toMutableList()
        updated[index] =
            source.copy(
                text = leftText,
                endMs = null,
                segments = leftSegs,
            )
        updated.add(
            index + 1,
            LyricLineEntry(
                id = nextId++,
                text = rightText,
                startMs = rightSegs.firstOrNull { it.startMs != null }?.startMs,
                segments = rightSegs,
            ),
        )
        return syncPlainFallback(doc.copy(lines = updated))
    }

    fun mergeWithNext(doc: LyricsDocument, index: Int): LyricsDocument {
        val first = doc.lines.getOrNull(index) ?: return doc
        val second = doc.lines.getOrNull(index + 1) ?: return doc
        val joined =
            when {
                first.text.isEmpty() -> second.text
                second.text.isEmpty() -> first.text
                else -> "${first.text.trimEnd()} ${second.text.trimStart()}"
            }
        var nextId = doc.nextId()
        val mergedSegments =
            if (keepsSegments(doc, first) || second.segments.isNotEmpty()) {
                val left =
                    if (first.segments.isNotEmpty()) {
                        first.segments.mapIndexed { idx, seg ->
                            if (
                                idx == first.segments.lastIndex &&
                                    second.text.isNotEmpty() &&
                                    !seg.text.endsWith(' ')
                            ) {
                                seg.copy(text = seg.text + " ")
                            } else seg
                        }
                    } else {
                        LyricsTokenizer.tokenizeLine(
                            if (second.text.isNotEmpty()) "${first.text.trimEnd()} " else first.text
                        ) {
                            nextId++
                        }
                    }
                val right =
                    if (second.segments.isNotEmpty()) second.segments
                    else LyricsTokenizer.tokenizeLine(second.text) { nextId++ }
                left + right
            } else {
                emptyList()
            }
        val updated = doc.lines.toMutableList()
        updated[index] =
            first.copy(
                text = joined,
                endMs = second.endMs ?: first.endMs,
                segments = mergedSegments,
            )
        updated.removeAt(index + 1)
        return syncPlainFallback(doc.copy(lines = updated))
    }

    fun moveLine(doc: LyricsDocument, fromIndex: Int, toIndex: Int): LyricsDocument {
        if (
            fromIndex !in doc.lines.indices || toIndex !in doc.lines.indices || fromIndex == toIndex
        ) {
            return doc
        }
        val updated = doc.lines.toMutableList()
        val item = updated.removeAt(fromIndex)
        updated.add(toIndex, item)
        return syncPlainFallback(doc.copy(lines = updated))
    }

    /**
     * Replaces lines from a bulk text editor while keeping each line's identity and timing. Lines
     * whose text is unchanged are aligned with the Longest Common Subsequence; between two such
     * anchors, the remaining old and new lines are paired in order, so a line edited in place keeps
     * its timing. Extra new lines arrive untimed and ancient lines are dropped.
     */
    fun replaceFromBulkText(doc: LyricsDocument, rawText: String): LyricsDocument {
        val normalized = rawText.replace("\r\n", "\n").replace('\r', '\n').trimEnd('\n')
        if (normalized.isEmpty()) {
            return doc.copy(lines = emptyList(), plainText = null)
        }
        val newTexts = normalized.split('\n')
        val oldLines = doc.lines
        val pairs =
            HashMap(lcsMatchIndices(oldLines.map { it.text.trim() }, newTexts.map { it.trim() }))
        var prevOld = -1
        var prevNew = -1
        val anchors = pairs.entries.sortedBy { it.key }.map { it.key to it.value }
        for ((anchorNew, anchorOld) in anchors + (newTexts.size to oldLines.size)) {
            val gapNew = (prevNew + 1) until anchorNew
            val gapOld = (prevOld + 1) until anchorOld
            gapNew.zip(gapOld).forEach { (newIdx, oldIdx) -> pairs[newIdx] = oldIdx }
            prevNew = anchorNew
            prevOld = anchorOld
        }
        var nextId = doc.nextId()
        val rebuilt = newTexts.mapIndexed { newIdx, lineText ->
            val old = pairs[newIdx]?.let { oldLines[it] }
            when {
                old == null -> {
                    val segs =
                        if (doc.type == LyricsType.WordSynced) {
                            LyricsTokenizer.tokenizeLine(lineText) { nextId++ }
                        } else emptyList()
                    LyricLineEntry(id = nextId++, text = lineText, segments = segs)
                }
                old.text == lineText -> old
                else -> {
                    val segs =
                        if (keepsSegments(doc, old)) {
                            reconcileSegments(old.segments, lineText) { nextId++ }
                        } else emptyList()
                    old.copy(text = lineText, segments = segs)
                }
            }
        }
        return doc.copy(lines = rebuilt, plainText = normalized)
    }

    /**
     * Converts [doc] to [targetType]. A downgrade only changes the type and keeps every timing, so
     * converting back restores them; [LyricsDocument.projected] drops them on export. An upgrade
     * fills in what the finer type needs, taking a line's start from its first timed word or its
     * words from the line's text.
     */
    fun convertType(doc: LyricsDocument, targetType: LyricsType): LyricsDocument {
        if (doc.type == targetType) return doc
        if (targetType.ordinal < doc.type.ordinal) {
            return syncPlainFallback(doc.copy(type = targetType))
        }
        var nextId = doc.nextId()
        val updatedLines =
            when (targetType) {
                LyricsType.Plain -> doc.lines

                LyricsType.LineSynced ->
                    doc.lines.map { line ->
                        val start =
                            line.startMs
                                ?: line.segments.firstOrNull { it.startMs != null }?.startMs
                        line.copy(startMs = start)
                    }

                LyricsType.WordSynced ->
                    doc.lines.map { line ->
                        val segs =
                            line.segments.ifEmpty {
                                LyricsTokenizer.tokenizeLine(
                                    text = line.text,
                                    lineStartMs = line.startMs,
                                    lineEndMs = null,
                                ) {
                                    nextId++
                                }
                            }
                        line.copy(segments = segs)
                    }
            }
        return syncPlainFallback(doc.copy(lines = updatedLines, type = targetType))
    }

    /** Whether converting [doc] to [targetType] hides timings it holds, which it still keeps. */
    fun hidesTimings(doc: LyricsDocument, targetType: LyricsType): Boolean =
        when (targetType) {
            LyricsType.Plain ->
                doc.type != LyricsType.Plain && doc.lines.any { it.isTimed || it.hasWordTimings }
            LyricsType.LineSynced ->
                doc.type == LyricsType.WordSynced && doc.lines.any { it.hasWordTimings }
            LyricsType.WordSynced -> false
        }

    private fun segmentsAround(
        segments: List<LyricSegment>,
        cursor: Int,
    ): Pair<List<LyricSegment>, List<LyricSegment>> {
        var offset = 0
        val left = mutableListOf<LyricSegment>()
        val right = mutableListOf<LyricSegment>()
        segments.forEach { segment ->
            if (offset < cursor) left += segment else right += segment
            offset += segment.text.length
        }
        return left to right
    }
}

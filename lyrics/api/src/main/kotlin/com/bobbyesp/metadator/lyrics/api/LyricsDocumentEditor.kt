/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api

/** Bounded immutable undo/redo stack for [LyricsDocument] editing sessions. */
data class LyricsEditHistory(
    val past: List<LyricsDocument> = emptyList(),
    val current: LyricsDocument = LyricsDocument(),
    val future: List<LyricsDocument> = emptyList(),
    val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) {
    val canUndo: Boolean
        get() = past.isNotEmpty()

    val canRedo: Boolean
        get() = future.isNotEmpty()

    /** Applies [transform], pushing the previous state onto [past] if the document changed. */
    fun apply(transform: (LyricsDocument) -> LyricsDocument): LyricsEditHistory {
        val next = transform(current)
        if (next == current) return this
        val nextPast =
            (past + current).let { if (it.size > maxEntries) it.drop(it.size - maxEntries) else it }
        return copy(past = nextPast, current = next, future = emptyList())
    }

    /** Replaces [current] without clearing undo history (e.g. initial load or metadata sync). */
    fun reset(document: LyricsDocument): LyricsEditHistory =
        copy(past = emptyList(), current = document, future = emptyList())

    fun undo(): LyricsEditHistory {
        val prev = past.lastOrNull() ?: return this
        return copy(
            past = past.dropLast(1),
            current = prev,
            future = listOf(current) + future,
        )
    }

    fun redo(): LyricsEditHistory {
        val next = future.firstOrNull() ?: return this
        return copy(
            past =
                (past + current).let {
                    if (it.size > maxEntries) it.drop(it.size - maxEntries) else it
                },
            current = next,
            future = future.drop(1),
        )
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 100
    }
}

/** Pure editing, bulk-diff, type-conversion, and timing operations on [LyricsDocument]. */
object LyricsDocumentEditor {

    fun updateLineText(doc: LyricsDocument, index: Int, newText: String): LyricsDocument {
        val line = doc.lines.getOrNull(index) ?: return doc
        if (line.text == newText) return doc
        val clean = newText.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
        var nextId = doc.nextId()
        val updatedSegments =
            if (doc.type == LyricsType.WordSynced) {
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
                    if (doc.type == LyricsType.WordSynced) {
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
        val leftSegs =
            if (doc.type == LyricsType.WordSynced)
                LyricsTokenizer.tokenizeLine(leftText) { nextId++ }
            else emptyList()
        val rightSegs =
            if (doc.type == LyricsType.WordSynced)
                LyricsTokenizer.tokenizeLine(rightText) { nextId++ }
            else emptyList()
        val updated = doc.lines.toMutableList()
        updated[index] =
            source.copy(
                text = leftText,
                endMs = null,
                segments = leftSegs,
            )
        updated.add(
            index + 1,
            LyricLineEntry(id = nextId++, text = rightText, segments = rightSegs),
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
            if (doc.type == LyricsType.WordSynced) {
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
     * Replaces lines from a bulk text editor while preserving existing timestamps on matching lines
     * via Longest Common Subsequence alignment.
     */
    fun replaceFromBulkText(doc: LyricsDocument, rawText: String): LyricsDocument {
        val normalized = rawText.replace("\r\n", "\n").replace('\r', '\n').trimEnd('\n')
        if (normalized.isEmpty()) {
            return doc.copy(lines = emptyList(), plainText = null)
        }
        val newTexts = normalized.split('\n')
        val oldLines = doc.lines
        val matchMap = lcsMatchIndices(oldLines.map { it.text.trim() }, newTexts.map { it.trim() })
        var nextId = doc.nextId()
        val rebuilt = newTexts.mapIndexed { newIdx, lineText ->
            val matchedOldIdx = matchMap[newIdx]
            val old = matchedOldIdx?.let { oldLines[it] }
            if (old != null && old.text == lineText) {
                old
            } else if (old != null) {
                val segs =
                    if (doc.type == LyricsType.WordSynced) {
                        reconcileSegments(old.segments, lineText) { nextId++ }
                    } else emptyList()
                old.copy(text = lineText, segments = segs)
            } else {
                val segs =
                    if (doc.type == LyricsType.WordSynced) {
                        LyricsTokenizer.tokenizeLine(lineText) { nextId++ }
                    } else emptyList()
                LyricLineEntry(id = nextId++, text = lineText, segments = segs)
            }
        }
        return doc.copy(lines = rebuilt, plainText = normalized)
    }

    /**
     * Converts [doc] to [targetType], tokenizing words on upgrade or clearing finer timings on
     * downgrade.
     */
    fun convertType(doc: LyricsDocument, targetType: LyricsType): LyricsDocument {
        if (doc.type == targetType) return doc
        var nextId = doc.nextId()
        val updatedLines =
            when (targetType) {
                LyricsType.Plain ->
                    doc.lines.map { it.copy(startMs = null, endMs = null, segments = emptyList()) }

                LyricsType.LineSynced ->
                    doc.lines.map { line ->
                        val start =
                            line.startMs
                                ?: line.segments.firstOrNull { it.startMs != null }?.startMs
                        line.copy(startMs = start, segments = emptyList())
                    }

                LyricsType.WordSynced ->
                    doc.lines.map { line ->
                        val segs =
                            if (line.segments.isNotEmpty()) line.segments
                            else
                                LyricsTokenizer.tokenizeLine(
                                    text = line.text,
                                    lineStartMs = line.startMs,
                                    lineEndMs = null,
                                ) {
                                    nextId++
                                }
                        line.copy(segments = segs)
                    }
            }
        return syncPlainFallback(doc.copy(lines = updatedLines, type = targetType))
    }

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

    private fun reconcileSegments(
        existing: List<LyricSegment>,
        newText: String,
        nextId: () -> Long,
    ): List<LyricSegment> {
        if (newText.isEmpty()) return emptyList()
        val tokenized = LyricsTokenizer.tokenizeLine(newText, nextId = nextId)
        if (existing.isEmpty()) return tokenized
        val matchMap =
            lcsMatchIndices(
                existing.map { it.text.trim() },
                tokenized.map { it.text.trim() },
            )
        return tokenized.mapIndexed { idx, fresh ->
            val matchedOld = matchMap[idx]?.let { existing[it] }
            if (matchedOld != null) {
                fresh.copy(startMs = matchedOld.startMs, endMs = matchedOld.endMs)
            } else {
                fresh
            }
        }
    }

    private fun lcsMatchIndices(oldItems: List<String>, newItems: List<String>): Map<Int, Int> {
        val m = oldItems.size
        val n = newItems.size
        if (m == 0 || n == 0) return emptyMap()
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in m - 1 downTo 0) {
            for (j in n - 1 downTo 0) {
                dp[i][j] =
                    if (oldItems[i] == newItems[j]) 1 + dp[i + 1][j + 1]
                    else maxOf(dp[i + 1][j], dp[i][j + 1])
            }
        }
        val matches = HashMap<Int, Int>()
        var i = 0
        var j = 0
        while (i < m && j < n) {
            if (oldItems[i] == newItems[j]) {
                matches[j] = i
                i++
                j++
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                i++
            } else {
                j++
            }
        }
        return matches
    }

    private fun syncPlainFallback(doc: LyricsDocument): LyricsDocument {
        val plain = doc.lines.joinToString("\n") { it.text }.takeIf { it.isNotBlank() }
        return doc.copy(plainText = plain)
    }
}

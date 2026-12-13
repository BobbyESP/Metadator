/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api

/**
 * One line of synced lyrics.
 *
 * @param words the words that are timed on their own, when the file has them; empty otherwise
 * @param endMs when the line ends, when the file says so; otherwise it lasts until the next one
 */
data class LrcLine(
    val timeMs: Long,
    val text: String,
    val words: List<LrcWord> = emptyList(),
    val endMs: Long? = null,
)

/**
 * A word with its own timestamp, covering characters `[start, end)` of its line's text.
 *
 * @param endMs when it ends, when the file says so; otherwise it lasts until the next word
 */
data class LrcWord(val timeMs: Long, val endMs: Long?, val start: Int, val end: Int)

/** Precision for LRC timestamps: centiseconds (`.xx`) or milliseconds (`.xxx`). */
enum class TimestampPrecision {
    Centiseconds,
    Milliseconds,
}

/** Formatting options when writing a [LyricsDocument] as Standard or Enhanced LRC. */
data class LrcExportOptions(
    val includeMetadata: Boolean = false,
    val precision: TimestampPrecision = TimestampPrecision.Centiseconds,
    val includeWordEndTimes: Boolean = true,
    val includeGapMarkers: Boolean = true,
    val enhanced: Boolean = true,
)

/**
 * Reads and writes LRC lyrics (`[mm:ss.xx] text`, ignoring metadata tags), including enhanced LRC
 * with inline word timestamps (`[00:12.00]<00:12.00>Hello <00:12.50>world`).
 */
object Lrc {
    private val TIMESTAMP = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?\]""")
    private val WORD_MARK = Regex("""<(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?>""")
    private val META_TAG = Regex("""^\[([a-zA-Z]+):(.*)\]$""")

    /** Whether [text] has at least one timed line, i.e. is synced. */
    fun isSynced(text: String): Boolean = text.lineSequence().any { TIMESTAMP.containsMatchIn(it) }

    /** Timed lines in order. A line with several timestamps repeats at each of them. */
    fun parse(text: String): List<LrcLine> =
        text
            .lineSequence()
            .flatMap { line ->
                val stamps = TIMESTAMP.findAll(line).toList()
                if (stamps.isEmpty()) return@flatMap emptySequence()
                val lyric = readWords(line.substring(stamps.last().range.last + 1))
                // Word timestamps are absolute song times and only fit one occurrence, so drop
                // them when a line repeats at multiple timestamps.
                val shared = if (stamps.size > 1) LrcLine(0, lyric.text) else lyric
                stamps.asSequence().map { shared.copy(timeMs = it.toMillis()) }
            }
            .sortedBy { it.timeMs }
            .toList()

    fun write(lines: List<LrcLine>): String =
        lines.joinToString("\n") { "[${formatTimestamp(it.timeMs)}]${it.markedText()}" }

    /**
     * Parses [text] (standard or enhanced LRC) into a lossless [LyricsDocument], preserving
     * `[ti:]`, `[ar:]`, `[al:]`, `[la:]`, and `[offset:]` headers and gap markers.
     */
    fun parseToDocument(
        text: String,
        fallbackMetadata: LyricsMetadata = LyricsMetadata(),
    ): LyricsDocument {
        var title = fallbackMetadata.title
        var artist = fallbackMetadata.artist
        var album = fallbackMetadata.album
        var language = fallbackMetadata.language
        var durationMs = fallbackMetadata.durationMs
        var offsetMs = 0L

        text.lineSequence().forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (TIMESTAMP.containsMatchIn(trimmed)) return@forEach
            val meta = META_TAG.matchEntire(trimmed) ?: return@forEach
            val tag = meta.groupValues[1].lowercase()
            val value = meta.groupValues[2].trim()
            when (tag) {
                "ti" -> if (value.isNotEmpty()) title = value
                "ar" -> if (value.isNotEmpty()) artist = value
                "al" -> if (value.isNotEmpty()) album = value
                "la" -> if (value.isNotEmpty()) language = value
                "offset" -> offsetMs = value.toLongOrNull() ?: 0L
                "length" -> {
                    val parts = value.split(':')
                    if (parts.size == 2) {
                        val min = parts[0].toLongOrNull()
                        val sec = parts[1].toDoubleOrNull()
                        if (min != null && sec != null) {
                            durationMs = (min * 60_000L) + (sec * 1000.0).toLong()
                        }
                    }
                }
            }
        }

        val parsed = parse(text)
        var nextId = 1L
        val entries = mutableListOf<LyricLineEntry>()
        for (i in parsed.indices) {
            val cur = parsed[i]
            val shiftedStart = (cur.timeMs - offsetMs).coerceAtLeast(0L)
            if (cur.text.isBlank()) {
                val prev = entries.lastOrNull()
                if (prev != null && prev.endMs == null && shiftedStart >= (prev.startMs ?: 0L)) {
                    entries[entries.lastIndex] = prev.copy(endMs = shiftedStart)
                }
                continue
            }
            val shiftedEnd = cur.endMs?.let { (it - offsetMs).coerceAtLeast(shiftedStart) }
            val segments = buildSegmentsFromLrcLine(cur, offsetMs) { nextId++ }
            entries +=
                LyricLineEntry(
                    id = nextId++,
                    text = cur.text,
                    startMs = shiftedStart,
                    endMs = shiftedEnd,
                    segments = segments,
                )
        }

        val type =
            when {
                entries.any { it.hasWordTimings } -> LyricsType.WordSynced
                entries.isNotEmpty() -> LyricsType.LineSynced
                else -> LyricsType.Plain
            }
        val finalLines =
            if (entries.isEmpty()) {
                text
                    .replace("\r\n", "\n")
                    .replace('\r', '\n')
                    .trimEnd('\n')
                    .takeIf { it.isNotBlank() }
                    ?.lines()
                    ?.map { LyricLineEntry(id = nextId++, text = it) }
                    .orEmpty()
            } else {
                entries
            }

        return LyricsDocument(
            metadata =
                fallbackMetadata.copy(
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = durationMs,
                    language = language,
                ),
            lines = finalLines,
            plainText = finalLines.joinToString("\n") { it.text }.takeIf { it.isNotBlank() },
            type = type,
        )
    }

    /** Formats [document] as Standard or Enhanced LRC using [options]. */
    fun write(document: LyricsDocument, options: LrcExportOptions = LrcExportOptions()): String {
        val out = mutableListOf<String>()
        if (options.includeMetadata) {
            val md = document.metadata
            if (md.title.isNotBlank()) out += "[ti:${cleanMeta(md.title)}]"
            if (md.artist.isNotBlank()) out += "[ar:${cleanMeta(md.artist)}]"
            md.album?.takeIf { it.isNotBlank() }?.let { out += "[al:${cleanMeta(it)}]" }
            md.durationMs
                ?.takeIf { it >= 0 }
                ?.let { dur ->
                    val secs = (dur + 500L) / 1000L
                    out +=
                        "[length:%02d:%02d]".format(java.util.Locale.ROOT, secs / 60L, secs % 60L)
                }
            md.language?.takeIf { it.isNotBlank() }?.let { out += "[la:${cleanMeta(it)}]" }
            out += "[re:Metadator]"
            out += ""
        }

        if (document.metadata.instrumental) {
            return out.joinToString("\n").trimEnd('\n')
        }

        val timedLines =
            if (document.type == LyricsType.Plain) emptyList()
            else document.lines.filter { it.startMs != null }.sortedBy { it.startMs }

        if (timedLines.isEmpty()) {
            val plain = document.toPlainString()
            if (plain.isNotBlank()) out += plain
            return out.joinToString("\n").trimEnd('\n')
        }

        timedLines.forEachIndexed { index, line ->
            val lineStart = line.startMs ?: 0L
            val timedWords =
                if (options.enhanced && document.type == LyricsType.WordSynced) {
                    line.segments.filter { it.startMs != null }.sortedBy { it.startMs }
                } else {
                    emptyList()
                }
            val body =
                if (timedWords.isNotEmpty()) {
                    buildEnhancedBody(line, timedWords, options)
                } else {
                    cleanLineText(line.effectiveText())
                }
            out += "[${formatTimestamp(lineStart, options.precision)}]$body"

            if (options.includeGapMarkers && line.endMs != null) {
                val endMs = line.endMs
                val next = timedLines.getOrNull(index + 1)
                if (endMs >= lineStart && (next == null || (next.startMs ?: 0L) > endMs)) {
                    out += "[${formatTimestamp(endMs, options.precision)}]"
                }
            }
        }
        return out.joinToString("\n")
    }

    /** The lines without their timestamps. */
    fun toPlain(text: String): String =
        if (!isSynced(text)) text else parse(text).joinToString("\n") { it.text }

    fun formatTimestamp(
        millis: Long,
        precision: TimestampPrecision = TimestampPrecision.Centiseconds,
    ): String {
        val clamped = millis.coerceAtLeast(0L)
        return when (precision) {
            TimestampPrecision.Centiseconds -> {
                val totalCs = (clamped + 5L) / 10L
                val cs = totalCs % 100L
                val secs = (totalCs / 100L) % 60L
                val mins = totalCs / 6_000L
                "%02d:%02d.%02d".format(java.util.Locale.ROOT, mins, secs, cs)
            }
            TimestampPrecision.Milliseconds -> {
                val ms = clamped % 1000L
                val secs = (clamped / 1000L) % 60L
                val mins = clamped / 60_000L
                "%02d:%02d.%03d".format(java.util.Locale.ROOT, mins, secs, ms)
            }
        }
    }

    /**
     * Strips inline word marks from a line and returns the timed words. A mark followed by nothing
     * closes the preceding word rather than starting a new one, and a trailing mark ends the line.
     */
    private fun readWords(raw: String): LrcLine {
        val marks = WORD_MARK.findAll(raw).toList()
        if (marks.isEmpty()) return LrcLine(0, raw.trim())

        val text = StringBuilder(raw.substring(0, marks.first().range.first).trimStart())
        val words = mutableListOf<LrcWord>()
        var endMs: Long? = null
        marks.forEachIndexed { index, mark ->
            val until = marks.getOrNull(index + 1)?.range?.first ?: raw.length
            val piece =
                raw.substring(mark.range.last + 1, until).let {
                    if (text.isEmpty()) it.trimStart() else it
                }
            val time = mark.toMillis()
            if (piece.isBlank()) {
                val previous = words.lastOrNull()
                if (previous != null && previous.endMs == null) {
                    words[words.lastIndex] = previous.copy(endMs = time)
                }
                if (index == marks.lastIndex) endMs = time
            } else {
                // Exclude trailing whitespace from the word's range so spaces stay untimed.
                val start = text.length + (piece.length - piece.trimStart().length)
                words += LrcWord(time, null, start, text.length + piece.trimEnd().length)
            }
            text.append(piece)
        }
        return LrcLine(0, text.toString().trimEnd(), words, endMs)
    }

    private fun LrcLine.markedText(): String {
        if (words.isEmpty()) return text
        return buildString {
            append(text, 0, words.first().start)
            words.forEachIndexed { index, word ->
                val next = words.getOrNull(index + 1)
                append('<').append(formatTimestamp(word.timeMs)).append('>')
                append(text, word.start, word.end)
                // An end is only written where the next mark does not already say it.
                val close = word.endMs ?: endMs.takeIf { next == null }
                if (close != null && close != next?.timeMs) {
                    append('<').append(formatTimestamp(close)).append('>')
                }
                append(text, word.end, next?.start ?: text.length)
            }
        }
    }

    private fun buildSegmentsFromLrcLine(
        line: LrcLine,
        offsetMs: Long,
        nextId: () -> Long,
    ): List<LyricSegment> {
        if (line.words.isEmpty()) return emptyList()
        val sorted = line.words.sortedBy { it.timeMs }
        val lineStart = (line.timeMs - offsetMs).coerceAtLeast(0L)
        return buildList {
            val firstStart = sorted.first().start.coerceIn(0, line.text.length)
            if (firstStart > 0) {
                add(
                    LyricSegment(
                        id = nextId(),
                        text = line.text.substring(0, firstStart),
                        startMs = lineStart,
                        endMs = (sorted.first().timeMs - offsetMs).coerceAtLeast(lineStart),
                    )
                )
            }
            sorted.forEachIndexed { idx, word ->
                val startIdx = word.start.coerceIn(0, line.text.length)
                val nextStartIdx =
                    sorted.getOrNull(idx + 1)?.start?.coerceIn(startIdx, line.text.length)
                        ?: line.text.length
                val segText = line.text.substring(startIdx, nextStartIdx)
                val wStart = (word.timeMs - offsetMs).coerceAtLeast(0L)
                val wEnd = word.endMs?.let { (it - offsetMs).coerceAtLeast(wStart) }
                if (segText.isNotEmpty()) {
                    add(LyricSegment(id = nextId(), text = segText, startMs = wStart, endMs = wEnd))
                }
            }
        }
    }

    private fun buildEnhancedBody(
        line: LyricLineEntry,
        timedWords: List<LyricSegment>,
        options: LrcExportOptions,
    ): String = buildString {
        val allSegments = line.segments
        if (allSegments.isNotEmpty() && allSegments.any { it.startMs != null }) {
            allSegments.forEachIndexed { idx, seg ->
                val cleanSeg = cleanLineText(seg.text)
                if (cleanSeg.isEmpty()) return@forEachIndexed
                if (seg.startMs != null) {
                    append('<').append(formatTimestamp(seg.startMs, options.precision)).append('>')
                }
                val nextTimed = allSegments.drop(idx + 1).firstOrNull { it.startMs != null }
                val endMs = seg.endMs ?: line.endMs.takeIf { nextTimed == null }
                val shouldWriteEnd =
                    options.includeWordEndTimes &&
                        endMs != null &&
                        (nextTimed == null || endMs != nextTimed.startMs)
                if (shouldWriteEnd) {
                    val trimmed = cleanSeg.trimEnd()
                    val trail = cleanSeg.substring(trimmed.length)
                    append(trimmed)
                    append('<').append(formatTimestamp(endMs, options.precision)).append('>')
                    append(trail)
                } else {
                    append(cleanSeg)
                }
            }
        } else {
            timedWords.forEachIndexed { idx, seg ->
                val next = timedWords.getOrNull(idx + 1)
                val cleanSeg = cleanLineText(seg.text)
                append('<')
                    .append(formatTimestamp(seg.startMs ?: 0L, options.precision))
                    .append('>')
                val endMs = seg.endMs ?: line.endMs.takeIf { next == null }
                if (options.includeWordEndTimes && endMs != null && endMs != next?.startMs) {
                    val trimmed = cleanSeg.trimEnd()
                    val trail = cleanSeg.substring(trimmed.length)
                    append(trimmed)
                    append('<').append(formatTimestamp(endMs, options.precision)).append('>')
                    append(trail)
                } else {
                    append(cleanSeg)
                }
            }
        }
    }

    private fun cleanMeta(value: String): String =
        value.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ').replace("]", "")

    private fun cleanLineText(value: String): String =
        value.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')

    private fun MatchResult.toMillis(): Long {
        val (minutes, seconds, fraction) = destructured
        val fractionMs =
            when (fraction.length) {
                0 -> 0
                1 -> fraction.toInt() * 100
                2 -> fraction.toInt() * 10
                else -> fraction.take(3).toInt()
            }
        return minutes.toLong() * 60_000 + seconds.toLong() * 1000 + fractionMs
    }
}

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api

import com.bobbyesp.metadator.lyrics.api.format.Lrc
import com.bobbyesp.metadator.lyrics.api.format.LrcLine
import com.bobbyesp.metadator.lyrics.api.format.Lyricsfile
import com.bobbyesp.metadator.lyrics.api.format.LyricsfileParseResult
import com.bobbyesp.metadator.lyrics.api.format.Ttml

/**
 * Parsed lyrics ready for playback display, with normalized start and end times for every line and
 * word regardless of source format.
 */
sealed interface SongLyrics {
    data class Synced(val lines: List<TimedLine>) : SongLyrics {
        /** Whether words are timed on their own, and not only whole lines. */
        val isWordByWord: Boolean
            get() = lines.any { it.words.isNotEmpty() }
    }

    data class Plain(val text: String) : SongLyrics

    companion object {
        /**
         * Parses a lyrics tag as TTML, Lyricsfile YAML, plain or enhanced LRC, or plain text.
         * Returns null when [text] is blank.
         */
        fun parse(text: String): SongLyrics? {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return null
            if (Lyricsfile.looksLikeLyricsfile(trimmed)) {
                val parsed = Lyricsfile.parse(trimmed, strictVersion = true)
                if (parsed is LyricsfileParseResult.Success) {
                    val doc = parsed.document
                    if (doc.metadata.instrumental) return null
                    val timed = doc.toLrcLines().toTimedLines()
                    if (timed.isNotEmpty()) return Synced(timed)
                    val plain = doc.toPlainString().trim()
                    return if (plain.isEmpty()) null else Plain(plain)
                }
            }
            val lines =
                when {
                    Ttml.looksLikeTtml(trimmed) -> Ttml.parse(trimmed).orEmpty()
                    Lrc.isSynced(trimmed) -> Lrc.parse(trimmed)
                    else -> emptyList()
                }.toTimedLines()
            // Fall back to plain text if synced parsing yields no timed lines.
            return if (lines.isEmpty()) Plain(trimmed) else Synced(lines)
        }

        /**
         * Parses any supported lyrics text (TTML, Lyricsfile YAML, Enhanced/Standard LRC, or plain
         * text) into a lossless [LyricsDocument] for editing and conversion.
         */
        fun parseToDocument(
            text: String,
            fallbackMetadata: LyricsMetadata = LyricsMetadata(),
        ): LyricsDocument {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) {
                return LyricsDocument(metadata = fallbackMetadata, type = LyricsType.Plain)
            }
            if (Ttml.looksLikeTtml(trimmed)) {
                Ttml.parseToDocument(trimmed, fallbackMetadata)?.let {
                    return it
                }
            }
            if (Lyricsfile.looksLikeLyricsfile(trimmed)) {
                val parsed = Lyricsfile.parse(trimmed)
                if (parsed is LyricsfileParseResult.Success) {
                    val doc = parsed.document
                    val mergedMeta =
                        doc.metadata.copy(
                            title = doc.metadata.title.ifBlank { fallbackMetadata.title },
                            artist = doc.metadata.artist.ifBlank { fallbackMetadata.artist },
                            album = doc.metadata.album ?: fallbackMetadata.album,
                            durationMs = doc.metadata.durationMs ?: fallbackMetadata.durationMs,
                            language = doc.metadata.language ?: fallbackMetadata.language,
                        )
                    return doc.copy(metadata = mergedMeta)
                }
            }
            if (Lrc.isSynced(trimmed)) {
                return Lrc.parseToDocument(trimmed, fallbackMetadata)
            }
            var nextId = 1L
            val normalized = trimmed.replace("\r\n", "\n").replace('\r', '\n')
            val lines = normalized.lines().map { LyricLineEntry(id = nextId++, text = it) }
            return LyricsDocument(
                metadata = fallbackMetadata,
                lines = lines,
                plainText = normalized,
                type = LyricsType.Plain,
            )
        }
    }
}

data class TimedLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val words: List<TimedWord> = emptyList(),
)

/** A timed word covering characters `[start, end)` of its [TimedLine]. */
data class TimedWord(val startMs: Long, val endMs: Long, val start: Int, val end: Int)

/**
 * Assigns an end time to every line and word, falling back to the start of the next entry. Blank
 * lines are omitted from the output, but their timestamps still close the preceding line to mark
 * instrumental breaks.
 */
internal fun List<LrcLine>.toTimedLines(): List<TimedLine> {
    val ordered = sortedBy { it.timeMs }
    return ordered.mapIndexedNotNull { index, line ->
        if (line.text.isBlank()) return@mapIndexedNotNull null
        val sortedWords = line.words.sortedBy { it.timeMs }
        // Some LRC/TTML files timestamp the line slightly after its first word; anchor the line
        // to the earliest of the two so word 0 is never skipped on line switch.
        val lineStart =
            if (sortedWords.isEmpty()) line.timeMs
            else minOf(line.timeMs, sortedWords.first().timeMs)
        val lineEnd =
            (line.endMs ?: ordered.getOrNull(index + 1)?.timeMs ?: (lineStart + LAST_LINE_MS))
                .coerceAtLeast(lineStart)
        val timedWords =
            buildList(sortedWords.size + 1) {
                if (sortedWords.isNotEmpty()) {
                    val firstStart = sortedWords.first().start.coerceIn(0, line.text.length)
                    if (firstStart > 0) {
                        val prefix = line.text.substring(0, firstStart)
                        val leadTrimStart = prefix.indexOfFirst { !it.isWhitespace() }
                        val leadTrimEnd = prefix.indexOfLast { !it.isWhitespace() } + 1
                        if (leadTrimStart in 0 until leadTrimEnd) {
                            add(
                                TimedWord(
                                    startMs = lineStart,
                                    endMs = sortedWords.first().timeMs.coerceAtLeast(lineStart),
                                    start = leadTrimStart,
                                    end = leadTrimEnd,
                                )
                            )
                        }
                    }
                }
                sortedWords.forEachIndexed { wordIndex, word ->
                    val wordEnd =
                        word.endMs ?: sortedWords.getOrNull(wordIndex + 1)?.timeMs ?: lineEnd
                    add(
                        TimedWord(
                            word.timeMs,
                            wordEnd.coerceAtLeast(word.timeMs),
                            word.start,
                            word.end,
                        )
                    )
                }
            }
        TimedLine(
            startMs = lineStart,
            endMs = lineEnd,
            text = line.text,
            words = timedWords,
        )
    }
}

/** How long the last line stays, when nothing says where it ends. */
private const val LAST_LINE_MS = 10_000L

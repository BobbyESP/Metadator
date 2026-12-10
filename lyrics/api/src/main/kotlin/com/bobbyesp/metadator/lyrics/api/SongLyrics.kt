/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api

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
         * Parses a lyrics tag as TTML, plain or enhanced LRC, or plain text. Returns null when
         * [text] is blank.
         */
        fun parse(text: String): SongLyrics? {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return null
            val lines =
                when {
                    Ttml.looksLikeTtml(trimmed) -> Ttml.parse(trimmed).orEmpty()
                    Lrc.isSynced(trimmed) -> Lrc.parse(trimmed)
                    else -> emptyList()
                }.toTimedLines()
            // Fall back to plain text if synced parsing yields no timed lines.
            return if (lines.isEmpty()) Plain(trimmed) else Synced(lines)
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

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api.format

import com.bobbyesp.metadator.lyrics.api.LyricsDocument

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

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api.format

import com.bobbyesp.metadator.lyrics.api.LyricsDocument

sealed interface LyricsfileParseResult {
    data class Success(
        val document: LyricsDocument,
        val warnings: List<LyricsfileWarning> = emptyList(),
    ) : LyricsfileParseResult

    data class Failure(val error: LyricsfileError) : LyricsfileParseResult
}

data class LyricsfileError(val message: String, val line: Int = 1, val column: Int = 1)

sealed interface LyricsfileWarning {
    data class UnexpectedVersion(val actual: String) : LyricsfileWarning

    data object MissingMetadata : LyricsfileWarning

    data object UnsupportedOffsetMs : LyricsfileWarning

    data class InvalidLine(val lineIndex: Int, val reason: String) : LyricsfileWarning

    data class NegativeTimestamp(val lineIndex: Int?, val wordIndex: Int?) : LyricsfileWarning

    data class EndBeforeStart(val lineIndex: Int, val wordIndex: Int?) : LyricsfileWarning

    data class WordsTextMismatch(val lineIndex: Int) : LyricsfileWarning

    data object InstrumentalHasContent : LyricsfileWarning
}

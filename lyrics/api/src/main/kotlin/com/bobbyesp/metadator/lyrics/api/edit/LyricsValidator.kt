/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api.edit

import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.LyricsType

enum class DiagnosticSeverity {
    Warning,
    Info,
}

/** Semantic and formatting checks surfaced in Review mode before saving or publishing. */
sealed interface LyricsDiagnostic {
    val severity: DiagnosticSeverity

    /** Non-blank lines that still have no start timestamp in a synced document. */
    data class UnsyncedLines(val lineIndices: List<Int>) : LyricsDiagnostic {
        override val severity = DiagnosticSeverity.Warning
    }

    /** A timed line in a word-synced document that still has untimed words/segments. */
    data class PartiallySyncedWords(val lineIndex: Int, val unsyncedCount: Int) : LyricsDiagnostic {
        override val severity = DiagnosticSeverity.Warning
    }

    /** A line whose `startMs` is earlier than the previous timed line. */
    data class OutOfOrderLine(val lineIndex: Int) : LyricsDiagnostic {
        override val severity = DiagnosticSeverity.Warning
    }

    /** A word whose `startMs` is earlier than the previous timed word on the same line. */
    data class OutOfOrderWord(val lineIndex: Int, val wordIndex: Int) : LyricsDiagnostic {
        override val severity = DiagnosticSeverity.Warning
    }

    /** A line or word where `endMs < startMs`. */
    data class InvalidTimeRange(val lineIndex: Int, val wordIndex: Int?) : LyricsDiagnostic {
        override val severity = DiagnosticSeverity.Warning
    }

    /** A timestamp past the audio track's duration. */
    data class ExceedsTrackDuration(
        val lineIndex: Int,
        val timestampMs: Long,
        val durationMs: Long,
    ) : LyricsDiagnostic {
        override val severity = DiagnosticSeverity.Warning
    }

    /** Adjacent lines overlap in time (`next.startMs < prev.endMs`). Valid per Lyricsfile 1.0. */
    data class OverlappingLines(val lineIndex: Int) : LyricsDiagnostic {
        override val severity = DiagnosticSeverity.Info
    }

    /** Saving into [targetFormat] will strip finer timing present in the editor document. */
    data class FormatDowngrade(val targetFormat: LyricsFormat) : LyricsDiagnostic {
        override val severity = DiagnosticSeverity.Info
    }
}

object LyricsValidator {

    fun validate(document: LyricsDocument, targetFormat: LyricsFormat): List<LyricsDiagnostic> =
        check(document.projected(), targetFormat)

    private fun check(
        document: LyricsDocument,
        targetFormat: LyricsFormat,
    ): List<LyricsDiagnostic> {
        if (document.metadata.instrumental) return emptyList()
        val diagnostics = mutableListOf<LyricsDiagnostic>()

        if (document.type != LyricsType.Plain) {
            val unsynced =
                document.lines.indices.filter { idx ->
                    val line = document.lines[idx]
                    line.text.isNotBlank() && line.startMs == null
                }
            if (unsynced.isNotEmpty()) {
                diagnostics += LyricsDiagnostic.UnsyncedLines(unsynced)
            }

            var prevLineStart: Long? = null
            var prevLineEnd: Long? = null
            val durationMs = document.metadata.durationMs

            document.lines.forEachIndexed { lineIdx, line ->
                val start = line.startMs
                val end = line.endMs
                if (start != null) {
                    if (prevLineStart != null && start < prevLineStart) {
                        diagnostics += LyricsDiagnostic.OutOfOrderLine(lineIdx)
                    }
                    if (prevLineEnd != null && start < prevLineEnd) {
                        diagnostics += LyricsDiagnostic.OverlappingLines(lineIdx)
                    }
                    if (end != null && end < start) {
                        diagnostics += LyricsDiagnostic.InvalidTimeRange(lineIdx, wordIndex = null)
                    }
                    val latest = end ?: start
                    if (durationMs != null && durationMs > 0 && latest > durationMs) {
                        diagnostics +=
                            LyricsDiagnostic.ExceedsTrackDuration(lineIdx, latest, durationMs)
                    }
                    prevLineStart = start
                    prevLineEnd = end
                }

                if (document.type == LyricsType.WordSynced && line.segments.isNotEmpty()) {
                    val untimedWords =
                        line.segments.count { it.text.isNotBlank() && it.startMs == null }
                    if (untimedWords > 0 && line.startMs != null) {
                        diagnostics += LyricsDiagnostic.PartiallySyncedWords(lineIdx, untimedWords)
                    }
                    var prevWordStart: Long? = null
                    line.segments.forEachIndexed { wIdx, seg ->
                        val wStart = seg.startMs ?: return@forEachIndexed
                        val wEnd = seg.endMs
                        if (prevWordStart != null && wStart < prevWordStart) {
                            diagnostics += LyricsDiagnostic.OutOfOrderWord(lineIdx, wIdx)
                        }
                        if (wEnd != null && wEnd < wStart) {
                            diagnostics += LyricsDiagnostic.InvalidTimeRange(lineIdx, wIdx)
                        }
                        prevWordStart = wStart
                    }
                }
            }
        }

        val dropsWords =
            document.type == LyricsType.WordSynced &&
                document.lines.any { it.hasWordTimings } &&
                (targetFormat == LyricsFormat.StandardLrc || targetFormat == LyricsFormat.Plain)
        val dropsLines =
            document.type != LyricsType.Plain &&
                document.lines.any { it.isTimed } &&
                targetFormat == LyricsFormat.Plain
        if (dropsWords || dropsLines) {
            diagnostics += LyricsDiagnostic.FormatDowngrade(targetFormat)
        }

        return diagnostics
    }
}

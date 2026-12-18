/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api

import com.bobbyesp.metadator.lyrics.api.format.Lrc
import com.bobbyesp.metadator.lyrics.api.format.LrcLine
import com.bobbyesp.metadator.lyrics.api.format.LrcWord
import com.bobbyesp.metadator.lyrics.api.format.Lyricsfile
import com.bobbyesp.metadator.lyrics.api.format.Ttml

/** Granularity of timing held by a [LyricsDocument]. */
enum class LyricsType {
    Plain,
    LineSynced,
    WordSynced,
}

/** Supported serialization formats for reading, embedding, and exporting lyrics. */
enum class LyricsFormat {
    Plain,
    StandardLrc,
    EnhancedLrc,
    Ttml,
    Lyricsfile;

    /** The extension of a sidecar file in this format. */
    val fileExtension: String
        get() =
            when (this) {
                Plain -> "txt"
                StandardLrc,
                EnhancedLrc -> "lrc"
                Ttml -> "ttml"
                Lyricsfile -> "lyricsfile.yaml"
            }

    companion object {
        private val INLINE_WORD_MARK = Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>""")

        /** Detects the format of raw [text] by inspecting its syntax markers. */
        fun detect(text: String): LyricsFormat {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return Plain
            return when {
                com.bobbyesp.metadator.lyrics.api.format.Ttml.looksLikeTtml(trimmed) -> Ttml
                com.bobbyesp.metadator.lyrics.api.format.Lyricsfile.looksLikeLyricsfile(trimmed) ->
                    Lyricsfile
                com.bobbyesp.metadator.lyrics.api.format.Lrc.isSynced(trimmed) ->
                    if (INLINE_WORD_MARK.containsMatchIn(trimmed)) EnhancedLrc else StandardLrc
                else -> Plain
            }
        }
    }
}

/** Track metadata carried inside Lyricsfile, LRC headers, and TTML heads. */
data class LyricsMetadata(
    val title: String = "",
    val artist: String = "",
    val album: String? = null,
    val durationMs: Long? = null,
    val language: String? = null,
    val instrumental: Boolean = false,
)

/**
 * A timed or untimed word/syllable segment within a [LyricLineEntry].
 *
 * [text] preserves trailing whitespace needed to reconstruct the line text when all segments are
 * joined, matching Lyricsfile 1.0 Section 5 (syllables inside one word have no trailing space;
 * completed words keep their trailing space).
 */
data class LyricSegment(
    val id: Long,
    val text: String,
    val startMs: Long? = null,
    val endMs: Long? = null,
) {
    val isTimed: Boolean
        get() = startMs != null
}

/** One line of lyrics in a [LyricsDocument]. */
data class LyricLineEntry(
    val id: Long,
    val text: String,
    val startMs: Long? = null,
    val endMs: Long? = null,
    val segments: List<LyricSegment> = emptyList(),
) {
    val isTimed: Boolean
        get() = startMs != null

    val hasWordTimings: Boolean
        get() = segments.any { it.isTimed }

    /** Rebuilds the line string from [segments] when segments exist, otherwise returns [text]. */
    fun effectiveText(): String =
        if (segments.isEmpty()) text else segments.joinToString(separator = "") { it.text }
}

/**
 * Canonical lossless representation of a song's lyrics across Plain, LRC, Enhanced LRC, TTML, and
 * Lyricsfile 1.0 YAML.
 */
data class LyricsDocument(
    val version: String = "1.0",
    val metadata: LyricsMetadata = LyricsMetadata(),
    val lines: List<LyricLineEntry> = emptyList(),
    val plainText: String? = null,
    val type: LyricsType = LyricsType.Plain,
) {
    /** True when the document has any lyrics text or is marked instrumental. */
    val hasContent: Boolean
        get() =
            metadata.instrumental ||
                lines.any { it.text.isNotBlank() } ||
                !plainText.isNullOrBlank()

    /** Derives plain-text lyrics without timestamps. */
    fun toPlainString(): String {
        if (metadata.instrumental) return ""
        if (lines.isNotEmpty()) {
            return lines.joinToString("\n") { it.text }.trimEnd('\n')
        }
        return plainText?.trimEnd('\n').orEmpty()
    }

    /** The text of every line, one per row, even when the document is marked instrumental. */
    fun linesText(): String =
        if (lines.isEmpty()) plainText.orEmpty() else lines.joinToString("\n") { it.text }

    /**
     * This document as its [type] says it is. The editor keeps finer timing after a downgrade so
     * the user can go back, and this drops it wherever the document is exported, played or judged.
     */
    fun projected(): LyricsDocument =
        when (type) {
            LyricsType.Plain ->
                copy(
                    lines =
                        lines.map { it.copy(startMs = null, endMs = null, segments = emptyList()) }
                )
            LyricsType.LineSynced ->
                copy(
                    lines =
                        lines.map { line ->
                            val start =
                                line.startMs
                                    ?: line.segments.firstOrNull { it.startMs != null }?.startMs
                            line.copy(startMs = start, segments = emptyList())
                        }
                )
            LyricsType.WordSynced -> this
        }

    /** Converts this document to [LrcLine]s for playback rendering, dropping untimed lines. */
    fun toLrcLines(): List<LrcLine> =
        projected()
            .lines
            .mapNotNull { entry ->
                val start = entry.startMs ?: return@mapNotNull null
                val lineText = entry.effectiveText()
                val words = buildList {
                    if (type == LyricsType.WordSynced && entry.segments.isNotEmpty()) {
                        var offset = 0
                        entry.segments.forEach { segment ->
                            val raw = segment.text
                            val trimmedStart = raw.indexOfFirst { !it.isWhitespace() }
                            val trimmedEnd = raw.indexOfLast { !it.isWhitespace() } + 1
                            if (segment.startMs != null && trimmedStart in 0 until trimmedEnd) {
                                add(
                                    LrcWord(
                                        timeMs = segment.startMs,
                                        endMs = segment.endMs,
                                        start = offset + trimmedStart,
                                        end = offset + trimmedEnd,
                                    )
                                )
                            }
                            offset += raw.length
                        }
                    }
                }
                LrcLine(
                    timeMs = start,
                    text = lineText,
                    words = words,
                    endMs = entry.endMs,
                )
            }
            .sortedBy { it.timeMs }

    /** Builds a [SongLyrics] for live preview playback without re-serializing. */
    fun toSongLyrics(): SongLyrics? {
        if (metadata.instrumental) return null
        val doc = projected()
        if (doc.type != LyricsType.Plain) {
            val timed = doc.toLrcLines().toTimedLines()
            if (timed.isNotEmpty()) return SongLyrics.Synced(timed)
        }
        val plain = doc.toPlainString().trim()
        return if (plain.isEmpty()) null else SongLyrics.Plain(plain)
    }

    /** Next monotonic ID suitable for appending new lines or segments. */
    fun nextId(): Long {
        var maxId = 0L
        lines.forEach { line ->
            if (line.id > maxId) maxId = line.id
            line.segments.forEach { segment ->
                if (segment.id > maxId) maxId = segment.id
            }
        }
        return maxId + 1L
    }
}

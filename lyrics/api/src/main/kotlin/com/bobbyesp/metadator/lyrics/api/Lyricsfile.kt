/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api

/** Reads and writes the Lyricsfile 1.0 YAML lyrics format (`https://lrclib.net/lyricsfile`). */
object Lyricsfile {
    const val SPEC_VERSION = "1.0"

    private val VERSION_LINE = Regex("""^version\s*:""", RegexOption.MULTILINE)
    private val SECTION_LINE = Regex("""^(?:metadata|lines|plain)\s*:""", RegexOption.MULTILINE)

    /** Quick heuristic to tell a Lyricsfile YAML document apart from plain or LRC lyrics. */
    fun looksLikeLyricsfile(text: String): Boolean {
        val trimmed = text.trimStart()
        if (trimmed.isEmpty() || trimmed.startsWith("<") || trimmed.startsWith("[")) return false
        return VERSION_LINE.containsMatchIn(trimmed) && SECTION_LINE.containsMatchIn(trimmed)
    }

    /** Parses [yaml] into a [LyricsDocument], separating structural errors from timing warnings. */
    fun parse(yaml: String, strictVersion: Boolean = false): LyricsfileParseResult {
        val root =
            when (val result = YamlReader.parse(yaml)) {
                is YamlReader.YamlResult.Error ->
                    return LyricsfileParseResult.Failure(
                        LyricsfileError(result.message, result.line, result.column)
                    )
                is YamlReader.YamlResult.Success -> result.root
            }
        val doc =
            root as? YamlReader.YamlNode.Mapping
                ?: return LyricsfileParseResult.Failure(
                    LyricsfileError(
                        "Top-level YAML value must be a mapping",
                        root.line,
                        root.column,
                    )
                )

        val warnings = mutableListOf<LyricsfileWarning>()
        val versionNode = doc.entries["version"]
        val version = (versionNode as? YamlReader.YamlNode.Scalar)?.asStringOrNull()
        if (version == null) {
            return LyricsfileParseResult.Failure(
                LyricsfileError(
                    "Missing or invalid 'version' field",
                    versionNode?.line ?: doc.line,
                    versionNode?.column ?: doc.column,
                )
            )
        }
        if (version != SPEC_VERSION) {
            if (strictVersion || !version.startsWith("1.")) {
                return LyricsfileParseResult.Failure(
                    LyricsfileError(
                        "Unsupported Lyricsfile version '$version'",
                        versionNode.line,
                        versionNode.column,
                    )
                )
            }
            warnings += LyricsfileWarning.UnexpectedVersion(version)
        }

        val metadataNode = doc.entries["metadata"]
        val metadata =
            when (metadataNode) {
                null -> {
                    warnings += LyricsfileWarning.MissingMetadata
                    LyricsMetadata()
                }
                is YamlReader.YamlNode.Mapping -> parseMetadata(metadataNode, warnings)
                else ->
                    return LyricsfileParseResult.Failure(
                        LyricsfileError(
                            "'metadata' must be a mapping",
                            metadataNode.line,
                            metadataNode.column,
                        )
                    )
            }

        val plainNode = doc.entries["plain"]
        val plainText =
            when (plainNode) {
                null -> null
                is YamlReader.YamlNode.Scalar -> plainNode.asStringOrNull()
                else ->
                    return LyricsfileParseResult.Failure(
                        LyricsfileError(
                            "'plain' must be a string",
                            plainNode.line,
                            plainNode.column,
                        )
                    )
            }?.trimEnd('\n')

        val linesNode = doc.entries["lines"]
        val rawLines =
            when (linesNode) {
                null -> emptyList()
                is YamlReader.YamlNode.Sequence -> linesNode.items
                is YamlReader.YamlNode.Scalar ->
                    if (linesNode.asStringOrNull() == null) emptyList()
                    else
                        return LyricsfileParseResult.Failure(
                            LyricsfileError(
                                "'lines' must be a sequence",
                                linesNode.line,
                                linesNode.column,
                            )
                        )
                else ->
                    return LyricsfileParseResult.Failure(
                        LyricsfileError(
                            "'lines' must be a sequence",
                            linesNode.line,
                            linesNode.column,
                        )
                    )
            }

        if (metadata.instrumental) {
            if (rawLines.isNotEmpty() || !plainText.isNullOrBlank()) {
                warnings += LyricsfileWarning.InstrumentalHasContent
            }
            return LyricsfileParseResult.Success(
                document =
                    LyricsDocument(
                        version = version,
                        metadata = metadata,
                        lines = emptyList(),
                        plainText = null,
                        type = LyricsType.Plain,
                    ),
                warnings = warnings,
            )
        }

        var nextId = 1L
        val parsedLines = mutableListOf<LyricLineEntry>()
        rawLines.forEachIndexed { index, item ->
            val map = item as? YamlReader.YamlNode.Mapping
            if (map == null) {
                warnings += LyricsfileWarning.InvalidLine(index, "Line item is not a mapping")
                return@forEachIndexed
            }
            val startMs = (map.entries["start_ms"] as? YamlReader.YamlNode.Scalar)?.asLongOrNull()
            if (startMs == null || startMs < 0) {
                warnings +=
                    LyricsfileWarning.InvalidLine(
                        index,
                        "Missing or negative 'start_ms' timestamp",
                    )
                return@forEachIndexed
            }
            val lineText =
                (map.entries["text"] as? YamlReader.YamlNode.Scalar)?.asStringOrNull().orEmpty()
            var endMs = (map.entries["end_ms"] as? YamlReader.YamlNode.Scalar)?.asLongOrNull()
            if (endMs != null && endMs < startMs) {
                warnings += LyricsfileWarning.EndBeforeStart(index, wordIndex = null)
                endMs = null
            }

            val wordsNode = map.entries["words"] as? YamlReader.YamlNode.Sequence
            val segments =
                if (wordsNode == null) {
                    emptyList()
                } else {
                    val built = mutableListOf<LyricSegment>()
                    wordsNode.items.forEachIndexed { wIdx, wordItem ->
                        val wordMap =
                            wordItem as? YamlReader.YamlNode.Mapping ?: return@forEachIndexed
                        val wStart =
                            (wordMap.entries["start_ms"] as? YamlReader.YamlNode.Scalar)
                                ?.asLongOrNull()
                        if (wStart == null || wStart < 0) {
                            warnings += LyricsfileWarning.NegativeTimestamp(index, wIdx)
                            return@forEachIndexed
                        }
                        val wText =
                            (wordMap.entries["text"] as? YamlReader.YamlNode.Scalar)
                                ?.asStringOrNull()
                                .orEmpty()
                        var wEnd =
                            (wordMap.entries["end_ms"] as? YamlReader.YamlNode.Scalar)
                                ?.asLongOrNull()
                        if (wEnd != null && wEnd < wStart) {
                            warnings += LyricsfileWarning.EndBeforeStart(index, wIdx)
                            wEnd = null
                        }
                        built +=
                            LyricSegment(
                                id = nextId++,
                                text = wText,
                                startMs = wStart,
                                endMs = wEnd,
                            )
                    }
                    built.sortedBy { it.startMs }
                }

            if (segments.isNotEmpty()) {
                val joined = segments.joinToString(separator = "") { it.text }.trim()
                if (joined != lineText.trim()) {
                    warnings += LyricsfileWarning.WordsTextMismatch(index)
                }
            }

            parsedLines +=
                LyricLineEntry(
                    id = nextId++,
                    text = lineText,
                    startMs = startMs,
                    endMs = endMs,
                    segments = segments,
                )
        }

        val sortedLines = parsedLines.sortedBy { it.startMs }
        val finalLines =
            if (sortedLines.isEmpty() && !plainText.isNullOrBlank()) {
                plainText.lines().map { LyricLineEntry(id = nextId++, text = it) }
            } else {
                sortedLines
            }
        val detectedType =
            when {
                sortedLines.any { it.hasWordTimings } -> LyricsType.WordSynced
                sortedLines.isNotEmpty() -> LyricsType.LineSynced
                else -> LyricsType.Plain
            }

        return LyricsfileParseResult.Success(
            document =
                LyricsDocument(
                    version = version,
                    metadata = metadata,
                    lines = finalLines,
                    plainText = plainText,
                    type = detectedType,
                ),
            warnings = warnings,
        )
    }

    /** Fast helper for playback consumers (`SongLyrics.parse`). */
    fun toLrcLines(yaml: String): List<LrcLine>? =
        when (val result = parse(yaml, strictVersion = true)) {
            is LyricsfileParseResult.Failure -> null
            is LyricsfileParseResult.Success ->
                result.document.toLrcLines().takeIf { it.isNotEmpty() }
        }

    /** Serializes [document] as a clean Lyricsfile 1.0 YAML document. */
    fun write(document: LyricsDocument): String = buildString {
        append("version: ").append(yamlDoubleQuoted(SPEC_VERSION)).append('\n')
        append("metadata:\n")
        append("  title: ").append(yamlScalar(document.metadata.title)).append('\n')
        append("  artist: ").append(yamlScalar(document.metadata.artist)).append('\n')
        document.metadata.album
            ?.takeIf { it.isNotBlank() }
            ?.let {
                append("  album: ").append(yamlScalar(it)).append('\n')
            }
        document.metadata.durationMs
            ?.takeIf { it >= 0 }
            ?.let {
                append("  duration_ms: ").append(it).append('\n')
            }
        document.metadata.language
            ?.takeIf { it.isNotBlank() }
            ?.let {
                append("  language: ").append(yamlScalar(it)).append('\n')
            }
        append("  instrumental: ").append(document.metadata.instrumental).append('\n')

        if (document.metadata.instrumental) {
            return@buildString
        }

        val timedLines =
            if (document.type == LyricsType.Plain) emptyList()
            else document.lines.filter { it.startMs != null }.sortedBy { it.startMs }
        if (timedLines.isNotEmpty()) {
            append("lines:\n")
            timedLines.forEach { line ->
                val lineStart = line.startMs ?: 0L
                val lineText = line.effectiveText()
                append("  - text: ").append(yamlDoubleQuoted(lineText)).append('\n')
                append("    start_ms: ").append(lineStart).append('\n')
                line.endMs
                    ?.takeIf { it >= lineStart }
                    ?.let {
                        append("    end_ms: ").append(it).append('\n')
                    }
                val timedWords =
                    if (document.type == LyricsType.WordSynced) {
                        line.segments.filter { it.startMs != null }.sortedBy { it.startMs }
                    } else {
                        emptyList()
                    }
                if (timedWords.isNotEmpty()) {
                    append("    words:\n")
                    timedWords.forEach { word ->
                        val wStart = word.startMs ?: 0L
                        append("      - text: ").append(yamlDoubleQuoted(word.text)).append('\n')
                        append("        start_ms: ").append(wStart).append('\n')
                        word.endMs
                            ?.takeIf { it >= wStart }
                            ?.let {
                                append("        end_ms: ").append(it).append('\n')
                            }
                    }
                }
            }
        }

        val plain = document.plainText ?: document.toPlainString()
        if (plain.isNotBlank()) {
            append("plain: |\n")
            plain.replace("\r\n", "\n").replace('\r', '\n').lines().forEach { line ->
                append("  ").append(line).append('\n')
            }
        }
    }

    private fun parseMetadata(
        node: YamlReader.YamlNode.Mapping,
        warnings: MutableList<LyricsfileWarning>,
    ): LyricsMetadata {
        if (node.entries.containsKey("offset_ms")) {
            warnings += LyricsfileWarning.UnsupportedOffsetMs
        }
        val title =
            (node.entries["title"] as? YamlReader.YamlNode.Scalar)?.asStringOrNull().orEmpty()
        val artist =
            (node.entries["artist"] as? YamlReader.YamlNode.Scalar)?.asStringOrNull().orEmpty()
        val album = (node.entries["album"] as? YamlReader.YamlNode.Scalar)?.asStringOrNull()
        val rawDuration =
            (node.entries["duration_ms"] as? YamlReader.YamlNode.Scalar)?.asLongOrNull()
        val duration =
            if (rawDuration != null && rawDuration < 0) {
                warnings += LyricsfileWarning.NegativeTimestamp(lineIndex = null, wordIndex = null)
                null
            } else {
                rawDuration
            }
        val language = (node.entries["language"] as? YamlReader.YamlNode.Scalar)?.asStringOrNull()
        val instrumental =
            (node.entries["instrumental"] as? YamlReader.YamlNode.Scalar)?.asBooleanOrNull()
                ?: false
        return LyricsMetadata(
            title = title,
            artist = artist,
            album = album,
            durationMs = duration,
            language = language,
            instrumental = instrumental,
        )
    }

    private fun yamlScalar(value: String): String = yamlDoubleQuoted(value)

    private fun yamlDoubleQuoted(value: String): String = buildString {
        append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                else -> append(ch)
            }
        }
        append('"')
    }
}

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

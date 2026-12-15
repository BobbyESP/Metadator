/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api.format

import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import com.bobbyesp.metadator.lyrics.api.LyricSegment
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import com.bobbyesp.metadator.lyrics.api.LyricsType
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToLong
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource

/**
 * Parses TTML lyrics where `<p>` elements represent lines and `<span>` elements with a `begin`
 * attribute represent timed words or syllables.
 */
object Ttml {
    private val DECIMAL = Regex("""\d+(?:\.\d+)?""")
    private val WHITESPACE = Regex("""\s+""")

    /** Spans that repeat the line in another language or script, rather than being sung. */
    private val NOT_SUNG = setOf("x-translation", "x-roman")

    fun looksLikeTtml(text: String): Boolean {
        val start = text.trimStart()
        return start.startsWith("<?xml") || start.startsWith("<tt")
    }

    /** The lines, as LRC would give them; null when [text] is not XML that can be read. */
    fun parse(text: String): List<LrcLine>? = runCatching {
        val root = builder().parse(InputSource(StringReader(text))).documentElement
        buildList { collectLines(root, this) }.sortedBy { it.timeMs }
    }
        .getOrNull()

    /** Parses [text] into a lossless [LyricsDocument], or null when [text] is not valid TTML. */
    fun parseToDocument(
        text: String,
        fallbackMetadata: LyricsMetadata = LyricsMetadata(),
    ): LyricsDocument? = runCatching {
        val root = builder().parse(InputSource(StringReader(text))).documentElement
        val lang = root.attribute("lang") ?: fallbackMetadata.language
        val lrcLines = buildList { collectLines(root, this) }.sortedBy { it.timeMs }
        var nextId = 1L
        val entries = lrcLines.map { line ->
            val segments =
                if (line.words.isEmpty()) emptyList()
                else {
                    val sorted = line.words.sortedBy { it.timeMs }
                    buildList {
                        val firstStart = sorted.first().start.coerceIn(0, line.text.length)
                        if (firstStart > 0) {
                            add(
                                LyricSegment(
                                    id = nextId++,
                                    text = line.text.substring(0, firstStart),
                                    startMs = line.timeMs,
                                    endMs = sorted.first().timeMs.coerceAtLeast(line.timeMs),
                                )
                            )
                        }
                        sorted.forEachIndexed { idx, word ->
                            val s = word.start.coerceIn(0, line.text.length)
                            val nextS =
                                sorted.getOrNull(idx + 1)?.start?.coerceIn(s, line.text.length)
                                    ?: line.text.length
                            val piece = line.text.substring(s, nextS)
                            if (piece.isNotEmpty()) {
                                add(
                                    LyricSegment(
                                        id = nextId++,
                                        text = piece,
                                        startMs = word.timeMs,
                                        endMs = word.endMs,
                                    )
                                )
                            }
                        }
                    }
                }
            LyricLineEntry(
                id = nextId++,
                text = line.text,
                startMs = line.timeMs,
                endMs = line.endMs,
                segments = segments,
            )
        }
        val type =
            when {
                entries.any { it.hasWordTimings } -> LyricsType.WordSynced
                entries.isNotEmpty() -> LyricsType.LineSynced
                else -> LyricsType.Plain
            }
        LyricsDocument(
            metadata = fallbackMetadata.copy(language = lang),
            lines = entries,
            plainText = entries.joinToString("\n") { it.text }.takeIf { it.isNotBlank() },
            type = type,
        )
    }
        .getOrNull()

    /** Serializes [document] as W3C / Apple Music TTML. */
    fun write(document: LyricsDocument): String = buildString {
        val timedLines =
            if (document.type == LyricsType.Plain || document.metadata.instrumental) emptyList()
            else document.lines.filter { it.startMs != null }.sortedBy { it.startMs }
        val isWord = document.type == LyricsType.WordSynced && timedLines.any { it.hasWordTimings }
        val timingAttr = if (isWord) "Word" else "Line"

        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<tt xmlns=\"http://www.w3.org/ns/ttml\"")
        append(" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"")
        append(" xmlns:itunes=\"http://music.apple.com/lyric-ttml-internal\"")
        append(" itunes:timing=\"").append(timingAttr).append('"')
        document.metadata.language
            ?.takeIf { it.isNotBlank() }
            ?.let { lang ->
                append(" xml:lang=\"").append(escapeXml(lang)).append('"')
            }
        append(">\n")

        val hasTitle = document.metadata.title.isNotBlank()
        val hasArtist = document.metadata.artist.isNotBlank()
        if (hasTitle || hasArtist) {
            append("  <head>\n    <metadata>\n")
            if (hasTitle) {
                append("      <ttm:title>")
                    .append(escapeXml(document.metadata.title))
                    .append("</ttm:title>\n")
            }
            if (hasArtist) {
                append("      <ttm:desc>")
                    .append(escapeXml(document.metadata.artist))
                    .append("</ttm:desc>\n")
            }
            append("    </metadata>\n  </head>\n")
        }

        append("  <body")
        document.metadata.durationMs
            ?.takeIf { it > 0 }
            ?.let { dur ->
                append(" dur=\"").append(formatTime(dur)).append('"')
            }
        append(">\n    <div>\n")

        if (timedLines.isNotEmpty()) {
            timedLines.forEach { line ->
                val start = line.startMs ?: 0L
                append("      <p begin=\"").append(formatTime(start)).append('"')
                line.endMs
                    ?.takeIf { it >= start }
                    ?.let { end ->
                        append(" end=\"").append(formatTime(end)).append('"')
                    }
                append('>')
                val timedWords =
                    if (isWord) line.segments.filter { it.startMs != null }.sortedBy { it.startMs }
                    else emptyList()
                if (timedWords.isNotEmpty()) {
                    line.segments.forEach { seg ->
                        val trimmed = seg.text.trimEnd()
                        val trailing = seg.text.substring(trimmed.length)
                        if (seg.startMs != null && trimmed.isNotEmpty()) {
                            append("<span begin=\"").append(formatTime(seg.startMs)).append('"')
                            seg.endMs
                                ?.takeIf { it >= seg.startMs }
                                ?.let { wEnd ->
                                    append(" end=\"").append(formatTime(wEnd)).append('"')
                                }
                            append('>').append(escapeXml(trimmed)).append("</span>")
                            if (trailing.isNotEmpty()) append(escapeXml(trailing))
                        } else {
                            append(escapeXml(seg.text))
                        }
                    }
                } else {
                    append(escapeXml(line.effectiveText()))
                }
                append("</p>\n")
            }
        } else if (!document.metadata.instrumental) {
            document
                .toPlainString()
                .lines()
                .filter { it.isNotBlank() }
                .forEach { line ->
                    append("      <p>").append(escapeXml(line)).append("</p>\n")
                }
        }

        append("    </div>\n  </body>\n</tt>")
    }

    internal fun formatTime(millis: Long): String {
        val clamped = millis.coerceAtLeast(0L)
        val hours = clamped / 3_600_000L
        val minutes = (clamped % 3_600_000L) / 60_000L
        val seconds = (clamped % 60_000L) / 1_000L
        val ms = clamped % 1_000L
        return if (hours > 0L) {
            "%02d:%02d:%02d.%03d".format(java.util.Locale.ROOT, hours, minutes, seconds, ms)
        } else {
            "%02d:%02d.%03d".format(java.util.Locale.ROOT, minutes, seconds, ms)
        }
    }

    private fun escapeXml(value: String): String =
        buildString(value.length) {
            for (ch in value) {
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&apos;")
                    else -> append(ch)
                }
            }
        }

    /**
     * Parses a TTML clock time (`hh:mm:ss.fff`, `mm:ss.fff`) or offset (`12.5s`, `300ms`, `2m`,
     * `1h`, or bare seconds). Frames and ticks require document rates and are unsupported.
     */
    internal fun parseTime(value: String): Long? {
        val trimmed = value.trim()
        if (':' in trimmed) {
            val parts = trimmed.split(':')
            if (parts.size !in 2..3) return null
            val seconds =
                parts.fold(0.0) { total, part -> total * 60 + (number(part) ?: return null) }
            return (seconds * 1000).roundToLong()
        }
        val unit = trimmed.takeLastWhile { it.isLetter() }
        val amount = number(trimmed.dropLast(unit.length)) ?: return null
        val millis =
            when (unit) {
                "",
                "s" -> 1000.0

                "ms" -> 1.0
                "m" -> 60_000.0
                "h" -> 3_600_000.0
                else -> return null
            }
        return (amount * millis).roundToLong()
    }

    private fun number(text: String): Double? = text.takeIf { DECIMAL.matches(it) }?.toDouble()

    /**
     * Builds an XML parser with DTDs and external entities disabled because lyrics tags come from
     * untrusted files and could otherwise trigger XXE file or network access. Feature flags are
     * applied best-effort since XML parser implementations (including Android's) throw on
     * unsupported features.
     */
    private fun builder() =
        DocumentBuilderFactory.newInstance()
            .apply {
                isNamespaceAware = true
                isExpandEntityReferences = false
                listOf(
                        "http://apache.org/xml/features/disallow-doctype-decl" to true,
                        "http://xml.org/sax/features/external-general-entities" to false,
                        "http://xml.org/sax/features/external-parameter-entities" to false,
                    )
                    .forEach { (feature, enabled) -> runCatching { setFeature(feature, enabled) } }
            }
            .newDocumentBuilder()
            // Suppress default stderr logging because malformed XML simply returns null.
            .apply { setErrorHandler(null) }

    private fun collectLines(element: Element, into: MutableList<LrcLine>) {
        if (element.name == "p") {
            readLine(element)?.let(into::add)
            return
        }
        element.children().filterIsInstance<Element>().forEach { collectLines(it, into) }
    }

    private fun readLine(paragraph: Element): LrcLine? {
        val begin = paragraph.time("begin") ?: return null
        val line = LineBuilder()
        line.read(paragraph)
        return LrcLine(begin, line.text.toString().trimEnd(), line.words, paragraph.time("end"))
    }

    private class LineBuilder {
        val text = StringBuilder()
        val words = mutableListOf<LrcWord>()

        fun read(element: Element) {
            element.children().forEach { child ->
                when {
                    child.nodeType == Node.TEXT_NODE || child.nodeType == Node.CDATA_SECTION_NODE ->
                        append(child.nodeValue.orEmpty())

                    child !is Element -> Unit
                    child.name == "br" -> append(" ")
                    child.attribute("role") in NOT_SUNG -> Unit
                    else -> {
                        val begin = child.time("begin")
                        // A span with no time of its own only groups the ones inside it.
                        if (child.name != "span" || begin == null) {
                            read(child)
                        } else {
                            val range = append(child.textContent.orEmpty())
                            if (range != null) {
                                words +=
                                    LrcWord(begin, child.time("end"), range.first, range.second)
                            }
                        }
                    }
                }
            }
        }

        /**
         * Appends [raw] with XML whitespace collapsed and returns its `[start, end)` range in
         * [text], or null if it contained only whitespace.
         */
        private fun append(raw: String): Pair<Int, Int>? {
            var piece = raw.replace(WHITESPACE, " ")
            if (text.isEmpty() || text.last() == ' ') piece = piece.trimStart()
            val start = text.length + (piece.length - piece.trimStart().length)
            val end = text.length + piece.trimEnd().length
            text.append(piece)
            return if (end > start) start to end else null
        }
    }

    private val Element.name: String
        get() = localName ?: tagName.substringAfter(':')

    private fun Element.children(): List<Node> = List(childNodes.length) { childNodes.item(it) }

    /** An attribute by its local name, whatever prefix the document gave its namespace. */
    private fun Element.attribute(name: String): String? {
        for (index in 0 until attributes.length) {
            val attribute = attributes.item(index)
            val local = attribute.localName ?: attribute.nodeName.substringAfter(':')
            if (local == name) return attribute.nodeValue
        }
        return null
    }

    private fun Element.time(name: String): Long? = attribute(name)?.let(::parseTime)
}

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.review

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.bobbyesp.metadator.lyrics.api.LyricsFormat

internal data class CodeHighlightPalette(
    val keyword: Color,
    val timestamp: Color,
    val wordTimestamp: Color,
    val stringValue: Color,
    val numberValue: Color,
    val comment: Color,
    val tag: Color,
)

/**
 * Lightweight syntax highlighter for LRC, Enhanced LRC, TTML, and Lyricsfile YAML.
 *
 * Literal `}` and `]` characters are escaped throughout every regex for Android's ICU engine.
 */
internal object RawCodeHighlight {
    private const val MAX_HIGHLIGHT_CHARS = 120_000

    private val LRC_META_LINE = Regex("""^(\[[a-zA-Z]+:)(.*)(\])$""", RegexOption.MULTILINE)
    private val LRC_LINE_TIME = Regex("""\[(\d{1,3}:\d{2}(?:[.:]\d{1,3})?)\]""")
    private val LRC_WORD_TIME = Regex("""<(\d{1,3}:\d{2}(?:[.:]\d{1,3})?)>""")

    private val YAML_COMMENT = Regex("""^\s*#.*$""", RegexOption.MULTILINE)
    private val YAML_KEY =
        Regex("""^(\s*(?:-\s+)*)([A-Za-z_][\w-]*)(\s*:)""", RegexOption.MULTILINE)
    private val YAML_NUMBER = Regex(""":\s+(-?\d+)\b""")
    private val YAML_BOOL = Regex(""":\s+(true|false|null)\b""")
    private val YAML_STRING = Regex(""""(?:[^"\\]|\\.)*"|'(?:[^']|'')*'""")

    private val XML_TAG = Regex("""</?[A-Za-z_:][\w:.-]*|/?\s*>""")
    private val XML_ATTR = Regex("""\s([A-Za-z_:][\w:.-]*)=("[^"]*")""")

    fun highlight(
        text: String,
        format: LyricsFormat,
        palette: CodeHighlightPalette,
    ): AnnotatedString {
        if (text.isEmpty() || text.length > MAX_HIGHLIGHT_CHARS) {
            return AnnotatedString(text)
        }
        return buildAnnotatedString {
            append(text)
            when (format) {
                LyricsFormat.StandardLrc,
                LyricsFormat.EnhancedLrc -> highlightLrc(text, palette)
                LyricsFormat.Lyricsfile -> highlightYaml(text, palette)
                LyricsFormat.Ttml -> highlightTtml(text, palette)
                LyricsFormat.Plain -> Unit
            }
        }
    }

    private fun AnnotatedString.Builder.highlightLrc(
        text: String,
        palette: CodeHighlightPalette,
    ) {
        LRC_META_LINE.findAll(text).forEach { m ->
            addStyle(
                SpanStyle(color = palette.keyword, fontWeight = FontWeight.SemiBold),
                m.range.first,
                m.range.last + 1,
            )
        }
        LRC_LINE_TIME.findAll(text).forEach { m ->
            addStyle(
                SpanStyle(color = palette.timestamp, fontWeight = FontWeight.SemiBold),
                m.range.first,
                m.range.last + 1,
            )
        }
        LRC_WORD_TIME.findAll(text).forEach { m ->
            addStyle(
                SpanStyle(color = palette.wordTimestamp, fontWeight = FontWeight.Medium),
                m.range.first,
                m.range.last + 1,
            )
        }
    }

    private fun AnnotatedString.Builder.highlightYaml(
        text: String,
        palette: CodeHighlightPalette,
    ) {
        YAML_KEY.findAll(text).forEach { m ->
            val keyGroup = m.groups[2] ?: return@forEach
            addStyle(
                SpanStyle(color = palette.keyword, fontWeight = FontWeight.SemiBold),
                keyGroup.range.first,
                keyGroup.range.last + 1,
            )
        }
        YAML_NUMBER.findAll(text).forEach { m ->
            val num = m.groups[1] ?: return@forEach
            addStyle(
                SpanStyle(color = palette.numberValue, fontWeight = FontWeight.Medium),
                num.range.first,
                num.range.last + 1,
            )
        }
        YAML_BOOL.findAll(text).forEach { m ->
            val b = m.groups[1] ?: return@forEach
            addStyle(
                SpanStyle(color = palette.timestamp, fontWeight = FontWeight.Medium),
                b.range.first,
                b.range.last + 1,
            )
        }
        YAML_STRING.findAll(text).forEach { m ->
            addStyle(SpanStyle(color = palette.stringValue), m.range.first, m.range.last + 1)
        }
        YAML_COMMENT.findAll(text).forEach { m ->
            addStyle(SpanStyle(color = palette.comment), m.range.first, m.range.last + 1)
        }
    }

    private fun AnnotatedString.Builder.highlightTtml(
        text: String,
        palette: CodeHighlightPalette,
    ) {
        XML_TAG.findAll(text).forEach { m ->
            addStyle(
                SpanStyle(color = palette.tag, fontWeight = FontWeight.SemiBold),
                m.range.first,
                m.range.last + 1,
            )
        }
        XML_ATTR.findAll(text).forEach { m ->
            val attr = m.groups[1]
            val value = m.groups[2]
            if (attr != null) {
                addStyle(
                    SpanStyle(color = palette.keyword),
                    attr.range.first,
                    attr.range.last + 1,
                )
            }
            if (value != null) {
                val color =
                    if (attr?.value == "begin" || attr?.value == "end" || attr?.value == "dur") {
                        palette.timestamp
                    } else {
                        palette.stringValue
                    }
                addStyle(SpanStyle(color = color), value.range.first, value.range.last + 1)
            }
        }
    }
}

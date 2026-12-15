/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api.format.yaml

/**
 * Safe pure-Kotlin YAML 1.2 subset parser tailored to the Lyricsfile 1.0 Draft Specification.
 *
 * Enforces Section 10 invariants: UTF-8 single document, no custom tags, no anchors or aliases,
 * strict duplicate-key rejection, and bounded document size and nesting depth.
 */
internal object YamlReader {
    private const val MAX_BYTES = 4 * 1024 * 1024
    internal const val MAX_DEPTH = 16

    sealed interface YamlNode {
        val line: Int
        val column: Int

        data class Mapping(
            val entries: Map<String, YamlNode>,
            override val line: Int,
            override val column: Int,
        ) : YamlNode

        data class Sequence(
            val items: List<YamlNode>,
            override val line: Int,
            override val column: Int,
        ) : YamlNode

        data class Scalar(
            val raw: String,
            val style: ScalarStyle,
            override val line: Int,
            override val column: Int,
        ) : YamlNode {
            fun asStringOrNull(): String? =
                when (style) {
                    ScalarStyle.Quoted -> raw
                    ScalarStyle.Plain -> if (isNullScalar(raw)) null else raw
                }

            fun asIntOrNull(): Int? = if (style == ScalarStyle.Plain) raw.toIntOrNull() else null

            fun asLongOrNull(): Long? = if (style == ScalarStyle.Plain) raw.toLongOrNull() else null

            fun asBooleanOrNull(): Boolean? {
                if (style != ScalarStyle.Plain) return null
                return when (raw.lowercase()) {
                    "true" -> true
                    "false" -> false
                    else -> null
                }
            }
        }
    }

    enum class ScalarStyle {
        Plain,
        Quoted,
    }

    sealed interface YamlResult {
        data class Success(val root: YamlNode) : YamlResult

        data class Error(val message: String, val line: Int, val column: Int) : YamlResult
    }

    internal class ParseException(message: String, val line: Int, val column: Int) :
        Exception(message)

    internal data class Line(val number: Int, val raw: String, val indent: Int, val trimmed: String)

    fun parse(input: String): YamlResult {
        if (input.toByteArray(Charsets.UTF_8).size > MAX_BYTES) {
            return YamlResult.Error("Document exceeds maximum size of 4 MB", 1, 1)
        }
        val cleanInput = input.removePrefix("\uFEFF")
        val rawLines = cleanInput.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val lines = rawLines.mapIndexed { idx, raw ->
            var indent = 0
            while (indent < raw.length && raw[indent] == ' ') indent++
            if (indent < raw.length && raw[indent] == '\t') {
                return YamlResult.Error(
                    "Tabs cannot be used for YAML indentation",
                    idx + 1,
                    indent + 1,
                )
            }
            Line(idx + 1, raw, indent, raw.substring(indent))
        }

        return try {
            val parser = YamlParser(lines)
            val root = parser.parseDocument()
            YamlResult.Success(root)
        } catch (e: ParseException) {
            YamlResult.Error(e.message ?: "Invalid YAML", e.line, e.column)
        }
    }

    internal data class KeySplit(val key: String, val valuePart: String, val valueStartOffset: Int)

    internal fun looksLikeMappingEntry(trimmed: String): Boolean {
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return false
        return findMappingColonIndex(trimmed) > 0
    }

    internal fun splitMappingKey(trimmed: String, lineNum: Int, baseCol: Int): KeySplit {
        val colonIdx = findMappingColonIndex(trimmed)
        if (colonIdx <= 0) {
            throw ParseException("Expected mapping key", lineNum, baseCol)
        }
        val rawKey = trimmed.substring(0, colonIdx).trimEnd()
        val key =
            when {
                rawKey.startsWith("\"") -> parseQuotedScalar(rawKey, lineNum, baseCol)
                rawKey.startsWith("'") -> parseQuotedScalar(rawKey, lineNum, baseCol)
                else -> rawKey
            }
        if (key.isEmpty() && !rawKey.startsWith("\"") && !rawKey.startsWith("'")) {
            throw ParseException("Empty mapping key", lineNum, baseCol)
        }
        val afterColon = trimmed.substring(colonIdx + 1)
        val leadingSpaces = afterColon.takeWhile { it == ' ' }.length
        val valuePart = afterColon.substring(leadingSpaces)
        return KeySplit(key, valuePart, colonIdx + 1 + leadingSpaces)
    }

    internal fun findMappingColonIndex(text: String): Int {
        var i = 0
        var quote: Char? = null
        while (i < text.length) {
            val c = text[i]
            if (quote != null) {
                if (quote == '"' && c == '\\') {
                    i += 2
                    continue
                }
                if (c == quote) {
                    if (quote == '\'' && i + 1 < text.length && text[i + 1] == '\'') {
                        i += 2
                        continue
                    }
                    quote = null
                }
                i++
                continue
            }
            when (c) {
                '"',
                '\'' -> if (i == 0) quote = c
                '{',
                '[' -> return -1
                '#' -> if (i == 0 || text[i - 1] == ' ') return -1
                ':' -> if (i + 1 == text.length || text[i + 1] == ' ') return i
            }
            i++
        }
        return -1
    }

    internal fun parseScalarText(raw: String, lineNum: Int, col: Int): YamlNode.Scalar {
        if (raw.startsWith("\"") || raw.startsWith("'")) {
            return YamlNode.Scalar(
                parseQuotedScalar(raw, lineNum, col),
                ScalarStyle.Quoted,
                lineNum,
                col,
            )
        }
        val clean = stripInlineComment(raw).trimEnd()
        return YamlNode.Scalar(clean, ScalarStyle.Plain, lineNum, col)
    }

    internal fun parseQuotedScalar(raw: String, lineNum: Int, col: Int): String {
        val quote = raw.first()
        val out = StringBuilder()
        var i = 1
        while (i < raw.length) {
            val c = raw[i++]
            if (quote == '"') {
                when (c) {
                    '"' -> {
                        val trailing = raw.substring(i).trim()
                        if (trailing.isNotEmpty() && !trailing.startsWith("#")) {
                            throw ParseException(
                                "Unexpected trailing text after quoted string",
                                lineNum,
                                col + i,
                            )
                        }
                        return out.toString()
                    }

                    '\\' -> {
                        if (i >= raw.length) {
                            throw ParseException("Unterminated escape sequence", lineNum, col + i)
                        }
                        when (val esc = raw[i++]) {
                            '0' -> out.append('\u0000')
                            'a' -> out.append('\u0007')
                            'b' -> out.append('\b')
                            't',
                            '\t' -> out.append('\t')
                            'n' -> out.append('\n')
                            'v' -> out.append('\u000B')
                            'f' -> out.append('\u000C')
                            'r' -> out.append('\r')
                            'e' -> out.append('\u001B')
                            ' ' -> out.append(' ')
                            '"' -> out.append('"')
                            '/' -> out.append('/')
                            '\\' -> out.append('\\')
                            'N' -> out.append('\u0085')
                            '_' -> out.append('\u00A0')
                            'x' -> {
                                if (i + 2 > raw.length) {
                                    throw ParseException("Invalid hex escape", lineNum, col + i)
                                }
                                val code =
                                    raw.substring(i, i + 2).toIntOrNull(16)
                                        ?: throw ParseException(
                                            "Invalid hex escape",
                                            lineNum,
                                            col + i,
                                        )
                                out.append(code.toChar())
                                i += 2
                            }
                            'u' -> {
                                if (i + 4 > raw.length) {
                                    throw ParseException("Invalid unicode escape", lineNum, col + i)
                                }
                                val code =
                                    raw.substring(i, i + 4).toIntOrNull(16)
                                        ?: throw ParseException(
                                            "Invalid unicode escape",
                                            lineNum,
                                            col + i,
                                        )
                                out.append(code.toChar())
                                i += 4
                            }
                            'U' -> {
                                if (i + 8 > raw.length) {
                                    throw ParseException("Invalid unicode escape", lineNum, col + i)
                                }
                                val cp =
                                    raw.substring(i, i + 8).toIntOrNull(16)
                                        ?: throw ParseException(
                                            "Invalid unicode escape",
                                            lineNum,
                                            col + i,
                                        )
                                out.append(Character.toChars(cp))
                                i += 8
                            }
                            else ->
                                throw ParseException(
                                    "Unsupported escape '\\$esc'",
                                    lineNum,
                                    col + i,
                                )
                        }
                    }

                    else -> out.append(c)
                }
            } else {
                if (c == '\'') {
                    if (i < raw.length && raw[i] == '\'') {
                        out.append('\'')
                        i++
                    } else {
                        val trailing = raw.substring(i).trim()
                        if (trailing.isNotEmpty() && !trailing.startsWith("#")) {
                            throw ParseException(
                                "Unexpected trailing text after quoted string",
                                lineNum,
                                col + i,
                            )
                        }
                        return out.toString()
                    }
                } else {
                    out.append(c)
                }
            }
        }
        throw ParseException("Unterminated quoted string", lineNum, col)
    }

    internal fun stripInlineComment(raw: String): String {
        for (i in raw.indices) {
            if (raw[i] == '#' && (i == 0 || raw[i - 1] == ' ')) {
                return raw.substring(0, i)
            }
        }
        return raw
    }

    internal fun checkForbiddenPrefix(trimmed: String, line: Int, col: Int) {
        if (trimmed.startsWith("!") || trimmed.startsWith("&") || trimmed.startsWith("*")) {
            throw ParseException(
                "Custom YAML tags, anchors, and aliases are not supported",
                line,
                col,
            )
        }
    }

    internal fun isDocStart(trimmed: String): Boolean =
        trimmed == "---" || trimmed.startsWith("--- ")

    internal fun isDocEnd(trimmed: String): Boolean = trimmed == "..." || trimmed.startsWith("... ")

    internal fun isNullScalar(raw: String): Boolean =
        raw.isEmpty() || raw == "~" || raw.equals("null", ignoreCase = true)
}

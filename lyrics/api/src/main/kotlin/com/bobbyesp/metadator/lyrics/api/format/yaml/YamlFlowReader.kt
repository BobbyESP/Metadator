/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api.format.yaml

import com.bobbyesp.metadator.lyrics.api.format.yaml.YamlReader.MAX_DEPTH
import com.bobbyesp.metadator.lyrics.api.format.yaml.YamlReader.ParseException
import com.bobbyesp.metadator.lyrics.api.format.yaml.YamlReader.ScalarStyle
import com.bobbyesp.metadator.lyrics.api.format.yaml.YamlReader.YamlNode

internal class YamlFlowReader(
    private val src: String,
    private val lineNum: Int,
    private val baseCol: Int,
    private val baseDepth: Int,
) {
    private var pos = 0

    fun readMapping(): YamlNode.Mapping {
        val startCol = baseCol + pos
        expect('{')
        val entries = linkedMapOf<String, YamlNode>()
        skipWs()
        if (peek() == '}') {
            pos++
            return YamlNode.Mapping(entries, lineNum, startCol)
        }
        while (true) {
            skipWs()
            val keyCol = baseCol + pos
            val key = readFlowKey()
            if (entries.containsKey(key)) {
                throw ParseException("Duplicate key '$key'", lineNum, keyCol)
            }
            skipWs()
            expect(':')
            skipWs()
            val value = readFlowValue(baseDepth + 1)
            entries[key] = value
            skipWs()
            when (peek()) {
                ',' -> {
                    pos++
                    skipWs()
                    if (peek() == '}') {
                        pos++
                        break
                    }
                }

                '}' -> {
                    pos++
                    break
                }

                else ->
                    throw ParseException(
                        "Expected ',' or '}' in flow mapping",
                        lineNum,
                        baseCol + pos,
                    )
            }
        }
        return YamlNode.Mapping(entries, lineNum, startCol)
    }

    fun readSequence(): YamlNode.Sequence {
        val startCol = baseCol + pos
        expect('[')
        val items = mutableListOf<YamlNode>()
        skipWs()
        if (peek() == ']') {
            pos++
            return YamlNode.Sequence(items, lineNum, startCol)
        }
        while (true) {
            skipWs()
            items += readFlowValue(baseDepth + 1)
            skipWs()
            when (peek()) {
                ',' -> {
                    pos++
                    skipWs()
                    if (peek() == ']') {
                        pos++
                        break
                    }
                }

                ']' -> {
                    pos++
                    break
                }

                else ->
                    throw ParseException(
                        "Expected ',' or ']' in flow sequence",
                        lineNum,
                        baseCol + pos,
                    )
            }
        }
        return YamlNode.Sequence(items, lineNum, startCol)
    }

    fun expectEnd() {
        skipWs()
        if (pos < src.length && src[pos] != '#') {
            throw ParseException(
                "Unexpected trailing characters after flow collection",
                lineNum,
                baseCol + pos,
            )
        }
    }

    private fun readFlowKey(): String =
        when (peek()) {
            '"' -> readDoubleQuoted()
            '\'' -> readSingleQuoted()
            else -> {
                val start = pos
                while (pos < src.length && src[pos] != ':' && src[pos] != ',' && src[pos] != '}') {
                    pos++
                }
                val raw = src.substring(start, pos).trim()
                if (raw.isEmpty()) {
                    throw ParseException("Empty mapping key", lineNum, baseCol + start)
                }
                raw
            }
        }

    private fun readFlowValue(depth: Int): YamlNode {
        if (depth > MAX_DEPTH) {
            throw ParseException("Maximum YAML nesting depth exceeded", lineNum, baseCol + pos)
        }
        skipWs()
        val col = baseCol + pos
        if (pos >= src.length) {
            throw ParseException("Unexpected end of flow collection", lineNum, col)
        }
        val ch = src[pos]
        if (ch == '!' || ch == '&' || ch == '*') {
            throw ParseException(
                "Custom YAML tags, anchors, and aliases are not allowed",
                lineNum,
                col,
            )
        }
        return when (ch) {
            '{' -> readMapping()
            '[' -> readSequence()
            '"' -> YamlNode.Scalar(readDoubleQuoted(), ScalarStyle.Quoted, lineNum, col)
            '\'' -> YamlNode.Scalar(readSingleQuoted(), ScalarStyle.Quoted, lineNum, col)
            else -> {
                val start = pos
                while (pos < src.length && src[pos] != ',' && src[pos] != '}' && src[pos] != ']') {
                    pos++
                }
                val raw = src.substring(start, pos).trim()
                YamlNode.Scalar(raw, ScalarStyle.Plain, lineNum, col)
            }
        }
    }

    private fun readDoubleQuoted(): String {
        val startCol = baseCol + pos
        expect('"')
        val out = StringBuilder()
        while (pos < src.length) {
            val c = src[pos++]
            when (c) {
                '"' -> return out.toString()
                '\\' -> out.append(readDoubleQuoteEscape(lineNum, baseCol + pos))
                else -> out.append(c)
            }
        }
        throw ParseException("Unterminated double-quoted string", lineNum, startCol)
    }

    private fun readDoubleQuoteEscape(line: Int, col: Int): String {
        if (pos >= src.length) throw ParseException("Unterminated escape sequence", line, col)
        val esc = src[pos++]
        return when (esc) {
            '0' -> "\u0000"
            'a' -> "\u0007"
            'b' -> "\b"
            't',
            '\t' -> "\t"
            'n' -> "\n"
            'v' -> "\u000B"
            'f' -> "\u000C"
            'r' -> "\r"
            'e' -> "\u001B"
            ' ' -> " "
            '"' -> "\""
            '/' -> "/"
            '\\' -> "\\"
            'N' -> "\u0085"
            '_' -> "\u00A0"
            'x' -> readHexChar(2, line, col)
            'u' -> readHexChar(4, line, col)
            'U' -> readHexCodePoint(line, col)
            else -> throw ParseException("Unsupported escape '\\$esc'", line, col)
        }
    }

    private fun readHexChar(digits: Int, line: Int, col: Int): String {
        if (pos + digits > src.length) {
            throw ParseException("Invalid hex escape", line, col)
        }
        val hex = src.substring(pos, pos + digits)
        pos += digits
        val code = hex.toIntOrNull(16) ?: throw ParseException("Invalid hex escape", line, col)
        return code.toChar().toString()
    }

    private fun readHexCodePoint(line: Int, col: Int): String {
        if (pos + 8 > src.length) throw ParseException("Invalid unicode escape", line, col)
        val hex = src.substring(pos, pos + 8)
        pos += 8
        val cp = hex.toIntOrNull(16) ?: throw ParseException("Invalid unicode escape", line, col)
        return String(Character.toChars(cp))
    }

    private fun readSingleQuoted(): String {
        val startCol = baseCol + pos
        expect('\'')
        val out = StringBuilder()
        while (pos < src.length) {
            val c = src[pos++]
            if (c == '\'') {
                if (pos < src.length && src[pos] == '\'') {
                    out.append('\'')
                    pos++
                } else {
                    return out.toString()
                }
            } else {
                out.append(c)
            }
        }
        throw ParseException("Unterminated single-quoted string", lineNum, startCol)
    }

    private fun skipWs() {
        while (pos < src.length && src[pos] == ' ') pos++
    }

    private fun peek(): Char? = src.getOrNull(pos)

    private fun expect(expected: Char) {
        if (pos >= src.length || src[pos] != expected) {
            throw ParseException("Expected '$expected'", lineNum, baseCol + pos)
        }
        pos++
    }
}

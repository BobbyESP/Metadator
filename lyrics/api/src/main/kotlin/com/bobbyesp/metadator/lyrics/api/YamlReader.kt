/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api

/**
 * Safe pure-Kotlin YAML 1.2 subset parser tailored to the Lyricsfile 1.0 Draft Specification.
 *
 * Enforces Section 10 invariants: UTF-8 single document, no custom tags, no anchors or aliases,
 * strict duplicate-key rejection, and bounded document size and nesting depth.
 */
internal object YamlReader {
    private const val MAX_BYTES = 4 * 1024 * 1024
    private const val MAX_DEPTH = 16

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

    private class ParseException(message: String, val line: Int, val column: Int) :
        Exception(message)

    private data class Line(val number: Int, val raw: String, val indent: Int, val trimmed: String)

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
            val parser = Parser(lines)
            val root = parser.parseDocument()
            YamlResult.Success(root)
        } catch (e: ParseException) {
            YamlResult.Error(e.message ?: "Invalid YAML", e.line, e.column)
        }
    }

    private class Parser(private val lines: List<Line>) {
        private var index = 0
        private var seenContentDoc = false

        fun parseDocument(): YamlNode {
            skipBlankAndComments()
            if (index >= lines.size) {
                throw ParseException("Empty YAML document", 1, 1)
            }
            if (isDocStart(lines[index].trimmed)) {
                seenContentDoc = true
                index++
                skipBlankAndComments()
            }
            if (index >= lines.size || isDocEnd(lines[index].trimmed)) {
                throw ParseException("Empty YAML document", lines.getOrNull(index)?.number ?: 1, 1)
            }
            val firstIndent = lines[index].indent
            val node = parseBlockNode(firstIndent, depth = 0)
            skipBlankAndComments()
            if (index < lines.size) {
                val trailing = lines[index]
                if (isDocEnd(trailing.trimmed)) {
                    index++
                    skipBlankAndComments()
                }
                if (index < lines.size) {
                    val next = lines[index]
                    if (isDocStart(next.trimmed) || seenContentDoc) {
                        throw ParseException(
                            "Multiple YAML documents are not supported",
                            next.number,
                            1,
                        )
                    }
                    throw ParseException(
                        "Unexpected trailing content at top level",
                        next.number,
                        next.indent + 1,
                    )
                }
            }
            return node
        }

        private fun skipBlankAndComments() {
            while (index < lines.size) {
                val line = lines[index]
                if (line.trimmed.isEmpty() || line.trimmed.startsWith("#")) {
                    index++
                } else {
                    break
                }
            }
        }

        private fun parseBlockNode(expectedIndent: Int, depth: Int): YamlNode {
            if (depth > MAX_DEPTH) {
                val cur = lines[index]
                throw ParseException(
                    "Maximum YAML nesting depth exceeded",
                    cur.number,
                    cur.indent + 1,
                )
            }
            skipBlankAndComments()
            if (index >= lines.size) {
                val lastLine = lines.lastOrNull()?.number ?: 1
                throw ParseException("Unexpected end of YAML document", lastLine, 1)
            }
            val line = lines[index]
            checkForbiddenPrefix(line.trimmed, line.number, line.indent + 1)
            if (isDocStart(line.trimmed) || isDocEnd(line.trimmed)) {
                throw ParseException("Unexpected document marker", line.number, 1)
            }
            return when {
                line.trimmed.startsWith("-") &&
                    (line.trimmed.length == 1 || line.trimmed[1] == ' ') ->
                    parseBlockSequence(line.indent, depth)

                line.trimmed.startsWith("{") -> {
                    val col = line.indent + 1
                    val node = parseFlowMapping(line.trimmed, line.number, col, depth)
                    index++
                    node
                }

                line.trimmed.startsWith("[") -> {
                    val col = line.indent + 1
                    val node = parseFlowSequence(line.trimmed, line.number, col, depth)
                    index++
                    node
                }

                looksLikeMappingEntry(line.trimmed) -> parseBlockMapping(line.indent, depth)

                else -> {
                    val scalar = parseScalarText(line.trimmed, line.number, line.indent + 1)
                    index++
                    scalar
                }
            }
        }

        private fun parseBlockSequence(seqIndent: Int, depth: Int): YamlNode.Sequence {
            if (depth > MAX_DEPTH) {
                val cur = lines[index]
                throw ParseException(
                    "Maximum YAML nesting depth exceeded",
                    cur.number,
                    cur.indent + 1,
                )
            }
            val startLine = lines[index]
            val items = mutableListOf<YamlNode>()
            while (true) {
                skipBlankAndComments()
                if (index >= lines.size) break
                val line = lines[index]
                if (isDocStart(line.trimmed) || isDocEnd(line.trimmed)) break
                if (line.indent < seqIndent) break
                if (line.indent > seqIndent) {
                    throw ParseException(
                        "Unexpected indentation inside sequence",
                        line.number,
                        line.indent + 1,
                    )
                }
                if (!(line.trimmed == "-" || line.trimmed.startsWith("- "))) break

                val afterDash = line.trimmed.substring(1)
                val spacesAfterDash = afterDash.takeWhile { it == ' ' }.length
                val rest = afterDash.substring(spacesAfterDash)
                val itemCol = line.indent + 2 + spacesAfterDash
                index++

                if (rest.isEmpty() || rest.startsWith("#")) {
                    skipBlankAndComments()
                    if (index >= lines.size || lines[index].indent <= seqIndent) {
                        items += YamlNode.Scalar("", ScalarStyle.Plain, line.number, itemCol)
                    } else {
                        items += parseBlockNode(lines[index].indent, depth + 1)
                    }
                } else {
                    checkForbiddenPrefix(rest, line.number, itemCol)
                    val item =
                        when {
                            rest.startsWith("{") ->
                                parseFlowMapping(rest, line.number, itemCol, depth + 1)

                            rest.startsWith("[") ->
                                parseFlowSequence(rest, line.number, itemCol, depth + 1)

                            rest.startsWith("|") || rest.startsWith(">") ->
                                parseBlockScalar(rest, seqIndent, line.number, itemCol)

                            looksLikeMappingEntry(rest) -> {
                                // Inline mapping started after `- `: push synthetic indent frame
                                // via
                                // direct call that continues reading keys at itemCol - 1.
                                parseInlineStartedMapping(
                                    firstLineRest = rest,
                                    firstLineNum = line.number,
                                    mapIndent = itemCol - 1,
                                    depth = depth + 1,
                                )
                            }

                            else -> parseScalarText(rest, line.number, itemCol)
                        }
                    items += item
                }
            }
            return YamlNode.Sequence(items, startLine.number, startLine.indent + 1)
        }

        private fun parseInlineStartedMapping(
            firstLineRest: String,
            firstLineNum: Int,
            mapIndent: Int,
            depth: Int,
        ): YamlNode.Mapping {
            if (depth > MAX_DEPTH) {
                throw ParseException(
                    "Maximum YAML nesting depth exceeded",
                    firstLineNum,
                    mapIndent + 1,
                )
            }
            val entries = linkedMapOf<String, YamlNode>()
            parseMappingLineInto(firstLineRest, firstLineNum, mapIndent, entries, depth)
            readRemainingMappingEntries(mapIndent, entries, depth)
            return YamlNode.Mapping(entries, firstLineNum, mapIndent + 1)
        }

        private fun parseBlockMapping(mapIndent: Int, depth: Int): YamlNode.Mapping {
            if (depth > MAX_DEPTH) {
                val cur = lines[index]
                throw ParseException(
                    "Maximum YAML nesting depth exceeded",
                    cur.number,
                    cur.indent + 1,
                )
            }
            val startLine = lines[index]
            val entries = linkedMapOf<String, YamlNode>()
            readRemainingMappingEntries(mapIndent, entries, depth)
            return YamlNode.Mapping(entries, startLine.number, startLine.indent + 1)
        }

        private fun readRemainingMappingEntries(
            mapIndent: Int,
            entries: MutableMap<String, YamlNode>,
            depth: Int,
        ) {
            while (true) {
                skipBlankAndComments()
                if (index >= lines.size) break
                val line = lines[index]
                if (isDocStart(line.trimmed) || isDocEnd(line.trimmed)) break
                if (line.indent < mapIndent) break
                if (line.indent > mapIndent) {
                    throw ParseException(
                        "Unexpected indentation inside mapping",
                        line.number,
                        line.indent + 1,
                    )
                }
                if (line.trimmed == "-" || line.trimmed.startsWith("- ")) break
                if (!looksLikeMappingEntry(line.trimmed)) {
                    throw ParseException(
                        "Expected mapping key-value pair",
                        line.number,
                        line.indent + 1,
                    )
                }
                index++
                parseMappingLineInto(line.trimmed, line.number, mapIndent, entries, depth)
            }
        }

        private fun parseMappingLineInto(
            content: String,
            lineNum: Int,
            keyIndent: Int,
            entries: MutableMap<String, YamlNode>,
            depth: Int,
        ) {
            checkForbiddenPrefix(content, lineNum, keyIndent + 1)
            val split = splitMappingKey(content, lineNum, keyIndent + 1)
            val key = split.key
            if (entries.containsKey(key)) {
                throw ParseException("Duplicate key '$key'", lineNum, keyIndent + 1)
            }
            val valueRest = split.valuePart
            val valueCol = keyIndent + 1 + split.valueStartOffset
            val valueNode =
                if (valueRest.isEmpty() || valueRest.startsWith("#")) {
                    skipBlankAndComments()
                    if (index >= lines.size) {
                        YamlNode.Scalar("null", ScalarStyle.Plain, lineNum, valueCol)
                    } else {
                        val next = lines[index]
                        // Sequence items may share indentation with the parent mapping key in YAML.
                        val isSameLevelSeq =
                            next.indent == keyIndent &&
                                (next.trimmed == "-" || next.trimmed.startsWith("- "))
                        if (next.indent > keyIndent || isSameLevelSeq) {
                            parseBlockNode(next.indent, depth + 1)
                        } else {
                            YamlNode.Scalar("null", ScalarStyle.Plain, lineNum, valueCol)
                        }
                    }
                } else {
                    checkForbiddenPrefix(valueRest, lineNum, valueCol)
                    when {
                        valueRest.startsWith("{") ->
                            parseFlowMapping(valueRest, lineNum, valueCol, depth + 1)

                        valueRest.startsWith("[") ->
                            parseFlowSequence(valueRest, lineNum, valueCol, depth + 1)

                        valueRest.startsWith("|") || valueRest.startsWith(">") ->
                            parseBlockScalar(valueRest, keyIndent, lineNum, valueCol)

                        else -> parseScalarText(valueRest, lineNum, valueCol)
                    }
                }
            entries[key] = valueNode
        }

        private fun parseBlockScalar(
            header: String,
            parentIndent: Int,
            lineNum: Int,
            col: Int,
        ): YamlNode.Scalar {
            val folded = header.startsWith(">")
            var chomp = Chomp.Clip
            var explicitIndent: Int? = null
            val indicator = stripInlineComment(header.substring(1)).trim()
            for (ch in indicator) {
                when {
                    ch == '-' -> chomp = Chomp.Strip
                    ch == '+' -> chomp = Chomp.Keep
                    ch in '1'..'9' -> explicitIndent = ch.digitToInt()
                    else ->
                        throw ParseException("Invalid block scalar header '$header'", lineNum, col)
                }
            }

            val contentLines = mutableListOf<String>()
            var blockIndent: Int? = explicitIndent?.let { parentIndent + it }
            var trailingBlanks = 0

            while (index < lines.size) {
                val line = lines[index]
                if (isDocStart(line.trimmed) || isDocEnd(line.trimmed)) break
                if (line.trimmed.isEmpty()) {
                    if (blockIndent == null) {
                        trailingBlanks++
                        index++
                    } else {
                        contentLines +=
                            if (line.raw.length > blockIndent) line.raw.substring(blockIndent)
                            else ""
                        index++
                    }
                    continue
                }
                if (blockIndent == null) {
                    if (line.indent <= parentIndent) break
                    blockIndent = line.indent
                    repeat(trailingBlanks) { contentLines += "" }
                    trailingBlanks = 0
                } else if (line.indent < blockIndent) {
                    break
                }
                contentLines += line.raw.substring(blockIndent)
                index++
            }

            // Trim trailing empty lines tracked for clip/strip/keep chomping.
            var end = contentLines.size
            while (end > 0 && contentLines[end - 1].isEmpty()) end--
            val trailingEmptyCount = contentLines.size - end
            val body = contentLines.subList(0, end)

            val joined =
                if (body.isEmpty()) ""
                else if (folded) {
                    buildString {
                        var blankRun = 0
                        body.forEachIndexed { idx, s ->
                            if (s.isEmpty()) {
                                blankRun++
                            } else {
                                if (idx > 0) {
                                    if (blankRun > 0) repeat(blankRun) { append('\n') }
                                    else append(' ')
                                }
                                blankRun = 0
                                append(s)
                            }
                        }
                    }
                } else {
                    body.joinToString("\n")
                }

            val result =
                when (chomp) {
                    Chomp.Strip -> joined
                    Chomp.Clip -> if (joined.isEmpty()) "" else "$joined\n"
                    Chomp.Keep ->
                        joined + "\n".repeat((trailingEmptyCount + if (joined.isEmpty()) 0 else 1))
                }
            return YamlNode.Scalar(result, ScalarStyle.Quoted, lineNum, col)
        }

        private fun parseFlowMapping(
            text: String,
            lineNum: Int,
            col: Int,
            depth: Int,
        ): YamlNode.Mapping {
            if (depth > MAX_DEPTH) {
                throw ParseException("Maximum YAML nesting depth exceeded", lineNum, col)
            }
            val reader = FlowReader(text, lineNum, col, depth)
            val node = reader.readMapping()
            reader.expectEnd()
            return node
        }

        private fun parseFlowSequence(
            text: String,
            lineNum: Int,
            col: Int,
            depth: Int,
        ): YamlNode.Sequence {
            if (depth > MAX_DEPTH) {
                throw ParseException("Maximum YAML nesting depth exceeded", lineNum, col)
            }
            val reader = FlowReader(text, lineNum, col, depth)
            val node = reader.readSequence()
            reader.expectEnd()
            return node
        }
    }

    private enum class Chomp {
        Clip,
        Strip,
        Keep,
    }

    private class FlowReader(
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
                    while (
                        pos < src.length && src[pos] != ':' && src[pos] != ',' && src[pos] != '}'
                    ) {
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
                    while (
                        pos < src.length && src[pos] != ',' && src[pos] != '}' && src[pos] != ']'
                    ) {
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
            val cp =
                hex.toIntOrNull(16) ?: throw ParseException("Invalid unicode escape", line, col)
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

    private data class KeySplit(val key: String, val valuePart: String, val valueStartOffset: Int)

    private fun looksLikeMappingEntry(trimmed: String): Boolean {
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return false
        return findMappingColonIndex(trimmed) > 0
    }

    private fun splitMappingKey(trimmed: String, lineNum: Int, baseCol: Int): KeySplit {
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

    private fun findMappingColonIndex(text: String): Int {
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

    private fun parseScalarText(raw: String, lineNum: Int, col: Int): YamlNode.Scalar {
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

    private fun parseQuotedScalar(raw: String, lineNum: Int, col: Int): String {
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

    private fun stripInlineComment(raw: String): String {
        for (i in raw.indices) {
            if (raw[i] == '#' && (i == 0 || raw[i - 1] == ' ')) {
                return raw.substring(0, i)
            }
        }
        return raw
    }

    private fun checkForbiddenPrefix(trimmed: String, line: Int, col: Int) {
        if (trimmed.startsWith("!") || trimmed.startsWith("&") || trimmed.startsWith("*")) {
            throw ParseException(
                "Custom YAML tags, anchors, and aliases are not supported",
                line,
                col,
            )
        }
    }

    private fun isDocStart(trimmed: String): Boolean =
        trimmed == "---" || trimmed.startsWith("--- ")

    private fun isDocEnd(trimmed: String): Boolean = trimmed == "..." || trimmed.startsWith("... ")

    private fun isNullScalar(raw: String): Boolean =
        raw.isEmpty() || raw == "~" || raw.equals("null", ignoreCase = true)
}

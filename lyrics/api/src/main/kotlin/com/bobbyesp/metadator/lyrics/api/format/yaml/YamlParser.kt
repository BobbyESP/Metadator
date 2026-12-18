/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api.format.yaml

import com.bobbyesp.metadator.lyrics.api.format.yaml.YamlReader.Line
import com.bobbyesp.metadator.lyrics.api.format.yaml.YamlReader.MAX_DEPTH
import com.bobbyesp.metadator.lyrics.api.format.yaml.YamlReader.ParseException
import com.bobbyesp.metadator.lyrics.api.format.yaml.YamlReader.ScalarStyle
import com.bobbyesp.metadator.lyrics.api.format.yaml.YamlReader.YamlNode
import com.bobbyesp.metadator.lyrics.api.format.yaml.YamlReader.checkForbiddenPrefix
import com.bobbyesp.metadator.lyrics.api.format.yaml.YamlReader.isDocEnd
import com.bobbyesp.metadator.lyrics.api.format.yaml.YamlReader.isDocStart
import com.bobbyesp.metadator.lyrics.api.format.yaml.YamlReader.looksLikeMappingEntry
import com.bobbyesp.metadator.lyrics.api.format.yaml.YamlReader.parseScalarText
import com.bobbyesp.metadator.lyrics.api.format.yaml.YamlReader.splitMappingKey
import com.bobbyesp.metadator.lyrics.api.format.yaml.YamlReader.stripInlineComment

internal class YamlParser(private val lines: List<Line>) {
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
            line.trimmed.startsWith("-") && (line.trimmed.length == 1 || line.trimmed[1] == ' ') ->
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
                else -> throw ParseException("Invalid block scalar header '$header'", lineNum, col)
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
                        if (line.raw.length > blockIndent) line.raw.substring(blockIndent) else ""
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
                                if (blankRun > 0) repeat(blankRun) { append('\n') } else append(' ')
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
        val reader = YamlFlowReader(text, lineNum, col, depth)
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
        val reader = YamlFlowReader(text, lineNum, col, depth)
        val node = reader.readSequence()
        reader.expectEnd()
        return node
    }
}

internal enum class Chomp {
    Clip,
    Strip,
    Keep,
}

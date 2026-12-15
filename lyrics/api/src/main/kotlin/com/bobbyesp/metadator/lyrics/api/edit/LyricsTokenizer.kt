/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api.edit

import com.bobbyesp.metadator.lyrics.api.LyricSegment

/**
 * Splits lyric lines into word or syllable [LyricSegment]s while preserving the exact whitespace
 * needed to reconstruct the original line.
 */
object LyricsTokenizer {

    /**
     * Tokenizes [text] into word segments. Each word keeps its following whitespace (so joining all
     * `segment.text` values yields [text] verbatim). CJK ideographs and Kana runs without spaces
     * are split per character so word-by-word sync works naturally on Japanese, Chinese, and Korean
     * lyrics too.
     */
    fun tokenizeLine(
        text: String,
        lineStartMs: Long? = null,
        lineEndMs: Long? = null,
        nextId: () -> Long,
    ): List<LyricSegment> {
        if (text.isEmpty()) return emptyList()
        if (text.isBlank()) {
            return listOf(
                LyricSegment(id = nextId(), text = text, startMs = lineStartMs, endMs = lineEndMs)
            )
        }

        val tokens = mutableListOf<String>()
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch.isWhitespace()) {
                val start = i
                while (i < text.length && text[i].isWhitespace()) i++
                val ws = text.substring(start, i)
                if (tokens.isNotEmpty()) {
                    tokens[tokens.lastIndex] = tokens.last() + ws
                } else {
                    tokens += ws
                }
                continue
            }
            if (isCjkOrKana(ch)) {
                val start = i
                i++
                // Attach trailing punctuation/whitespace so punctuation isn't stranded as its own
                // tap.
                while (
                    i < text.length && !text[i].isWhitespace() && isTrailingPunctuation(text[i])
                ) {
                    i++
                }
                while (i < text.length && text[i].isWhitespace()) {
                    i++
                }
                tokens += text.substring(start, i)
                continue
            }
            val start = i
            while (i < text.length && !text[i].isWhitespace() && !isCjkOrKana(text[i])) {
                i++
            }
            while (i < text.length && text[i].isWhitespace()) {
                i++
            }
            tokens += text.substring(start, i)
        }

        // If the line started with whitespace, merge it into the first actual word when possible.
        if (tokens.size >= 2 && tokens[0].isBlank()) {
            val combined = tokens[0] + tokens[1]
            tokens[1] = combined
            tokens.removeAt(0)
        }

        return tokens.mapIndexed { idx, piece ->
            val start = if (idx == 0) lineStartMs else null
            val end = if (idx == tokens.lastIndex) lineEndMs else null
            LyricSegment(id = nextId(), text = piece, startMs = start, endMs = end)
        }
    }

    /**
     * Splits [segment] at character index [splitAt] (relative to `segment.text`) into two
     * syllable/sub-word segments. A timed segment's range, ending at its own `endMs` or else at
     * [fallbackEndMs], is shared between the halves by how many visible characters each holds; the
     * second half keeps the segment's own end, which may be unknown. Without a usable range the
     * timing stays on the first half.
     */
    fun splitSegment(
        segment: LyricSegment,
        splitAt: Int,
        fallbackEndMs: Long? = null,
        nextId: () -> Long,
    ): Pair<LyricSegment, LyricSegment> {
        val trimmedLen = segment.text.trimEnd().length
        val safeSplit = splitAt.coerceIn(1, (trimmedLen - 1).coerceAtLeast(1))
        val firstText = segment.text.substring(0, safeSplit)
        val secondText = segment.text.substring(safeSplit)

        val start = segment.startMs
        val end = segment.endMs ?: fallbackEndMs
        val firstWeight = firstText.count { !it.isWhitespace() }
        val totalWeight = firstWeight + secondText.count { !it.isWhitespace() }
        val midMs =
            if (start != null && end != null && end > start && totalWeight > 0) {
                start + ((end - start) * firstWeight) / totalWeight
            } else {
                null
            }

        val first = LyricSegment(id = segment.id, text = firstText, startMs = start, endMs = midMs)
        val second =
            LyricSegment(id = nextId(), text = secondText, startMs = midMs, endMs = segment.endMs)
        return first to second
    }

    /** Merges two adjacent segments back into one, keeping [first]'s start and [second]'s end. */
    fun mergeSegments(first: LyricSegment, second: LyricSegment): LyricSegment =
        LyricSegment(
            id = first.id,
            text = first.text + second.text,
            startMs = first.startMs ?: second.startMs,
            endMs = second.endMs ?: first.endMs,
        )

    /**
     * Suggests character split offsets inside [word] based on vowel-consonant syllable boundaries.
     * Always optional — the user controls exact splits in the Syllable Editor.
     */
    fun suggestSyllableBreaks(word: String): List<Int> {
        val core = word.trimEnd()
        if (core.length < 4) return emptyList()
        val breaks = mutableListOf<Int>()
        var i = 1
        while (i < core.length - 1) {
            val prev = core[i - 1]
            val cur = core[i]
            val next = core[i + 1]
            val lastBreak = breaks.lastOrNull() ?: 0
            if (i - lastBreak >= 2 && isVowel(prev) && !isVowel(cur) && isVowel(next)) {
                // V-C-V splits before the consonant: "beau·ti·ful".
                breaks += i
                i += 2
                continue
            }
            if (
                i - lastBreak >= 2 &&
                    i + 2 < core.length &&
                    isVowel(prev) &&
                    !isVowel(cur) &&
                    !isVowel(next) &&
                    isVowel(core[i + 2]) &&
                    cur.lowercaseChar() != next.lowercaseChar()
            ) {
                // V-C-C-V splits between consonants when distinct.
                breaks += i + 1
                i += 3
                continue
            }
            i++
        }
        return breaks.filter { it in 1 until core.length }
    }

    private fun isVowel(c: Char): Boolean = c.lowercaseChar() in "aeiouyáéíóúàèìòùâêîôûäëïöü"

    private fun isTrailingPunctuation(c: Char): Boolean = c in ",.!?;:…、。！？）」』】\"')]"

    private fun isCjkOrKana(c: Char): Boolean {
        val block = Character.UnicodeBlock.of(c)
        return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
            block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A ||
            block == Character.UnicodeBlock.HIRAGANA ||
            block == Character.UnicodeBlock.KATAKANA
    }
}

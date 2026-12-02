/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.render

import androidx.compose.ui.text.TextLayoutResult
import com.bobbyesp.metadator.lyrics.api.TimedWord

/**
 * Where each word of a line is in its layout: its row, and its edges on it. Worked out once per
 * layout, not on each of the frames the line is drawn in.
 */
internal class WordPlaces {
    private var measured: TextLayoutResult? = null

    var rows = IntArray(0)
        private set

    var lefts = FloatArray(0)
        private set

    var rights = FloatArray(0)
        private set

    fun startOf(word: Int): Float = minOf(lefts[word], rights[word])

    fun endOf(word: Int): Float = maxOf(lefts[word], rights[word])

    fun measure(layout: TextLayoutResult, words: List<TimedWord>) {
        if (measured === layout && rows.size == words.size) return
        measured = layout
        val textLength = layout.layoutInput.text.length
        if (textLength == 0 || words.isEmpty()) {
            rows = IntArray(0)
            lefts = FloatArray(0)
            rights = FloatArray(0)
            return
        }
        val lastChar = textLength - 1
        val rows = IntArray(words.size)
        val lefts = FloatArray(words.size)
        val rights = FloatArray(words.size)
        for (i in words.indices) {
            val first = words[i].start.coerceIn(0, lastChar)
            val last = (words[i].end - 1).coerceIn(first, lastChar)
            rows[i] = layout.getLineForOffset(first)
            lefts[i] = layout.getBoundingBox(first).left
            rights[i] =
                if (layout.getLineForOffset(last) == rows[i]) layout.getBoundingBox(last).right
                else layout.getLineRight(rows[i])
        }
        this.rows = rows
        this.lefts = lefts
        this.rights = rights
    }
}

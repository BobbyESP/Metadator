/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.render

import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle

/**
 * Each row of a wrapped line as a layout of its own, for its glow. A shadow drawn from the whole
 * layout would light every row at once, and one cut to a row shows the cut.
 *
 * Measured when the line is laid out, never while drawing. A line on one row uses its own layout.
 */
internal class LineRowLayouts {
    private var source: TextLayoutResult? = null
    private var rows: Array<TextLayoutResult?> = emptyArray()
    private var rowLefts = FloatArray(0)
    private var rowTops = FloatArray(0)

    fun prepare(layout: TextLayoutResult, style: TextStyle, measurer: TextMeasurer) {
        if (source === layout) return
        source = layout
        val lineCount = layout.lineCount
        if (lineCount <= 1) {
            rows = emptyArray()
            rowLefts = FloatArray(0)
            rowTops = FloatArray(0)
            return
        }
        val text = layout.layoutInput.text.text
        val built = arrayOfNulls<TextLayoutResult>(lineCount)
        val lefts = FloatArray(lineCount)
        val tops = FloatArray(lineCount)
        for (r in 0 until lineCount) {
            val start = layout.getLineStart(r).coerceIn(0, text.length)
            val end = layout.getLineEnd(r, visibleEnd = true).coerceIn(start, text.length)
            if (end <= start) continue
            val rowResult = measurer.measure(text.substring(start, end), style, softWrap = false)
            built[r] = rowResult
            lefts[r] = layout.getLineLeft(r)
            // Aligned by baseline, since a line height or font padding of its own would move the
            // glow off the letters.
            tops[r] = layout.getLineBaseline(r) - rowResult.firstBaseline
        }
        rows = built
        rowLefts = lefts
        rowTops = tops
    }

    fun layoutFor(layout: TextLayoutResult, row: Int): TextLayoutResult? =
        if (layout.lineCount <= 1) layout else rows.getOrNull(row)

    fun leftFor(layout: TextLayoutResult, row: Int): Float =
        if (layout.lineCount <= 1) 0f else rowLefts.getOrElse(row) { layout.getLineLeft(row) }

    fun topFor(layout: TextLayoutResult, row: Int): Float =
        if (layout.lineCount <= 1) 0f else rowTops.getOrElse(row) { layout.getLineTop(row) }
}

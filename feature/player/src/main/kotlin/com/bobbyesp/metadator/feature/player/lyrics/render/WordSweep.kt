/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.render

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.bobbyesp.metadator.feature.player.lyrics.motion.WORD_REST_RISE
import com.bobbyesp.metadator.feature.player.lyrics.motion.sweepProgressAt
import com.bobbyesp.metadator.feature.player.lyrics.motion.wordRiseAt
import com.bobbyesp.metadator.lyrics.api.TimedWord
import kotlin.math.abs

/** Reusable scratch buffers for word-synced lyric rendering to minimize per-frame allocations. */
internal class SweepScratch {
    val places = WordPlaces()
    val rowLayouts = LineRowLayouts()
    val glow = GlowLayers()
    val layerBounds = RectCache()
    val maskStops = ArrayList<Pair<Float, Color>>(32)

    var rowWords = IntArray(16)
        private set

    var rowWordCount = 0
        private set

    var featherPx = 0f
    var minFeatherPx = 0f
    var risePx = 0f
    var outerBlurPx = 0f
    var innerBlurPx = 0f
    var tailPx = 0f

    fun collectRow(rows: IntArray, row: Int) {
        rowWordCount = 0
        for (i in rows.indices) {
            if (rows[i] != row) continue
            if (rowWords.size <= rowWordCount) {
                rowWords = rowWords.copyOf(maxOf(rowWordCount + 1, rowWords.size * 2))
            }
            rowWords[rowWordCount++] = i
        }
    }

    /** Returns the sweep front-edge feather width, narrowing on shorter words. */
    fun featherFor(wordWidth: Float): Float =
        minOf(featherPx, wordWidth.coerceAtLeast(1f) * SWEEP_FEATHER_RATIO)
            .coerceAtLeast(minFeatherPx)

    /** The same edge for the glow, which is softer and shorter. */
    fun bloomFeatherFor(wordWidth: Float): Float =
        minOf(featherFor(wordWidth) * 0.65f, outerBlurPx).coerceAtLeast(minFeatherPx)
}

/**
 * Draws a word-synced lyric line at [positionMs], lighting words with a soft sweeping edge, lifting
 * sung words, and glowing only where the voice currently is or just passed.
 *
 * Renders in two passes from the same text layout—first the row-by-row glow, then the letters on
 * top—so glyphs stay aligned with their bloom.
 *
 * @param exitFocus 1 while the line is active, then fades to 0 as it exits
 * @param unsungAlpha opacity for unsung text
 */
internal fun DrawScope.drawSweep(
    layout: TextLayoutResult,
    words: List<TimedWord>,
    paints: BloomPaints,
    scratch: SweepScratch,
    positionMs: Long,
    exitFocus: Float,
    unsungAlpha: Float,
    lit: Color,
    palette: LyricsPalette,
) {
    if (layout.layoutInput.text.isEmpty()) return
    val places = scratch.places
    places.measure(layout, words)
    val unsung = palette.text.copy(alpha = palette.text.alpha * unsungAlpha.coerceIn(0f, 1f))
    if (places.rows.isEmpty()) {
        drawText(layout, color = unsung, shadow = Shadow.None)
        return
    }

    scratch.featherPx = SweepFeather.toPx()
    scratch.minFeatherPx = MinSweepFeather.toPx()
    scratch.risePx = WordRise.toPx()
    scratch.outerBlurPx = OuterGlowBlur.toPx()
    scratch.innerBlurPx = InnerGlowBlur.toPx()
    scratch.tailPx = (scratch.outerBlurPx * 0.55f).coerceAtLeast(scratch.minFeatherPx)

    for (row in 0 until layout.lineCount) {
        drawRowBloom(layout, row, words, paints, scratch, positionMs, exitFocus, palette)
    }
    drawSweptWords(layout, words, scratch, positionMs, exitFocus, lit, unsung)
}

/**
 * Draws the words clipped from the full layout so each can rise independently, batching contiguous
 * unsung or settled runs together.
 */
private fun DrawScope.drawSweptWords(
    layout: TextLayoutResult,
    words: List<TimedWord>,
    scratch: SweepScratch,
    positionMs: Long,
    exitFocus: Float,
    lit: Color,
    unsung: Color,
) {
    val places = scratch.places
    val rows = places.rows
    val lefts = places.lefts
    val rights = places.rights
    val count = rows.size
    val risePx = scratch.risePx
    val settledRiseNorm = WORD_REST_RISE * exitFocus
    val latestRow =
        words.indexOfLast { it.startMs <= positionMs }.let { if (it < 0) -1 else rows[it] }

    for (row in 0 until layout.lineCount) {
        val rowTop = layout.getLineTop(row)
        val rowBottom = layout.getLineBottom(row)
        val clipTop = if (row == 0) rowTop - risePx * 2f else rowTop
        val clipBottom = if (row == layout.lineCount - 1) rowBottom + risePx * 2f else rowBottom

        var previous = -1
        var batchType = BATCH_NONE
        var batchLeft = 0f
        var batchRight = 0f

        fun flushBatch() {
            when (batchType) {
                BATCH_UNSUNG ->
                    clipRect(batchLeft, clipTop, batchRight, clipBottom) {
                        drawText(layout, color = unsung, shadow = Shadow.None)
                    }
                BATCH_SETTLED_LIT ->
                    translate(top = -risePx * settledRiseNorm) {
                        clipRect(batchLeft, clipTop, batchRight, clipBottom) {
                            drawText(layout, color = lit, shadow = Shadow.None)
                        }
                    }
            }
            batchType = BATCH_NONE
        }

        for (i in 0 until count) {
            if (rows[i] != row) continue
            var next = i + 1
            while (next < count && rows[next] != row) next++
            val rawLeft = if (previous < 0) 0f else (rights[previous] + lefts[i]) * 0.5f
            val rawRight = if (next >= count) size.width else (rights[i] + lefts[next]) * 0.5f
            val partLeft = minOf(rawLeft, rawRight)
            val partRight = maxOf(rawLeft, rawRight)
            val progress = words[i].sweepProgressAt(positionMs)
            val riseNorm = words[i].wordRiseAt(positionMs) * exitFocus

            val kind =
                when {
                    progress <= 0f && riseNorm <= 0.001f -> BATCH_UNSUNG
                    progress >= 1f && abs(riseNorm - settledRiseNorm) < 0.005f -> BATCH_SETTLED_LIT
                    else -> BATCH_NONE
                }

            if (kind != BATCH_NONE) {
                val contiguous =
                    batchType == kind && partLeft <= batchRight + 1f && partRight >= batchLeft - 1f
                if (contiguous) {
                    batchLeft = minOf(batchLeft, partLeft)
                    batchRight = maxOf(batchRight, partRight)
                } else {
                    flushBatch()
                    batchType = kind
                    batchLeft = partLeft
                    batchRight = partRight
                }
            } else {
                flushBatch()
                translate(top = -risePx * riseNorm) {
                    clipRect(partLeft, clipTop, partRight, clipBottom) {
                        when {
                            progress <= 0f -> drawText(layout, color = unsung, shadow = Shadow.None)
                            progress >= 1f -> drawText(layout, color = lit, shadow = Shadow.None)
                            else -> {
                                val left = places.startOf(i)
                                val right = places.endOf(i)
                                val feather = scratch.featherFor(right - left)
                                // Extend the sweep front one feather width past the word's end so
                                // the word finishes fully lit without popping.
                                val front = lerp(left, right + feather, progress)
                                drawText(
                                    layout,
                                    shadow = Shadow.None,
                                    brush =
                                        Brush.horizontalGradient(
                                            0f to lit,
                                            1f to unsung,
                                            startX = front - feather,
                                            endX = front,
                                        ),
                                )
                            }
                        }
                    }
                }
            }
            previous = i
        }
        flushBatch()

        if (previous < 0) {
            clipRect(top = clipTop, bottom = clipBottom) {
                drawText(
                    layout,
                    color = if (row <= latestRow) lit else unsung,
                    shadow = Shadow.None,
                )
            }
        }
    }
}

private const val SWEEP_FEATHER_RATIO = 0.65f

internal const val DARK_OUTER_WORD_GLOW_ALPHA = 0.72f
internal const val LIGHT_OUTER_WORD_GLOW_ALPHA = 0.30f
internal const val DARK_INNER_WORD_GLOW_ALPHA = 0.52f
internal const val LIGHT_INNER_WORD_GLOW_ALPHA = 0.22f

private const val BATCH_NONE = 0
private const val BATCH_UNSUNG = 1
private const val BATCH_SETTLED_LIT = 2

internal val WordRise = 2.5.dp
private val SweepFeather = 28.dp
private val MinSweepFeather = 8.dp

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.bobbyesp.metadator.feature.player.lyrics.motion.WORD_REST_RISE
import com.bobbyesp.metadator.feature.player.lyrics.motion.sweepProgressAt
import com.bobbyesp.metadator.feature.player.lyrics.motion.wordGlowAt
import com.bobbyesp.metadator.feature.player.lyrics.motion.wordRiseAt
import com.bobbyesp.metadator.lyrics.api.TimedWord
import kotlin.math.abs

/**
 * What a line timed by word needs on every frame it is drawn, kept so that frames allocate little.
 */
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

    /** How soft the sweep's front edge is on a word: narrower on a short word. */
    fun featherFor(wordWidth: Float): Float =
        minOf(featherPx, wordWidth.coerceAtLeast(1f) * SWEEP_FEATHER_RATIO)
            .coerceAtLeast(minFeatherPx)

    /** The same edge for the glow, which is softer and shorter. */
    fun bloomFeatherFor(wordWidth: Float): Float =
        minOf(featherFor(wordWidth) * 0.65f, outerBlurPx).coerceAtLeast(minFeatherPx)
}

/**
 * A line timed by word, as it is at [positionMs]: lit up to the voice and through the word being
 * sung, with a soft edge, each sung word lifted, and a glow only where the voice is or just was.
 *
 * Drawn in two passes from the line's own layout, so the letters never move against the glow: first
 * the glow, row by row, then the letters on top.
 *
 * @param exitFocus 1 while the line is being sung, then down to 0 as it leaves, from where it was
 * @param unsungAlpha how opaque what has not been sung is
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
 * The glow of one row, as strong as its brightest word, and faded word by word through a mask so
 * that it lights only the words that glow and fades between them rather than stopping at a space.
 */
private fun DrawScope.drawRowBloom(
    layout: TextLayoutResult,
    row: Int,
    words: List<TimedWord>,
    paints: BloomPaints,
    scratch: SweepScratch,
    positionMs: Long,
    exitFocus: Float,
    palette: LyricsPalette,
) {
    val rowLayout = scratch.rowLayouts.layoutFor(layout, row) ?: return
    scratch.collectRow(scratch.places.rows, row)
    if (scratch.rowWordCount == 0) return

    var peakStrength = 0f
    var uniformFullRow = true
    var maxRowRise = 0f
    for (k in 0 until scratch.rowWordCount) {
        val word = words[scratch.rowWords[k]]
        val strength = word.wordGlowAt(positionMs) * exitFocus
        val progress = word.sweepProgressAt(positionMs)
        maxRowRise = maxOf(maxRowRise, word.wordRiseAt(positionMs))
        if (strength > MIN_GLOW_ALPHA && progress > 0f) {
            peakStrength = maxOf(peakStrength, strength)
            if (progress < 1f) uniformFullRow = false
        } else {
            uniformFullRow = false
        }
    }
    if (peakStrength <= MIN_GLOW_ALPHA) return

    if (uniformFullRow) {
        for (k in 0 until scratch.rowWordCount) {
            val strength = words[scratch.rowWords[k]].wordGlowAt(positionMs) * exitFocus
            if (strength / peakStrength < 0.96f) {
                uniformFullRow = false
                break
            }
        }
    }

    // The glow rises with the row's highest word, up to where sung words rest, so it lifts once as
    // the row starts and does not dip each time a new word starts from the bottom.
    val bloomRise = scratch.risePx * minOf(maxRowRise, WORD_REST_RISE) * exitFocus
    val bloomPad = scratch.outerBlurPx * BLOOM_BOUNDS_PAD_MULTIPLIER
    val layerLeft = layout.getLineLeft(row) - bloomPad
    val layerRight = layout.getLineRight(row) + bloomPad
    val layerBounds =
        scratch.layerBounds.get(
            left = layerLeft,
            top = layout.getLineTop(row) - bloomRise - bloomPad,
            right = layerRight,
            bottom = layout.getLineBottom(row) - bloomRise + bloomPad,
        )

    val masked = !uniformFullRow
    if (masked) {
        buildBloomMask(words, scratch, positionMs, exitFocus, peakStrength, layerLeft, layerRight)
    }

    val outerPeak = if (palette.dark) DARK_OUTER_WORD_GLOW_ALPHA else LIGHT_OUTER_WORD_GLOW_ALPHA
    val innerPeak = if (palette.dark) DARK_INNER_WORD_GLOW_ALPHA else LIGHT_INNER_WORD_GLOW_ALPHA
    val rowLayouts = scratch.rowLayouts
    drawIntoCanvas { canvas ->
        canvas.saveLayer(layerBounds, paints.bloomLayer)
        try {
            scratch.glow.draw(
                scope = this,
                layout = rowLayout,
                palette = palette,
                outerAlpha = outerPeak * peakStrength,
                innerAlpha = innerPeak * peakStrength,
                outerBlurPx = scratch.outerBlurPx,
                innerBlurPx = scratch.innerBlurPx,
                topLeft =
                    Offset(
                        rowLayouts.leftFor(layout, row),
                        rowLayouts.topFor(layout, row) - bloomRise,
                    ),
            )
            if (masked && scratch.maskStops.size >= 2) {
                drawRect(
                    brush =
                        Brush.horizontalGradient(
                            *scratch.maskStops.toTypedArray(),
                            startX = layerLeft,
                            endX = layerRight,
                        ),
                    topLeft = layerBounds.topLeft,
                    size = layerBounds.size,
                    blendMode = BlendMode.DstIn,
                )
            }
        } finally {
            canvas.restore()
        }
    }
}

/**
 * Fills [SweepScratch.maskStops] with how much of the row's glow shows across it, from left to
 * right: each word as bright as its own glow, the word being sung up to where the voice is, and a
 * short tail after a lit word, so the glow fades out instead of ending at its last letter.
 */
private fun buildBloomMask(
    words: List<TimedWord>,
    scratch: SweepScratch,
    positionMs: Long,
    exitFocus: Float,
    peakStrength: Float,
    layerLeft: Float,
    layerRight: Float,
) {
    val places = scratch.places
    val rowWords = scratch.rowWords
    val count = scratch.rowWordCount
    val stops = scratch.maskStops
    val tailPx = scratch.tailPx
    val layerWidth = (layerRight - layerLeft).coerceAtLeast(1f)
    stops.clear()
    var lastStop = 0f
    fun addStop(x: Float, alpha: Float) {
        val t = ((x - layerLeft) / layerWidth).coerceIn(lastStop, 1f)
        lastStop = t
        stops.add(t to Color.Black.copy(alpha = alpha.coerceIn(0f, 1f)))
    }
    fun relativeGlow(word: Int): Float =
        ((words[word].wordGlowAt(positionMs) * exitFocus) / peakStrength).coerceIn(0f, 1f)

    val first = rowWords[0]
    val firstProgress = words[first].sweepProgressAt(positionMs)
    val firstLeading =
        when {
            firstProgress >= 1f -> relativeGlow(first)
            firstProgress > 0f -> {
                val left = places.startOf(first)
                val right = places.endOf(first)
                val feather = scratch.bloomFeatherFor(right - left)
                val front = lerp(left, right + feather, firstProgress)
                relativeGlow(first) * ((front - left) / feather).coerceIn(0f, 1f)
            }
            else -> 0f
        }
    addStop(layerLeft, firstLeading)

    var prevLitEndX = layerLeft
    var prevLitEndAlpha = 0f
    for (k in 0 until count) {
        val word = rowWords[k]
        val left = places.startOf(word)
        val right = places.endOf(word)
        val strength = words[word].wordGlowAt(positionMs) * exitFocus
        val progress = words[word].sweepProgressAt(positionMs)
        val rel = (strength / peakStrength).coerceIn(0f, 1f)
        val tailFromPrev =
            if (prevLitEndAlpha > 0f) {
                val dist = (left - prevLitEndX).coerceAtLeast(0f)
                prevLitEndAlpha * (1f - dist / tailPx).coerceIn(0f, 1f)
            } else {
                0f
            }
        val prevTailEndX = (prevLitEndX + tailPx).coerceAtMost(layerRight)

        when {
            progress <= 0f || strength <= MIN_GLOW_ALPHA -> {
                if (tailFromPrev > 0f) {
                    addStop(left, tailFromPrev)
                    if (prevTailEndX > left) addStop(prevTailEndX, 0f)
                    if (right > prevTailEndX) addStop(right, 0f)
                } else {
                    if (prevLitEndAlpha > 0f && prevTailEndX < left) addStop(prevTailEndX, 0f)
                    addStop(left, 0f)
                    addStop(right, 0f)
                }
                prevLitEndAlpha = 0f
            }
            progress >= 1f -> {
                addStop(left, maxOf(rel, tailFromPrev))
                addStop(right, rel)
                prevLitEndX = right
                prevLitEndAlpha = rel
            }
            else -> {
                val feather = scratch.bloomFeatherFor(right - left)
                val front = lerp(left, right + feather, progress)
                val startFactor = ((front - left) / feather).coerceIn(0f, 1f)
                val gradStart = (front - feather).coerceAtLeast(left)
                // Grows from the word's start to a finished word's tail as the word is sung, so
                // the tail does not jump when the word ends.
                val sweepTailEnd = gradStart + tailPx * startFactor
                val gradEnd =
                    maxOf(sweepTailEnd, if (prevLitEndAlpha > 0f) prevTailEndX else left)
                        .coerceAtMost(layerRight)
                addStop(left, maxOf(rel * startFactor, tailFromPrev))
                if (gradStart > left) addStop(gradStart, rel)
                val nextAlreadyLit =
                    k + 1 < count && words[rowWords[k + 1]].sweepProgressAt(positionMs) > 0f
                if (nextAlreadyLit) {
                    prevLitEndX = gradStart
                    prevLitEndAlpha = rel
                } else {
                    addStop(gradEnd, 0f)
                    prevLitEndAlpha = 0f
                }
            }
        }
    }

    val last = rowWords[count - 1]
    val lastFinished = words[last].sweepProgressAt(positionMs) >= 1f
    addStop(layerRight, if (lastFinished) relativeGlow(last) else 0f)
}

/**
 * The letters. Each word is drawn from the whole layout clipped to its part of the row, which is
 * what lets it rise on its own. Runs of words in the same state (not sung yet, or sung and settled)
 * are drawn as one.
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
                                // The edge runs a feather past the word's end, so the whole word
                                // is lit when it ends and nothing pops.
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

private const val DARK_OUTER_WORD_GLOW_ALPHA = 0.72f
private const val LIGHT_OUTER_WORD_GLOW_ALPHA = 0.30f
private const val DARK_INNER_WORD_GLOW_ALPHA = 0.52f
private const val LIGHT_INNER_WORD_GLOW_ALPHA = 0.22f

private const val BATCH_NONE = 0
private const val BATCH_UNSUNG = 1
private const val BATCH_SETTLED_LIT = 2

internal val WordRise = 2.5.dp
private val SweepFeather = 28.dp
private val MinSweepFeather = 8.dp

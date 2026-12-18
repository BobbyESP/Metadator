/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.review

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
import com.bobbyesp.metadator.lyrics.api.TimedWord
import kotlin.math.abs

/** Draws an active whole-line synced lyric with an expanded two-layer glow behind bright text. */
internal fun DrawScope.drawActiveLineGlow(
    layout: TextLayoutResult,
    palette: PreviewLyricsPalette,
    scratch: PreviewSweepScratch,
) {
    if (layout.layoutInput.text.isEmpty()) return
    val outerBlurPx = OuterGlowBlur.toPx()
    val innerBlurPx = InnerGlowBlur.toPx()
    val outerAlpha = if (palette.dark) DARK_LINE_OUTER_ALPHA else LIGHT_LINE_OUTER_ALPHA
    val innerAlpha = if (palette.dark) DARK_LINE_INNER_ALPHA else LIGHT_LINE_INNER_ALPHA
    val pad = outerBlurPx * BLOOM_BOUNDS_PAD_MULTIPLIER
    val bounds = scratch.layerBounds.get(-pad, -pad, size.width + pad, size.height + pad)
    drawIntoCanvas { canvas ->
        canvas.saveLayer(bounds, scratch.bloomPaint)
        try {
            drawGlowLayers(
                layout = layout,
                palette = palette,
                scratch = scratch,
                outerAlpha = outerAlpha,
                innerAlpha = innerAlpha,
                outerBlurPx = outerBlurPx,
                innerBlurPx = innerBlurPx,
            )
        } finally {
            canvas.restore()
        }
    }
    drawText(layout, color = palette.lit, shadow = Shadow.None)
}

/**
 * Draws an active word-synced line at [positionMs] with per-row masked outer/core glow and full
 * opacity swept lettering.
 */
internal fun DrawScope.drawWordSyncedPreview(
    layout: TextLayoutResult,
    words: List<TimedWord>,
    positionMs: Long,
    palette: PreviewLyricsPalette,
    scratch: PreviewSweepScratch,
) {
    if (layout.layoutInput.text.isEmpty()) return
    val places = scratch.places
    places.measure(layout, words)
    if (places.rows.isEmpty()) {
        drawText(layout, color = palette.dim, shadow = Shadow.None)
        return
    }

    scratch.featherPx = SweepFeather.toPx()
    scratch.minFeatherPx = MinSweepFeather.toPx()
    scratch.risePx = WordRise.toPx()
    scratch.outerBlurPx = OuterGlowBlur.toPx()
    scratch.innerBlurPx = InnerGlowBlur.toPx()
    scratch.tailPx = (scratch.outerBlurPx * 0.55f).coerceAtLeast(scratch.minFeatherPx)

    for (row in 0 until layout.lineCount) {
        drawRowBloom(layout, row, words, positionMs, palette, scratch)
    }
    drawSweptWords(layout, words, positionMs, palette, scratch)
}

private fun DrawScope.drawGlowLayers(
    layout: TextLayoutResult,
    palette: PreviewLyricsPalette,
    scratch: PreviewSweepScratch,
    outerAlpha: Float,
    innerAlpha: Float,
    outerBlurPx: Float,
    innerBlurPx: Float,
    topLeft: Offset = Offset.Zero,
) {
    if (outerAlpha > MIN_GLOW_ALPHA) {
        drawText(
            layout,
            color = palette.outerGlow.copy(alpha = outerAlpha * BLOOM_FILL_RATIO),
            topLeft = topLeft,
            shadow = scratch.outerShadow.get(palette.outerGlow, outerAlpha, outerBlurPx),
        )
    }
    if (innerAlpha > MIN_GLOW_ALPHA) {
        drawText(
            layout,
            color = palette.coreGlow.copy(alpha = innerAlpha * INNER_BLOOM_FILL_RATIO),
            topLeft = topLeft,
            shadow = scratch.innerShadow.get(palette.coreGlow, innerAlpha, innerBlurPx),
        )
    }
}

private fun DrawScope.drawRowBloom(
    layout: TextLayoutResult,
    row: Int,
    words: List<TimedWord>,
    positionMs: Long,
    palette: PreviewLyricsPalette,
    scratch: PreviewSweepScratch,
) {
    val rowLayout = scratch.rowLayouts.layoutFor(layout, row) ?: return
    scratch.collectRow(scratch.places.rows, row)
    if (scratch.rowWordCount == 0) return

    var peakStrength = 0f
    var uniformFullRow = true
    var maxRowRise = 0f
    for (k in 0 until scratch.rowWordCount) {
        val word = words[scratch.rowWords[k]]
        val strength = word.wordGlowAt(positionMs)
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
            val strength = words[scratch.rowWords[k]].wordGlowAt(positionMs)
            if (strength / peakStrength < 0.96f) {
                uniformFullRow = false
                break
            }
        }
    }

    val bloomRise = scratch.risePx * minOf(maxRowRise, WORD_REST_RISE)
    val bloomPad = scratch.outerBlurPx * BLOOM_BOUNDS_PAD_MULTIPLIER
    val layerLeft = layout.getLineLeft(row) - bloomPad
    val layerRight = layout.getLineRight(row) + bloomPad
    if (layerRight <= layerLeft) return

    val rowLeft = scratch.rowLayouts.leftFor(layout, row)
    val rowTop = scratch.rowLayouts.topFor(layout, row)
    val top = minOf(layout.getLineTop(row), rowTop) - bloomRise - bloomPad
    val bottom =
        maxOf(layout.getLineBottom(row), rowTop + rowLayout.size.height) - bloomRise + bloomPad
    val layerBounds = scratch.layerBounds.get(layerLeft, top, layerRight, bottom)

    val masked = !uniformFullRow
    if (masked) {
        buildBloomMask(words, scratch, positionMs, peakStrength, layerLeft, layerRight)
    }

    val outerPeak = if (palette.dark) DARK_WORD_OUTER_ALPHA else LIGHT_WORD_OUTER_ALPHA
    val innerPeak = if (palette.dark) DARK_WORD_INNER_ALPHA else LIGHT_WORD_INNER_ALPHA
    drawIntoCanvas { canvas ->
        canvas.saveLayer(layerBounds, scratch.bloomPaint)
        try {
            drawGlowLayers(
                layout = rowLayout,
                palette = palette,
                scratch = scratch,
                outerAlpha = outerPeak * peakStrength,
                innerAlpha = innerPeak * peakStrength,
                outerBlurPx = scratch.outerBlurPx,
                innerBlurPx = scratch.innerBlurPx,
                topLeft = Offset(rowLeft, rowTop - bloomRise),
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

private fun buildBloomMask(
    words: List<TimedWord>,
    scratch: PreviewSweepScratch,
    positionMs: Long,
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
        (words[word].wordGlowAt(positionMs) / peakStrength).coerceIn(0f, 1f)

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
        val strength = words[word].wordGlowAt(positionMs)
        val progress = words[word].sweepProgressAt(positionMs)
        val rel = (strength / peakStrength).coerceIn(0f, 1f)
        val tailFromPrev =
            if (prevLitEndAlpha > 0f) {
                val dist = (left - prevLitEndX).coerceAtLeast(0f)
                prevLitEndAlpha * (1f - dist / tailPx).coerceIn(0f, 1f)
            } else 0f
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

private fun DrawScope.drawSweptWords(
    layout: TextLayoutResult,
    words: List<TimedWord>,
    positionMs: Long,
    palette: PreviewLyricsPalette,
    scratch: PreviewSweepScratch,
) {
    val places = scratch.places
    val rows = places.rows
    val lefts = places.lefts
    val rights = places.rights
    val count = rows.size
    val risePx = scratch.risePx
    val lit = palette.lit
    val unsung = palette.dim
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
                    translate(top = -risePx * WORD_REST_RISE) {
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
            val riseNorm = words[i].wordRiseAt(positionMs)

            val kind =
                when {
                    progress <= 0f && riseNorm <= 0.001f -> BATCH_UNSUNG
                    progress >= 1f && abs(riseNorm - WORD_REST_RISE) < 0.005f -> BATCH_SETTLED_LIT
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

private const val MIN_GLOW_ALPHA = 0.005f
private const val BLOOM_BOUNDS_PAD_MULTIPLIER = 1.25f
private const val BLOOM_FILL_RATIO = 0.22f
private const val INNER_BLOOM_FILL_RATIO = 0.30f

private const val DARK_LINE_OUTER_ALPHA = 0.68f
private const val LIGHT_LINE_OUTER_ALPHA = 0.32f
private const val DARK_LINE_INNER_ALPHA = 0.48f
private const val LIGHT_LINE_INNER_ALPHA = 0.22f

private const val DARK_WORD_OUTER_ALPHA = 0.80f
private const val LIGHT_WORD_OUTER_ALPHA = 0.38f
private const val DARK_WORD_INNER_ALPHA = 0.58f
private const val LIGHT_WORD_INNER_ALPHA = 0.26f

private const val BATCH_NONE = 0
private const val BATCH_UNSUNG = 1
private const val BATCH_SETTLED_LIT = 2

private val OuterGlowBlur = 16.dp
private val InnerGlowBlur = 5.dp
private val WordRise = 2.dp
private val SweepFeather = 24.dp
private val MinSweepFeather = 8.dp

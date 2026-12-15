/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.util.lerp
import com.bobbyesp.metadator.feature.player.lyrics.motion.WORD_REST_RISE
import com.bobbyesp.metadator.feature.player.lyrics.motion.sweepProgressAt
import com.bobbyesp.metadator.feature.player.lyrics.motion.wordGlowAt
import com.bobbyesp.metadator.feature.player.lyrics.motion.wordRiseAt
import com.bobbyesp.metadator.lyrics.api.TimedWord

/**
 * The glow of one row, as strong as its brightest word, and faded word by word through a mask so
 * that it lights only the words that glow and fades between them rather than stopping at a space.
 */
internal fun DrawScope.drawRowBloom(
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

    // Raise the glow with the row's highest word (capped at resting rise) so it lifts once when
    // the row starts instead of dipping as each new word begins.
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
 * Populates [SweepScratch.maskStops] with horizontal glow alpha stops across the row so each word
 * matches its own glow strength, the active word sweeps to the voice position, and lit words fade
 * out cleanly with a short trailing tail.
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
                // Grow the tail smoothly as the word sweeps so it does not jump when the word
                // finishes.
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

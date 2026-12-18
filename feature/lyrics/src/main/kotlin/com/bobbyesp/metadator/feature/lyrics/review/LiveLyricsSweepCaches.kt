/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.review

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.util.lerp
import com.bobbyesp.metadator.core.designsystem.theme.LocalDarkTheme
import com.bobbyesp.metadator.lyrics.api.TimedWord

@Immutable
internal class PreviewLyricsPalette(
    val dim: Color,
    val lit: Color,
    val coreGlow: Color,
    val outerGlow: Color,
    val dark: Boolean,
)

@Composable
internal fun rememberPreviewLyricsPalette(): PreviewLyricsPalette {
    val colors = MaterialTheme.colorScheme
    val dark = LocalDarkTheme.current
    return remember(colors.onSurface, colors.primary, dark) {
        PreviewLyricsPalette(
            dim = colors.onSurface.copy(alpha = 0.36f),
            lit = if (dark) lerp(Color.White, colors.primary, 0.12f) else colors.primary,
            coreGlow = if (dark) Color.White else colors.primary,
            outerGlow = colors.primary,
            dark = dark,
        )
    }
}

/**
 * Reusable draw-phase caches for active lyric glow and word-by-word sweep so playback redraws at
 * frame rate with zero per-frame allocations.
 */
internal class PreviewSweepScratch(dark: Boolean) {
    val places = WordPlacesCache()
    val rowLayouts = LineRowCache()
    val bloomPaint = Paint().apply { blendMode = if (dark) BlendMode.Screen else BlendMode.SrcOver }
    val outerShadow = ShadowCache()
    val innerShadow = ShadowCache()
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

    fun featherFor(wordWidth: Float): Float =
        minOf(featherPx, wordWidth.coerceAtLeast(1f) * SWEEP_FEATHER_RATIO)
            .coerceAtLeast(minFeatherPx)

    fun bloomFeatherFor(wordWidth: Float): Float =
        minOf(featherFor(wordWidth) * 0.65f, outerBlurPx).coerceAtLeast(minFeatherPx)
}

internal class RectCache {
    private var left = Float.NaN
    private var top = Float.NaN
    private var right = Float.NaN
    private var bottom = Float.NaN
    private var cached = Rect.Zero

    fun get(left: Float, top: Float, right: Float, bottom: Float): Rect {
        if (left != this.left || top != this.top || right != this.right || bottom != this.bottom) {
            this.left = left
            this.top = top
            this.right = right
            this.bottom = bottom
            cached = Rect(left, top, right, bottom)
        }
        return cached
    }
}

internal class ShadowCache {
    private var color = Color.Unspecified
    private var alpha = Float.NaN
    private var blur = Float.NaN
    private var cached = Shadow.None

    fun get(color: Color, alpha: Float, blurPx: Float): Shadow {
        if (color != this.color || alpha != this.alpha || blurPx != blur) {
            this.color = color
            this.alpha = alpha
            blur = blurPx
            cached = Shadow(color.copy(alpha = alpha), Offset.Zero, blurPx)
        }
        return cached
    }
}

internal class WordPlacesCache {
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
        val nextRows = IntArray(words.size)
        val nextLefts = FloatArray(words.size)
        val nextRights = FloatArray(words.size)
        for (i in words.indices) {
            val first = words[i].start.coerceIn(0, lastChar)
            val last = (words[i].end - 1).coerceIn(first, lastChar)
            nextRows[i] = layout.getLineForOffset(first)
            nextLefts[i] = layout.getBoundingBox(first).left
            nextRights[i] =
                if (layout.getLineForOffset(last) == nextRows[i]) layout.getBoundingBox(last).right
                else layout.getLineRight(nextRows[i])
        }
        rows = nextRows
        lefts = nextLefts
        rights = nextRights
    }
}

/**
 * Measures each wrapped row separately in layout phase so per-row glow never clips at line breaks.
 */
internal class LineRowCache {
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

internal fun TimedWord.sweepProgressAt(positionMs: Long): Float =
    when {
        positionMs <= startMs -> 0f
        endMs <= startMs || positionMs >= endMs -> 1f
        else -> ((positionMs - startMs).toFloat() / (endMs - startMs)).coerceIn(0f, 1f)
    }

private val TimedWord.heldDurationMs: Float
    get() = (endMs - startMs).toFloat().coerceIn(0f, LONGEST_NOTE_MS)

internal fun TimedWord.wordGlowAt(positionMs: Long): Float {
    if (positionMs <= startMs) return 0f
    val held = heldDurationMs
    val elapsed = (positionMs - startMs).toFloat()
    val attackMs = held.coerceIn(GLOW_MIN_ATTACK_MS, GLOW_MAX_ATTACK_MS)
    val inv = 1f - (elapsed / attackMs).coerceIn(0f, 1f)
    val reached = 1f - inv * inv * inv
    val over = elapsed - held
    if (over <= 0f) return reached
    val trail = minOf(reached, SUNG_WORD_GLOW_TRAIL)
    val settleT = (over / GLOW_SETTLE_MS).coerceIn(0f, 1f)
    return lerp(reached, trail, settleT * settleT * (3f - 2f * settleT))
}

internal fun TimedWord.wordRiseAt(positionMs: Long): Float {
    if (positionMs <= startMs) return 0f
    val held = heldDurationMs
    val elapsed = (positionMs - startMs).toFloat()
    val riseMs = held.coerceIn(SHORTEST_RISE_MS, LONGEST_RISE_MS)
    val t = (elapsed / riseMs).coerceIn(0f, 1f)
    val rise = 1f - (1f - t) * (1f - t)
    val over = elapsed - held
    if (over <= 0f) return rise
    val settleT = (over / WORD_SETTLE_MS).coerceIn(0f, 1f)
    return lerp(rise, WORD_REST_RISE, settleT * settleT * (3f - 2f * settleT))
}

internal const val WORD_REST_RISE = 0.6f
private const val SWEEP_FEATHER_RATIO = 0.65f
private const val SUNG_WORD_GLOW_TRAIL = 0.48f
private const val LONGEST_NOTE_MS = 2_400f
private const val GLOW_MIN_ATTACK_MS = 85f
private const val GLOW_MAX_ATTACK_MS = 180f
private const val GLOW_SETTLE_MS = 650f
private const val SHORTEST_RISE_MS = 180f
private const val LONGEST_RISE_MS = 320f
private const val WORD_SETTLE_MS = 280f

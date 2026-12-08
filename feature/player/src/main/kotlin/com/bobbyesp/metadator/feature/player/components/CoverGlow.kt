/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.theme.LocalDarkTheme
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.ui.component.loadArtworkWash
import com.bobbyesp.metadator.feature.player.backdrop.tonedForBackdrop
import kotlin.math.ceil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * How much of its glow a cover has, from 0 to 1, read while drawing. Every cover of the player's
 * sheet is given the same, whichever of them is the one drawn on the way between two places.
 */
internal val LocalCoverGlow = staticCompositionLocalOf<() -> Float> { { 0f } }

/**
 * The light [track]'s cover gives off around it, mostly below, as if it stood off the screen. It is
 * the cover's own wash, the one the backdrop is made of, stretched past the cover: each side glows
 * in the colors beside it, and the glow agrees with the backdrop it falls on. A glow of one color
 * taken from the theme matched neither.
 *
 * The wash is faded out by rings rather than blurred: how far a blur spreads past its radius is the
 * platform's business, and this must end where it says, on every version. [CoverGlowTop] is the
 * room a layout that clips has to leave above the cover. It is drawn as part of the cover, so it
 * takes the cover's size and place through every move, and a small cover has a small one.
 */
@Composable
internal fun Modifier.coverGlow(track: Track, shape: Shape): Modifier {
    val context = LocalContext.current
    val dark = LocalDarkTheme.current
    val fallback = MaterialTheme.colorScheme.primaryContainer
    val spec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    val presence = LocalCoverGlow.current
    val fills = remember { GlowFills() }

    val uri = track.artworkRef?.uri
    val cacheKey = track.artworkCacheKey
    LaunchedEffect(uri, cacheKey, dark, fallback) {
        val wash =
            uri?.let { loadArtworkWash(context, it, cacheKey) }
                ?.let { withContext(Dispatchers.Default) { it.tonedForBackdrop(dark) } }
        fills.show(GlowFill(wash, fallback), spec)
    }

    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val corner = (outline as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 0f
        val scale = (size.minDimension / FullGlowCover.toPx()).coerceAtMost(1f)
        val drop = CoverGlowDrop.toPx() * scale
        val reach = CoverGlowSpread.toPx() * scale
        val ringWidth = (reach + drop) / GLOW_RINGS
        // The glow's layer has to hold all of it, and an offscreen layer cuts what is outside.
        val margin = ceil(reach + drop).toInt()
        val layerSize = IntSize(size.width.toInt() + 2 * margin, size.height.toInt() + 2 * margin)
        val washOffset = IntOffset((margin - reach).toInt(), (margin + drop - reach).toInt())
        val washSize = IntSize((size.width + 2 * reach).toInt(), (size.height + 2 * reach).toInt())

        val mask = obtainGraphicsLayer().apply { blendMode = BlendMode.DstIn }
        mask.record(size = layerSize) {
            translate(margin.toFloat(), margin.toFloat()) {
                // Rings around a cover a little lower than this one. This one hides the innermost,
                // all but at its foot, so the light fades from there with no step.
                val ring = Stroke(ringWidth)
                repeat(GLOW_RINGS) { index ->
                    // The middle of the ring, which is as far out as its stroke is centered.
                    val out = (index + 0.5f) * ringWidth - drop
                    val fade = 1f - (index + 0.5f) / GLOW_RINGS
                    drawRoundRect(
                        color = Color.Black,
                        topLeft = Offset(-out, drop - out),
                        size = Size(size.width + 2 * out, size.height + 2 * out),
                        cornerRadius = CornerRadius((corner + out).coerceAtLeast(0f)),
                        alpha = fade * fade,
                        style = ring,
                    )
                }
            }
        }
        val glow =
            obtainGraphicsLayer().apply {
                compositingStrategy = CompositingStrategy.Offscreen
                topLeft = IntOffset(-margin, -margin)
            }

        onDrawBehind {
            val strength = presence().coerceIn(0f, 1f)
            val to = fills.to
            if (strength == 0f || to == null) return@onDrawBehind
            val from = fills.from
            val arrival = fills.arrival.value
            glow.alpha = GLOW_ALPHA * strength
            glow.record(size = layerSize) {
                if (from != null) fill(from, washOffset, washSize, alpha = 1f)
                fill(to, washOffset, washSize, alpha = if (from != null) arrival else 1f)
                drawLayer(mask)
            }
            drawLayer(glow)
        }
    }
}

private fun DrawScope.fill(fill: GlowFill, offset: IntOffset, size: IntSize, alpha: Float) {
    val wash = fill.wash
    if (wash != null) {
        drawImage(
            image = wash,
            dstOffset = offset,
            dstSize = size,
            alpha = alpha,
            filterQuality = FilterQuality.Low,
        )
    } else {
        drawRect(
            color = fill.color,
            topLeft = Offset(offset.x.toFloat(), offset.y.toFloat()),
            size = Size(size.width.toFloat(), size.height.toFloat()),
            alpha = alpha,
        )
    }
}

/** What a glow is drawn from: the cover's wash, or a color where the cover has none. */
@Immutable private class GlowFill(val wash: ImageBitmap?, val color: Color)

/**
 * The glow being shown, and the one it replaces while the new one comes in over it, so the glow
 * changes with the cover and not before it: until a new song's wash is made, the old one stays.
 */
@Stable
private class GlowFills {
    var from by mutableStateOf<GlowFill?>(null)
        private set

    var to by mutableStateOf<GlowFill?>(null)
        private set

    val arrival = Animatable(1f)

    suspend fun show(fill: GlowFill, spec: AnimationSpec<Float>) {
        val shown = to
        if (shown == null) {
            to = fill
            return
        }
        from = shown
        to = fill
        arrival.snapTo(0f)
        arrival.animateTo(1f, spec)
        from = null
    }
}

private val CoverGlowSpread = 40.dp
private val CoverGlowDrop = 16.dp

/** How far the cover's glow reaches above it. */
internal val CoverGlowTop: Dp = CoverGlowSpread - CoverGlowDrop

/** The size from which a cover has the whole of the glow. */
private val FullGlowCover = 240.dp

private const val GLOW_RINGS = 56

/** Where the glow is at its strongest. */
private const val GLOW_ALPHA = 0.4f

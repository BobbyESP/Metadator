/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.components

import android.content.Context
import android.graphics.Matrix
import android.util.LruCache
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.theme.LocalDarkTheme
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.ui.component.loadArtworkWash
import com.bobbyesp.metadator.feature.player.backdrop.tonedForBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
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
 * Drawn as rings that fade out, each painted with the wash, and not as a blurred shadow or through
 * a layer: how far a blur spreads is the platform's business and this must end where it says, and a
 * layer would hold a buffer larger than the cover for as long as the player is open. [CoverGlowTop]
 * is the room a layout that clips has to leave above the cover. It is drawn as part of the cover,
 * so it takes the cover's size and place through every move, and a small cover has a small one.
 */
@Composable
internal fun Modifier.coverGlow(track: Track, shape: Shape): Modifier {
    val context = LocalContext.current
    val dark = LocalDarkTheme.current
    val fallback by rememberUpdatedState(MaterialTheme.colorScheme.primaryContainer)
    val spec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    val presence by rememberUpdatedState(LocalCoverGlow.current)
    val fills = remember { GlowFills() }

    val uri = track.artworkRef?.uri
    val cacheKey = track.artworkCacheKey
    LaunchedEffect(uri, cacheKey, dark) {
        // A cover whose glow cannot show (the bar's, a paused song's) loads nothing until it can.
        snapshotFlow { presence() > 0f }.first { it }
        val wash = uri?.let { glowWash(context, it, cacheKey, dark) }
        fills.show(GlowFill(wash), spec)
    }

    return drawWithCache {
        if (size.minDimension <= 0f) return@drawWithCache onDrawBehind {}
        val outline = shape.createOutline(size, layoutDirection, this)
        val corner = (outline as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 0f
        val scale = (size.minDimension / FullGlowCover.toPx()).coerceAtMost(1f)
        val drop = CoverGlowDrop.toPx() * scale
        val reach = CoverGlowSpread.toPx() * scale
        val rings = GlowRings(size, corner, drop, ringWidth = (reach + drop) / GLOW_RINGS)
        val brushes =
            GlowBrushes(
                topLeft = Offset(-reach, drop - reach),
                size = Size(size.width + 2 * reach, size.height + 2 * reach),
            )

        onDrawBehind {
            val strength = presence().coerceIn(0f, 1f)
            val to = fills.to
            if (strength == 0f || to == null) return@onDrawBehind
            val from = fills.from
            val arrival = if (from == null) 1f else fills.arrival.value.coerceIn(0f, 1f)
            val alpha = GLOW_ALPHA * strength
            if (from != null) rings.draw(this, brushes.of(from, fallback), alpha * (1f - arrival))
            rings.draw(this, brushes.of(to, fallback), alpha * arrival)
        }
    }
}

/**
 * Rings around a cover a little lower than this one, which hides the innermost all but at its foot.
 */
private class GlowRings(
    private val cover: Size,
    private val corner: Float,
    private val drop: Float,
    private val ringWidth: Float,
) {
    private val stroke = Stroke(ringWidth)

    fun draw(scope: DrawScope, brush: Brush, alpha: Float) {
        if (alpha <= 0f) return
        repeat(GLOW_RINGS) { index ->
            // The middle of the ring, which is as far out as its stroke is centered.
            val out = (index + 0.5f) * ringWidth - drop
            val fade = 1f - (index + 0.5f) / GLOW_RINGS
            scope.drawRoundRect(
                brush = brush,
                topLeft = Offset(-out, drop - out),
                size = Size(cover.width + 2 * out, cover.height + 2 * out),
                cornerRadius = CornerRadius((corner + out).coerceAtLeast(0f)),
                alpha = alpha * fade * fade,
                style = stroke,
            )
        }
    }
}

/**
 * The wash spread over the glow's bounds, as a brush each ring paints with. Kept for the two washes
 * a crossfade draws, so a frame makes none.
 */
private class GlowBrushes(private val topLeft: Offset, private val size: Size) {
    private val made = ArrayList<Pair<ImageBitmap, Brush>>(2)

    fun of(fill: GlowFill, fallback: Color): Brush {
        val wash = fill.wash ?: return SolidColor(fallback)
        made
            .firstOrNull { it.first === wash }
            ?.let {
                return it.second
            }
        val shader =
            ImageShader(wash, TileMode.Clamp, TileMode.Clamp).apply {
                setLocalMatrix(
                    Matrix().apply {
                        setScale(size.width / wash.width, size.height / wash.height)
                        postTranslate(topLeft.x, topLeft.y)
                    }
                )
            }
        val brush = ShaderBrush(shader)
        if (made.size == 2) made.removeAt(0)
        made += wash to brush
        return brush
    }
}

/** What a glow is drawn from: the cover's wash, or the theme's color where the cover has none. */
@Immutable private class GlowFill(val wash: ImageBitmap?)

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

/**
 * The cover's wash, toned for the theme. Kept for the last few songs: the bar's cover and the full
 * player's each glow, and opening the player again would otherwise tone it again.
 */
private suspend fun glowWash(
    context: Context,
    model: Any,
    cacheKey: String?,
    dark: Boolean,
): ImageBitmap? {
    val key = cacheKey?.let { "$it#glow-$dark" }
    key?.let(GlowWashes::get)?.let {
        return it
    }
    val wash = loadArtworkWash(context, model, cacheKey) ?: return null
    val toned = withContext(Dispatchers.Default) { wash.tonedForBackdrop(dark) }
    key?.let { GlowWashes.put(it, toned) }
    return toned
}

/** A wash is 128 px at most, 64 KB: these few cost next to nothing. */
private val GlowWashes = LruCache<String, ImageBitmap>(4)

private val CoverGlowSpread = 40.dp
private val CoverGlowDrop = 16.dp

/** How far the cover's glow reaches above it. */
internal val CoverGlowTop: Dp = CoverGlowSpread - CoverGlowDrop

/** The size from which a cover has the whole of the glow. */
private val FullGlowCover = 240.dp

private const val GLOW_RINGS = 56

/** Where the glow is at its strongest. */
private const val GLOW_ALPHA = 0.4f

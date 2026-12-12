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
import com.bobbyesp.metadator.core.ui.component.artworkModel
import com.bobbyesp.metadator.core.ui.component.loadArtworkWash
import com.bobbyesp.metadator.feature.player.backdrop.tonedForBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Cover glow intensity (0 to 1), read during the draw phase. Shared across every cover in the
 * player sheet so the glow stays consistent regardless of which cover is drawn mid-transition.
 */
internal val LocalCoverGlow = staticCompositionLocalOf<() -> Float> { { 0f } }

/**
 * Draws an ambient glow behind [track]'s cover—weighted slightly downward—using the cover's own
 * blurred wash stretched past its edges so each side glows in its local colors and blends with the
 * backdrop.
 *
 * Rendered as fading concentric rings painted with the wash rather than a blur shadow or offscreen
 * layer, keeping the spread strictly bounded without holding a large offscreen buffer. Layouts that
 * clip above the cover should reserve [CoverGlowTop]. Because the glow is drawn on the cover
 * itself, it automatically scales and moves with the cover.
 */
@Composable
internal fun Modifier.coverGlow(track: Track, shape: Shape): Modifier {
    val context = LocalContext.current
    val dark = LocalDarkTheme.current
    val fallback by rememberUpdatedState(MaterialTheme.colorScheme.primaryContainer)
    val spec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    val presence by rememberUpdatedState(LocalCoverGlow.current)
    val fills = remember { GlowFills() }

    val model = track.artworkModel()
    val cacheKey = track.artworkCacheKey
    LaunchedEffect(model, cacheKey, dark) {
        // Skip loading the wash while the glow is hidden (such as in the mini bar or when paused).
        snapshotFlow { presence() > 0f }.first { it }
        val wash = glowWash(context, model, cacheKey, dark)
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
 * Draws concentric fading rings offset slightly downward so the cover hides most of the inner
 * rings.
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
            // Offset to the center of this ring's stroke.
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

/** Caches up to two wash [ShaderBrush]es (for crossfading) so draw frames allocate none. */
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

/** Glow source backed by the cover's wash, or the theme fallback color when [wash] is null. */
@Immutable private class GlowFill(val wash: ImageBitmap?)

/**
 * Manages crossfading between the previous and next glow fills so the old glow stays visible until
 * the new wash finishes loading.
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
 * Loads and tones the cover's wash for the current theme, caching recent tracks so reopening the
 * player avoids re-toning.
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

/** Small cache for toned washes (each is at most 128 px / ~64 KB). */
private val GlowWashes = LruCache<String, ImageBitmap>(4)

private val CoverGlowSpread = 40.dp
private val CoverGlowDrop = 16.dp

/** How far the cover's glow reaches above it. */
internal val CoverGlowTop: Dp = CoverGlowSpread - CoverGlowDrop

/** Cover size at which the glow reaches full spread and drop. */
private val FullGlowCover = 240.dp

private const val GLOW_RINGS = 56
private const val GLOW_ALPHA = 0.4f

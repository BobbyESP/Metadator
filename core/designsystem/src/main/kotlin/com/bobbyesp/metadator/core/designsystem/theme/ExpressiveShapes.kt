/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.theme

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.shape.CornerRounding
import androidx.compose.foundation.shape.MorphPolygonShape
import androidx.compose.foundation.shape.PolygonShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

/**
 * Material Expressive polygon shapes built on Compose's `PolygonShape`.
 *
 * Reserve these for standalone surfaces—a solid fill (such as a color swatch or empty-state badge)
 * or a single prominent photo (such as an artist header). Avoid using them on:
 * - Scrolling list rows or cells, because clipping a polygon path every frame is expensive and
 *   lacks antialiasing below Android 13.
 * - Album covers, because non-rectangular clips crop the artwork itself.
 * - Buttons, text fields, chips, and menus, which rely on Material's standard shape semantics.
 */
object ExpressiveShapes {

    /**
     * Creates a Material cookie polygon with [lobes] rounded bumps, matching
     * `MaterialShapes.Cookie9Sided` and `Cookie12Sided`. Returns a fresh instance per call because
     * morphing shapes require dedicated instances.
     */
    fun cookie(lobes: Int): PolygonShape =
        PolygonShape.star(
                numPoints = lobes,
                innerRadiusRatio = 0.8f,
                outerRounding = CornerRounding.fraction(0.5f),
            )
            .apply { transform { rotate(-90f) } }

    /**
     * Whether clipped polygon images render with antialiased edges on this device (Android 13+).
     * Solid fills render smoothly on all API levels.
     */
    val isPictureClipSmooth: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
}

/**
 * [MorphPolygonShape] wrapper interpolating between two polygons at [progress]. Solid backgrounds
 * follow [progress] automatically; to clip content to a morphing outline, use [clipMorphing].
 */
@Stable
class MorphingShape
internal constructor(start: PolygonShape, end: PolygonShape, internal val progress: () -> Float) :
    Shape {
    private val morph = MorphPolygonShape(start, end, progress)

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        morph.createOutline(size, layoutDirection, density)
}

/** Remembers a [MorphingShape] from [start] to [end] with [progress] read in the draw phase. */
@Composable
fun rememberMorphingShape(
    start: PolygonShape,
    end: PolygonShape,
    progress: () -> Float,
): MorphingShape = remember(start, end) { MorphingShape(start, end, progress) }

/**
 * Morphs from [start] to [end] once on entrance using the theme's spatial motion, then stops so it
 * incurs no ongoing draw cost once settled.
 *
 * The morph waits while [enabled] is `false`, so a screen can hold it until its own transition has
 * finished. Once it has played it does not play again when a lazy list item scrolls back into view,
 * and a rotation does not replay it.
 */
@Composable
fun rememberEntranceMorph(
    start: PolygonShape,
    end: PolygonShape,
    enabled: Boolean = true,
): MorphingShape {
    var played by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (played) 1f else 0f) }
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(progress, enabled) {
        if (enabled && progress.value < 1f) {
            progress.animateTo(1f, spec)
            played = true
        }
    }
    return rememberMorphingShape(start, end) { progress.value }
}

/**
 * Clips content to a morphing [shape]. Plain `Modifier.clip` caches its outline while the layout
 * size stays constant, freezing the clip on the first frame. This layer reads
 * [MorphingShape.progress] during draw and rebuilds the outline only while the morph is in motion.
 */
fun Modifier.clipMorphing(shape: MorphingShape): Modifier = graphicsLayer {
    this.shape = MorphFrame(shape, shape.progress())
    clip = true
}

// Wraps shape and progress as a data class so graphicsLayer sees a new Shape each frame and
// rebuilds its outline.
private data class MorphFrame(val shape: Shape, val at: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        shape.createOutline(size, layoutDirection, density)
}

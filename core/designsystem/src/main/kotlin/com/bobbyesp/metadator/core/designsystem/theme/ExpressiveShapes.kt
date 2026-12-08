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
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Shape

/**
 * Material's expressive shapes, beyond the corner scale, on Compose's own `PolygonShape`.
 *
 * They mark what stands alone: a solid fill (a swatch, the shape behind an empty state's icon) or
 * one prominent picture (an artist on their own page). They stay out of:
 * - rows and cells of a scrolling list: a polygon is clipped as a path, frame after frame, and
 *   below Android 13 a clipped path has no antialiasing;
 * - covers: a polygon hides part of the artwork, which is what the app is about;
 * - buttons, fields, chips and menus: Material already gives them their shapes, and they are told
 *   apart by them.
 */
object ExpressiveShapes {

    /**
     * Material's cookie: a circle with [lobes] soft bumps around it, the same as
     * `MaterialShapes.Cookie9Sided` and `Cookie12Sided`. A new instance each call, since a shape
     * that morphs needs one of its own.
     */
    fun cookie(lobes: Int): PolygonShape =
        PolygonShape.star(
                numPoints = lobes,
                innerRadiusRatio = 0.8f,
                outerRounding = CornerRounding.fraction(0.5f),
            )
            .apply { transform { rotate(-90f) } }

    /**
     * Whether a picture can be clipped to a polygon here with smooth edges: from Android 13. A
     * color filled in one is smooth everywhere.
     */
    val isPictureClipSmooth: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
}

/**
 * [end], grown out of [start] as it first shows, with the theme's spatial motion, then still: it
 * costs nothing once it has settled. The progress is read while drawing, so it never recomposes.
 */
@Composable
fun rememberEntranceMorph(start: PolygonShape, end: PolygonShape): Shape {
    val progress = remember { Animatable(0f) }
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(progress) { progress.animateTo(1f, spec) }
    return remember(start, end) { MorphPolygonShape(start, end) { progress.value } }
}

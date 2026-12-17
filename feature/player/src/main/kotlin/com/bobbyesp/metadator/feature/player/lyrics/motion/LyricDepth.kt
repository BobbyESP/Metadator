/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.motion

/**
 * Returns the blur radius in dp for a line [signedDistance] rows from the active line (negative
 * above, positive below). Past lines soften sooner than upcoming ones to guide the eye downward,
 * while manual scrolling keeps every line sharp.
 *
 * Intentionally independent of scroll position so each settled row's RenderEffect stays cached on
 * the GPU while the list scrolls or waves instead of reallocating on every frame.
 */
internal fun lyricBlurDp(signedDistance: Int, following: Boolean): Float {
    if (!following || signedDistance == 0) return 0f
    return when {
        signedDistance <= -3 -> 5f
        signedDistance == -2 -> 3.5f
        signedDistance == -1 -> 2f
        signedDistance == 1 -> 1.5f
        signedDistance == 2 -> 2.5f
        signedDistance == 3 -> 3.5f
        else -> 4.5f
    }
}

/**
 * How opaque a line [signedDistance] rows from the one being sung is. Lines already sung dim sooner
 * than the ones to come; while the user scrolls by hand all of them are easy to read.
 */
internal fun lyricRestAlpha(signedDistance: Int, following: Boolean): Float {
    if (!following) return BROWSING_ALPHA
    return when {
        signedDistance == 0 -> 1f
        signedDistance <= -3 -> 0.16f
        signedDistance == -2 -> 0.24f
        signedDistance == -1 -> 0.36f
        signedDistance == 1 -> 0.50f
        signedDistance == 2 -> 0.36f
        signedDistance == 3 -> 0.26f
        else -> 0.18f
    }
}

private const val BROWSING_ALPHA = 0.72f

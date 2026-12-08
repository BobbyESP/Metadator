/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.motion

/**
 * How out of focus, in dp, a line [signedDistance] rows from the one being sung is: negative above
 * it, positive below. Lines already sung blur sooner than the ones to come, which keeps the eye
 * reading down, and [edgeFactor] (0 to 1) adds more near the top and bottom of the pane. While the
 * user scrolls by hand every line is sharp, to be read.
 */
internal fun lyricBlurDp(signedDistance: Int, following: Boolean, edgeFactor: Float = 0f): Float {
    if (!following || signedDistance == 0) return 0f
    val baseBlur =
        when {
            signedDistance <= -3 -> 5.5f
            signedDistance == -2 -> 4.2f
            signedDistance == -1 -> 2.4f
            signedDistance == 1 -> 1.4f
            signedDistance == 2 -> 2.8f
            signedDistance == 3 -> 4.2f
            else -> 5.2f
        }
    val edgeBlur = edgeFactor.coerceIn(0f, 1f) * EDGE_OPTICAL_BLUR_DP
    return (baseBlur + edgeBlur).coerceAtMost(MAX_LYRIC_BLUR_DP)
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

/**
 * Drops a blur too small to see, so that a line coming into focus ends sharp and loses its blur
 * layer, without rounding the rest of the way in steps.
 */
internal fun smoothBlurDp(dp: Float): Float = if (dp < BLUR_SNAP_ZERO_DP) 0f else dp

internal const val MAX_LYRIC_BLUR_DP = 7.5f
internal const val EDGE_OPTICAL_BLUR_DP = 2.8f

private const val BROWSING_ALPHA = 0.72f
private const val BLUR_SNAP_ZERO_DP = 0.08f

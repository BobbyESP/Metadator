/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.defocused
import com.bobbyesp.metadator.core.designsystem.component.ThroughFocus
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.ui.component.ArtworkImage
import com.bobbyesp.metadator.core.ui.component.preloadArtwork
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The playing song's cover, in either player. A new song's melts into the old one's: the old one
 * goes out of focus beneath while the new one shows through it, still out of focus, and sharpens.
 * The old one stays solid until covered, so the cover is never seen through and never empty.
 *
 * @param modifier how it takes its size, and what ties it to the other player's
 */
@Composable
internal fun TrackArtwork(track: Track, shape: Shape, modifier: Modifier = Modifier) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    AnimatedContent(
        targetState = rememberLoadedTrack(track) { size },
        // Each picture's focus is its transition, and the one leaving waits for it.
        transitionSpec = {
            EnterTransition.None togetherWith
                ExitTransition.KeepUntilTransitionsFinished using
                SizeTransform(clip = false)
        },
        contentKey = { it.id },
        // Clipped here and not on each picture, since the shape is what a blur must not get past.
        modifier = modifier.onSizeChanged { size = it }.clip(shape),
        label = "TrackArtwork",
    ) { shown ->
        val focus =
            transition.animateFloat(
                transitionSpec = { ThroughFocus.merging() },
                label = "Focus",
            ) {
                if (it == EnterExitState.Visible) 1f else 0f
            }
        val blur = remember(focus) { { 1f - focus.value } }
        val leaving = transition.targetState == EnterExitState.PostExit
        ArtworkImage(
            model = shown.artworkRef?.uri,
            contentDescription = null,
            modifier =
                Modifier.fillMaxSize().defocused(blur, bounded = true).graphicsLayer {
                    alpha = if (leaving) 1f else focus.value
                },
            shape = RectangleShape,
            cacheKey = shown.artworkCacheKey,
        )
    }
}

/**
 * [track] once its cover is loaded, and the one before until then: a cover that arrived while the
 * two were already mixing would pop into the middle of it.
 */
@Composable
private fun rememberLoadedTrack(track: Track, size: () -> IntSize): Track {
    val context = LocalContext.current
    var loaded by remember { mutableStateOf(track) }
    LaunchedEffect(track) {
        val uri = track.artworkRef?.uri
        if (uri != null && track.id != loaded.id) {
            withTimeoutOrNull(COVER_WAIT) {
                preloadArtwork(context, uri, track.artworkCacheKey, size())
            }
        }
        loaded = track
    }
    // The same song with other tags needs no wait.
    return if (track.id == loaded.id) track else loaded
}

private val COVER_WAIT = 600.milliseconds

/**
 * The song's cover at full size. It steps back while the music is paused, but that is done by the
 * sheet in [sharedModifier], since the bar's cover has to do the same.
 *
 * @param sharedModifier what ties it to the bar's cover, applied once it has its size
 * @param modifier how it takes its size, which differs between layouts
 */
@Composable
internal fun Cover(
    track: Track,
    shape: Shape,
    sharedModifier: Modifier,
    modifier: Modifier = Modifier.fillMaxWidth().aspectRatio(1f),
) {
    TrackArtwork(track, shape, modifier.then(sharedModifier))
}

/**
 * A faint light in the cover's color around the full player's cover while the music plays. It holds
 * still, so playing costs no frames for it.
 *
 * Drawn as rings that fade out, and not as a blurred shadow: how far a blur spreads past its radius
 * is the platform's business, and this must end exactly at [CoverGlowReach], which is the room a
 * layout that clips has to leave around the cover.
 *
 * It goes outside what ties the cover to its other places, so that it stays with the view it is on
 * and comes and goes with it, rather than travelling.
 */
@Composable
internal fun Modifier.coverGlow(shape: Shape, isPlaying: Boolean): Modifier {
    val color = MaterialTheme.colorScheme.primary
    val presence =
        animateFloatAsState(
            targetValue = if (isPlaying) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
            label = "CoverGlow",
        )
    return drawBehind {
        val strength = presence.value.coerceIn(0f, 1f)
        if (strength == 0f) return@drawBehind
        val outline = shape.createOutline(size, layoutDirection, this)
        val corner = (outline as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 0f
        val width = CoverGlowReach.toPx() / GLOW_RINGS
        val ring = Stroke(width)
        repeat(GLOW_RINGS) { index ->
            // The middle of the ring, which is as far out as its stroke is centered.
            val out = (index + 0.5f) * width
            val fade = 1f - (index + 0.5f) / GLOW_RINGS
            drawRoundRect(
                color = color,
                topLeft = Offset(-out, -out),
                size = Size(size.width + 2 * out, size.height + 2 * out),
                cornerRadius = CornerRadius(corner + out),
                alpha = GLOW_ALPHA * strength * fade * fade,
                style = ring,
            )
        }
    }
}

/** How far the cover's glow reaches past it. */
internal val CoverGlowReach: Dp = 16.dp

private const val GLOW_RINGS = 24

/** At the cover's edge, where the glow is at its strongest. */
private const val GLOW_ALPHA = 0.16f

/**
 * The key the cover is cached under. The two players ask for it at different sizes, and sharing the
 * key lets the one arriving start from the picture the other already has.
 */
internal val Track.artworkCacheKey: String?
    get() = artworkRef?.uri?.let { "artwork:$it" }

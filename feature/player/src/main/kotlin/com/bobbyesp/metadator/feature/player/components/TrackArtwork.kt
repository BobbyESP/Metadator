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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import com.bobbyesp.metadator.core.designsystem.blur.defocused
import com.bobbyesp.metadator.core.designsystem.component.ThroughFocus
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.ui.component.ArtworkImage
import com.bobbyesp.metadator.core.ui.component.artworkModel
import com.bobbyesp.metadator.core.ui.component.preloadArtwork
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Displays the playing track's cover across player layouts. On track changes, the outgoing cover
 * defocuses underneath while the incoming cover fades in and sharpens over it, keeping the old
 * cover opaque until covered so the artwork never flashes transparent or empty.
 *
 * @param modifier sizing and shared-element modifiers
 */
@Composable
internal fun TrackArtwork(track: Track, shape: Shape, modifier: Modifier = Modifier) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val loaded = rememberLoadedTrack(track) { size }
    AnimatedContent(
        targetState = loaded,
        // Let each image drive its own focus transition while the outgoing cover stays until it
        // finishes.
        transitionSpec = {
            EnterTransition.None togetherWith
                ExitTransition.KeepUntilTransitionsFinished using
                SizeTransform(clip = false)
        },
        contentKey = { it.id },
        // Clip the container rather than each child so the blur stays within the cover's shape.
        modifier = modifier.coverGlow(loaded, shape).onSizeChanged { size = it }.clip(shape),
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
            model = shown.artworkModel(),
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
 * Holds the previous track until [track]'s cover finishes preloading, preventing a late-arriving
 * image from popping in halfway through the crossfade.
 */
@Composable
private fun rememberLoadedTrack(track: Track, size: () -> IntSize): Track {
    val context = LocalContext.current
    var loaded by remember { mutableStateOf(track) }
    LaunchedEffect(track) {
        if (track.id != loaded.id) {
            withTimeoutOrNull(COVER_WAIT) {
                preloadArtwork(context, track.artworkModel(), track.artworkCacheKey, size())
            }
        }
        loaded = track
    }
    // Skip preloading when only the same track's metadata changed.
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
 * The key the cover is cached under. The two players ask for it at different sizes, and sharing the
 * key lets the one arriving start from the picture the other already has.
 */
internal val Track.artworkCacheKey: String
    get() = "artwork:${ref.uri}:$dateModifiedEpochSeconds"

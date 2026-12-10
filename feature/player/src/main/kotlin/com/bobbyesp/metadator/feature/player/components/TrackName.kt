/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.bobbyesp.metadator.core.designsystem.blur.dissolved
import com.bobbyesp.metadator.core.designsystem.component.ThroughFocus
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.designsystem.theme.resizedTo
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.ui.R as CoreUiR

/**
 * Shows the track title and artist on separate single lines, scrolling long titles with a marquee
 * so the block keeps a constant height.
 *
 * Neither line is shared with the mini bar because the expanding cover crosses between their
 * positions; instead, they transition with the rest of the full-player content.
 */
@Composable
internal fun TrackName(
    track: Track,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
        TrackLine(track) { shown ->
            Text(
                shown.title,
                style = TrackNameDefaults.titleStyle,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
            )
        }
        TrackLine(track, follows = true) { shown ->
            ArtistText(shown, TrackNameDefaults.artistStyle)
        }
    }
}

/**
 * The title and artist at the bar's size, wherever the song is named in a small space.
 *
 * @param scrolling whether a long title scrolls, rather than ending in an ellipsis
 */
@Composable
internal fun CompactTrackName(
    track: Track,
    modifier: Modifier = Modifier,
    scrolling: Boolean = false,
) {
    Column(modifier) {
        TrackLine(track) { shown ->
            if (scrolling) {
                Text(
                    shown.title,
                    style = TrackNameDefaults.barTitleStyle,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                )
            } else {
                Text(
                    shown.title,
                    style = TrackNameDefaults.barTitleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        TrackLine(track, follows = true) { shown ->
            ArtistText(shown, TrackNameDefaults.barArtistStyle)
        }
    }
}

@Composable
private fun ArtistText(track: Track, style: TextStyle) {
    Text(
        track.artist ?: stringResource(CoreUiR.string.unknown_artist),
        style = style,
        color = TrackNameDefaults.artistColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * One line about the playing song. A new song's comes in a short way from the side, sharpening as
 * it stops, while the old one's leaves the other way. Nothing clips it.
 *
 * @param follows whether this is the second line of a pair, which then starts a moment after the
 *   first so that the two do not move as one block
 */
@Composable
internal fun TrackLine(
    track: Track,
    modifier: Modifier = Modifier,
    follows: Boolean = false,
    line: @Composable (Track) -> Unit,
) {
    val delay = if (follows) FOLLOW_MS else 0
    val shift = with(LocalDensity.current) { Spacing.extraLarge.roundToPx() }
    AnimatedContent(
        targetState = track,
        transitionSpec = {
            slideInHorizontally(ThroughFocus.arriving(delay)) { shift } togetherWith
                slideOutHorizontally(ThroughFocus.leaving(delay)) { -shift } using
                SizeTransform(clip = false)
        },
        contentKey = { it.id },
        modifier = modifier,
        label = "TrackLine",
    ) { shown ->
        val focus =
            transition.animateFloat(
                transitionSpec = {
                    if (targetState == EnterExitState.Visible) ThroughFocus.arriving(delay)
                    else ThroughFocus.leaving(delay)
                },
                label = "Focus",
            ) {
                if (it == EnterExitState.Visible) 1f else 0f
            }
        val presence = remember(focus) { { focus.value } }
        Box(Modifier.dissolved(presence)) { line(shown) }
    }
}

/**
 * Shared text styles for the full player and mini bar, reusing the same weights scaled to the bar's
 * typography roles so the title and artist read as the same text in both states.
 */
internal object TrackNameDefaults {
    /** No lighter than semibold, since the title is what the eye should land on. */
    val titleStyle: TextStyle
        @Composable
        get() =
            MaterialTheme.typography.headlineSmallEmphasized.copy(fontWeight = FontWeight.SemiBold)

    val artistStyle: TextStyle
        @Composable get() = MaterialTheme.typography.bodyLarge

    /** The role for text that matters less, which is a color and not an opacity. */
    val artistColor: Color
        @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

    val barTitleStyle: TextStyle
        @Composable get() = titleStyle.resizedTo(MaterialTheme.typography.titleSmall.fontSize)

    val barArtistStyle: TextStyle
        @Composable get() = artistStyle.resizedTo(MaterialTheme.typography.bodySmall.fontSize)
}

internal val FullPresence = { 1f }

/** Stagger delay before the second line of a pair begins animating. */
private const val FOLLOW_MS = 140

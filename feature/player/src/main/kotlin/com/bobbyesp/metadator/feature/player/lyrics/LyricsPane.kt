/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.component.surface.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.TrackLyrics
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.player.R
import com.bobbyesp.metadator.feature.player.lyrics.following.PlaybackClock
import com.bobbyesp.metadator.feature.player.lyrics.following.fadingEdges
import com.bobbyesp.metadator.feature.player.lyrics.motion.LyricSlot
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import com.bobbyesp.metadator.player.api.PlaybackState
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/**
 * Displays the playing track's lyrics, syncing with playback when timed or scrolling as plain text
 * otherwise.
 *
 * @param lyrics null while they are being read
 * @param bottomClearance the room whatever floats over the bottom of the pane takes
 * @param blurSource what frosted controls over the pane blur; the lyrics are recorded into it
 * @param settled whether the player is at rest, open, which is when anything may be frosted
 * @param textScale how much larger or smaller than measured the lines are drawn, read while drawing
 * @param allowLineClick whether tapping a line plays from it. Not while the controls are hidden,
 *   where a tap is for bringing them back.
 * @param onFollowingChanged told when the user scrolls away from the line being sung, and back
 * @param onBackgroundTap told of a tap beside the lyrics
 * @param onEdit opens the editor, which is where lyrics are added or looked up
 * @param sharedClock the position to follow, when another view must agree with this one on the line
 *   being sung; its own otherwise
 * @param slotModifier for each row, given whether it is the one being sung, which is how another
 *   view of the lyrics ties a row to its own
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LyricsPane(
    lyrics: TrackLyrics?,
    playback: PlaybackState,
    positionMs: () -> Long,
    onSeek: (Long) -> Unit,
    onEdit: () -> Unit,
    onEditLyrics: () -> Unit = onEdit,
    displayMode: LyricsDisplayMode,
    bottomClearance: Dp,
    modifier: Modifier = Modifier,
    blurSource: BlurSource? = null,
    settled: Boolean = true,
    textScale: () -> Float = DefaultTextScale,
    allowLineClick: Boolean = true,
    onFollowingChanged: (Boolean) -> Unit = {},
    onBackgroundTap: (() -> Unit)? = null,
    sharedClock: PlaybackClock? = null,
    slotModifier: @Composable (slot: LyricSlot, active: Boolean) -> Modifier = { _, _ -> Modifier },
) {
    Crossfade(
        targetState = lyrics,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        modifier = modifier,
        label = "Lyrics",
    ) { shown ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when (shown) {
                null -> LateLoadingIndicator()
                TrackLyrics.None ->
                    Notice(bottomClearance) {
                        PlaceholderCard(
                            title = stringResource(R.string.no_lyrics),
                            description = stringResource(R.string.no_lyrics_description),
                            icon = Icons.Rounded.Lyrics,
                            actionText = stringResource(CoreUiR.string.edit_lyrics),
                            actionIcon = Icons.Rounded.EditNote,
                            onAction = onEditLyrics,
                            secondaryActionText = stringResource(CoreUiR.string.edit_tags),
                            onSecondaryAction = onEdit,
                        )
                    }

                TrackLyrics.Unreadable ->
                    Notice(bottomClearance) {
                        PlaceholderCard(
                            title = stringResource(R.string.lyrics_unreadable),
                            description = stringResource(R.string.lyrics_unreadable_description),
                            icon = Icons.Rounded.ErrorOutline,
                            isError = true,
                        )
                    }

                is TrackLyrics.Available ->
                    when (val song = shown.lyrics) {
                        is SongLyrics.Plain ->
                            PlainLyrics(
                                text = song.text,
                                displayMode = displayMode,
                                bottomClearance = bottomClearance,
                                blurSource = blurSource,
                                onBackgroundTap = onBackgroundTap,
                            )

                        is SongLyrics.Synced ->
                            SyncedLyrics(
                                lines = song.lines,
                                playback = playback,
                                positionMs = positionMs,
                                onSeek = onSeek,
                                displayMode = displayMode,
                                bottomClearance = bottomClearance,
                                blurSource = blurSource,
                                settled = settled,
                                textScale = textScale,
                                allowLineClick = allowLineClick,
                                onFollowingChanged = onFollowingChanged,
                                onBackgroundTap = onBackgroundTap,
                                sharedClock = sharedClock,
                                slotModifier = slotModifier,
                            )
                    }
            }
        }
    }
}

/** Delays showing the loading indicator so quick track transitions do not flash it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LateLoadingIndicator() {
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOADING_DELAY_MS.milliseconds)
        late = true
    }
    if (late) LoadingIndicator()
}

/** Wraps notice cards in a scrollable container for short landscape windows. */
@Composable
private fun Notice(bottomClearance: Dp, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = Spacing.large, bottom = Spacing.large + bottomClearance),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun PlainLyrics(
    text: String,
    displayMode: LyricsDisplayMode,
    bottomClearance: Dp,
    blurSource: BlurSource?,
    onBackgroundTap: (() -> Unit)?,
) {
    val currentBackgroundTap by rememberUpdatedState(onBackgroundTap)
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures(onTap = { currentBackgroundTap?.invoke() })
        }
    ) {
        Text(
            text,
            style = displayMode.plainStyle(),
            color = MaterialTheme.colorScheme.onSurface,
            modifier =
                Modifier.fillMaxSize()
                    .then(
                        if (blurSource != null) Modifier.blurSource(blurSource, zIndex = 1f)
                        else Modifier
                    )
                    .fadingEdges()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.large)
                    .padding(top = Spacing.huge, bottom = Spacing.huge * 2 + bottomClearance),
        )
    }
}

private val DefaultTextScale = { 1f }

private const val LOADING_DELAY_MS = 400L

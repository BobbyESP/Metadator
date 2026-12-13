/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.wide

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.blur.dissolved
import com.bobbyesp.metadator.core.designsystem.component.ThroughFocus
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.TrackLyrics
import com.bobbyesp.metadator.core.model.ImmersiveLyricsInfo
import com.bobbyesp.metadator.feature.player.components.ExitFullscreenButton
import com.bobbyesp.metadator.feature.player.components.FloatingControls
import com.bobbyesp.metadator.feature.player.components.FloatingControlsClearance
import com.bobbyesp.metadator.feature.player.components.UpNextPane
import com.bobbyesp.metadator.feature.player.components.slidingPresence
import com.bobbyesp.metadator.feature.player.lyrics.LyricsDisplayMode
import com.bobbyesp.metadator.feature.player.lyrics.LyricsPane
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController
import kotlin.math.roundToInt

/**
 * The lyrics or the queue, under a bar to switch between them. Where the controls do not fit under
 * the cover they float at the bottom of it.
 *
 * @param source what the floating controls and the edges of the lyrics blur
 * @param canEnterFullscreen whether the lyrics can take the screen now
 */
@Composable
internal fun SidePanel(
    state: WidePlayerState,
    layout: ImmersiveLyricsInfo,
    playback: PlaybackState,
    positionMs: () -> Long,
    player: PlayerController,
    lyrics: TrackLyrics?,
    compact: Boolean,
    settled: Boolean,
    source: BlurSource,
    canEnterFullscreen: Boolean,
    onLayoutChange: (ImmersiveLyricsInfo) -> Unit,
    onEdit: () -> Unit,
    onEditLyrics: () -> Unit = onEdit,
    modifier: Modifier,
    topBarModifier: Modifier,
    playButtonModifier: Modifier,
) {
    val density = LocalDensity.current
    val barSlidePx = with(density) { Spacing.large.toPx() }
    val controlsSlidePx = with(density) { Spacing.huge.toPx() }
    val bottomClearance = if (compact) FloatingControlsClearance else 0.dp
    val chromeVisible by remember(state) { computedStateOf { state.progress.value < CHROME_GONE } }
    val immersiveVisible by
        remember(state) { computedStateOf { state.progress.value > IMMERSIVE_GONE } }

    Box(modifier) {
        PaneSwitch(state.pane, Modifier.fillMaxSize()) { shown ->
            when (shown) {
                SidePane.Lyrics ->
                    LyricsColumn(state, layout, Modifier.fillMaxSize()) {
                        LyricsPane(
                            lyrics = lyrics,
                            playback = playback,
                            positionMs = positionMs,
                            onSeek = player::seekTo,
                            onEdit = onEdit,
                            onEditLyrics = onEditLyrics,
                            displayMode =
                                if (compact) LyricsDisplayMode.Compact
                                else LyricsDisplayMode.Immersive,
                            bottomClearance = bottomClearance,
                            blurSource = source,
                            settled = settled,
                            textScale = rememberLyricsTextScale(state, layout, compact),
                            allowLineClick = !state.isImmersive,
                            onFollowingChanged = state::onFollowingChanged,
                            onBackgroundTap = state::onBackgroundTap,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                SidePane.UpNext ->
                    UpNextPane(
                        playback = playback,
                        player = player,
                        topClearance = TopBarClearance,
                        bottomClearance = bottomClearance,
                        modifier = Modifier.fillMaxSize().blurSource(source, zIndex = 1f),
                    )
            }
        }

        if (chromeVisible) {
            SidePanelTopBar(
                state = state,
                canEnterFullscreen = canEnterFullscreen,
                layout = layout,
                showEdit = compact,
                onLayoutChange = { info ->
                    onLayoutChange(info)
                    state.immersive.bumpActivity()
                },
                onEdit = onEdit,
                onEditLyrics = onEditLyrics,
                modifier =
                    Modifier.fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .then(topBarModifier)
                        .padding(vertical = Spacing.small)
                        .slidingPresence(state.chromePresence, -barSlidePx),
            )
        }

        if (immersiveVisible && layout != ImmersiveLyricsInfo.Top) {
            ExitFullscreenButton(
                onClick = state.immersive::wake,
                modifier =
                    Modifier.align(Alignment.TopEnd)
                        .padding(vertical = Spacing.small)
                        .slidingPresence(state.immersivePresence, -barSlidePx),
            )
        }

        if (compact) {
            FloatingControls(
                playback = playback,
                positionMs = positionMs,
                player = player,
                source = source,
                frost = settled && chromeVisible,
                playButtonModifier = playButtonModifier,
                interactive = !state.isImmersive,
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = Spacing.medium)
                        .slidingPresence(state.chromePresence, controlsSlidePx),
            )
        }
    }
}

/**
 * Switches side panes along the direction of the switcher chips, sliding the incoming pane from its
 * chip's side while dissolving both through focus.
 */
@Composable
private fun PaneSwitch(
    pane: SidePane,
    modifier: Modifier,
    content: @Composable (SidePane) -> Unit,
) {
    val shiftPx = with(LocalDensity.current) { Spacing.extraLarge.roundToPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    AnimatedContent(
        targetState = pane,
        transitionSpec = { sideways(shiftPx, rtl) },
        modifier = modifier,
        label = "SidePane",
    ) { shown ->
        val focus =
            transition.animateFloat(
                transitionSpec = {
                    if (targetState == EnterExitState.Visible) ThroughFocus.arriving()
                    else ThroughFocus.leaving()
                },
                label = "PaneFocus",
            ) {
                if (it == EnterExitState.Visible) 1f else 0f
            }
        val presence = remember(focus) { { focus.value } }
        Box(Modifier.fillMaxSize().dissolved(presence)) { content(shown) }
    }
}

private fun AnimatedContentTransitionScope<SidePane>.sideways(
    shiftPx: Int,
    rtl: Boolean,
): ContentTransform {
    val forward = targetState.ordinal > initialState.ordinal
    val sign = (if (forward) 1 else -1) * (if (rtl) -1 else 1)
    return slideInHorizontally(ThroughFocus.arriving()) { sign * shiftPx } togetherWith
        slideOutHorizontally(ThroughFocus.leaving()) { -sign * shiftPx }
}

/**
 * Where the lyrics are read. Split and in [ImmersiveLyricsInfo.Side] they fill the panel; in full
 * screen otherwise they narrow to a reading width and move to the middle, below the header's room
 * in [ImmersiveLyricsInfo.Top].
 */
@Composable
private fun LyricsColumn(
    state: WidePlayerState,
    info: ImmersiveLyricsInfo,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier.layout { measurable, constraints ->
            val p = state.fraction
            val readingMaxWidth = ImmersiveReadingMaxWidth.roundToPx()
            val centered = info != ImmersiveLyricsInfo.Side
            val topInset =
                if (info == ImmersiveLyricsInfo.Top)
                    (TopHeaderClearance.roundToPx() * p).roundToInt()
                else 0
            val width =
                if (centered && constraints.maxWidth > readingMaxWidth) {
                    lerp(constraints.maxWidth, readingMaxWidth, p)
                } else {
                    constraints.maxWidth
                }
            val height = (constraints.maxHeight - topInset).coerceAtLeast(0)
            val placeable = measurable.measure(Constraints.fixed(width, height))
            val x = if (centered) ((constraints.maxWidth - width) * 0.5f * p).roundToInt() else 0
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.placeRelative(x, topInset)
            }
        }
    ) {
        content()
    }
}

/**
 * Lyrics are drawn a little smaller beside the song and grow as they take the screen. Drawn, not
 * measured, so that growing never wraps a line differently.
 */
@Composable
private fun rememberLyricsTextScale(
    state: WidePlayerState,
    layout: ImmersiveLyricsInfo,
    compact: Boolean,
): () -> Float {
    val side = layout == ImmersiveLyricsInfo.Side
    return remember(state, side, compact) {
        val split = if (compact) COMPACT_SPLIT_TEXT_SCALE else SPLIT_TEXT_SCALE
        val full =
            when {
                !side -> 1f
                compact -> COMPACT_SIDE_TEXT_SCALE
                else -> SIDE_TEXT_SCALE
            }
        { lerp(split, full, state.fraction) }
    }
}

/** The room the pane switcher takes above the queue. */
private val TopBarClearance = 56.dp

private const val CHROME_GONE = 0.99f
private const val IMMERSIVE_GONE = 0.01f
private const val SPLIT_TEXT_SCALE = 0.88f
private const val SIDE_TEXT_SCALE = 0.94f
private const val COMPACT_SPLIT_TEXT_SCALE = 0.92f
private const val COMPACT_SIDE_TEXT_SCALE = 0.96f

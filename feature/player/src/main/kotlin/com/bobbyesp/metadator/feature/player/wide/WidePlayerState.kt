/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.wide

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.feature.player.components.morphLeavingSpec
import com.bobbyesp.metadator.feature.player.components.morphSettledSpec
import com.bobbyesp.metadator.feature.player.components.morphSpec
import com.bobbyesp.metadator.feature.player.immersive.HideWhenIdle
import com.bobbyesp.metadator.feature.player.immersive.ImmersiveController

internal enum class SidePane {
    Lyrics,
    UpNext,
}

/**
 * What the wide player keeps between its two columns: which pane shows, whether the controls are
 * hidden for full-screen lyrics, and how far into that it is.
 *
 * @param progress how far into full screen it is, from 0 to 1, read while laying out or drawing
 */
@Stable
internal class WidePlayerState(
    paneState: MutableState<SidePane>,
    val immersive: ImmersiveController,
    val progress: State<Float>,
    songNameShown: State<Float>,
    headerNameShown: State<Float>,
) {
    var pane by paneState
        private set

    var lyricsFollowing by mutableStateOf(true)
        private set

    var layoutMenuOpen by mutableStateOf(false)
        private set

    val isImmersive: Boolean
        get() = immersive.isImmersive

    /** How far into full screen it is, from 0 to 1. Read it while laying out or drawing. */
    val fraction: Float
        get() = progress.value.coerceIn(0f, 1f)

    /** How much of what only shows outside full screen is there. */
    val chromePresence: () -> Float = { 1f - progress.value }

    /** How much of what only shows in full screen is there. */
    val immersivePresence: () -> Float = { progress.value }

    /**
     * How much of the song's name under the cover is there, and of the one in the header above
     * full-screen lyrics. Each goes as soon as the cover moves and comes back once it has landed
     * beside it, since a name that travelled with the cover would pass over it.
     */
    val songNamePresence: () -> Float = { songNameShown.value }
    val headerNamePresence: () -> Float = { headerNameShown.value }

    fun selectPane(pane: SidePane) {
        this.pane = pane
        immersive.bumpActivity()
    }

    fun showLayoutMenu(open: Boolean) {
        layoutMenuOpen = open
        immersive.bumpActivity()
    }

    fun onFollowingChanged(following: Boolean) {
        lyricsFollowing = following
    }

    /** A tap beside the lyrics: brings the controls back, or keeps them from hiding. */
    fun onBackgroundTap() {
        if (immersive.isImmersive) immersive.wake() else immersive.bumpActivity()
    }
}

/**
 * @param immersiveExitSignal changed by the sheet when Back should leave full screen
 * @param onImmersiveChanged told whether the controls are hidden
 */
@Composable
internal fun rememberWidePlayerState(
    settled: Boolean,
    hasSyncedLyrics: Boolean,
    isPlaying: Boolean,
    initialImmersive: Boolean,
    immersiveExitSignal: Int,
    onImmersiveChanged: (Boolean) -> Unit,
): WidePlayerState {
    val paneState = rememberSaveable { mutableStateOf(SidePane.Lyrics) }
    val immersive = remember { ImmersiveController(initialImmersive) }
    val immersiveNow = immersive.isImmersive
    // The same pace as the stacked player's switch to the lyrics, where the cover travels too.
    val progress =
        animateFloatAsState(
            targetValue = if (immersiveNow) 1f else 0f,
            animationSpec = morphSpec(),
            label = "WideImmersive",
        )
    val songNameShown =
        animateFloatAsState(
            targetValue = if (immersiveNow) 0f else 1f,
            animationSpec = if (immersiveNow) morphLeavingSpec() else morphSettledSpec(),
            label = "WideSongName",
        )
    val headerNameShown =
        animateFloatAsState(
            targetValue = if (immersiveNow) 1f else 0f,
            animationSpec = if (immersiveNow) morphSettledSpec() else morphLeavingSpec(),
            label = "WideHeaderName",
        )
    val state =
        remember(paneState, immersive, progress, songNameShown, headerNameShown) {
            WidePlayerState(paneState, immersive, progress, songNameShown, headerNameShown)
        }

    val onLyrics = settled && state.pane == SidePane.Lyrics && hasSyncedLyrics
    HideWhenIdle(
        controller = immersive,
        allowed = onLyrics,
        canHide = isPlaying && state.lyricsFollowing && !state.layoutMenuOpen,
    )
    LaunchedEffect(immersiveExitSignal) {
        if (immersiveExitSignal > 0 && immersive.isImmersive) immersive.wake()
    }
    LaunchedEffect(onLyrics) { if (!onLyrics && immersive.isImmersive) immersive.wake() }
    LaunchedEffect(immersive.isImmersive) {
        if (immersive.isImmersive) state.showLayoutMenu(false)
        onImmersiveChanged(immersive.isImmersive)
    }
    return state
}

/**
 * The safe drawing padding, kept as it was while [frozen]. The system bars hide in full screen, and
 * following them would move everything as they go.
 */
@Composable
internal fun rememberFrozenSafeDrawingPadding(frozen: Boolean): PaddingValues {
    val live = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    val held = remember { arrayOf(PaddingValues(0.dp)) }
    if (!frozen) {
        held[0] =
            PaddingValues(
                start = live.calculateStartPadding(direction),
                top = live.calculateTopPadding(),
                end = live.calculateEndPadding(direction),
                bottom = live.calculateBottomPadding(),
            )
    }
    return held[0]
}

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.player.lyrics.following.BackToCurrentLinePill
import com.bobbyesp.metadator.feature.player.lyrics.following.PlaybackClock
import com.bobbyesp.metadator.feature.player.lyrics.following.edgeFactorOf
import com.bobbyesp.metadator.feature.player.lyrics.following.fadingEdges
import com.bobbyesp.metadator.feature.player.lyrics.following.rememberLyricsFollowState
import com.bobbyesp.metadator.feature.player.lyrics.following.rememberPlaybackClock
import com.bobbyesp.metadator.feature.player.lyrics.motion.LyricSlot
import com.bobbyesp.metadator.feature.player.lyrics.motion.activeSlotIndexAt
import com.bobbyesp.metadator.feature.player.lyrics.motion.buildLyricsTimeline
import com.bobbyesp.metadator.feature.player.lyrics.render.rememberLyricsPalette
import com.bobbyesp.metadator.lyrics.api.TimedLine
import com.bobbyesp.metadator.player.api.PlaybackState

/**
 * Lyrics that follow the song. The line being sung rests a little above the middle of the pane, and
 * moving on to the next one sends a wave down the list; the others step back around it. Long intros
 * and breaks show as breathing dots ([InterludeDots]).
 */
@Composable
internal fun SyncedLyrics(
    lines: List<TimedLine>,
    playback: PlaybackState,
    positionMs: () -> Long,
    onSeek: (Long) -> Unit,
    displayMode: LyricsDisplayMode,
    bottomClearance: Dp,
    blurSource: BlurSource?,
    settled: Boolean,
    textScale: () -> Float,
    allowLineClick: Boolean,
    onFollowingChanged: (Boolean) -> Unit,
    onBackgroundTap: (() -> Unit)?,
    sharedClock: PlaybackClock?,
    slotModifier: @Composable (slot: LyricSlot, active: Boolean) -> Modifier,
) {
    val slots = remember(lines) { buildLyricsTimeline(lines) }
    val clock = sharedClock ?: rememberPlaybackClock(playback, positionMs)
    // Updates only when the active slot changes, even though the clock ticks every frame.
    val activeSlotIndex by
        remember(slots, clock) { derivedStateOf { slots.activeSlotIndexAt(clock.positionMs) } }
    val follow =
        rememberLyricsFollowState(key = lines, initialIndex = activeSlotIndex.coerceAtLeast(0))
    val listState = follow.listState
    val wave = follow.wave
    val palette = rememberLyricsPalette()
    val style = displayMode.syncedStyle()
    val measurer = rememberTextMeasurer()
    val frame =
        remember(clock, palette, style, measurer, follow, textScale) {
            LyricsFrame(
                clock = clock,
                palette = palette,
                style = style,
                measurer = measurer,
                wave = wave,
                textScale = textScale,
                edgeFactor = listState::edgeFactorOf,
            )
        }
    val motion = MaterialTheme.motionScheme

    LaunchedEffect(follow.following) { onFollowingChanged(follow.following) }
    LaunchedEffect(wave, wave.isActive) { follow.runWave() }
    LaunchedEffect(follow) { follow.pauseWhileDragged() }
    LaunchedEffect(slots, activeSlotIndex, follow.following) {
        if (!follow.following || slots.isEmpty()) return@LaunchedEffect
        follow.bringToRest(activeSlotIndex.coerceAtLeast(0), slots.lastIndex)
    }

    val restingPadding = remember(bottomClearance) { RestingPadding(bottomClearance) }
    val currentBackgroundTap by rememberUpdatedState(onBackgroundTap)
    Box(
        Modifier.fillMaxSize()
            .onSizeChanged { size ->
                if (follow.viewportHeightPx != size.height) follow.viewportHeightPx = size.height
            }
            .pointerInput(Unit) { detectTapGestures(onTap = { currentBackgroundTap?.invoke() }) }
    ) {
        LazyColumn(
            state = listState,
            modifier =
                Modifier.fillMaxSize()
                    .then(
                        if (blurSource != null) Modifier.blurSource(blurSource, zIndex = 1f)
                        else Modifier
                    )
                    .fadingEdges()
                    .layout { measurable, constraints ->
                        restingPadding.viewportHeight = constraints.maxHeight.toDp()
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    },
            contentPadding = restingPadding,
            verticalArrangement = Arrangement.spacedBy(style.spacing),
        ) {
            itemsIndexed(
                slots,
                key = { _, slot -> slot.key },
                contentType = { _, slot ->
                    when (slot) {
                        is LyricSlot.Line -> "line"
                        is LyricSlot.Interlude -> "interlude"
                    }
                },
            ) { index, slot ->
                val active = index == activeSlotIndex
                val shared = slotModifier(slot, active)
                when (slot) {
                    is LyricSlot.Line ->
                        LyricLine(
                            index = index,
                            line = slot.line,
                            active = active,
                            signedDistance =
                                if (activeSlotIndex < 0) index else index - activeSlotIndex,
                            following = follow.following,
                            frame = frame,
                            allowClick = allowLineClick,
                            onClick = {
                                follow.following = true
                                onSeek(slot.line.startMs)
                            },
                            modifier = shared,
                        )

                    is LyricSlot.Interlude ->
                        InterludeDots(
                            index = index,
                            startMs = slot.startMs,
                            endMs = slot.endMs,
                            active = active,
                            frame = frame,
                            large = displayMode == LyricsDisplayMode.Immersive,
                            modifier = shared,
                        )
                }
            }
        }

        AnimatedVisibility(
            visible = !follow.following,
            enter =
                scaleIn(motion.fastSpatialSpec(), initialScale = 0.85f) +
                    fadeIn(motion.fastEffectsSpec()),
            exit =
                scaleOut(motion.fastEffectsSpec(), targetScale = 0.85f) +
                    fadeOut(motion.fastEffectsSpec()),
            modifier =
                Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = Spacing.large + bottomClearance),
        ) {
            BackToCurrentLinePill(
                blurSource = blurSource.takeIf { settled },
                onClick = { follow.following = true },
            )
        }
    }
}

/**
 * Adds vertical padding so the active line—including the first and last—can rest [RESTING_FRACTION]
 * down the viewport. Reads the viewport height during measurement rather than after layout so the
 * initial frame already places the active line in position instead of jumping a frame late under
 * any shared element traveling to it.
 */
private class RestingPadding(private val bottomClearance: Dp) : PaddingValues {
    /**
     * Updated during measurement before padding is read; intentionally plain state to avoid
     * relayout loops.
     */
    var viewportHeight: Dp = 0.dp

    override fun calculateTopPadding(): Dp = viewportHeight * RESTING_FRACTION

    override fun calculateBottomPadding(): Dp =
        viewportHeight * (1f - RESTING_FRACTION) + bottomClearance

    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = 0.dp

    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = 0.dp
}

/** How far down the pane the line being sung rests. */
private const val RESTING_FRACTION = 0.28f

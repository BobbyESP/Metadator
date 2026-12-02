/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.bobbyesp.metadator.feature.player.lyrics.motion.LyricWaveCoordinator
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * Keeps the line being sung in its place in the list, until the user scrolls. Then the list is
 * theirs, until they ask to go back or leave it alone for [RESUME_FOLLOWING_MS].
 *
 * A line close enough is reached by a wave ([LyricWaveCoordinator]); one further away, after a seek
 * or a scroll, by scrolling there.
 */
@Stable
internal class LyricsFollowState(val listState: LazyListState) {
    val wave = LyricWaveCoordinator()

    var following by mutableStateOf(true)

    var viewportHeightPx by mutableIntStateOf(0)

    private var placed = false

    suspend fun pauseWhileDragged() {
        listState.interactionSource.interactions.collectLatest { interaction ->
            when (interaction) {
                is DragInteraction.Start -> {
                    following = false
                    wave.cancel()
                }
                is DragInteraction.Stop,
                is DragInteraction.Cancel -> {
                    delay(RESUME_FOLLOWING_MS.milliseconds)
                    following = true
                }
            }
        }
    }

    /** Runs the wave's frames for as long as any row is moving. */
    suspend fun runWave() {
        if (!wave.isActive) return
        @Suppress("ControlFlowWithEmptyBody") while (withFrameNanos { wave.stepFrame(it) }) {}
    }

    /** Brings row [target] to where the line being sung rests, the top of the list's content. */
    suspend fun bringToRest(target: Int, lastIndex: Int) {
        if (!placed) {
            placed = true
            listState.scrollToItem(target)
            return
        }
        val onScreen = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }
        if (onScreen == null || abs(onScreen.offset) > viewportHeightPx * MAX_WAVE_JUMP_FRACTION) {
            wave.cancel()
            listState.animateScrollToItem(target)
            return
        }
        val needed = onScreen.offset.toFloat()
        if (abs(needed) < 1f) return
        val consumed = listState.scrollBy(needed)
        if (abs(consumed) < 1f) return
        val visible = listState.layoutInfo.visibleItemsInfo
        val averageItemPx =
            if (visible.isEmpty()) DEFAULT_AVG_ITEM_PX
            else (visible.sumOf { it.size }.toFloat() / visible.size).coerceAtLeast(MIN_AVG_ITEM_PX)
        wave.trigger(
            visibleRange =
                waveRange(
                    firstVisible = visible.firstOrNull()?.index ?: target,
                    lastVisible = visible.lastOrNull()?.index ?: target,
                    consumedPx = consumed,
                    averageItemPx = averageItemPx,
                    lastIndex = lastIndex,
                ),
            anchorIndex = target,
            deltaY = consumed,
            forward = consumed >= 0f,
        )
    }
}

/**
 * The rows the wave moves: those on screen after the jump, and as many more on either side as the
 * jump brought in, so that a row coming onto the screen moves with the rest instead of appearing in
 * its place.
 */
internal fun waveRange(
    firstVisible: Int,
    lastVisible: Int,
    consumedPx: Float,
    averageItemPx: Float,
    lastIndex: Int,
): IntRange {
    val extra =
        (abs(consumedPx) / averageItemPx + WAVE_BUFFER_ITEMS)
            .toInt()
            .coerceIn(WAVE_BUFFER_ITEMS, MAX_WAVE_BUFFER_ITEMS)
    return (firstVisible - extra).coerceAtLeast(0)..(lastVisible + extra).coerceAtMost(lastIndex)
}

/**
 * @param initialIndex the row being sung when the list first shows, which it starts at, so that the
 *   line is in its place from the first frame
 */
@Composable
internal fun rememberLyricsFollowState(key: Any, initialIndex: Int): LyricsFollowState {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    return remember(key, listState) { LyricsFollowState(listState) }
}

/** How long after the user lets go of the list it follows the song again. */
private const val RESUME_FOLLOWING_MS = 4_000L

/**
 * How far, as a fraction of the pane's height, the list moves in a wave before it scrolls instead.
 */
private const val MAX_WAVE_JUMP_FRACTION = 0.9f

private const val WAVE_BUFFER_ITEMS = 3
private const val MAX_WAVE_BUFFER_ITEMS = 10
private const val MIN_AVG_ITEM_PX = 32f
private const val DEFAULT_AVG_ITEM_PX = 64f

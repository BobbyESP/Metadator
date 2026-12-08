/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlin.math.roundToInt

/**
 * The tabs and the filters above the library's lists, which leave with the list as it scrolls down
 * and come back as soon as it scrolls up, so the songs get the screen while they are browsed.
 *
 * The header moves only by what the list scrolled, so a list too short to scroll never hides it,
 * and the list's top always arrives with the header shown. Its offset is read while placing, never
 * in composition: scrolling recomposes nothing.
 *
 * @param scrolledPast whether the list is scrolled further than a header that tall: only then can a
 *   header left half hidden settle hidden without leaving a gap above the list's first item
 */
@Stable
internal class QuickReturnHeader(
    private val settleSpec: AnimationSpec<Float>,
    private val scrolledPast: (heightPx: Int) -> Boolean,
) {
    /** The header's height, as measured. */
    var heightPx by mutableIntStateOf(0)

    /** From minus [heightPx], all hidden, to 0, all shown. */
    var offsetPx by mutableFloatStateOf(0f)
        private set

    /** How much of the header is on screen. */
    val visiblePx: Int
        get() = (heightPx + offsetPx).roundToInt().coerceAtLeast(0)

    val connection =
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (consumed.y != 0f) {
                    offsetPx = (offsetPx + consumed.y).coerceIn(-heightPx.toFloat(), 0f)
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                settle()
                return Velocity.Zero
            }
        }

    /** Shows the header at once, for a list that has just been replaced. */
    fun show() {
        offsetPx = 0f
    }

    /** A header left half hidden goes the rest of the way, to whichever end is nearer. */
    private suspend fun settle() {
        val hidden = -heightPx.toFloat()
        val from = offsetPx
        if (from == 0f || from == hidden) return
        val target = if (from < hidden / 2 && scrolledPast(heightPx)) hidden else 0f
        animate(from, target, animationSpec = settleSpec) { value, _ -> offsetPx = value }
    }
}

@Composable
internal fun rememberQuickReturnHeader(
    scrolledPast: (heightPx: Int) -> Boolean
): QuickReturnHeader {
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val current by rememberUpdatedState(scrolledPast)
    return remember(spec) { QuickReturnHeader(spec) { current(it) } }
}

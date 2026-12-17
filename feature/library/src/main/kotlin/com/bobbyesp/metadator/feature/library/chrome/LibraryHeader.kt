/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library.chrome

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
 * Tracks the scroll offset of the library's tab and filter header, sliding it away on downward
 * scrolls and returning it as soon as the user scrolls up.
 *
 * The header moves strictly by the distance the list actually scrolled, so short lists never hide
 * it and scrolling back to the top always reveals it. Read [offsetPx] during layout placement
 * rather than composition so scrolling causes no recompositions.
 *
 * @param scrolledPast whether the list has scrolled past the header's height; only then can a
 *   partially hidden header snap shut without leaving a gap above the first item.
 */
@Stable
internal class QuickReturnHeader(
    private val settleSpec: AnimationSpec<Float>,
    private val scrolledPast: (heightPx: Int) -> Boolean,
) {
    /** Measured height of the header in pixels. */
    var heightPx by mutableIntStateOf(0)

    /** Vertical offset from -[heightPx] (fully hidden) to 0 (fully visible). */
    var offsetPx by mutableFloatStateOf(0f)
        private set

    /** Visible height of the header in pixels. */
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

    /** Reveals the header immediately, such as when the list content is replaced. */
    fun show() {
        offsetPx = 0f
    }

    /** Snaps a partially hidden header to whichever edge is closer. */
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

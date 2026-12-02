/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.motion

import androidx.collection.MutableIntList
import androidx.collection.MutableIntObjectMap
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Moves the lyrics on to the next line as a wave: the list jumps by the line's height at once, and
 * every row on screen is pushed back by as much and springs into its new place a little after the
 * one above it.
 *
 * The push has to land in the same frame as the jump. An effect per row would run a frame later,
 * and the rows would show at their new place for one frame before going back. So [trigger] is
 * called right after `scrollBy`, and each row reads [offsetFor] while drawing.
 *
 * Step it with [stepFrame] from a `withFrameNanos` loop, or with [step] in tests.
 */
@Stable
internal class LyricWaveCoordinator {
    private class SlotSpring(
        var offsetPx: Float,
        var velocityPx: Float = 0f,
        var delaySec: Float = 0f,
    )

    private val springs = MutableIntObjectMap<SlotSpring>()
    private val finishedKeys = MutableIntList(16)
    private var lastFrameNanos: Long = NO_FRAME_NANOS

    /** Changes on every step, so that whatever reads [offsetFor] draws again. */
    private var frameTick by mutableIntStateOf(0)

    /** Whether any row is still moving, which is when the frame loop runs. */
    var isActive by mutableStateOf(false)
        private set

    /**
     * Pushes every row in [visibleRange] back by [deltaY], the distance the list just scrolled. A
     * row still moving from an earlier wave keeps its speed, and one still waiting keeps the
     * shorter of its two delays: lines changing quickly must not stop the rows mid-way.
     */
    fun trigger(visibleRange: IntRange, anchorIndex: Int, deltaY: Float, forward: Boolean) {
        if (abs(deltaY) < 0.5f) return
        if (!isActive) lastFrameNanos = NO_FRAME_NANOS
        for (index in visibleRange) {
            val delaySec = staggerDelaySec(staggerRank(index, anchorIndex, forward))
            val existing = springs[index]
            if (existing != null) {
                existing.offsetPx += deltaY
                if (existing.delaySec > 0f) {
                    existing.delaySec = minOf(existing.delaySec, delaySec)
                }
            } else {
                springs[index] = SlotSpring(offsetPx = deltaY, delaySec = delaySec)
            }
        }
        isActive = true
        frameTick++
    }

    /**
     * Steps to [frameTimeNanos]. The first frame after a trigger has no previous one to measure
     * from, and steps by a nominal frame rather than waiting for a second one.
     */
    fun stepFrame(frameTimeNanos: Long): Boolean {
        val elapsedSec =
            if (lastFrameNanos == NO_FRAME_NANOS) INITIAL_FRAME_STEP_SEC
            else ((frameTimeNanos - lastFrameNanos) / NANOS_PER_SEC).toFloat()
        lastFrameNanos = frameTimeNanos
        return step(elapsedSec)
    }

    /**
     * Advances every row by [elapsedSec], in two half steps so that the spring stays stable at any
     * refresh rate. A row whose delay ends mid-frame moves for the rest of that frame, so that the
     * stagger is the same at 60 and at 120 Hz. Returns whether any row is still moving.
     */
    fun step(elapsedSec: Float): Boolean {
        if (springs.isEmpty()) {
            lastFrameNanos = NO_FRAME_NANOS
            isActive = false
            return false
        }
        val dt = elapsedSec.coerceIn(0.001f, MAX_WAVE_STEP_SEC)
        finishedKeys.clear()

        springs.forEach { key, spring ->
            val activeDt: Float
            if (spring.delaySec > 0f) {
                if (spring.delaySec >= dt) {
                    spring.delaySec -= dt
                    return@forEach
                }
                activeDt = dt - spring.delaySec
                spring.delaySec = 0f
            } else {
                activeDt = dt
            }
            val subDt = activeDt * 0.5f
            repeat(2) {
                val accel = -WAVE_STIFFNESS * spring.offsetPx - WAVE_DAMPING * spring.velocityPx
                spring.velocityPx += accel * subDt
                spring.offsetPx += spring.velocityPx * subDt
            }
            if (abs(spring.offsetPx) < SETTLE_OFFSET_PX && abs(spring.velocityPx) < SETTLE_VEL_PX) {
                finishedKeys.add(key)
            }
        }
        finishedKeys.forEach { key -> springs.remove(key) }

        val stillActive = springs.isNotEmpty()
        if (!stillActive) lastFrameNanos = NO_FRAME_NANOS
        isActive = stillActive
        frameTick++
        return stillActive
    }

    /** How far row [index] is from its place. Read it while drawing. */
    fun offsetFor(index: Int): Float {
        @Suppress("UNUSED_EXPRESSION") frameTick
        return springs[index]?.offsetPx ?: 0f
    }

    /** Puts every row in its place at once, for a drag or a jump too far to wave through. */
    fun cancel() {
        lastFrameNanos = NO_FRAME_NANOS
        if (springs.isEmpty() && !isActive) return
        springs.clear()
        isActive = false
        frameTick++
    }
}

/**
 * How many steps behind the first row to move row [index] waits. Going forward the line being left
 * moves first, to make room for the one arriving; going back the line below it does.
 */
internal fun staggerRank(index: Int, anchorIndex: Int, forward: Boolean): Int {
    val behind =
        if (forward) index - (anchorIndex - 1).coerceAtLeast(0) else anchorIndex + 1 - index
    return behind.coerceIn(0, MAX_STAGGER_STEPS)
}

/**
 * The delay, in seconds, of a row [rank] steps behind. Each step adds a little less than the one
 * before, so that rows far down do not trail behind (about 133 ms at [MAX_STAGGER_STEPS]).
 */
internal fun staggerDelaySec(rank: Int): Float {
    val r = rank.coerceIn(0, MAX_STAGGER_STEPS)
    return r * (STAGGER_STEP_MS / 1_000f) * (1f - STAGGER_COMPRESSION * r)
}

internal const val STAGGER_STEP_MS = 24L
internal const val MAX_STAGGER_STEPS = 7

private const val WAVE_STIFFNESS = 275f
private const val WAVE_DAMPING_RATIO = 0.98f
private val WAVE_DAMPING = 2f * WAVE_DAMPING_RATIO * sqrt(WAVE_STIFFNESS)
private const val MAX_WAVE_STEP_SEC = 0.032f
private const val INITIAL_FRAME_STEP_SEC = 0.016f
private const val SETTLE_OFFSET_PX = 0.2f
private const val SETTLE_VEL_PX = 1.5f
private const val STAGGER_COMPRESSION = 0.03f
private const val NO_FRAME_NANOS = -1L
private const val NANOS_PER_SEC = 1_000_000_000.0

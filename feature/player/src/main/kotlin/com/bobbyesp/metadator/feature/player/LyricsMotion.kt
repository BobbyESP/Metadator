/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player

import androidx.collection.MutableIntList
import androidx.collection.MutableIntObjectMap
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.util.lerp
import com.bobbyesp.metadator.lyrics.api.TimedLine
import com.bobbyesp.metadator.lyrics.api.TimedWord
import kotlin.math.abs
import kotlin.math.sqrt

/** How much room the lyrics pane has, which picks its type scale and spacing rhythm. */
internal enum class LyricsDisplayMode {
    /** Short landscape window (phone on its side). */
    Compact,

    /** Standard split wide-screen or portrait lyrics view. */
    Standard,

    /** Fullscreen wide-screen cinema view with player chrome hidden. */
    Immersive,
}

/**
 * One entry in the synced lyrics list: either a sung line or a quiet instrumental pause between
 * verses (or before the song opens) that displays breathing progress dots.
 */
internal sealed interface LyricSlot {
    val key: String
    val startMs: Long
    val endMs: Long

    data class Line(val lineIndex: Int, val line: TimedLine) : LyricSlot {
        override val key: String = "line:$lineIndex"
        override val startMs: Long = line.startMs
        override val endMs: Long = line.endMs
    }

    /**
     * An instrumental break long enough to deserve its own breathing indicator.
     *
     * @param afterLineIndex `-1` when before the first sung line, or the index of the preceding
     *   line
     */
    data class Interlude(
        val afterLineIndex: Int,
        override val startMs: Long,
        override val endMs: Long,
    ) : LyricSlot {
        override val key: String = "interlude:$afterLineIndex"
    }
}

/**
 * Turns a song's timed lines into the scrollable slots shown in the lyrics pane, inserting
 * [LyricSlot.Interlude] entries for long intros and mid-song instrumental breaks.
 */
internal fun buildLyricsTimeline(lines: List<TimedLine>): List<LyricSlot> {
    if (lines.isEmpty()) return emptyList()
    return buildList(lines.size + 4) {
        val first = lines.first()
        if (first.startMs >= INTRO_INTERLUDE_MIN_MS) {
            add(LyricSlot.Interlude(afterLineIndex = -1, startMs = 0L, endMs = first.startMs))
        }
        for (i in lines.indices) {
            val current = lines[i]
            add(LyricSlot.Line(lineIndex = i, line = current))
            val next = lines.getOrNull(i + 1) ?: continue
            val gap = next.startMs - current.endMs
            if (gap >= GAP_INTERLUDE_MIN_MS) {
                add(
                    LyricSlot.Interlude(
                        afterLineIndex = i,
                        startMs = current.endMs,
                        endMs = next.startMs,
                    )
                )
            }
        }
    }
}

/**
 * The slot active at [positionMs]: the last one that has started, or `-1` before the first.
 * Anticipates an incoming [LyricSlot.Line] by [LINE_LEAD_IN_MS] so it glides into focus right on
 * the beat, once the current line has held for at least [MIN_LINE_HOLD_MS] and has no unfinished
 * word-by-word syllables (or during an interlude / before the first line).
 */
internal fun List<LyricSlot>.activeSlotIndexAt(positionMs: Long): Int {
    var low = 0
    var high = lastIndex
    while (low <= high) {
        val middle = (low + high) ushr 1
        if (this[middle].startMs <= positionMs) low = middle + 1 else high = middle - 1
    }
    val nextIndex = high + 1
    val next = getOrNull(nextIndex)
    if (next is LyricSlot.Line && next.startMs - positionMs in 1..LINE_LEAD_IN_MS) {
        val current = getOrNull(high)
        val canAnticipate =
            current == null ||
                current is LyricSlot.Interlude ||
                positionMs >= current.endMs ||
                (current is LyricSlot.Line &&
                    (positionMs - current.startMs) >= MIN_LINE_HOLD_MS &&
                    (current.line.words.isEmpty() || positionMs >= current.line.words.last().endMs))
        if (canAnticipate) return nextIndex
    }
    return high
}

/**
 * Signed optical depth-of-field blur radius (in dp) for a line [signedDistance] slots from the
 * active one (`< 0` past lines above, `0` active, `> 0` upcoming lines below). Past lines recede
 * faster than upcoming lines so the eye naturally reads downward, and [edgeFactor] (`0f..1f`)
 * deepens blur smoothly near viewport edges. Drops to `0f` while manually browsing so every line is
 * crisp to read.
 */
internal fun lyricBlurDp(
    signedDistance: Int,
    following: Boolean,
    edgeFactor: Float = 0f,
): Float {
    if (!following || signedDistance == 0) return 0f
    val baseBlur =
        when {
            signedDistance <= -3 -> 5.5f
            signedDistance == -2 -> 4.2f
            signedDistance == -1 -> 2.4f
            signedDistance == 1 -> 1.4f
            signedDistance == 2 -> 2.8f
            signedDistance == 3 -> 4.2f
            else -> 5.2f
        }
    val edgeBlur = edgeFactor.coerceIn(0f, 1f) * EDGE_OPTICAL_BLUR_DP
    return (baseBlur + edgeBlur).coerceAtMost(MAX_LYRIC_BLUR_DP)
}

/**
 * Resting opacity for a line [signedDistance] slots from the active one (`< 0` past, `0` active, `>
 * 0` upcoming). Past lines dim faster than upcoming lines; manual browsing raises every line to
 * [BROWSING_ALPHA] so upcoming and past lines scan effortlessly.
 */
internal fun lyricRestAlpha(signedDistance: Int, following: Boolean): Float {
    if (!following) return BROWSING_ALPHA
    return when {
        signedDistance == 0 -> 1f
        signedDistance <= -3 -> 0.16f
        signedDistance == -2 -> 0.24f
        signedDistance == -1 -> 0.36f
        signedDistance == 1 -> 0.50f
        signedDistance == 2 -> 0.36f
        signedDistance == 3 -> 0.26f
        else -> 0.18f
    }
}

/**
 * Eliminates sub-pixel blur noise without stair-stepping so continuous `RenderEffect` blur
 * transitions glide smoothly all the way to razor sharpness.
 */
internal fun smoothBlurDp(dp: Float): Float = if (dp < BLUR_SNAP_ZERO_DP) 0f else dp

/**
 * How many stagger steps behind the lead line item [index] waits when a wave starts at
 * [anchorIndex]. Moving forward starts the ripple at `anchorIndex - 1` so the departing active line
 * glides upward first to make room for the incoming line; seeking backward mirrors from
 * `anchorIndex + 1`.
 */
internal fun staggerRank(index: Int, anchorIndex: Int, forward: Boolean): Int {
    val behind =
        if (forward) {
            val leadIndex = (anchorIndex - 1).coerceAtLeast(0)
            index - leadIndex
        } else {
            val leadIndex = anchorIndex + 1
            leadIndex - index
        }
    return behind.coerceIn(0, MAX_STAGGER_STEPS)
}

/**
 * Sub-linear stagger delay (in seconds) for a line at [rank] steps behind the wave lead. Gentle
 * compression keeps the ripple crisp across near lines while capping distant lag (~133 ms at
 * [MAX_STAGGER_STEPS]).
 */
internal fun staggerDelaySec(rank: Int): Float {
    val r = rank.coerceIn(0, MAX_STAGGER_STEPS)
    return r * (STAGGER_STEP_MS / 1_000f) * (1f - STAGGER_COMPRESSION * r)
}

/**
 * Frame-synchronous staggered spring engine for synced lyrics.
 *
 * Unlike per-item `LaunchedEffect`s—which run one frame after `LazyColumn.scrollBy` and cause a
 * visible 1-frame teleport/snapback—[trigger] absorbs `+deltaY` into every visible slot's spring
 * synchronously on the same frame `scrollBy` runs. Each item then reads [offsetFor] directly in
 * `graphicsLayer` with zero recomposition and exact sub-pixel continuity on frame 0.
 *
 * Call [stepFrame] inside a `withFrameNanos` loop to step immediately on frame 1 (avoiding the
 * 2-frame warmup stall of recording a baseline timestamp before stepping), or [step] directly in
 * unit tests.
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

    /** Incremented once per physics frame; read only in Draw phase inside [offsetFor]. */
    private var frameTick by mutableIntStateOf(0)

    /** True while at least one slot spring is still in motion; drives a single frame loop. */
    var isActive by mutableStateOf(false)
        private set

    /**
     * Absorbs [deltaY] pixels consumed by `LazyColumn.scrollBy` into every slot in [visibleRange]
     * synchronously before the next draw pass, starting a critically damped top-down spring cascade
     * back to 0. Already-moving springs keep their momentum without resetting delay; waiting
     * springs keep the shorter delay so rapid line switches never freeze mid-flight.
     */
    fun trigger(visibleRange: IntRange, anchorIndex: Int, deltaY: Float, forward: Boolean) {
        if (abs(deltaY) < 0.5f) return
        if (!isActive) {
            lastFrameNanos = NO_FRAME_NANOS
        }
        for (index in visibleRange) {
            val rank = staggerRank(index = index, anchorIndex = anchorIndex, forward = forward)
            val delaySec = staggerDelaySec(rank)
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
     * Advances the wave using Choreographer's [frameTimeNanos]. On the first frame after a fresh
     * [trigger], steps immediately by [INITIAL_FRAME_STEP_SEC] so the cascade begins gliding on
     * frame 1 with zero startup lag; subsequent frames integrate exact vsync delta time.
     */
    fun stepFrame(frameTimeNanos: Long): Boolean {
        val elapsedSec =
            if (lastFrameNanos == NO_FRAME_NANOS) {
                INITIAL_FRAME_STEP_SEC
            } else {
                ((frameTimeNanos - lastFrameNanos) / NANOS_PER_SEC).toFloat()
            }
        lastFrameNanos = frameTimeNanos
        return step(elapsedSec)
    }

    /**
     * Advances every active slot spring by [elapsedSec] using two symplectic Euler sub-steps for
     * unconditional stability across 60/90/120 Hz displays, carrying any sub-frame remainder past
     * stagger delay so cascade timing stays refresh-rate invariant. Zero-allocation; returns false
     * once all slots settle.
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
        if (!stillActive) {
            lastFrameNanos = NO_FRAME_NANOS
        }
        isActive = stillActive
        frameTick++
        return stillActive
    }

    /** Current vertical wave displacement for slot [index], read strictly in Draw phase. */
    fun offsetFor(index: Int): Float {
        // Subscribe the caller's Draw scope to physics frames without touching composition.
        @Suppress("UNUSED_EXPRESSION") frameTick
        return springs[index]?.offsetPx ?: 0f
    }

    /**
     * Clears all active wave offsets immediately (e.g. when manual dragging or far seek starts).
     */
    fun cancel() {
        lastFrameNanos = NO_FRAME_NANOS
        if (springs.isEmpty() && !isActive) return
        springs.clear()
        isActive = false
        frameTick++
    }
}

/**
 * How far across [this] word the voice has swept at [positionMs], in `0f..1f`. Continuous per word
 * so overlapping TTML syllables never snap or fight each other.
 */
internal fun TimedWord.sweepProgressAt(positionMs: Long): Float =
    when {
        positionMs <= startMs -> 0f
        endMs <= startMs || positionMs >= endMs -> 1f
        else -> ((positionMs - startMs).toFloat() / (endMs - startMs)).coerceIn(0f, 1f)
    }

/**
 * Effective duration a word is held for glow and rise calculations: caps trailing words whose
 * implicit end stretches across a long instrumental break.
 */
internal val TimedWord.heldDurationMs: Float
    get() = (endMs - startMs).toFloat().coerceIn(0f, LONGEST_NOTE_MS)

/**
 * How strongly [this] word blooms at [positionMs], in `0f..1f`.
 *
 * Rises continuously from `0f` at [TimedWord.startMs] with a fast cubic ease-out attack (no abrupt
 * onset flash), swells higher on sustained held notes than quick passing words, and settles gently
 * onto [SUNG_WORD_GLOW_TRAIL] rather than extinguishing to zero. This is for making the active
 * line's glow glide seamlessly from word to word without dipping dark between syllables.
 */
internal fun TimedWord.wordGlowAt(positionMs: Long): Float {
    if (positionMs <= startMs) return 0f
    val held = heldDurationMs
    val elapsed = (positionMs - startMs).toFloat()

    // Held notes reach full bloom; quick passing words glow softly so the voice stays musical.
    val sustainWeight =
        lerp(
            PASSING_WORD_GLOW,
            1f,
            ((held - PASSING_WORD_MS) / (HELD_NOTE_MS - PASSING_WORD_MS)).coerceIn(0f, 1f),
        )

    // Smooth cubic ease-out attack from 0 -> 1 so light glides in with zero-step discontinuity.
    val attackMs = held.coerceIn(GLOW_MIN_ATTACK_MS, GLOW_MAX_ATTACK_MS)
    val attackT = (elapsed / attackMs).coerceIn(0f, 1f)
    val inv = 1f - attackT
    val attack = 1f - inv * inv * inv
    val reached = attack * sustainWeight

    val over = elapsed - held
    if (over <= 0f) return reached
    val trail = minOf(reached, SUNG_WORD_GLOW_TRAIL)
    val settleT = (over / GLOW_SETTLE_MS).coerceIn(0f, 1f)
    val eased = settleT * settleT * (3f - 2f * settleT)
    return lerp(reached, trail, eased)
}

/**
 * Vertical lift of [this] word at [positionMs]: rises with gentle overshoot on syllable onset, then
 * settles softly down to [WORD_REST_RISE] after [TimedWord.endMs] so the active vocal wave visibly
 * ripples across the line.
 */
internal fun TimedWord.wordRiseAt(positionMs: Long): Float {
    if (positionMs <= startMs) return 0f
    val held = heldDurationMs
    val elapsed = (positionMs - startMs).toFloat()
    val riseMs = held.coerceIn(SHORTEST_RISE_MS, LONGEST_RISE_MS)
    val rise = WordRiseEasing.transform((elapsed / riseMs).coerceIn(0f, 1f))
    val over = elapsed - held
    if (over <= 0f) return rise
    val settleT = (over / WORD_SETTLE_MS).coerceIn(0f, 1f)
    val easedSettle = settleT * settleT * (3f - 2f * settleT)
    return lerp(rise, WORD_REST_RISE, easedSettle)
}

/** Crisp, energetic arrival bump for an incoming active line right on the beat. */
internal val LyricFocusEnterSpring = spring<Float>(dampingRatio = 0.74f, stiffness = 380f)

/** Calm, critically damped recession for a departing line with zero vertical or scale bounce. */
internal val LyricFocusExitSpring = spring<Float>(dampingRatio = 1.0f, stiffness = 210f)

internal const val INTRO_INTERLUDE_MIN_MS = 4_000L
internal const val GAP_INTERLUDE_MIN_MS = 4_500L
internal const val LINE_LEAD_IN_MS = 150L
internal const val MIN_LINE_HOLD_MS = 350L
internal const val STAGGER_STEP_MS = 24L
internal const val MAX_STAGGER_STEPS = 7
internal const val MAX_LYRIC_BLUR_DP = 7.5f
internal const val EDGE_OPTICAL_BLUR_DP = 2.8f
internal const val WORD_REST_RISE = 0.78f
internal const val SUNG_WORD_GLOW_TRAIL = 0.42f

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

private const val BROWSING_ALPHA = 0.72f
private const val BLUR_SNAP_ZERO_DP = 0.08f

private const val PASSING_WORD_MS = 200f
private const val HELD_NOTE_MS = 850f
private const val PASSING_WORD_GLOW = 0.62f
private const val LONGEST_NOTE_MS = 2_400f
private const val GLOW_MIN_ATTACK_MS = 85f
private const val GLOW_MAX_ATTACK_MS = 180f
private const val GLOW_SETTLE_MS = 680f

private const val SHORTEST_RISE_MS = 220f
private const val LONGEST_RISE_MS = 380f
private const val WORD_SETTLE_MS = 320f
private val WordRiseEasing = CubicBezierEasing(0.32f, 1.38f, 0.64f, 1f)

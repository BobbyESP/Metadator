/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.util.lerp
import com.bobbyesp.metadator.lyrics.api.TimedWord

/**
 * How far across this word the voice is at [positionMs], from 0 to 1. Each word has its own, so
 * TTML syllables that overlap do not fight over one value.
 */
internal fun TimedWord.sweepProgressAt(positionMs: Long): Float =
    when {
        positionMs <= startMs -> 0f
        endMs <= startMs || positionMs >= endMs -> 1f
        else -> ((positionMs - startMs).toFloat() / (endMs - startMs)).coerceIn(0f, 1f)
    }

/**
 * How long the word counts as held for its glow and its rise. The last word before a break often
 * ends only where the next line starts, and would otherwise swell for the whole break.
 */
internal val TimedWord.heldDurationMs: Float
    get() = (endMs - startMs).toFloat().coerceIn(0f, LONGEST_NOTE_MS)

/**
 * How brightly this word glows at [positionMs], from 0 to 1. It comes up quickly but not at once,
 * glows more on a held note than on a word passed over, and after the word settles on
 * [SUNG_WORD_GLOW_TRAIL] instead of going out, so the line does not go dark between words.
 */
internal fun TimedWord.wordGlowAt(positionMs: Long): Float {
    if (positionMs <= startMs) return 0f
    val held = heldDurationMs
    val elapsed = (positionMs - startMs).toFloat()

    val sustainWeight =
        lerp(
            PASSING_WORD_GLOW,
            1f,
            ((held - PASSING_WORD_MS) / (HELD_NOTE_MS - PASSING_WORD_MS)).coerceIn(0f, 1f),
        )

    val attackMs = held.coerceIn(GLOW_MIN_ATTACK_MS, GLOW_MAX_ATTACK_MS)
    val inv = 1f - (elapsed / attackMs).coerceIn(0f, 1f)
    val reached = (1f - inv * inv * inv) * sustainWeight

    val over = elapsed - held
    if (over <= 0f) return reached
    val trail = minOf(reached, SUNG_WORD_GLOW_TRAIL)
    val settleT = (over / GLOW_SETTLE_MS).coerceIn(0f, 1f)
    return lerp(reached, trail, settleT * settleT * (3f - 2f * settleT))
}

/**
 * How far this word is lifted at [positionMs], as a fraction of the full rise. It rises a little
 * past it as it starts, and once sung settles to [WORD_REST_RISE], so the word being sung stands
 * above the ones before it.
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
    return lerp(rise, WORD_REST_RISE, settleT * settleT * (3f - 2f * settleT))
}

internal const val WORD_REST_RISE = 0.78f
internal const val SUNG_WORD_GLOW_TRAIL = 0.42f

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

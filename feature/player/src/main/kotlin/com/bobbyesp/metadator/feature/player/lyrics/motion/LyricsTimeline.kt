/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.motion

import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.lyrics.api.TimedLine

/**
 * One row in the synced lyrics timeline, representing either a sung line or an instrumental
 * interlude.
 */
internal sealed interface LyricSlot {
    val key: String
    val startMs: Long
    val endMs: Long

    data class Line(val lineIndex: Int, val line: TimedLine) : LyricSlot {
        override val key: String = ItemKey.of("line", lineIndex.toString())
        override val startMs: Long = line.startMs
        override val endMs: Long = line.endMs
    }

    /** @param afterLineIndex the line before the pause, or `-1` for the intro */
    data class Interlude(
        val afterLineIndex: Int,
        override val startMs: Long,
        override val endMs: Long,
    ) : LyricSlot {
        override val key: String = ItemKey.of("interlude", afterLineIndex.toString())
    }
}

/**
 * Builds the timeline rows for the lyrics pane, inserting interludes for long intros and breaks.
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
            if (next.startMs - current.endMs >= GAP_INTERLUDE_MIN_MS) {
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
 * Returns the index of the active slot at [positionMs], or `-1` before the first slot starts.
 *
 * Anticipates the next line by [LINE_LEAD_IN_MS] so its animation lands on the beat, unless the
 * preceding line is still within [MIN_LINE_HOLD_MS] or has an unfinished timed word.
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

internal const val INTRO_INTERLUDE_MIN_MS = 4_000L
internal const val GAP_INTERLUDE_MIN_MS = 4_500L
internal const val LINE_LEAD_IN_MS = 150L
internal const val MIN_LINE_HOLD_MS = 350L

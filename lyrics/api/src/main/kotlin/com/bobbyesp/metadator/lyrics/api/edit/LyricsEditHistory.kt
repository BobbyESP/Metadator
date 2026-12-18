/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api.edit

import com.bobbyesp.metadator.lyrics.api.LyricsDocument

/** Bounded immutable undo/redo stack for [LyricsDocument] editing sessions. */
data class LyricsEditHistory(
    val past: List<LyricsDocument> = emptyList(),
    val current: LyricsDocument = LyricsDocument(),
    val future: List<LyricsDocument> = emptyList(),
    val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) {
    val canUndo: Boolean
        get() = past.isNotEmpty()

    val canRedo: Boolean
        get() = future.isNotEmpty()

    /** Applies [transform], pushing the previous state onto [past] if the document changed. */
    fun apply(transform: (LyricsDocument) -> LyricsDocument): LyricsEditHistory {
        val next = transform(current)
        if (next == current) return this
        val nextPast =
            (past + current).let { if (it.size > maxEntries) it.drop(it.size - maxEntries) else it }
        return copy(past = nextPast, current = next, future = emptyList())
    }

    /**
     * Updates [current] in place without pushing a new undo entry, merging two-phase gestures into
     * one undo step. Falls back to [apply] when [past] is empty so the baseline is preserved.
     */
    fun replaceCurrent(transform: (LyricsDocument) -> LyricsDocument): LyricsEditHistory {
        val next = transform(current)
        if (next == current) return this
        if (past.isEmpty()) return apply { next }
        return copy(current = next, future = emptyList())
    }

    /** Replaces [current] without clearing undo history (e.g. initial load or metadata sync). */
    fun reset(document: LyricsDocument): LyricsEditHistory =
        copy(past = emptyList(), current = document, future = emptyList())

    fun undo(): LyricsEditHistory {
        val prev = past.lastOrNull() ?: return this
        return copy(
            past = past.dropLast(1),
            current = prev,
            future = listOf(current) + future,
        )
    }

    fun redo(): LyricsEditHistory {
        val next = future.firstOrNull() ?: return this
        return copy(
            past =
                (past + current).let {
                    if (it.size > maxEntries) it.drop(it.size - maxEntries) else it
                },
            current = next,
            future = future.drop(1),
        )
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 100
    }
}

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.lyrics

import com.bobbyesp.metadator.core.domain.batch.BatchProgress
import com.bobbyesp.metadator.core.domain.lyrics.batch.ExistingLyrics
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsScope
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsSearchProgress
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsTarget

/** Sequential stages of the batch lyrics workflow; only [Saving] modifies files on disk. */
enum class LyricsStage {
    Loading,

    /** Initial stage where the user reviews privacy details and chooses which songs to look up. */
    Setup,
    Searching,

    /** Search finished or stopped; the user reviews found lyrics before anything is written. */
    Review,
    Saving,
    Done,
}

data class LyricsBatchState(
    val stage: LyricsStage = LyricsStage.Loading,
    val read: Int = 0,
    val total: Int = 0,
    val provider: String = "",
    val targets: List<LyricsTarget> = emptyList(),
    val overview: LyricsOverview = LyricsOverview(),
    val colorFromCover: Boolean = true,
    val scope: LyricsScope = LyricsScope.WithoutLyrics,
    /**
     * Whether plain results may overwrite existing synced lyrics when searching all songs. When
     * false, existing synced lyrics are preserved.
     */
    val replaceSynced: Boolean = false,
    val search: LyricsSearchProgress = LyricsSearchProgress(emptyList()),
    /** Indices into [LyricsSearchProgress.entries] that will be written. */
    val chosen: Set<Int> = emptySet(),
    val saving: BatchProgress? = null,
    val preparingSave: Boolean = false,
    val undoing: Boolean = false,
    val otherBatchRunning: Boolean = false,
) {
    /** Planned lookup entries for the current [scope], computed lazily once per state. */
    val plan: LyricsSearchProgress by lazy { LyricsSearchProgress.plan(targets, scope) }

    val canSave: Boolean
        get() =
            stage == LyricsStage.Review &&
                chosen.isNotEmpty() &&
                !preparingSave &&
                !undoing &&
                !otherBatchRunning

    /** True when found lyrics have not been written yet and leaving would discard them. */
    val hasUnsavedFindings: Boolean
        get() =
            (stage == LyricsStage.Searching || stage == LyricsStage.Review) && search.foundCount > 0
}

/** Header summary of the selection's artwork and existing lyrics coverage. */
data class LyricsOverview(
    val albums: Int = 0,
    val artists: Int = 0,
    val covers: List<String> = emptyList(),
    /** Cover URI used for dynamic accent theming, set only when all songs share one album. */
    val accentCover: String? = null,
    val synced: Int = 0,
    val plain: Int = 0,
    val none: Int = 0,
) {
    companion object {
        fun of(targets: List<LyricsTarget>): LyricsOverview {
            val albums = targets.groupBy { it.album }
            val covers =
                albums.values
                    .sortedByDescending { it.size }
                    .mapNotNull { songs -> songs.firstNotNullOfOrNull { it.artwork?.uri } }
                    .distinct()
                    .take(3)
            val existing = targets.groupingBy { it.existing }.eachCount()
            return LyricsOverview(
                albums = albums.keys.count { it != null },
                artists = targets.mapNotNullTo(mutableSetOf()) { it.artist }.size,
                covers = covers,
                accentCover =
                    if (albums.size == 1 && albums.keys.single() != null) covers.firstOrNull()
                    else null,
                synced = existing[ExistingLyrics.Synced] ?: 0,
                plain = existing[ExistingLyrics.Plain] ?: 0,
                none = existing[ExistingLyrics.None] ?: 0,
            )
        }
    }
}

sealed interface LyricsBatchIntent {
    data class SetScope(val scope: LyricsScope) : LyricsBatchIntent

    data class SetReplaceSynced(val replace: Boolean) : LyricsBatchIntent

    data object Start : LyricsBatchIntent

    data object Stop : LyricsBatchIntent

    data class ToggleChosen(val index: Int) : LyricsBatchIntent

    data class SetAllChosen(val chosen: Boolean) : LyricsBatchIntent

    data object Save : LyricsBatchIntent

    data object CancelSave : LyricsBatchIntent

    data object UndoAll : LyricsBatchIntent

    data object Dismiss : LyricsBatchIntent
}

sealed interface LyricsBatchEffect {
    data object Close : LyricsBatchEffect
}

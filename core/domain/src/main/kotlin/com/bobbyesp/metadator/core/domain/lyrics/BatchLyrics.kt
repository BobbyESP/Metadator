/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics

import com.bobbyesp.metadator.core.domain.batch.BatchItem
import com.bobbyesp.metadator.core.domain.batch.BatchProgress
import com.bobbyesp.metadator.core.domain.batch.BatchRunner
import com.bobbyesp.metadator.lyrics.api.Lyrics
import com.bobbyesp.metadator.lyrics.api.LyricsQuery
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import com.bobbyesp.metadator.tags.api.TagChanges
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** What a file already holds in its lyrics tag. */
enum class ExistingLyrics {
    None,
    Plain,

    /** Time-tagged: LRC or TTML, the kind a player follows line by line. */
    Synced,
}

/** A song a lyrics search is made for, with what is sent to look it up. */
data class LyricsTarget(
    val item: BatchItem,
    val title: String,
    val artist: String?,
    /** Null when the song has no title or no artist: there is nothing to look up. */
    val query: LyricsQuery?,
    val existing: ExistingLyrics,
) {
    val hasLyrics: Boolean
        get() = existing != ExistingLyrics.None
}

/** What a search for one song ended in. */
sealed interface LyricsOutcome {
    /** Lyrics to write. */
    sealed interface Found : LyricsOutcome {
        val lyrics: Lyrics
    }

    data class FoundSynced(override val lyrics: Lyrics) : Found

    data class FoundPlain(override val lyrics: Lyrics) : Found

    /** The provider knows the song and says it has no words. */
    data object Instrumental : LyricsOutcome

    /**
     * Only plain lyrics were found, and the song has synced ones: writing them would lose the
     * timing, so they are kept.
     */
    data object KeptSynced : LyricsOutcome

    data object NotFound : LyricsOutcome

    /** The provider could not be reached. */
    data object Offline : LyricsOutcome

    data class Failed(val message: String) : LyricsOutcome

    /** Not looked up: the song has lyrics and the user asked to keep them. */
    data object HasLyrics : LyricsOutcome

    /** Not looked up: the song lacks a title or an artist. */
    data object MissingInfo : LyricsOutcome

    /** Not looked up: the search was stopped before its turn. */
    data object NotSearched : LyricsOutcome

    /** Whether the provider was asked, or was about to be, for this song. */
    val wasSearched: Boolean
        get() = this !is HasLyrics && this !is MissingInfo && this !is NotSearched
}

sealed interface LyricsStatus {
    data object Waiting : LyricsStatus

    data object Searching : LyricsStatus

    data class Done(val outcome: LyricsOutcome) : LyricsStatus
}

data class LyricsEntry(val target: LyricsTarget, val status: LyricsStatus = LyricsStatus.Waiting) {
    val outcome: LyricsOutcome?
        get() = (status as? LyricsStatus.Done)?.outcome

    /** The lyrics to write for this song, when the search found some. */
    val found: LyricsOutcome.Found?
        get() = outcome as? LyricsOutcome.Found
}

sealed interface LyricsSearchEvent {
    val index: Int

    data class Started(override val index: Int) : LyricsSearchEvent

    data class Finished(override val index: Int, val outcome: LyricsOutcome) : LyricsSearchEvent
}

/** The state of a search over a list of songs, folded from [LyricsSearchEvent]s. */
data class LyricsSearchProgress(val entries: List<LyricsEntry>) {
    /** Songs the provider is asked about, or was: the ones the search is measured by. */
    val toSearch: Int
        get() = entries.count { it.outcome?.wasSearched != false }

    val searched: Int
        get() = entries.count { it.outcome?.wasSearched == true }

    val fraction: Float
        get() = toSearch.let { if (it == 0) 1f else searched.toFloat() / it }

    val isComplete: Boolean
        get() = entries.none { it.status !is LyricsStatus.Done }

    val foundCount: Int
        get() = entries.count { it.found != null }

    fun apply(event: LyricsSearchEvent): LyricsSearchProgress =
        copy(
            entries =
                entries.mapIndexed { index, entry ->
                    if (index != event.index) entry
                    else
                        when (event) {
                            is LyricsSearchEvent.Started ->
                                entry.copy(status = LyricsStatus.Searching)

                            is LyricsSearchEvent.Finished ->
                                entry.copy(status = LyricsStatus.Done(event.outcome))
                        }
                }
        )

    /** Gives up on every song that has not been answered yet. */
    fun stopped(): LyricsSearchProgress =
        copy(
            entries =
                entries.map {
                    if (it.status is LyricsStatus.Done) it
                    else it.copy(status = LyricsStatus.Done(LyricsOutcome.NotSearched))
                }
        )

    companion object {
        /**
         * Every song waiting to be looked up, except the ones that cannot be, or have lyrics that
         * [skipExisting] keeps.
         */
        fun plan(targets: List<LyricsTarget>, skipExisting: Boolean): LyricsSearchProgress =
            LyricsSearchProgress(
                targets.map { target ->
                    val settled =
                        when {
                            target.query == null -> LyricsOutcome.MissingInfo
                            skipExisting && target.hasLyrics -> LyricsOutcome.HasLyrics
                            else -> null
                        }
                    LyricsEntry(
                        target,
                        settled?.let { LyricsStatus.Done(it) } ?: LyricsStatus.Waiting,
                    )
                }
            )
    }
}

/**
 * Looks up the lyrics of many songs, a few at a time: the provider is a free public service, so a
 * long list is asked for gently. Nothing is written; cancelling the collection stops the search and
 * leaves every file as it was.
 *
 * @param concurrency how many songs are asked about at once
 */
class FindBatchLyricsUseCase(
    private val find: FindLyricsUseCase,
    private val concurrency: Int = DEFAULT_CONCURRENCY,
) {
    /** Who is asked, for telling the user where the songs' names are sent. */
    val providerName: String
        get() = find.providerName

    /**
     * Searches the songs of [plan] that are still waiting, reporting each as it starts and ends.
     * Plain lyrics found for a song that has synced ones are reported as [LyricsOutcome.KeptSynced]
     * unless [replaceSynced].
     */
    operator fun invoke(
        plan: LyricsSearchProgress,
        replaceSynced: Boolean = false,
    ): Flow<LyricsSearchEvent> = channelFlow {
        val gate = Semaphore(concurrency)
        // Once the provider cannot be reached, asking about the rest only waits for more timeouts.
        val offline = AtomicBoolean(false)
        plan.entries.forEachIndexed { index, entry ->
            val query = entry.target.query
            if (entry.status != LyricsStatus.Waiting || query == null) return@forEachIndexed
            launch {
                gate.withPermit {
                    if (offline.get()) {
                        send(LyricsSearchEvent.Finished(index, LyricsOutcome.Offline))
                        return@withPermit
                    }
                    send(LyricsSearchEvent.Started(index))
                    val outcome = lookUp(query).keepingSynced(entry.target, replaceSynced)
                    if (outcome == LyricsOutcome.Offline) offline.set(true)
                    send(LyricsSearchEvent.Finished(index, outcome))
                }
            }
        }
    }

    private fun LyricsOutcome.keepingSynced(
        target: LyricsTarget,
        replaceSynced: Boolean,
    ): LyricsOutcome =
        if (
            this is LyricsOutcome.FoundPlain &&
                target.existing == ExistingLyrics.Synced &&
                !replaceSynced
        ) {
            LyricsOutcome.KeptSynced
        } else {
            this
        }

    private suspend fun lookUp(query: LyricsQuery): LyricsOutcome =
        try {
            when (val result = find(query)) {
                is LyricsResult.Found -> {
                    val lyrics = result.lyrics
                    when {
                        !lyrics.synced.isNullOrBlank() -> LyricsOutcome.FoundSynced(lyrics)
                        lyrics.preferred != null -> LyricsOutcome.FoundPlain(lyrics)
                        else -> LyricsOutcome.Instrumental
                    }
                }

                LyricsResult.NotFound -> LyricsOutcome.NotFound
                LyricsResult.Offline -> LyricsOutcome.Offline
                is LyricsResult.Failed -> LyricsOutcome.Failed(result.message)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            LyricsOutcome.Failed(error.message ?: error::class.simpleName.orEmpty())
        }

    private companion object {
        const val DEFAULT_CONCURRENCY = 2
    }
}

/**
 * Writes the lyrics found for [entries] through the batch path every batch edit takes: one backup
 * per file, only the lyrics field changed, every file undoable. Entries without lyrics to write are
 * left out.
 */
fun BatchRunner.startWritingLyrics(
    entries: List<LyricsEntry>,
    onFinished: (BatchProgress) -> Unit = {},
) {
    val writes = entries.mapNotNull { entry ->
        entry.found?.let { entry.target.item to it.lyrics.tagFields() }
    }
    start(writes.map { it.first }, onFinished) { index, _, _ ->
        TagChanges(fields = writes[index].second)
    }
}

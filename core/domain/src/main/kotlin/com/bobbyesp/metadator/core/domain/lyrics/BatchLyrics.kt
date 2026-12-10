/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics

import com.bobbyesp.metadator.core.domain.batch.BatchItem
import com.bobbyesp.metadator.core.domain.batch.BatchProgress
import com.bobbyesp.metadator.core.domain.batch.BatchRunner
import com.bobbyesp.metadator.core.model.ContentRef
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

/** Which songs of a selection a search asks about. */
enum class LyricsScope {
    /** Songs with no lyrics: the ones that have some are left as they are. */
    WithoutLyrics,

    /** Songs with no lyrics or plain ones, to find synced lyrics for the latter. */
    WithoutSynced,

    /** Every song: a recheck. Lyrics found that match the current ones are not written again. */
    All,
}

/** A song a lyrics search is made for, with what is sent to look it up. */
data class LyricsTarget(
    val item: BatchItem,
    val title: String,
    val artist: String?,
    /** Null when the song has no title or no artist: there is nothing to look up. */
    val query: LyricsQuery?,
    val existing: ExistingLyrics,
    val album: String? = null,
    val artwork: ContentRef? = null,
    /**
     * [lyricsDigest] of the lyrics the file has, to tell lyrics found that are the same: a number,
     * so that thousands of songs do not keep their lyrics in memory.
     */
    val existingDigest: Long? = null,
) {
    val hasLyrics: Boolean
        get() = existing != ExistingLyrics.None
}

/**
 * What a search for one song ended in. Lyrics found are not part of it: they go to [LyricsDrafts]
 * as they arrive, so a long search holds a word per song in memory, not every song's lyrics.
 */
sealed interface LyricsOutcome {
    /** Lyrics to write. */
    sealed interface Found : LyricsOutcome

    data object FoundSynced : Found

    data object FoundPlain : Found

    /** Lyrics were found, and they are the ones the song has. */
    data object Unchanged : LyricsOutcome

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

    /** Not looked up: the song has lyrics that the chosen [LyricsScope] keeps. */
    data object HasLyrics : LyricsOutcome

    /** Not looked up: the song lacks a title or an artist. */
    data object MissingInfo : LyricsOutcome

    /** Not looked up: the search was stopped before its turn. */
    data object NotSearched : LyricsOutcome

    /** Whether the provider was asked, or was about to be, for this song. */
    val wasSearched: Boolean
        get() = this !is HasLyrics && this !is MissingInfo && this !is NotSearched

    companion object {
        /** A name for [outcome] that stays the same across versions, for [LyricsDrafts]. */
        fun code(outcome: LyricsOutcome): String =
            when (outcome) {
                FoundSynced -> "found_synced"
                FoundPlain -> "found_plain"
                Unchanged -> "unchanged"
                Instrumental -> "instrumental"
                KeptSynced -> "kept_synced"
                NotFound -> "not_found"
                Offline -> "offline"
                is Failed -> "failed"
                HasLyrics -> "has_lyrics"
                MissingInfo -> "missing_info"
                NotSearched -> "not_searched"
            }

        /** The outcome [code] names, or null for one this version does not know. */
        fun fromCode(code: String): LyricsOutcome? =
            when (code) {
                "found_synced" -> FoundSynced
                "found_plain" -> FoundPlain
                "unchanged" -> Unchanged
                "instrumental" -> Instrumental
                "kept_synced" -> KeptSynced
                "not_found" -> NotFound
                "offline" -> Offline
                "failed" -> Failed("")
                "has_lyrics" -> HasLyrics
                "missing_info" -> MissingInfo
                "not_searched" -> NotSearched
                else -> null
            }
    }
}

sealed interface LyricsStatus {
    data object Waiting : LyricsStatus

    data object Searching : LyricsStatus

    data class Done(val outcome: LyricsOutcome) : LyricsStatus
}

data class LyricsEntry(val target: LyricsTarget, val status: LyricsStatus = LyricsStatus.Waiting) {
    val outcome: LyricsOutcome?
        get() = (status as? LyricsStatus.Done)?.outcome

    /** Whether the search found lyrics to write for this song. */
    val found: LyricsOutcome.Found?
        get() = outcome as? LyricsOutcome.Found
}

sealed interface LyricsSearchEvent {
    val index: Int

    data class Started(override val index: Int) : LyricsSearchEvent

    /** [lyrics] is the text to write, when [outcome] is [LyricsOutcome.Found]. */
    data class Finished(
        override val index: Int,
        val outcome: LyricsOutcome,
        val lyrics: String? = null,
    ) : LyricsSearchEvent
}

/**
 * The state of a search over a list of songs, folded from [LyricsSearchEvent]s.
 *
 * Its counts are worked out once per state, when first asked: a screen reads them on every frame,
 * and a selection can hold thousands of songs.
 */
data class LyricsSearchProgress(val entries: List<LyricsEntry>) {
    /** Songs the provider is asked about, or was: the ones the search is measured by. */
    val toSearch: Int by lazy { entries.count { it.outcome?.wasSearched != false } }

    val searched: Int by lazy { entries.count { it.outcome?.wasSearched == true } }

    val fraction: Float
        get() = toSearch.let { if (it == 0) 1f else searched.toFloat() / it }

    val isComplete: Boolean by lazy { entries.none { it.status !is LyricsStatus.Done } }

    val foundCount: Int by lazy { entries.count { it.found != null } }

    /** The songs with lyrics to write, the ones a review ticks to begin with. */
    val writableIndices: Set<Int> by lazy {
        entries.indices.filterTo(mutableSetOf()) { entries[it].found != null }
    }

    fun apply(event: LyricsSearchEvent): LyricsSearchProgress {
        val status =
            when (event) {
                is LyricsSearchEvent.Started -> LyricsStatus.Searching
                is LyricsSearchEvent.Finished -> LyricsStatus.Done(event.outcome)
            }
        val updated = entries.toMutableList()
        updated[event.index] = updated[event.index].copy(status = status)
        return copy(entries = updated)
    }

    /** Gives up on every song that has not been answered yet. */
    fun stopped(): LyricsSearchProgress =
        copy(
            entries =
                entries.map {
                    if (it.status is LyricsStatus.Done) it
                    else it.copy(status = LyricsStatus.Done(LyricsOutcome.NotSearched))
                }
        )

    /**
     * Back to waiting for the songs that were being looked up: after the process was stopped, they
     * are asked about again.
     */
    fun resumable(): LyricsSearchProgress =
        copy(
            entries =
                entries.map {
                    if (it.status == LyricsStatus.Searching) it.copy(status = LyricsStatus.Waiting)
                    else it
                }
        )

    /**
     * This plan with what a search recorded in [drafts] applied, as it stood when the process was
     * stopped, and the songs ticked for saving: every song with lyrics found, then each choice the
     * user made, in order. A draft about a song no longer in the plan is left out.
     */
    fun replay(drafts: List<LyricsDraft>): Pair<LyricsSearchProgress, Set<Int>> {
        val byUri = HashMap<String, Int>(entries.size * 2)
        entries.forEachIndexed { index, entry -> byUri[entry.target.item.ref.uri] = index }
        val updated = entries.toMutableList()
        val choices = mutableListOf<LyricsDraft.Choice>()
        drafts.forEach { draft ->
            when (draft) {
                is LyricsDraft.Answer -> {
                    val index = byUri[draft.uri] ?: return@forEach
                    val outcome = LyricsOutcome.fromCode(draft.outcome) ?: return@forEach
                    // Lyrics found without their text on disk cannot be written: asked again.
                    if (outcome is LyricsOutcome.Found && !draft.hasLyrics) return@forEach
                    updated[index] = updated[index].copy(status = LyricsStatus.Done(outcome))
                }
                is LyricsDraft.Choice -> choices += draft
            }
        }
        val progress = copy(entries = updated)
        val chosen = progress.writableIndices.toMutableSet()
        choices.forEach { choice ->
            val uri = choice.uri
            if (uri == null) {
                chosen.clear()
                if (choice.chosen) chosen += progress.writableIndices
            } else {
                val index = byUri[uri] ?: return@forEach
                if (index !in progress.writableIndices) return@forEach
                if (choice.chosen) chosen += index else chosen -= index
            }
        }
        return progress to chosen
    }

    companion object {
        /**
         * Every song waiting to be looked up, except the ones that cannot be, and the ones whose
         * lyrics [scope] keeps.
         */
        fun plan(targets: List<LyricsTarget>, scope: LyricsScope): LyricsSearchProgress =
            LyricsSearchProgress(
                targets.map { target ->
                    val kept =
                        when (scope) {
                            LyricsScope.WithoutLyrics -> target.hasLyrics
                            LyricsScope.WithoutSynced -> target.existing == ExistingLyrics.Synced
                            LyricsScope.All -> false
                        }
                    val settled =
                        when {
                            target.query == null -> LyricsOutcome.MissingInfo
                            kept -> LyricsOutcome.HasLyrics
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
     * unless [replaceSynced], and lyrics that are the song's own as [LyricsOutcome.Unchanged].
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
                    val answer = lookUp(query).judged(entry.target, replaceSynced)
                    if (answer.outcome == LyricsOutcome.Offline) offline.set(true)
                    send(LyricsSearchEvent.Finished(index, answer.outcome, answer.lyrics))
                }
            }
        }
    }

    private class Answer(val outcome: LyricsOutcome, val lyrics: String? = null)

    /** What the answer means for this song: lyrics to write, or a reason to keep its own. */
    private fun Answer.judged(target: LyricsTarget, replaceSynced: Boolean): Answer {
        val text = lyrics ?: return this
        if (target.existingDigest != null && target.existingDigest == lyricsDigest(text)) {
            return Answer(LyricsOutcome.Unchanged)
        }
        if (
            outcome == LyricsOutcome.FoundPlain &&
                target.existing == ExistingLyrics.Synced &&
                !replaceSynced
        ) {
            return Answer(LyricsOutcome.KeptSynced)
        }
        return this
    }

    private suspend fun lookUp(query: LyricsQuery): Answer =
        try {
            when (val result = find(query)) {
                is LyricsResult.Found -> {
                    val lyrics = result.lyrics
                    val text = lyrics.preferred
                    when {
                        text == null -> Answer(LyricsOutcome.Instrumental)
                        !lyrics.synced.isNullOrBlank() -> Answer(LyricsOutcome.FoundSynced, text)
                        else -> Answer(LyricsOutcome.FoundPlain, text)
                    }
                }

                LyricsResult.NotFound -> Answer(LyricsOutcome.NotFound)
                LyricsResult.Offline -> Answer(LyricsOutcome.Offline)
                is LyricsResult.Failed -> Answer(LyricsOutcome.Failed(result.message))
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Answer(LyricsOutcome.Failed(error.message ?: error::class.simpleName.orEmpty()))
        }

    private companion object {
        const val DEFAULT_CONCURRENCY = 2
    }
}

/**
 * A number standing for [text] as a player would show it: line endings, spaces at the ends of lines
 * and blank lines around the text do not count. Two lyrics with the same digest are the same
 * lyrics; 64 bits make a false match out of reach for a library.
 */
fun lyricsDigest(text: String): Long {
    val lines = text.replace("\r\n", "\n").replace('\r', '\n').lines().map { it.trim() }
    val first = lines.indexOfFirst { it.isNotEmpty() }
    if (first < 0) return FNV_OFFSET
    val last = lines.indexOfLast { it.isNotEmpty() }
    var hash = FNV_OFFSET
    for (i in first..last) {
        if (i > first) hash = (hash xor '\n'.code.toLong()) * FNV_PRIME
        for (char in lines[i]) hash = (hash xor char.code.toLong()) * FNV_PRIME
    }
    return hash
}

private const val FNV_OFFSET = -0x340d631b7bdddcdbL
private const val FNV_PRIME = 0x100000001b3L

/**
 * Writes the lyrics found for [entries], each read from where the search kept it ([lyricsOf]) just
 * before its file is written, so the batch never holds them all at once.
 */
fun BatchRunner.startWritingLyrics(
    entries: List<LyricsEntry>,
    lyricsOf: suspend (LyricsEntry) -> String?,
    onFinished: (BatchProgress) -> Unit = {},
) {
    val found = entries.filter { it.found != null }
    start(
        items = found.map { it.target.item },
        onFinished = onFinished,
        prepare = { index, _ -> lyricsOf(found[index]) },
    ) { lyrics, _ ->
        TagChanges(fields = lyricsTagFields(lyrics))
    }
}

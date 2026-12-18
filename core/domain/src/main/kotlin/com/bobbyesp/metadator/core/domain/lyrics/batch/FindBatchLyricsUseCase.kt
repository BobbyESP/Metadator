/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics.batch

import com.bobbyesp.metadator.core.domain.lyrics.FindLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.formatLyricsForSettings
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import com.bobbyesp.metadator.lyrics.api.LyricsQuery
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Looks up lyrics for many songs with bounded concurrency to be polite to the free public provider.
 * Never writes files; cancelling collection stops the search cleanly.
 *
 * @param concurrency maximum number of concurrent lookups
 */
class FindBatchLyricsUseCase(
    private val find: FindLyricsUseCase,
    private val concurrency: Int = DEFAULT_CONCURRENCY,
    private val settingsRepository: SettingsRepository? = null,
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
        val settings = settingsRepository?.settings?.first() ?: UserSettings()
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
                    val answer =
                        lookUp(query, entry.target, settings).judged(entry.target, replaceSynced)
                    if (answer.outcome == LyricsOutcome.Offline) offline.set(true)
                    send(LyricsSearchEvent.Finished(index, answer.outcome, answer.lyrics))
                }
            }
        }
    }

    private class Answer(val outcome: LyricsOutcome, val lyrics: String? = null)

    /**
     * Classifies a lookup answer against [target] to decide whether to write or keep existing
     * lyrics.
     */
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

    private suspend fun lookUp(
        query: LyricsQuery,
        target: LyricsTarget,
        settings: UserSettings,
    ): Answer =
        try {
            when (val result = find(query)) {
                is LyricsResult.Found -> {
                    val lyrics = result.lyrics
                    val metadata =
                        LyricsMetadata(
                            title = target.title,
                            artist = target.artist.orEmpty(),
                            album = target.album,
                            durationMs = query.durationMs,
                        )
                    val formatted = formatLyricsForSettings(lyrics, settings, metadata)
                    val hasSynced =
                        !lyrics.synced.isNullOrBlank() ||
                            (lyrics.hasWordSync && !lyrics.lyricsfile.isNullOrBlank())
                    when {
                        lyrics.instrumental && formatted == null ->
                            Answer(LyricsOutcome.Instrumental)
                        formatted == null -> Answer(LyricsOutcome.Instrumental)
                        hasSynced -> Answer(LyricsOutcome.FoundSynced, formatted)
                        else -> Answer(LyricsOutcome.FoundPlain, formatted)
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

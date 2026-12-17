/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.lookup

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.LookupSearchResult
import com.bobbyesp.metadator.analytics.api.Provider
import com.bobbyesp.metadator.analytics.api.SearchKind
import com.bobbyesp.metadator.core.domain.editor.PositionStyle
import com.bobbyesp.metadator.core.domain.lookup.FieldProposal
import com.bobbyesp.metadator.core.domain.lookup.LookupOutcome
import com.bobbyesp.metadator.core.domain.lookup.LookupService
import com.bobbyesp.metadator.core.domain.lookup.proposalsFor
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.lookup.api.LookupCandidate
import com.bobbyesp.metadator.lookup.api.LookupQuery
import com.bobbyesp.metadator.tags.api.model.TagMap
import kotlin.time.Duration
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface LookupStatus {
    data object Idle : LookupStatus

    data object Searching : LookupStatus

    data class Results(val candidates: List<LookupCandidate>, val failedProviders: List<String>) :
        LookupStatus

    data object NoProviders : LookupStatus

    data object Offline : LookupStatus

    data object RateLimited : LookupStatus

    data object Failed : LookupStatus
}

/** Active comparison between a lookup candidate and the current draft tags. */
data class Comparison(
    val candidate: LookupCandidate,
    val proposals: List<FieldProposal>,
    val checked: Set<String>,
    val includeCover: Boolean,
) {
    val selectedFields: Map<String, List<String>>
        get() = proposals.filter { it.key in checked }.associate { it.key to it.proposed }

    val hasCover: Boolean
        get() = !candidate.artworkUrl.isNullOrBlank()

    val coverUrl: String?
        get() = candidate.artworkUrl?.takeIf { includeCover && it.isNotBlank() }

    val canApply: Boolean
        get() = selectedFields.isNotEmpty() || coverUrl != null
}

/** Values confirmed from [Comparison] to copy into the editor draft. */
data class AppliedLookup(val fields: Map<String, List<String>>, val coverUrl: String?)

data class LookupState(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val durationMs: Long? = null,
    val status: LookupStatus = LookupStatus.Idle,
    val comparison: Comparison? = null,
) {
    val hasQuery: Boolean
        get() = title.isNotBlank() || artist.isNotBlank() || album.isNotBlank()
}

/**
 * Drives the online metadata lookup sheet, managing search queries and field-by-field comparisons.
 * Applying copies selected values into the editor draft without writing to disk.
 */
class LookupViewModel(
    private val service: LookupService,
    private val analytics: Analytics,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    private val _state =
        MutableStateFlow(
            LookupState(
                title = savedState.get<String>(KEY_TITLE).orEmpty(),
                artist = savedState.get<String>(KEY_ARTIST).orEmpty(),
                album = savedState.get<String>(KEY_ALBUM).orEmpty(),
            )
        )
    val state: StateFlow<LookupState> = _state.asStateFlow()
    private var search: Job? = null

    /**
     * Starts an automatic lookup when the sheet opens in [LookupStatus.Idle]. Preserves any
     * non-blank query already restored from [SavedStateHandle] while refreshing [durationMs].
     */
    fun ensureStarted(title: String, artist: String, album: String, durationMs: Long?) {
        val current = _state.value
        if (current.status != LookupStatus.Idle) return
        if (current.hasQuery) {
            _state.update { it.copy(durationMs = durationMs) }
            search(SearchKind.Automatic)
        } else {
            start(title, artist, album, durationMs)
        }
    }

    /** Seeds the search query from the current song metadata and runs an automatic lookup. */
    fun start(title: String, artist: String, album: String, durationMs: Long?) {
        persistQuery(title, artist, album)
        _state.update { LookupState(title, artist, album, durationMs) }
        search(SearchKind.Automatic)
    }

    fun setQuery(
        title: String = _state.value.title,
        artist: String = _state.value.artist,
        album: String = _state.value.album,
    ) {
        val current = _state.value
        if (current.title == title && current.artist == artist && current.album == album) return
        persistQuery(title, artist, album)
        _state.update { it.copy(title = title, artist = artist, album = album) }
    }

    fun search() = search(SearchKind.Manual)

    /**
     * Clears any open comparison when the sheet closes so reopened comparisons always reflect the
     * latest editor draft. Cancels an in-flight search and resets transient error states to
     * [LookupStatus.Idle] so reopening retries automatically, while keeping finished results
     * cached.
     */
    fun onDismissed() {
        search?.cancel()
        search = null
        _state.update { state ->
            when {
                state.status is LookupStatus.Results ->
                    if (state.comparison == null) state else state.copy(comparison = null)

                state.status == LookupStatus.Idle && state.comparison == null -> state
                else -> state.copy(status = LookupStatus.Idle, comparison = null)
            }
        }
    }

    private fun search(kind: SearchKind) {
        val query = _state.value
        val lookupQuery =
            LookupQuery(
                title = query.title.trim(),
                artist = query.artist.trim().ifEmpty { null },
                album = query.album.trim().ifEmpty { null },
                durationMs = query.durationMs,
            )
        search?.cancel()
        search = null
        if (lookupQuery.isBlank) {
            _state.update {
                if (it.status == LookupStatus.Idle && it.comparison == null) it
                else it.copy(status = LookupStatus.Idle, comparison = null)
            }
            return
        }
        search = viewModelScope.launch {
            _state.update { it.copy(status = LookupStatus.Searching, comparison = null) }
            val startedAt = TimeSource.Monotonic.markNow()
            val outcome =
                try {
                    service.search(lookupQuery)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    LookupOutcome.Failed
                }
            if (!isActive) return@launch
            report(outcome, kind, startedAt.elapsedNow())
            _state.update {
                it.copy(
                    status =
                        when (outcome) {
                            is LookupOutcome.Results ->
                                LookupStatus.Results(
                                    outcome.candidates,
                                    outcome.failedProviders,
                                )

                            LookupOutcome.NoProviders -> LookupStatus.NoProviders
                            LookupOutcome.Offline -> LookupStatus.Offline
                            LookupOutcome.RateLimited -> LookupStatus.RateLimited
                            LookupOutcome.Failed -> LookupStatus.Failed
                        }
                )
            }
        }
    }

    /** Compares [candidate] with the editor's current tags. Fields that differ start checked. */
    fun open(candidate: LookupCandidate, current: TagMap, style: PositionStyle) {
        if (_state.value.status !is LookupStatus.Results) return
        val proposals = proposalsFor(candidate, current, style)
        _state.update {
            if (it.status !is LookupStatus.Results) return@update it
            it.copy(
                comparison =
                    Comparison(
                        candidate = candidate,
                        proposals = proposals,
                        checked =
                            proposals
                                .filter { proposal -> proposal.differs }
                                .mapTo(mutableSetOf()) { p -> p.key },
                        includeCover = !candidate.artworkUrl.isNullOrBlank(),
                    )
            )
        }
    }

    fun toggle(key: String) = _state.update { state ->
        val comparison = state.comparison ?: return@update state
        if (comparison.proposals.none { it.key == key }) return@update state
        state.copy(
            comparison =
                comparison.copy(
                    checked =
                        if (key in comparison.checked) comparison.checked - key
                        else comparison.checked + key
                )
        )
    }

    /** Replaces the selected field set with [keys], used for select-all and select-none actions. */
    fun checkOnly(keys: Set<String>) = _state.update { state ->
        val comparison = state.comparison ?: return@update state
        val valid =
            keys.filterTo(mutableSetOf()) { key -> comparison.proposals.any { it.key == key } }
        if (valid == comparison.checked) return@update state
        state.copy(comparison = comparison.copy(checked = valid))
    }

    fun toggleCover() = _state.update { state ->
        val comparison = state.comparison ?: return@update state
        if (!comparison.hasCover) return@update state
        state.copy(comparison = comparison.copy(includeCover = !comparison.includeCover))
    }

    fun closeComparison() = _state.update { state ->
        if (state.comparison == null) state else state.copy(comparison = null)
    }

    /**
     * Atomically consumes the active comparison, logs analytics, and returns the selected values so
     * repeated taps during sheet dismissal cannot apply the same candidate twice.
     */
    fun apply(): AppliedLookup? {
        val previous = _state.getAndUpdate { state ->
            val comparison = state.comparison ?: return@getAndUpdate state
            if (!comparison.canApply) return@getAndUpdate state
            state.copy(comparison = null)
        }
        val comparison = previous.comparison?.takeIf { it.canApply } ?: return null
        val candidate = comparison.candidate
        val selected = comparison.selectedFields
        val coverUrl = comparison.coverUrl
        val position =
            (previous.status as? LookupStatus.Results)?.candidates.orEmpty().indexOfFirst {
                it.providerId == candidate.providerId && it.id == candidate.id
            }
        if (position >= 0) {
            analytics.log(
                AnalyticsEvent.LookupApply(
                    provider =
                        when (candidate.providerId) {
                            UserSettings.PROVIDER_MUSICBRAINZ -> Provider.MusicBrainz
                            UserSettings.PROVIDER_DEEZER -> Provider.Deezer
                            else -> Provider.Other
                        },
                    position = position + 1,
                    fields = selected.size,
                    proposed = comparison.proposals.count { it.differs },
                    withCover = coverUrl != null,
                )
            )
        }
        return AppliedLookup(fields = selected, coverUrl = coverUrl)
    }

    private fun persistQuery(title: String, artist: String, album: String) {
        savedState[KEY_TITLE] = title
        savedState[KEY_ARTIST] = artist
        savedState[KEY_ALBUM] = album
    }

    private fun report(outcome: LookupOutcome, kind: SearchKind, duration: Duration) {
        val results = outcome as? LookupOutcome.Results
        analytics.log(
            AnalyticsEvent.LookupSearch(
                kind = kind,
                result =
                    when (outcome) {
                        is LookupOutcome.Results ->
                            if (outcome.candidates.isEmpty()) LookupSearchResult.Empty
                            else LookupSearchResult.Found

                        LookupOutcome.NoProviders -> LookupSearchResult.NoProviders
                        LookupOutcome.Offline -> LookupSearchResult.Offline
                        LookupOutcome.RateLimited -> LookupSearchResult.RateLimited
                        LookupOutcome.Failed -> LookupSearchResult.Failed
                    },
                results = results?.candidates?.size ?: 0,
                failedProviders = results?.failedProviders?.size ?: 0,
                duration = duration,
            )
        )
    }

    private companion object {
        const val KEY_TITLE = "lookup_title"
        const val KEY_ARTIST = "lookup_artist"
        const val KEY_ALBUM = "lookup_album"
    }
}

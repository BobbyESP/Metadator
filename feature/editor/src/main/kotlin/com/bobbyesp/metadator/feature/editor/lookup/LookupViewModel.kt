/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.lookup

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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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
}

data class LookupState(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val durationMs: Long? = null,
    val status: LookupStatus = LookupStatus.Idle,
    val comparison: Comparison? = null,
)

/**
 * Drives the online metadata lookup sheet, managing search queries and field-by-field comparisons.
 * Applying copies selected values into the editor draft without writing to disk.
 */
class LookupViewModel(
    private val service: LookupService,
    private val analytics: Analytics,
) : ViewModel() {
    private val _state = MutableStateFlow(LookupState())
    val state: StateFlow<LookupState> = _state.asStateFlow()
    private var search: Job? = null

    /** Seeds the search query from the current song metadata and runs an automatic lookup. */
    fun start(title: String, artist: String, album: String, durationMs: Long?) {
        _state.update { LookupState(title, artist, album, durationMs) }
        search(SearchKind.Automatic)
    }

    fun setQuery(
        title: String = _state.value.title,
        artist: String = _state.value.artist,
        album: String = _state.value.album,
    ) {
        _state.update { it.copy(title = title, artist = artist, album = album) }
    }

    fun search() = search(SearchKind.Manual)

    private fun search(kind: SearchKind) {
        val query = _state.value
        search?.cancel()
        search = viewModelScope.launch {
            _state.update { it.copy(status = LookupStatus.Searching, comparison = null) }
            val lookupQuery =
                LookupQuery(
                    title = query.title.trim(),
                    artist = query.artist.trim().ifEmpty { null },
                    album = query.album.trim().ifEmpty { null },
                    durationMs = query.durationMs,
                )
            val startedAt = TimeSource.Monotonic.markNow()
            val outcome = service.search(lookupQuery)
            if (!lookupQuery.isBlank) report(outcome, kind, startedAt.elapsedNow())
            _state.update {
                it.copy(
                    status =
                        when (outcome) {
                            is LookupOutcome.Results ->
                                LookupStatus.Results(outcome.candidates, outcome.failedProviders)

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
        val proposals = proposalsFor(candidate, current, style)
        _state.update {
            it.copy(
                comparison =
                    Comparison(
                        candidate = candidate,
                        proposals = proposals,
                        checked =
                            proposals
                                .filter { proposal -> proposal.differs }
                                .mapTo(mutableSetOf()) { p -> p.key },
                        includeCover = candidate.artworkUrl != null,
                    )
            )
        }
    }

    fun toggle(key: String) = _state.update { state ->
        val comparison = state.comparison ?: return@update state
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
        state.copy(comparison = comparison.copy(checked = keys))
    }

    fun toggleCover() = _state.update { state ->
        val comparison = state.comparison ?: return@update state
        state.copy(comparison = comparison.copy(includeCover = !comparison.includeCover))
    }

    fun closeComparison() = _state.update { it.copy(comparison = null) }

    /** Logs analytics when the active comparison is applied to the editor draft. */
    fun onApplied() {
        val state = _state.value
        val comparison = state.comparison ?: return
        val candidate = comparison.candidate
        val position =
            (state.status as? LookupStatus.Results)?.candidates.orEmpty().indexOfFirst {
                it.providerId == candidate.providerId && it.id == candidate.id
            }
        if (position < 0) return
        analytics.log(
            AnalyticsEvent.LookupApply(
                provider =
                    when (candidate.providerId) {
                        UserSettings.PROVIDER_MUSICBRAINZ -> Provider.MusicBrainz
                        UserSettings.PROVIDER_DEEZER -> Provider.Deezer
                        else -> Provider.Other
                    },
                position = position + 1,
                fields = comparison.selectedFields.size,
                proposed = comparison.proposals.count { it.differs },
                withCover = comparison.includeCover && candidate.artworkUrl != null,
            )
        )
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
}

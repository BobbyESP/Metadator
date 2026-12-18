/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.state

import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.domain.batch.summarize
import com.bobbyesp.metadator.feature.batch.review.buildReviewRows
import com.bobbyesp.metadator.feature.batch.review.orderedTargets
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Coordinates background target ordering, edit diff summaries, and pre-filtered review rows so
 * rapid edits cannot cancel an in-flight target reorder and review-filter switches stay consistent.
 */
internal class BatchPreviewSession(
    private val scope: CoroutineScope,
    private val dispatchers: AppDispatchers,
    private val readState: () -> BatchState,
    private val updateState: (BatchState.() -> BatchState) -> Unit,
) {
    private var retargetJob: Job? = null
    private var summaryJob: Job? = null
    private var reviewRowsJob: Job? = null

    /** Rebuilds the ordered target list off Main, then triggers a fresh summary pass. */
    fun retarget() {
        retargetJob?.cancel()
        summaryJob?.cancel()
        reviewRowsJob?.cancel()
        retargetJob = scope.launch {
            val state = readState()
            val targets =
                withContext(dispatchers.default) {
                    orderedTargets(state.files, state.excluded, state.tools.numbering?.order)
                }
            val filter = readState().reviewFilter
            val initialRows =
                withContext(dispatchers.default) {
                    buildReviewRows(
                        targets = targets,
                        files = state.files,
                        excluded = state.excluded,
                        summary = null,
                        filter = filter,
                    )
                }
            updateState { copy(targets = targets, summary = null, reviewRows = initialRows) }
            refreshSummary(debounce = false)
        }
    }

    /** Rebuilds review rows for the current filter without recomputing the diff summary. */
    fun refreshReviewRows() {
        reviewRowsJob?.cancel()
        reviewRowsJob = scope.launch {
            retargetJob?.join()
            val state = readState()
            val filter = state.reviewFilter
            val targets = state.targets
            val summary = state.summary
            val rows =
                withContext(dispatchers.default) {
                    buildReviewRows(
                        targets = targets,
                        files = state.files,
                        excluded = state.excluded,
                        summary = summary?.takeIf { it.changed.size == targets.size },
                        filter = filter,
                    )
                }
            val latest = readState()
            if (
                latest.reviewFilter == filter &&
                    latest.targets === targets &&
                    latest.summary === summary
            ) {
                updateState { copy(reviewRows = rows) }
            }
        }
    }

    /** Schedules a diff summary pass after any in-flight [retarget] finishes. */
    fun refreshSummary(debounce: Boolean) {
        summaryJob?.cancel()
        summaryJob = scope.launch {
            if (debounce) delay(SUMMARY_DEBOUNCE_MS.milliseconds)
            retargetJob?.join()
            summarize()
        }
    }

    /** Suspends until the latest target reorder has been committed to state. */
    suspend fun awaitTargets() {
        retargetJob?.join()
    }

    /** Cancels any pending reorder, diff summary, or review-row rebuild. */
    fun cancel() {
        retargetJob?.cancel()
        summaryJob?.cancel()
        reviewRowsJob?.cancel()
    }

    private suspend fun summarize() {
        val state = readState()
        val computed =
            withContext(dispatchers.default) {
                state.edit.summarize(state.targets.map { it.item to it.tags })
            }
        var filter = readState().reviewFilter
        var rows =
            withContext(dispatchers.default) {
                buildReviewRows(
                    targets = state.targets,
                    files = state.files,
                    excluded = state.excluded,
                    summary = computed,
                    filter = filter,
                )
            }
        // Rebuild rows if the user switched review filters while the diff was running.
        while (readState().reviewFilter != filter) {
            filter = readState().reviewFilter
            rows =
                withContext(dispatchers.default) {
                    buildReviewRows(
                        targets = state.targets,
                        files = state.files,
                        excluded = state.excluded,
                        summary = computed,
                        filter = filter,
                    )
                }
        }
        reviewRowsJob?.cancel()
        updateState { copy(summary = computed, reviewRows = rows) }
    }

    private companion object {
        const val SUMMARY_DEBOUNCE_MS = 250L
    }
}

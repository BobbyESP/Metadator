/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch

import androidx.lifecycle.viewModelScope
import com.bobbyesp.metadator.analytics.api.SaveKind
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.domain.analytics.BatchReporter
import com.bobbyesp.metadator.core.domain.analytics.ReportedBatch
import com.bobbyesp.metadator.core.domain.batch.BatchProgress
import com.bobbyesp.metadator.core.domain.batch.BatchRunner
import com.bobbyesp.metadator.core.domain.lyrics.FindBatchLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.LoadLyricsTargetsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.LyricsSearchProgress
import com.bobbyesp.metadator.core.domain.lyrics.LyricsTarget
import com.bobbyesp.metadator.core.domain.lyrics.startWritingLyrics
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.WriteAccess
import kotlin.time.TimeSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/** Where the screen is: each stage hands over to the next, and only writing touches a file. */
enum class LyricsStage {
    Loading,

    /** Nothing has been asked yet: the user sees what will be sent, and chooses. */
    Setup,
    Searching,

    /** Every answer is in, and nothing is written until the user says so. */
    Review,
    Saving,
    Done,
}

data class LyricsBatchState(
    val stage: LyricsStage = LyricsStage.Loading,
    val provider: String = "",
    val targets: List<LyricsTarget> = emptyList(),
    val skipExisting: Boolean = true,
    /** Whether plain lyrics may replace synced ones: off, a synced song keeps its lyrics. */
    val replaceSynced: Boolean = false,
    val search: LyricsSearchProgress = LyricsSearchProgress(emptyList()),
    /** Indices into [LyricsSearchProgress.entries] that will be written. */
    val chosen: Set<Int> = emptySet(),
    val saving: BatchProgress? = null,
) {
    /** What the search will ask about, given [skipExisting]. */
    val plan: LyricsSearchProgress
        get() = LyricsSearchProgress.plan(targets, skipExisting)

    val canSave: Boolean
        get() = stage == LyricsStage.Review && chosen.isNotEmpty()

    /** Lyrics found and not written yet: what leaving the screen would throw away. */
    val hasUnsavedFindings: Boolean
        get() =
            (stage == LyricsStage.Searching || stage == LyricsStage.Review) && search.foundCount > 0
}

sealed interface LyricsBatchIntent {
    data class SetSkipExisting(val skip: Boolean) : LyricsBatchIntent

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

class LyricsBatchViewModel(
    private val refs: List<String>,
    private val source: Source,
    private val loadTargets: LoadLyricsTargetsUseCase,
    private val findLyrics: FindBatchLyricsUseCase,
    private val runner: BatchRunner,
    private val restore: RestoreBackupUseCase,
    private val writeAccess: WriteAccess,
    private val strings: StringProvider,
    private val reporter: BatchReporter,
) : BaseViewModel<LyricsBatchIntent, LyricsBatchState, LyricsBatchEffect>(LyricsBatchState()) {

    private var searching: Job? = null
    private var searchStartedAt = TimeSource.Monotonic.markNow()

    /** Waiting for the write permission: a second tap must not ask again. */
    private var saveRequest: Job? = null

    init {
        runner.clear()
        runner.progress
            .onEach { progress ->
                if (currentState.stage != LyricsStage.Saving || progress == null) return@onEach
                setState {
                    copy(
                        saving = progress,
                        stage = if (progress.isRunning) LyricsStage.Saving else LyricsStage.Done,
                    )
                }
            }
            .launchIn(viewModelScope)
        load()
    }

    override fun handleIntent(intent: LyricsBatchIntent) {
        when (intent) {
            is LyricsBatchIntent.SetSkipExisting -> setState { copy(skipExisting = intent.skip) }
            is LyricsBatchIntent.SetReplaceSynced ->
                setState { copy(replaceSynced = intent.replace) }
            LyricsBatchIntent.Start -> start()
            LyricsBatchIntent.Stop -> stop()
            is LyricsBatchIntent.ToggleChosen ->
                setState {
                    copy(
                        chosen =
                            if (intent.index in chosen) chosen - intent.index
                            else chosen + intent.index
                    )
                }

            is LyricsBatchIntent.SetAllChosen ->
                setState {
                    copy(chosen = if (intent.chosen) search.writableIndices() else emptySet())
                }

            LyricsBatchIntent.Save -> save()
            LyricsBatchIntent.CancelSave -> runner.cancel()
            LyricsBatchIntent.UndoAll -> undoAll()
            LyricsBatchIntent.Dismiss -> {
                runner.clear()
                sendEffect(LyricsBatchEffect.Close)
            }
        }
    }

    private fun load() =
        launch(onError = { setState { copy(stage = LyricsStage.Setup) } }) {
            val targets = loadTargets(refs.map(::ContentRef))
            setState {
                copy(
                    stage = LyricsStage.Setup,
                    provider = findLyrics.providerName,
                    targets = targets,
                )
            }
        }

    private fun start() {
        val state = currentState
        if (state.stage != LyricsStage.Setup || state.plan.toSearch == 0) return
        val plan = state.plan
        setState { copy(stage = LyricsStage.Searching, search = plan) }
        searchStartedAt = TimeSource.Monotonic.markNow()
        searching =
            launch(onError = { stopSearching() }) {
                findLyrics(plan, state.replaceSynced).collect { event ->
                    setState { copy(search = search.apply(event)) }
                }
                stopSearching()
            }
    }

    private fun stop() {
        searching?.cancel()
        stopSearching()
    }

    /** Whatever was not answered is given up on; what was found waits in the review. */
    private fun stopSearching() {
        if (currentState.stage != LyricsStage.Searching) return
        reporter.lyricsSearched(currentState.search, source, searchStartedAt.elapsedNow())
        setState {
            val search = search.stopped()
            copy(stage = LyricsStage.Review, search = search, chosen = search.writableIndices())
        }
    }

    private fun save() {
        val state = currentState
        if (!state.canSave || saveRequest?.isActive == true) return
        val entries = state.chosen.sorted().map { state.search.entries[it] }
        val files = entries.map { it.target.item.ref }
        saveRequest = launch {
            val run = reporter.start(ReportedBatch.lyrics(source, songs = files.size))
            if (
                !writeAccess.canWrite(files) && writeAccess.request(files) != AccessResult.Granted
            ) {
                run.notAllowed()
                showMessage(UiMessage(strings.get(R.string.batch_access_denied), long = true))
                return@launch
            }
            setState { copy(stage = LyricsStage.Saving) }
            runner.startWritingLyrics(entries, run.writing())
        }
    }

    private fun undoAll() {
        val backups = currentState.saving?.backups.orEmpty()
        launch {
            val restored = backups.count { restore(it) is RestoreOutcome.Restored }
            reporter.undone(SaveKind.BatchLyrics, songs = backups.size, restored = restored)
            showMessage(UiMessage(strings.plural(R.plurals.batch_undone, restored, restored)))
            runner.clear()
            sendEffect(LyricsBatchEffect.Close)
        }
    }
}

private fun LyricsSearchProgress.writableIndices(): Set<Int> =
    entries.indices.filterTo(mutableSetOf()) { entries[it].found != null }

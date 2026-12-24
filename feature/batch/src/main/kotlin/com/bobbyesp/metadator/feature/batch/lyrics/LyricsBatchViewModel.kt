/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.lyrics

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.bobbyesp.metadator.analytics.api.SaveKind
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.domain.analytics.BatchReporter
import com.bobbyesp.metadator.core.domain.analytics.ReportedBatch
import com.bobbyesp.metadator.core.domain.batch.BatchRunner
import com.bobbyesp.metadator.core.domain.lyrics.LyricsDrafts
import com.bobbyesp.metadator.core.domain.lyrics.batch.FindBatchLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.batch.LoadLyricsTargetsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsOutcome
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsScope
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsSearchEvent
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsSearchProgress
import com.bobbyesp.metadator.core.domain.lyrics.batch.startWritingLyrics
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.feature.batch.R
import com.bobbyesp.metadator.feature.batch.undoneMessage
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.WriteAccess
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LyricsBatchViewModel(
    refs: List<String>,
    private val source: Source,
    private val loadTargets: LoadLyricsTargetsUseCase,
    private val findLyrics: FindBatchLyricsUseCase,
    private val runner: BatchRunner,
    private val restore: RestoreBackupUseCase,
    private val writeAccess: WriteAccess,
    private val strings: StringProvider,
    private val reporter: BatchReporter,
    settings: SettingsRepository,
    private val dispatchers: AppDispatchers,
    private val drafts: LyricsDrafts,
    private val savedState: SavedStateHandle,
) :
    BaseViewModel<LyricsBatchIntent, LyricsBatchState, LyricsBatchEffect>(
        LyricsBatchState(total = refs.distinct().size)
    ) {

    private val refs: List<String> = refs.distinct()
    private var searching: Job? = null
    private var searchStartedAt = TimeSource.Monotonic.markNow()

    /** In-flight write-permission request, preventing duplicate prompts on repeated taps. */
    private var saveRequest: Job? = null
    private var undoJob: Job? = null

    /**
     * Tracks whether [runner]'s current progress belongs to this screen so another batch still
     * finishing in the application scope cannot be cancelled or misreported here.
     */
    private var ownsRun = false

    /**
     * Session key persisted in [SavedStateHandle] so disk-backed search drafts survive process
     * death. Rotated if the screen reopens after a completed save so old drafts are never reused.
     */
    @Volatile
    private var session: String =
        savedState.get<String>(KEY_SESSION)
            ?: UUID.randomUUID().toString().also { savedState[KEY_SESSION] = it }

    /** Serializes writes to [drafts] so search answers and user toggles persist in order. */
    private val journal = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    private val writing = AtomicBoolean(false)
    private val gone = AtomicBoolean(false)
    private val discarded = AtomicBoolean(false)

    init {
        viewModelScope.launch {
            for (record in journal) {
                try {
                    record()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    // Best-effort draft journaling; keep the consumer loop alive for later writes.
                }
            }
        }
        setState {
            copy(
                scope =
                    savedState.get<String>(KEY_SCOPE)?.let { name ->
                        LyricsScope.entries.firstOrNull { it.name == name }
                    } ?: scope,
                replaceSynced = savedState.get<Boolean>(KEY_REPLACE_SYNCED) ?: replaceSynced,
            )
        }
        runner.progress
            .onEach { progress ->
                if (ownsRun) {
                    if (progress == null) return@onEach
                    val nextStage = if (progress.isRunning) LyricsStage.Saving else LyricsStage.Done
                    if (currentState.stage != nextStage) savedState[KEY_STAGE] = nextStage.name
                    setState {
                        copy(saving = progress, stage = nextStage, otherBatchRunning = false)
                    }
                } else {
                    setState { copy(otherBatchRunning = progress?.isRunning == true) }
                }
            }
            .launchIn(viewModelScope)
        settings.settings
            .map { it.colorEditorFromArtwork }
            .distinctUntilChanged()
            .onEach { setState { copy(colorFromCover = it) } }
            .launchIn(viewModelScope)
        load()
    }

    override fun handleIntent(intent: LyricsBatchIntent) {
        when (intent) {
            is LyricsBatchIntent.SetScope -> {
                if (currentState.stage != LyricsStage.Setup || intent.scope == currentState.scope) {
                    return
                }
                savedState[KEY_SCOPE] = intent.scope.name
                setState { copy(scope = intent.scope) }
            }

            is LyricsBatchIntent.SetReplaceSynced -> {
                if (
                    currentState.stage != LyricsStage.Setup ||
                        intent.replace == currentState.replaceSynced
                ) {
                    return
                }
                savedState[KEY_REPLACE_SYNCED] = intent.replace
                setState { copy(replaceSynced = intent.replace) }
            }

            LyricsBatchIntent.Start -> start()
            LyricsBatchIntent.Stop -> stop()
            is LyricsBatchIntent.ToggleChosen -> toggleChosen(intent.index)
            is LyricsBatchIntent.SetAllChosen -> setAllChosen(intent.chosen)
            LyricsBatchIntent.Save -> save()
            LyricsBatchIntent.CancelSave -> if (ownsRun) runner.cancel()
            LyricsBatchIntent.UndoAll -> undoAll()
            LyricsBatchIntent.Dismiss -> dismiss()
        }
    }

    private fun toggleChosen(index: Int) {
        val state = currentState
        if (state.stage != LyricsStage.Review || state.preparingSave) return
        if (index !in state.search.writableIndices) return
        val uri = state.search.entries.getOrNull(index)?.target?.item?.ref?.uri ?: return
        val chosen = index !in state.chosen
        setState { copy(chosen = if (chosen) this.chosen + index else this.chosen - index) }
        record { drafts.choose(session, uri, chosen) }
    }

    private fun setAllChosen(chosen: Boolean) {
        val state = currentState
        if (state.stage != LyricsStage.Review || state.preparingSave) return
        val target = if (chosen) state.search.writableIndices else emptySet()
        if (target == state.chosen) return
        setState { copy(chosen = target) }
        record { drafts.choose(session, null, chosen) }
    }

    private fun dismiss() {
        val state = currentState
        if (state.preparingSave || state.undoing || state.stage == LyricsStage.Saving) return
        if (ownsRun) {
            ownsRun = false
            runner.clear()
        }
        sendEffect(LyricsBatchEffect.Close)
    }

    /** Reads the stored lyrics draft for the song at [index] from disk. */
    suspend fun lyricsOf(index: Int): String? {
        val uri =
            currentState.search.entries.getOrNull(index)?.target?.item?.ref?.uri ?: return null
        flushJournal()
        return drafts.lyrics(session, uri)
    }

    private fun record(write: suspend () -> Unit) {
        journal.trySend(write)
    }

    /** Waits until every previously queued [journal] write has finished on disk. */
    private suspend fun flushJournal() {
        val flushed = CompletableDeferred<Unit>()
        if (journal.trySend { flushed.complete(Unit) }.isSuccess) {
            flushed.await()
        }
    }

    private fun setStage(stage: LyricsStage) {
        savedState[KEY_STAGE] = stage.name
        setState { copy(stage = stage) }
    }

    /**
     * Loads track metadata and restores any interrupted session from [drafts], resuming an active
     * search for unanswered songs or reopening review with saved choices.
     */
    private fun load() =
        launch(onError = { setStage(LyricsStage.Setup) }) {
            val targets =
                loadTargets(refs.map(::ContentRef)) { read ->
                    if (read % PROGRESS_STEP == 0 || read == refs.size) {
                        setState { copy(read = read) }
                    }
                }
            val overview = withContext(dispatchers.default) { LyricsOverview.of(targets) }
            setState {
                copy(provider = findLyrics.providerName, targets = targets, overview = overview)
            }
            val saved =
                savedState.get<String>(KEY_STAGE)?.let { name ->
                    LyricsStage.entries.firstOrNull { it.name == name }
                }
            if (saved == LyricsStage.Done) {
                // Rotate the session id so an async discard of the finished run cannot delete
                // drafts from a new search started right after process recreation.
                drafts.discard(session)
                session = UUID.randomUUID().toString().also { savedState[KEY_SESSION] = it }
                setStage(LyricsStage.Setup)
                return@launch
            }
            if (
                targets.isEmpty() ||
                    saved == null ||
                    saved == LyricsStage.Loading ||
                    saved == LyricsStage.Setup
            ) {
                setStage(LyricsStage.Setup)
                return@launch
            }
            val plan = currentState.plan
            val records = drafts.read(session)
            val (progress, chosen) = withContext(dispatchers.default) { plan.replay(records) }
            if (saved == LyricsStage.Searching && !progress.isComplete) {
                setState { copy(search = progress.resumable()) }
                setStage(LyricsStage.Searching)
                search(currentState.search)
            } else {
                // Reopen review if process death interrupted saving, because already-written songs
                // are backed up in history and re-writing identical lyrics is idempotent.
                setState { copy(search = progress.stopped(), chosen = chosen) }
                setStage(LyricsStage.Review)
            }
        }

    private fun start() {
        val state = currentState
        if (state.stage != LyricsStage.Setup || state.plan.toSearch == 0) return
        setState { copy(search = state.plan) }
        setStage(LyricsStage.Searching)
        search(state.plan)
    }

    private fun search(plan: LyricsSearchProgress) {
        searching?.cancel()
        searchStartedAt = TimeSource.Monotonic.markNow()
        val replaceSynced = currentState.replaceSynced
        searching =
            launch(onError = { stopSearching() }) {
                findLyrics(plan, replaceSynced).collect { event ->
                    if (event is LyricsSearchEvent.Finished) {
                        val uri = plan.entries[event.index].target.item.ref.uri
                        val code = LyricsOutcome.code(event.outcome)
                        record { drafts.answer(session, uri, code, event.lyrics) }
                    }
                    setState { copy(search = search.apply(event)) }
                }
                stopSearching()
            }
    }

    private fun stop() {
        if (currentState.stage != LyricsStage.Searching) return
        searching?.cancel()
        stopSearching()
    }

    /** Marks unanswered songs as skipped and advances to review with all found lyrics selected. */
    private fun stopSearching() {
        if (currentState.stage != LyricsStage.Searching) return
        reporter.lyricsSearched(currentState.search, source, searchStartedAt.elapsedNow())
        setState {
            val search = search.stopped()
            copy(search = search, chosen = search.writableIndices)
        }
        setStage(LyricsStage.Review)
    }

    private fun save() {
        val state = currentState
        if (!state.canSave || saveRequest?.isActive == true || runner.isRunning) return
        val entries =
            state.chosen.sorted().mapNotNull { index ->
                state.search.entries.getOrNull(index)?.takeIf { it.found != null }
            }
        if (entries.isEmpty()) return
        val files = entries.map { it.target.item.ref }
        setState { copy(preparingSave = true) }
        var activeRun: BatchReporter.Run? = null
        saveRequest =
            launch(
                onError = {
                    showMessage(UiMessage(strings.get(R.string.batch_access_denied), long = true))
                }
            ) {
                try {
                    val run = reporter.start(ReportedBatch.lyrics(source, songs = files.size))
                    activeRun = run
                    if (
                        !writeAccess.canWrite(files) &&
                            writeAccess.request(files) != AccessResult.Granted
                    ) {
                        showMessage(
                            UiMessage(strings.get(R.string.batch_access_denied), long = true)
                        )
                        return@launch
                    }
                    flushJournal()
                    if (runner.isRunning) return@launch
                    val finished = run.writing()
                    val activeSession = session
                    ownsRun = true
                    writing.set(true)
                    val started =
                        runner.startWritingLyrics(
                            entries,
                            lyricsOf = { drafts.lyrics(activeSession, it.target.item.ref.uri) },
                        ) { progress ->
                            finished(progress)
                            writing.set(false)
                            discardIfDone()
                        }
                    if (!started) {
                        ownsRun = false
                        writing.set(false)
                        discardIfDone()
                        return@launch
                    }
                    activeRun = null
                    val currentProgress = runner.progress.value
                    val nextStage =
                        if (currentProgress != null && !currentProgress.isRunning) LyricsStage.Done
                        else LyricsStage.Saving
                    savedState[KEY_STAGE] = nextStage.name
                    setState { copy(stage = nextStage, saving = currentProgress) }
                } finally {
                    activeRun?.notAllowed()
                    setState { copy(preparingSave = false) }
                }
            }
    }

    private fun undoAll() {
        val state = currentState
        if (state.undoing || undoJob?.isActive == true || state.stage != LyricsStage.Done) return
        val progress = state.saving ?: return
        val backups = progress.backups
        if (backups.isEmpty()) return
        setState { copy(undoing = true) }
        var restored = 0
        undoJob =
            launch(onError = { finishUndo(progress.saved.size, restored) }) {
                for (backup in backups) {
                    if (restore(backup) is RestoreOutcome.Restored) restored++
                }
                finishUndo(progress.saved.size, restored)
            }
    }

    private fun finishUndo(total: Int, restored: Int) {
        setState { copy(undoing = false) }
        reporter.undone(SaveKind.BatchLyrics, songs = total, restored = restored)
        showMessage(undoneMessage(strings, total, restored))
        if (ownsRun) {
            ownsRun = false
            runner.clear()
        }
        sendEffect(LyricsBatchEffect.Close)
    }

    /**
     * Discards disk-backed search drafts when the screen is permanently closed (not on rotation or
     * process death), deferring cleanup if a background write is still reading from them.
     */
    override fun onCleared() {
        if (ownsRun) {
            ownsRun = false
            runner.clear()
        }
        gone.set(true)
        discardIfDone()
        journal.close()
    }

    private fun discardIfDone() {
        if (gone.get() && !writing.get() && discarded.compareAndSet(false, true)) {
            drafts.discard(session)
        }
    }

    private companion object {
        const val KEY_SESSION = "lyrics_session"
        const val KEY_SCOPE = "lyrics_scope"
        const val KEY_REPLACE_SYNCED = "lyrics_replace_synced"
        const val KEY_STAGE = "lyrics_stage"
        const val PROGRESS_STEP = 8
    }
}

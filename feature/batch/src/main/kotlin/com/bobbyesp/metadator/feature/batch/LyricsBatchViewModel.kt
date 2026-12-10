/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.bobbyesp.metadator.analytics.api.SaveKind
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.domain.analytics.BatchReporter
import com.bobbyesp.metadator.core.domain.analytics.ReportedBatch
import com.bobbyesp.metadator.core.domain.batch.BatchProgress
import com.bobbyesp.metadator.core.domain.batch.BatchRunner
import com.bobbyesp.metadator.core.domain.lyrics.ExistingLyrics
import com.bobbyesp.metadator.core.domain.lyrics.FindBatchLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.LoadLyricsTargetsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.LyricsDrafts
import com.bobbyesp.metadator.core.domain.lyrics.LyricsOutcome
import com.bobbyesp.metadator.core.domain.lyrics.LyricsScope
import com.bobbyesp.metadator.core.domain.lyrics.LyricsSearchEvent
import com.bobbyesp.metadator.core.domain.lyrics.LyricsSearchProgress
import com.bobbyesp.metadator.core.domain.lyrics.LyricsTarget
import com.bobbyesp.metadator.core.domain.lyrics.startWritingLyrics
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.WriteAccess
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.TimeSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val read: Int = 0,
    val total: Int = 0,
    val provider: String = "",
    val targets: List<LyricsTarget> = emptyList(),
    val overview: LyricsOverview = LyricsOverview(),
    val colorFromCover: Boolean = true,
    val scope: LyricsScope = LyricsScope.WithoutLyrics,
    /**
     * Whether plain lyrics may replace synced ones, when every song is looked up: off, a synced
     * song keeps its lyrics.
     */
    val replaceSynced: Boolean = false,
    val search: LyricsSearchProgress = LyricsSearchProgress(emptyList()),
    /** Indices into [LyricsSearchProgress.entries] that will be written. */
    val chosen: Set<Int> = emptySet(),
    val saving: BatchProgress? = null,
) {
    /** What the search will ask about, given [scope]. Worked out once per state. */
    val plan: LyricsSearchProgress by lazy { LyricsSearchProgress.plan(targets, scope) }

    val canSave: Boolean
        get() = stage == LyricsStage.Review && chosen.isNotEmpty()

    /** Lyrics found and not written yet: what leaving the screen would throw away. */
    val hasUnsavedFindings: Boolean
        get() =
            (stage == LyricsStage.Searching || stage == LyricsStage.Review) && search.foundCount > 0
}

/** What the selection holds, for the header: its covers and the lyrics the songs have now. */
data class LyricsOverview(
    val albums: Int = 0,
    val artists: Int = 0,
    val covers: List<String> = emptyList(),
    /** The cover whose color the screen takes: only a selection of one album has one. */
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
    private val settings: SettingsRepository,
    private val dispatchers: AppDispatchers,
    private val drafts: LyricsDrafts,
    private val savedState: SavedStateHandle,
) :
    BaseViewModel<LyricsBatchIntent, LyricsBatchState, LyricsBatchEffect>(
        LyricsBatchState(total = refs.size)
    ) {

    private var searching: Job? = null
    private var searchStartedAt = TimeSource.Monotonic.markNow()

    /** Waiting for the write permission: a second tap must not ask again. */
    private var saveRequest: Job? = null

    /**
     * Where this screen's search keeps what it found, named in the saved state so that the screen
     * finds it again after the process was stopped.
     */
    private val session: String =
        savedState.get<String>(KEY_SESSION)
            ?: UUID.randomUUID().toString().also { savedState[KEY_SESSION] = it }

    /** Records go to [drafts] one after the other, in the order they happened. */
    private val journal = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    private val writing = AtomicBoolean(false)
    private val gone = AtomicBoolean(false)
    private val discarded = AtomicBoolean(false)

    init {
        viewModelScope.launch { for (record in journal) runCatching { record() } }
        setState {
            copy(
                scope =
                    savedState.get<String>(KEY_SCOPE)?.let { name ->
                        LyricsScope.entries.firstOrNull { it.name == name }
                    } ?: scope,
                replaceSynced = savedState.get<Boolean>(KEY_REPLACE_SYNCED) ?: replaceSynced,
            )
        }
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
                savedState[KEY_SCOPE] = intent.scope.name
                setState { copy(scope = intent.scope) }
            }

            is LyricsBatchIntent.SetReplaceSynced -> {
                savedState[KEY_REPLACE_SYNCED] = intent.replace
                setState { copy(replaceSynced = intent.replace) }
            }

            LyricsBatchIntent.Start -> start()
            LyricsBatchIntent.Stop -> stop()
            is LyricsBatchIntent.ToggleChosen -> {
                val state = currentState
                val chosen = intent.index !in state.chosen
                setState {
                    copy(
                        chosen =
                            if (chosen) this.chosen + intent.index else this.chosen - intent.index
                    )
                }
                val uri = state.search.entries.getOrNull(intent.index)?.target?.item?.ref?.uri
                if (uri != null) record { drafts.choose(session, uri, chosen) }
            }

            is LyricsBatchIntent.SetAllChosen -> {
                setState {
                    copy(chosen = if (intent.chosen) search.writableIndices else emptySet())
                }
                record { drafts.choose(session, null, intent.chosen) }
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

    /** The lyrics found for the song at [index], read from where the search kept them. */
    suspend fun lyricsOf(index: Int): String? {
        val uri = currentState.search.entries.getOrNull(index)?.target?.item?.ref?.uri
        return uri?.let { drafts.lyrics(session, it) }
    }

    private fun record(write: suspend () -> Unit) {
        journal.trySend(write)
    }

    private fun setStage(stage: LyricsStage) {
        savedState[KEY_STAGE] = stage.name
        setState { copy(stage = stage) }
    }

    /**
     * Reads the songs, then, if the process was stopped while this screen was open, picks up where
     * it was: the search's answers and the user's choices come back from [drafts], and a search
     * that was running goes on with the songs it had not answered yet.
     */
    private fun load() =
        launch(onError = { setStage(LyricsStage.Setup) }) {
            val targets =
                loadTargets(refs.map(::ContentRef)) { read -> setState { copy(read = read) } }
            val overview = withContext(dispatchers.default) { LyricsOverview.of(targets) }
            setState {
                copy(provider = findLyrics.providerName, targets = targets, overview = overview)
            }
            val saved =
                savedState.get<String>(KEY_STAGE)?.let { name ->
                    LyricsStage.entries.firstOrNull { it.name == name }
                }
            if (saved == null || saved == LyricsStage.Loading || saved == LyricsStage.Setup) {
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
                // A write the process did not finish is reviewed again: what was written is in
                // the history, and writing a song's lyrics a second time changes nothing.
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
        searching?.cancel()
        stopSearching()
    }

    /** Whatever was not answered is given up on; what was found waits in the review. */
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
            setStage(LyricsStage.Saving)
            val finished = run.writing()
            writing.set(true)
            runner.startWritingLyrics(
                entries,
                lyricsOf = { drafts.lyrics(session, it.target.item.ref.uri) },
            ) { progress ->
                finished(progress)
                writing.set(false)
                discardIfDone()
            }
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

    /**
     * The screen is gone for good: not turned or stopped with the process, which do not clear it.
     * What the search found is discarded then, or once the lyrics being written are, since they are
     * read from it file by file.
     */
    override fun onCleared() {
        gone.set(true)
        discardIfDone()
        journal.close()
        super.onCleared()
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
    }
}

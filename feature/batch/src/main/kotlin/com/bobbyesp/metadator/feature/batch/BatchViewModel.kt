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
import com.bobbyesp.metadator.core.domain.batch.BatchRunner
import com.bobbyesp.metadator.core.domain.batch.summarize
import com.bobbyesp.metadator.core.domain.editor.withMultiValueMode
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.WriteCacheRecommendation
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.feature.batch.edit.CoverReader
import com.bobbyesp.metadator.feature.batch.lyrics.songs
import com.bobbyesp.metadator.feature.batch.review.buildReviewRows
import com.bobbyesp.metadator.feature.batch.review.commonValue
import com.bobbyesp.metadator.feature.batch.review.orderedTargets
import com.bobbyesp.metadator.feature.batch.review.overviewOf
import com.bobbyesp.metadator.feature.batch.state.BatchEffect
import com.bobbyesp.metadator.feature.batch.state.BatchFileReader
import com.bobbyesp.metadator.feature.batch.state.BatchIntent
import com.bobbyesp.metadator.feature.batch.state.BatchPendingState
import com.bobbyesp.metadator.feature.batch.state.BatchStage
import com.bobbyesp.metadator.feature.batch.state.BatchState
import com.bobbyesp.metadator.feature.batch.state.reset
import com.bobbyesp.metadator.feature.batch.state.withAllIncluded
import com.bobbyesp.metadator.feature.batch.state.withExcluded
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.AudioFileInfo
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.library.api.WriteAccess
import com.bobbyesp.metadator.tags.api.TagReader
import com.bobbyesp.metadator.tags.api.model.ArtworkChange
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.PictureType
import com.bobbyesp.metadator.tags.api.model.TagMap
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BatchViewModel(
    refs: List<String>,
    private val source: Source,
    reader: TagReader,
    private val library: AudioLibrary,
    fileInfo: AudioFileInfo,
    private val runner: BatchRunner,
    private val restore: RestoreBackupUseCase,
    private val writeAccess: WriteAccess,
    private val settings: SettingsRepository,
    private val images: CoverReader,
    private val strings: StringProvider,
    private val reporter: BatchReporter,
    private val dispatchers: AppDispatchers,
    savedState: SavedStateHandle,
) : BaseViewModel<BatchIntent, BatchState, BatchEffect>(BatchState(total = refs.distinct().size)) {

    private val refs: List<String> = refs.distinct()
    private val fileReader = BatchFileReader(reader, library, fileInfo)
    private val pending = BatchPendingState(this.refs, savedState, images)

    private var summaryJob: Job? = null
    private var applyJob: Job? = null

    init {
        runner.clear()
        runner.progress.onEach { setState { copy(progress = it) } }.launchIn(viewModelScope)
        settings.settings
            .onEach {
                setState {
                    copy(
                        separator = it.multiValueSeparator,
                        colorFromCover = it.colorEditorFromArtwork,
                        writeMode = it.writeMode,
                        writeCacheLimitMb = it.writeCacheLimitMb,
                        showWriteModeGuide = !it.hasSeenBatchWriteModeGuide,
                    )
                }
            }
            .launchIn(viewModelScope)
        restorePending()
        load()
    }

    override fun handleIntent(intent: BatchIntent) {
        when (intent) {
            is BatchIntent.SetField -> editFields { it + (intent.key to intent.values) }
            is BatchIntent.ResetField -> editFields { it - intent.key }
            is BatchIntent.AddCustomKey -> addCustomKey(intent.key)
            is BatchIntent.SetCoverFromUri ->
                launch {
                    val image = images.read(intent.uri)
                    if (image == null)
                        showMessage(UiMessage(strings.get(CoreUiR.string.cover_unreadable)))
                    else {
                        val picture =
                            EmbeddedPicture(
                                image.first,
                                image.second,
                                type = PictureType.FrontCover,
                            )
                        setState { copy(cover = ArtworkChange.Replace(picture)) }
                        pending.keepCover(image.first, image.second)
                        refreshSummary(debounce = false)
                    }
                }

            BatchIntent.RemoveCovers -> {
                setState { copy(cover = ArtworkChange.Remove) }
                pending.forgetCover(removed = true)
                refreshSummary(debounce = false)
            }

            BatchIntent.KeepCovers -> {
                setState { copy(cover = ArtworkChange.Unchanged) }
                pending.forgetCover(removed = false)
                refreshSummary(debounce = false)
            }

            is BatchIntent.SetTools -> {
                val reorder = intent.tools.numbering?.order != currentState.tools.numbering?.order
                setState { copy(tools = intent.tools) }
                pending.saveTools(intent.tools)
                if (reorder) retarget() else refreshSummary(debounce = true)
            }

            is BatchIntent.SetExcluded -> {
                setState { withExcluded(intent.key, intent.excluded) }
                pending.saveExcluded(currentState.excluded)
                retarget()
            }

            is BatchIntent.IncludeAll -> {
                setState { withAllIncluded(intent.included) }
                pending.saveExcluded(currentState.excluded)
                retarget()
            }

            BatchIntent.ResetAll -> {
                setState { reset() }
                pending.forgetCover(removed = false)
                pending.saveFields(currentState)
                retarget()
            }

            is BatchIntent.ShowStage -> {
                pending.saveStage(intent.stage)
                setState { copy(stage = intent.stage) }
            }

            is BatchIntent.SetReviewFilter -> {
                setState { copy(reviewFilter = intent.filter) }
                refreshReviewRows()
            }

            BatchIntent.Apply -> apply()
            BatchIntent.Cancel -> runner.cancel()
            BatchIntent.UndoAll -> undoAll()
            BatchIntent.Dismiss -> {
                runner.clear()
                pending.clear()
                sendEffect(BatchEffect.Close)
            }

            is BatchIntent.ConfirmWriteModeGuide -> {
                setState { copy(showWriteModeGuide = false) }
                launch {
                    settings.update {
                        it.copy(
                            writeMode = intent.mode,
                            writeCacheLimitMb = intent.cacheLimitMb,
                            hasSeenBatchWriteModeGuide = true,
                        )
                    }
                }
            }

            BatchIntent.DismissWriteModeGuide -> {
                setState { copy(showWriteModeGuide = false) }
                launch { settings.update { it.copy(hasSeenBatchWriteModeGuide = true) } }
            }
        }
    }

    private fun editFields(change: (Map<String, List<String>>) -> Map<String, List<String>>) {
        setState { copy(edits = change(edits)) }
        pending.saveFields(currentState)
        refreshSummary(debounce = true)
    }

    private fun addCustomKey(raw: String) {
        val key = TagMap.normalizeKey(raw).replace(' ', '_')
        if (key.isEmpty() || key in currentState.fieldKeys) return
        setState {
            copy(
                customKeys = customKeys + key,
                common = common + (key to commonValue(files, key)),
            )
        }
        pending.saveFields(currentState)
    }

    private fun load() =
        launch(onError = { setState { copy(loading = false) } }) {
            val loaded = fileReader.readAll(refs) { done -> setState { copy(read = done) } }
            val (overview, common, recommendation) =
                withContext(dispatchers.default) {
                    val tracks = runCatching {
                        library.observeTracks().first()
                    }
                        .getOrDefault(emptyList())
                    Triple(
                        overviewOf(loaded.files),
                        (currentState.fieldKeys).associateWith { commonValue(loaded.files, it) },
                        WriteCacheRecommendation.forLibrary(tracks),
                    )
                }
            setState {
                copy(
                    loading = false,
                    read = refs.size,
                    files = loaded.files,
                    unreadable = loaded.unreadable,
                    overview = overview,
                    common = common,
                    cacheRecommendation = recommendation,
                )
            }
            retarget()
        }

    /** Rebuilds the ordered target list, summary, and pre-filtered review rows off Main. */
    private fun retarget() {
        summaryJob?.cancel()
        summaryJob = viewModelScope.launch {
            val state = currentState
            val targets =
                withContext(dispatchers.default) {
                    orderedTargets(state.files, state.excluded, state.tools.numbering?.order)
                }
            val initialRows =
                withContext(dispatchers.default) {
                    buildReviewRows(
                        targets = targets,
                        files = state.files,
                        excluded = state.excluded,
                        summary = null,
                        filter = state.reviewFilter,
                    )
                }
            setState { copy(targets = targets, reviewRows = initialRows) }
            summarize()
        }
    }

    private fun refreshReviewRows() {
        val state = currentState
        viewModelScope.launch {
            val rows =
                withContext(dispatchers.default) {
                    buildReviewRows(
                        targets = state.targets,
                        files = state.files,
                        excluded = state.excluded,
                        summary = state.summary?.takeIf { it.changed.size == state.targets.size },
                        filter = state.reviewFilter,
                    )
                }
            setState { copy(reviewRows = rows) }
        }
    }

    private fun refreshSummary(debounce: Boolean) {
        summaryJob?.cancel()
        summaryJob = viewModelScope.launch {
            if (debounce) delay(SUMMARY_DEBOUNCE_MS.milliseconds)
            summarize()
        }
    }

    private suspend fun summarize() {
        val state = currentState
        val (summary, rows) =
            withContext(dispatchers.default) {
                val computed = state.edit.summarize(state.targets.map { it.item to it.tags })
                val rows =
                    buildReviewRows(
                        targets = state.targets,
                        files = state.files,
                        excluded = state.excluded,
                        summary = computed,
                        filter = state.reviewFilter,
                    )
                computed to rows
            }
        setState { copy(summary = summary, reviewRows = rows) }
    }

    private fun apply() {
        val state = currentState
        if (!state.canApply || applyJob?.isActive == true) return
        applyJob = launch {
            val refs = state.targets.map { it.item.ref }
            val run = reporter.start(ReportedBatch.tags(state.edit, source, songs = refs.size))
            if (!writeAccess.canWrite(refs) && writeAccess.request(refs) != AccessResult.Granted) {
                run.notAllowed()
                showMessage(UiMessage(strings.get(R.string.batch_access_denied), long = true))
                return@launch
            }
            val current = settings.settings.first()
            setState { copy(stage = BatchStage.Review) }
            runner.start(state.targets.map { it.item }, state.edit, run.writing()) { changes ->
                changes.withMultiValueMode(current.multiValueMode, current.multiValueSeparator)
            }
            pending.clear()
        }
    }

    private fun undoAll() {
        val backups = currentState.progress?.backups.orEmpty()
        launch {
            val restored = backups.count { restore(it) is RestoreOutcome.Restored }
            reporter.undone(SaveKind.BatchTags, songs = backups.size, restored = restored)
            showMessage(UiMessage(strings.plural(R.plurals.batch_undone, restored, restored)))
            runner.clear()
            sendEffect(BatchEffect.Close)
        }
    }

    private fun restorePending() {
        val restored = pending.restore()
        setState {
            copy(
                edits = restored.edits,
                customKeys = restored.customKeys,
                tools = restored.tools ?: tools,
                excluded = restored.excluded,
                stage = restored.stage ?: stage,
                cover = if (restored.coverRemoved) ArtworkChange.Remove else cover,
            )
        }
        restored.coverMime?.let { mime ->
            launch {
                val picture = pending.restoreCover(mime) ?: return@launch
                setState { copy(cover = ArtworkChange.Replace(picture)) }
                refreshSummary(debounce = false)
            }
        }
    }

    override fun onCleared() {
        pending.release()
    }

    private companion object {
        const val SUMMARY_DEBOUNCE_MS = 250L
    }
}

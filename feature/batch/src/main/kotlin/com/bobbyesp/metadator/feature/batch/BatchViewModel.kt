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
import com.bobbyesp.metadator.core.domain.editor.withMultiValueMode
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.WriteCacheRecommendation
import com.bobbyesp.metadator.core.model.WriteMode
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.feature.batch.edit.CoverReader
import com.bobbyesp.metadator.feature.batch.review.commonValue
import com.bobbyesp.metadator.feature.batch.review.overviewOf
import com.bobbyesp.metadator.feature.batch.state.BatchEffect
import com.bobbyesp.metadator.feature.batch.state.BatchFileReader
import com.bobbyesp.metadator.feature.batch.state.BatchIntent
import com.bobbyesp.metadator.feature.batch.state.BatchPendingState
import com.bobbyesp.metadator.feature.batch.state.BatchPreviewSession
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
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
    private val preview =
        BatchPreviewSession(
            scope = viewModelScope,
            dispatchers = dispatchers,
            readState = { currentState },
            updateState = ::setState,
        )

    private var coverJob: Job? = null
    private var applyJob: Job? = null
    private var undoJob: Job? = null

    /**
     * Tracks whether [runner]'s current progress belongs to this screen so a foreign batch still
     * finishing in the application scope cannot hijack this editor's progress or undo UI.
     */
    private var ownsRun = false

    private data class BatchSettings(
        val separator: String,
        val colorFromCover: Boolean,
        val writeMode: WriteMode,
        val writeCacheLimitMb: Int,
        val showWriteModeGuide: Boolean,
    )

    init {
        runner.progress
            .onEach { progress ->
                if (ownsRun) {
                    setState { copy(progress = progress, otherBatchRunning = false) }
                } else {
                    setState { copy(otherBatchRunning = progress?.isRunning == true) }
                }
            }
            .launchIn(viewModelScope)
        settings.settings
            .map { prefs ->
                BatchSettings(
                    separator = prefs.multiValueSeparator,
                    colorFromCover = prefs.colorEditorFromArtwork,
                    writeMode = prefs.writeMode,
                    writeCacheLimitMb = prefs.writeCacheLimitMb,
                    showWriteModeGuide = !prefs.hasSeenBatchWriteModeGuide,
                )
            }
            .distinctUntilChanged()
            .onEach { prefs ->
                setState {
                    copy(
                        separator = prefs.separator,
                        colorFromCover = prefs.colorFromCover,
                        writeMode = prefs.writeMode,
                        writeCacheLimitMb = prefs.writeCacheLimitMb,
                        showWriteModeGuide = prefs.showWriteModeGuide,
                    )
                }
            }
            .launchIn(viewModelScope)
        restorePending()
        load()
    }

    override fun handleIntent(intent: BatchIntent) {
        when (intent) {
            is BatchIntent.SetField -> {
                if (currentState.isLocked || currentState.edits[intent.key] == intent.values) return
                editFields { it + (intent.key to intent.values) }
            }

            is BatchIntent.ResetField -> {
                if (currentState.isLocked || intent.key !in currentState.edits) return
                editFields { it - intent.key }
            }

            is BatchIntent.AddCustomKey -> {
                if (currentState.isLocked) return
                addCustomKey(intent.key)
            }

            is BatchIntent.SetCoverFromUri -> {
                if (currentState.isLocked) return
                setCoverFromUri(intent.uri)
            }

            BatchIntent.RemoveCovers -> {
                if (currentState.isLocked) return
                val hadCoverJob = coverJob?.isActive == true
                coverJob?.cancel()
                coverJob = null
                if (!hadCoverJob && currentState.cover == ArtworkChange.Remove) return
                setState { copy(cover = ArtworkChange.Remove, loadingCover = false) }
                pending.forgetCover(removed = true)
                preview.refreshSummary(debounce = false)
            }

            BatchIntent.KeepCovers -> {
                if (currentState.isLocked) return
                val hadCoverJob = coverJob?.isActive == true
                coverJob?.cancel()
                coverJob = null
                if (!hadCoverJob && currentState.cover == ArtworkChange.Unchanged) return
                setState { copy(cover = ArtworkChange.Unchanged, loadingCover = false) }
                pending.forgetCover(removed = false)
                preview.refreshSummary(debounce = false)
            }

            is BatchIntent.SetTools -> {
                if (currentState.isLocked || intent.tools == currentState.tools) return
                val reorder = intent.tools.numbering?.order != currentState.tools.numbering?.order
                setState { copy(tools = intent.tools) }
                pending.saveTools(intent.tools)
                if (reorder) preview.retarget() else preview.refreshSummary(debounce = true)
            }

            is BatchIntent.SetExcluded -> {
                if (currentState.isLocked) return
                if ((intent.key in currentState.excluded) == intent.excluded) return
                setState { withExcluded(intent.key, intent.excluded) }
                pending.saveExcluded(currentState.excluded)
                preview.retarget()
            }

            is BatchIntent.IncludeAll -> {
                val state = currentState
                if (state.isLocked) return
                val alreadyMatches =
                    if (intent.included) state.excluded.isEmpty()
                    else state.files.all { it.key in state.excluded }
                if (alreadyMatches) return
                setState { withAllIncluded(intent.included) }
                pending.saveExcluded(currentState.excluded)
                preview.retarget()
            }

            BatchIntent.ResetAll -> {
                if (currentState.isLocked) return
                val hadCoverJob = coverJob?.isActive == true
                coverJob?.cancel()
                coverJob = null
                if (!hadCoverJob && !currentState.hasChanges && currentState.excluded.isEmpty()) {
                    return
                }
                setState { reset().copy(loadingCover = false) }
                pending.forgetCover(removed = false)
                pending.saveFields(currentState)
                pending.saveExcluded(currentState.excluded)
                preview.retarget()
            }

            is BatchIntent.ShowStage -> {
                if (currentState.isLocked || intent.stage == currentState.stage) return
                pending.saveStage(intent.stage)
                setState { copy(stage = intent.stage) }
            }

            is BatchIntent.SetReviewFilter -> {
                if (intent.filter == currentState.reviewFilter) return
                setState { copy(reviewFilter = intent.filter) }
                preview.refreshReviewRows()
            }

            BatchIntent.Apply -> apply()
            BatchIntent.Cancel -> if (ownsRun) runner.cancel()
            BatchIntent.UndoAll -> undoAll()
            BatchIntent.Dismiss -> dismiss()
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

    private fun dismiss() {
        val state = currentState
        if (state.applying || state.undoing || state.progress?.isRunning == true) return
        coverJob?.cancel()
        coverJob = null
        preview.cancel()
        if (ownsRun) {
            ownsRun = false
            runner.clear()
        }
        pending.clear()
        sendEffect(BatchEffect.Close)
    }

    private fun setCoverFromUri(uri: String) {
        coverJob?.cancel()
        setState { copy(loadingCover = true) }
        var launched: Job? = null
        launched =
            launch(
                onError = {
                    showMessage(UiMessage(strings.get(CoreUiR.string.cover_unreadable)))
                }
            ) {
                try {
                    val image = images.read(uri)
                    if (image == null) {
                        showMessage(UiMessage(strings.get(CoreUiR.string.cover_unreadable)))
                    } else {
                        val picture =
                            EmbeddedPicture(
                                image.first,
                                image.second,
                                type = PictureType.FrontCover,
                            )
                        pending.keepCover(image.first, image.second)
                        setState { copy(cover = ArtworkChange.Replace(picture)) }
                        preview.refreshSummary(debounce = false)
                    }
                } finally {
                    if (coverJob === launched) setState { copy(loadingCover = false) }
                }
            }
        coverJob = launched
    }

    private fun editFields(change: (Map<String, List<String>>) -> Map<String, List<String>>) {
        setState { copy(edits = change(edits)) }
        pending.saveFields(currentState)
        preview.refreshSummary(debounce = true)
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
        launch(
            onError = {
                setState { copy(loading = false) }
                showMessage(UiMessage(strings.get(R.string.batch_none_readable)))
            }
        ) {
            val loaded = fileReader.readAll(refs) { done -> setState { copy(read = done) } }
            val needsGuide = !settings.settings.first().hasSeenBatchWriteModeGuide
            val (overview, common, recommendation) =
                withContext(dispatchers.default) {
                    val tracks =
                        if (needsGuide) {
                            runCatching { library.observeTracks().first() }
                                .getOrDefault(emptyList())
                        } else {
                            emptyList()
                        }
                    Triple(
                        overviewOf(loaded.files),
                        currentState.fieldKeys.associateWith { commonValue(loaded.files, it) },
                        WriteCacheRecommendation.forLibrary(tracks),
                    )
                }
            // Drop any restored exclusions whose files disappeared or became unreadable.
            val loadedKeys = loaded.files.mapTo(HashSet(loaded.files.size * 2)) { it.key }
            val validExcluded = currentState.excluded.filterTo(LinkedHashSet()) { it in loadedKeys }
            if (validExcluded.size != currentState.excluded.size) {
                pending.saveExcluded(validExcluded)
            }
            setState {
                copy(
                    loading = false,
                    read = refs.size,
                    files = loaded.files,
                    unreadable = loaded.unreadable,
                    excluded = validExcluded,
                    overview = overview,
                    common = common,
                    cacheRecommendation = recommendation,
                )
            }
            if (loaded.files.isNotEmpty()) preview.retarget()
        }

    private fun apply() {
        if (!currentState.canApply || applyJob?.isActive == true || runner.isRunning) return
        setState { copy(applying = true) }
        var activeRun: BatchReporter.Run? = null
        applyJob =
            launch(
                onError = {
                    showMessage(UiMessage(strings.get(R.string.batch_access_denied), long = true))
                }
            ) {
                try {
                    preview.awaitTargets()
                    val state = currentState
                    if (
                        !state.hasChanges ||
                            state.targets.isEmpty() ||
                            state.loadingCover ||
                            runner.isRunning
                    ) {
                        return@launch
                    }
                    val refs = state.targets.map { it.item.ref }
                    val run =
                        reporter.start(ReportedBatch.tags(state.edit, source, songs = refs.size))
                    activeRun = run
                    if (
                        !writeAccess.canWrite(refs) &&
                            writeAccess.request(refs) != AccessResult.Granted
                    ) {
                        showMessage(
                            UiMessage(strings.get(R.string.batch_access_denied), long = true)
                        )
                        return@launch
                    }
                    if (runner.isRunning) return@launch
                    val current = settings.settings.first()
                    ownsRun = true
                    val started =
                        runner.start(state.targets.map { it.item }, state.edit, run.writing()) {
                            changes ->
                            changes.withMultiValueMode(
                                current.multiValueMode,
                                current.multiValueSeparator,
                            )
                        }
                    if (!started) {
                        ownsRun = false
                        return@launch
                    }
                    activeRun = null
                    preview.cancel()
                    setState { copy(stage = BatchStage.Review, progress = runner.progress.value) }
                    pending.clear()
                } finally {
                    activeRun?.notAllowed()
                    setState { copy(applying = false) }
                }
            }
    }

    private fun undoAll() {
        val progress = currentState.progress
        if (currentState.undoing || undoJob?.isActive == true || progress?.isRunning != false) {
            return
        }
        val backups = progress.backups
        if (backups.isEmpty()) return
        setState { copy(undoing = true) }
        var restored = 0
        undoJob =
            launch(onError = { finishUndo(backups.size, restored) }) {
                for (backup in backups) {
                    if (restore(backup) is RestoreOutcome.Restored) restored++
                }
                finishUndo(backups.size, restored)
            }
    }

    private fun finishUndo(total: Int, restored: Int) {
        setState { copy(undoing = false) }
        reporter.undone(SaveKind.BatchTags, songs = total, restored = restored)
        showMessage(UiMessage(strings.plural(R.plurals.batch_undone, restored, restored)))
        if (ownsRun) {
            ownsRun = false
            runner.clear()
        }
        sendEffect(BatchEffect.Close)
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
            setState { copy(loadingCover = true) }
            var launched: Job? = null
            launched =
                launch(onError = {}) {
                    try {
                        val picture = pending.restoreCover(mime) ?: return@launch
                        setState { copy(cover = ArtworkChange.Replace(picture)) }
                        preview.refreshSummary(debounce = false)
                    } finally {
                        if (coverJob === launched) setState { copy(loadingCover = false) }
                    }
                }
            coverJob = launched
        }
    }

    override fun onCleared() {
        if (ownsRun) {
            ownsRun = false
            runner.clear()
        }
        pending.release()
    }
}

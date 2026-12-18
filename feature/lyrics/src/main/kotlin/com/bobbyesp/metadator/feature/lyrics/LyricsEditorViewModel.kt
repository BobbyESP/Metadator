/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.domain.analytics.LyricsEditorReporter
import com.bobbyesp.metadator.core.domain.lyrics.FindLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.LyricsTextFiles
import com.bobbyesp.metadator.core.domain.lyrics.PublishLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.editor.LyricsSaveResult
import com.bobbyesp.metadator.core.domain.lyrics.editor.LyricsSync
import com.bobbyesp.metadator.core.domain.lyrics.editor.OpenLyricsEditorUseCase
import com.bobbyesp.metadator.core.domain.lyrics.editor.OpenLyricsResult
import com.bobbyesp.metadator.core.domain.lyrics.editor.RenderLyricsOutputUseCase
import com.bobbyesp.metadator.core.domain.lyrics.editor.SaveEditedLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.editor.SyncCursor
import com.bobbyesp.metadator.core.domain.lyrics.editor.SyncStep
import com.bobbyesp.metadator.core.domain.lyrics.textForEditor
import com.bobbyesp.metadator.core.domain.lyrics.toQuery
import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.ui.artwork.ArtworkAccentSource
import com.bobbyesp.metadator.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.metadator.feature.lyrics.session.EditorDraftStore
import com.bobbyesp.metadator.feature.lyrics.session.LyricsEditorMessages
import com.bobbyesp.metadator.feature.lyrics.session.PreviewSession
import com.bobbyesp.metadator.feature.lyrics.session.PublishSession
import com.bobbyesp.metadator.feature.lyrics.state.EditInputMode
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorEffect
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Document
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Edit
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Output
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Publish
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Sync
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Transfer
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorState
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorStatus
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorTab
import com.bobbyesp.metadator.feature.lyrics.state.applyTo
import com.bobbyesp.metadator.feature.lyrics.state.cursorAfter
import com.bobbyesp.metadator.feature.lyrics.state.toStatus
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import com.bobbyesp.metadator.lyrics.api.edit.LyricsDocumentEditor
import com.bobbyesp.metadator.lyrics.api.edit.LyricsEditHistory
import com.bobbyesp.metadator.player.api.AudioPreviewPlayerFactory
import com.bobbyesp.metadator.tags.api.backup.BackupId
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

/**
 * Routes the lyrics editor's intents. Every edit of the lyrics goes through [commit], which keeps
 * the draft for process death and writes the output out again.
 */
class LyricsEditorViewModel(
    private val ref: ContentRef,
    source: Source,
    private val returnToEditor: Boolean,
    private val openEditor: OpenLyricsEditorUseCase,
    private val saveLyrics: SaveEditedLyricsUseCase,
    private val renderOutput: RenderLyricsOutputUseCase,
    private val findLyrics: FindLyricsUseCase,
    publishLyrics: PublishLyricsUseCase,
    private val textFiles: LyricsTextFiles,
    private val settingsRepository: SettingsRepository,
    previewPlayers: AudioPreviewPlayerFactory,
    private val accents: ArtworkAccentSource,
    strings: StringProvider,
    reporter: LyricsEditorReporter,
    savedState: SavedStateHandle,
) :
    BaseViewModel<LyricsEditorIntent, LyricsEditorState, LyricsEditorEffect>(
        LyricsEditorState(ref = ref, returnToEditor = returnToEditor)
    ) {

    private val preview = PreviewSession(previewPlayers.create(), viewModelScope)
    private val drafts = EditorDraftStore(savedState)
    private val feedback = LyricsEditorMessages(strings)
    private val report = reporter.session(source)
    private val publishing =
        PublishSession(
            publishLyrics,
            report,
            feedback,
            viewModelScope,
            current = { currentState.publish },
            update = { change -> setState { copy(publish = change(publish)) } },
            show = ::showMessage,
        )
    private var tapInFlight: Boolean = false
    private var loadJob: Job? = null
    private var rendering: Job? = null
    private var findJob: Job? = null
    private var draftSaveJob: Job? = null
    private var syncRenderJob: Job? = null

    /** The preview position, kept out of [state] so playing does not recompose the whole screen. */
    val positionMs: StateFlow<Long> = preview.positionMs

    private val document: LyricsDocument
        get() = currentState.document.current

    private val inBulk: Boolean
        get() = currentState.edit.inputMode == EditInputMode.Bulk

    init {
        preview.transport.onEach { setState { copy(playback = it) } }.launchIn(viewModelScope)
        launch {
            settingsRepository.settings
                .map { it.colorEditorFromArtwork }
                .distinctUntilChanged()
                .collect { setState { copy(colorFromArtwork = it) } }
        }
        load(restoreDraft = true)
    }

    override fun onCleared() {
        flushPendingDraft()
        preview.release()
    }

    override fun handleIntent(intent: LyricsEditorIntent) {
        when (intent) {
            LyricsEditorIntent.Reload -> load(restoreDraft = false)
            is LyricsEditorIntent.SelectTab -> selectTab(intent.tab)
            LyricsEditorIntent.Undo -> travel(LyricsEditHistory::undo)
            LyricsEditorIntent.Redo -> travel(LyricsEditHistory::redo)
            LyricsEditorIntent.SaveOrApply -> saveOrApply()
            is Document -> onDocument(intent)
            is Edit -> onEdit(intent)
            is Sync -> onSync(intent)
            is LyricsEditorIntent.Preview -> preview.handle(intent)
            is Output -> onOutput(intent)
            Transfer.FindOnline -> findOnline()
            is Transfer.ImportText -> importText(intent.rawText)
            is Transfer.ImportFromUri -> importFromUri(intent.uri)
            is Transfer.ExportToUri -> exportToUri(intent.uri)
            is Publish -> publishing.handle(intent, document)
        }
    }

    private fun load(restoreDraft: Boolean) {
        loadJob?.cancel()
        rendering?.cancel()
        findJob?.cancel()
        draftSaveJob?.cancel()
        syncRenderJob?.cancel()
        draftSaveJob = null
        loadJob =
            launch(onError = { setState { withLoadFailure(it) } }) {
                tapInFlight = false
                preview.setLoop(null)
                setState {
                    copy(
                        status = LyricsEditorStatus.Loading,
                        findingOnline = false,
                        sync = sync.copy(loopActiveLine = false),
                    )
                }
                val initialSettings = settingsRepository.settings.first()
                val result = openEditor(ref, fromEditor = returnToEditor)
                if (result !is OpenLyricsResult.Opened) {
                    return@launch setState {
                        withSettings(initialSettings).copy(status = result.toStatus())
                    }
                }
                if (!restoreDraft) drafts.clear()
                val restored = if (restoreDraft) drafts.restoreDocument(result.metadata) else null
                val bulk = if (restoreDraft) drafts.restoreBulkText() else null
                val accent = result.track.snapshot.frontCover?.data?.let { accents.fromBytes(it) }
                preview.load(ref)
                setState {
                    withSettings(initialSettings)
                        .withOpened(result, restored ?: result.baseline, bulk, accent)
                }
                refreshOutput()
            }
    }

    private fun commit(
        history: LyricsEditHistory,
        refresh: Boolean = true,
        deferWork: Boolean = false,
    ) {
        if (history === currentState.document.history) return
        setState { withHistory(history) }
        draftSaveJob?.cancel()
        if (deferWork) {
            // Keep rapid sync taps free of main-thread JSON serialization and output re-renders.
            draftSaveJob = launch {
                delay(SYNC_DRAFT_DEBOUNCE_MS)
                drafts.saveDocument(document)
                draftSaveJob = null
            }
            if (refresh) {
                syncRenderJob?.cancel()
                syncRenderJob = launch {
                    delay(SYNC_RENDER_DEBOUNCE_MS)
                    refreshOutput()
                }
            }
        } else {
            draftSaveJob = null
            syncRenderJob?.cancel()
            drafts.saveDocument(history.current)
            if (refresh) refreshOutput()
        }
    }

    private fun flushPendingDraft() {
        val pending = draftSaveJob ?: return
        if (pending.isActive) {
            pending.cancel()
            drafts.saveDocument(document)
        }
        draftSaveJob = null
    }

    private fun edit(
        refresh: Boolean = true,
        replaceHistory: Boolean = false,
        deferWork: Boolean = false,
        transform: (LyricsDocument) -> LyricsDocument,
    ) {
        val history = currentState.document.history
        val next =
            if (replaceHistory) history.replaceCurrent(transform) else history.apply(transform)
        commit(next, refresh = refresh, deferWork = deferWork)
    }

    private fun travel(step: (LyricsEditHistory) -> LyricsEditHistory) {
        flushPendingDraft()
        val bulk = inBulk
        if (bulk) commitBulkText()
        val next = step(currentState.document.history)
        if (next === currentState.document.history) return
        tapInFlight = false
        commit(next)
        if (bulk) setBulkText(next.current.linesText())
    }

    private fun refreshOutput() {
        val doc = document
        val output = currentState.output
        rendering?.cancel()
        rendering = launch {
            val rendered = renderOutput(doc, output.format, output.lrcOptions)
            if (currentState.rendersAs(doc, output)) setState { withRendered(rendered) }
        }
    }

    private fun selectTab(tab: LyricsEditorTab) {
        flushPendingDraft()
        tapInFlight = false
        if (inBulk && tab != LyricsEditorTab.Edit) commitBulkText()
        setState { copy(activeTab = tab) }
        if (tab != LyricsEditorTab.Review) return
        preview.setLoop(null)
        setState { copy(sync = sync.copy(loopActiveLine = false)) }
        refreshOutput()
    }

    private fun onDocument(intent: Document) {
        val before = document
        if (intent is Document.ConvertType && intent.type == before.type) return
        if (intent is Document.SetInstrumental && intent.instrumental && inBulk) leaveBulkMode()
        val isTypeChange = intent is Document.ConvertType
        edit(refresh = !isTypeChange) { intent.applyTo(it) }
        intent.cursorAfter(currentState.sync.cursor, document)?.let { setState { withCursor(it) } }
        if (!isTypeChange) return
        setState { withType(intent.type) }
        refreshOutput()
    }

    private fun onEdit(intent: Edit) {
        when (intent) {
            is Edit.SetInputMode ->
                if (intent.mode == EditInputMode.Lines) leaveBulkMode()
                else if (!document.metadata.instrumental) {
                    setState { withInputMode(EditInputMode.Bulk) }
                    setBulkText(document.linesText())
                }
            is Edit.UpdateBulkText -> setBulkText(intent.rawText)
            Edit.ParseBulkText -> {
                val raw = currentState.edit.bulkDraft ?: return
                setBulkText(null)
                setState { withInputMode(EditInputMode.Lines) }
                importText(raw)
            }
        }
    }

    private fun commitBulkText() {
        val draft = currentState.edit.bulkDraft ?: return
        edit { LyricsDocumentEditor.replaceFromBulkText(it, draft) }
    }

    private fun leaveBulkMode() {
        commitBulkText()
        setBulkText(null)
        setState { withInputMode(EditInputMode.Lines) }
    }

    private fun setBulkText(text: String?) {
        setState { copy(edit = edit.copy(bulkDraft = text)) }
        drafts.saveBulkText(text)
    }

    private fun onSync(intent: Sync) {
        val current = currentState.sync
        when (intent) {
            is Sync.Select -> {
                tapInFlight = false
                moveTo(LyricsSync.select(document, intent.lineIndex, intent.segmentIndex))
            }
            Sync.TouchDown -> {
                val now = preview.nowMs()
                val playing = currentState.playback.isPlaying
                if (!playing && now == 0L) {
                    preview.play()
                    tapInFlight = false
                    return
                }
                if (!playing) preview.play()
                val prepared = LyricsSync.prepareTouchDown(document, current.cursor)
                val next = current.touchDown(prepared, now) ?: return
                tapInFlight = true
                step(next, replaceHistory = false, deferWork = true)
            }
            is Sync.TouchUp -> {
                if (!tapInFlight) return
                tapInFlight = false
                val next = current.touchUp(document, intent.heldMs, preview.nowMs()) ?: return
                step(next, replaceHistory = true, deferWork = true)
            }
            Sync.SetEndAndAdvance -> {
                tapInFlight = false
                val next = current.setEndAndAdvance(document, preview.nowMs()) ?: return
                step(next, replaceHistory = false, deferWork = true)
            }
            Sync.StepBack -> {
                tapInFlight = false
                preview.stepBack()
                moveTo(LyricsSync.stepBack(document, current.cursor))
            }
            Sync.ToggleLoopActiveLine -> {
                setState { copy(sync = sync.copy(loopActiveLine = !sync.loopActiveLine)) }
                preview.setLoop(currentState.sync.loopRange(document))
            }
            is Sync.SetTapOffsetMs -> {
                val offset = intent.offsetMs.coerceIn(0, LyricsSync.MAX_TAP_OFFSET_MS)
                if (offset == current.tapOffsetMs) return
                setState { copy(sync = sync.copy(tapOffsetMs = offset)) }
                launch { settingsRepository.update { it.copy(lyricsTapOffsetMs = offset) } }
            }
        }
    }

    private fun moveTo(cursor: SyncCursor) {
        setState { withCursor(cursor) }
        preview.setLoop(currentState.sync.loopRange(document))
    }

    private fun step(step: SyncStep, replaceHistory: Boolean, deferWork: Boolean) {
        val from = currentState.sync.cursor
        edit(replaceHistory = replaceHistory, deferWork = deferWork) { step.document }
        if (step.cursor.line != from.line) moveTo(step.cursor)
        else if (step.cursor != from) setState { withCursor(step.cursor) }
        if (!step.finished) return
        flushPendingDraft()
        showMessage(
            feedback.syncFinished { onIntent(LyricsEditorIntent.SelectTab(LyricsEditorTab.Review)) }
        )
    }

    private fun onOutput(intent: Output) {
        val output = currentState.output
        val next =
            when (intent) {
                is Output.SetFormat -> output.copy(format = intent.format)
                is Output.SetLrcOptions -> output.copy(lrcOptions = intent.options)
            }
        if (next == output) return
        setState { copy(output = next) }
        refreshOutput()
    }

    private fun findOnline() {
        val metadata = document.metadata
        if (metadata.title.isBlank() || metadata.artist.isBlank()) {
            return showMessage(feedback.needTitleAndArtist())
        }
        if (currentState.findingOnline) return
        val failed = { _: Throwable ->
            setState { copy(findingOnline = false) }
            showMessage(feedback.findFailed())
        }
        findJob =
            launch(onError = failed) {
                setState { copy(findingOnline = true) }
                val result = findLyrics(metadata.toQuery())
                setState { copy(findingOnline = false) }
                val lyrics = (result as? LyricsResult.Found)?.lyrics
                val text = lyrics?.textForEditor(settingsRepository.settings.first(), metadata)
                when {
                    lyrics == null -> showMessage(feedback.notFound(result))
                    text != null -> {
                        importText(text)
                        showMessage(feedback.foundOnline())
                    }
                    lyrics.instrumental -> {
                        edit { it.copy(metadata = it.metadata.copy(instrumental = true)) }
                        showMessage(feedback.foundInstrumental())
                    }
                    else -> showMessage(feedback.notFound())
                }
            }
    }

    private fun importText(rawText: String) {
        tapInFlight = false
        val imported = SongLyrics.parseToDocument(rawText, document.metadata)
        edit(refresh = false) { imported }
        setState { withImported(LyricsFormat.detect(rawText)) }
        refreshOutput()
    }

    private fun importFromUri(uri: String) =
        launch(onError = { showMessage(feedback.imported(false)) }) {
            val text = textFiles.read(uri)
            if (!text.isNullOrBlank()) importText(text)
            showMessage(feedback.imported(!text.isNullOrBlank()))
        }

    private fun exportToUri(uri: String) =
        launch(onError = { showMessage(feedback.exported(false)) }) {
            flushPendingDraft()
            val output = currentState.output
            val content = renderOutput.text(document, output.format, output.lrcOptions)
            showMessage(feedback.exported(textFiles.write(uri, content)))
        }

    private fun saveOrApply() {
        if (currentState.saving) return
        flushPendingDraft()
        if (inBulk) commitBulkText()
        val doc = document
        val output = currentState.output
        if (returnToEditor) {
            try {
                saveLyrics.apply(ref, doc, output.format, output.lrcOptions)
                drafts.clear()
                sendEffect(LyricsEditorEffect.Close)
            } catch (error: Exception) {
                showMessage(feedback.saveFailed(error.message.orEmpty()))
            }
            return
        }
        val failed = { error: Throwable ->
            setState { copy(saving = false) }
            showMessage(feedback.saveFailed(error.message.orEmpty()))
        }
        launch(onError = failed) {
            setState { copy(saving = true) }
            val result = saveLyrics.save(ref, doc, output.format, output.lrcOptions)
            report.saved(result, doc, output.format)
            val outcome = (result as? LyricsSaveResult.Done)?.outcome
            val stored = outcome is SaveOutcome.Saved || outcome == SaveOutcome.NothingToSave
            if (stored && currentState.document.current == doc) drafts.clear()
            setState {
                copy(
                    saving = false,
                    document = if (stored) document.copy(baseline = doc) else document,
                )
            }
            showMessage(feedback.saved(result) { undoSave(it) })
        }
    }

    private fun undoSave(backupId: BackupId) =
        launch(onError = { showMessage(feedback.undone(false)) }) {
            val restored = saveLyrics.undo(ref, backupId) is RestoreOutcome.Restored
            if (restored) load(restoreDraft = false)
            showMessage(feedback.undone(restored))
        }

    private companion object {
        const val SYNC_DRAFT_DEBOUNCE_MS = 350L
        const val SYNC_RENDER_DEBOUNCE_MS = 450L
    }
}

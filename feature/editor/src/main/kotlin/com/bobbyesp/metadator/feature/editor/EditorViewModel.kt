/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.LoadFailure
import com.bobbyesp.metadator.analytics.api.LyricsSearchResult
import com.bobbyesp.metadator.analytics.api.RestoreKind
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.analytics.api.ValueOrigin
import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.domain.analytics.EditReporter
import com.bobbyesp.metadator.core.domain.editor.LoadTrackResult
import com.bobbyesp.metadator.core.domain.editor.LoadTrackUseCase
import com.bobbyesp.metadator.core.domain.editor.TagDraft
import com.bobbyesp.metadator.core.domain.editor.TrackPositions
import com.bobbyesp.metadator.core.domain.editor.withMultiValueMode
import com.bobbyesp.metadator.core.domain.lyrics.FindLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.LyricsEditorBridge
import com.bobbyesp.metadator.core.domain.lyrics.tagFields
import com.bobbyesp.metadator.core.domain.save.LoadEditHistoryUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.metadator.feature.editor.fields.fields
import com.bobbyesp.metadator.feature.editor.history.EditorHistorySession
import com.bobbyesp.metadator.feature.editor.session.EditorMessages
import com.bobbyesp.metadator.feature.editor.session.PendingFields
import com.bobbyesp.metadator.feature.editor.session.lyricsMetadata
import com.bobbyesp.metadator.feature.editor.session.lyricsQuery
import com.bobbyesp.metadator.feature.editor.session.reported
import com.bobbyesp.metadator.feature.editor.session.withEditedLyrics
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.AudioFileInfo
import com.bobbyesp.metadator.library.api.WriteAccess
import com.bobbyesp.metadator.lookup.api.ArtworkDownloader
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import com.bobbyesp.metadator.player.api.PlayerController
import com.bobbyesp.metadator.tags.api.backup.BackupId
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.PictureType
import com.bobbyesp.metadator.tags.api.model.TagField
import kotlin.time.TimeSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

class EditorViewModel(
    private val ref: ContentRef,
    source: Source,
    private val loadTrack: LoadTrackUseCase,
    private val saveChanges: SaveTagChangesUseCase,
    private val restoreBackup: RestoreBackupUseCase,
    loadEditHistory: LoadEditHistoryUseCase,
    private val writeAccess: WriteAccess,
    private val fileInfo: AudioFileInfo,
    private val findLyricsUseCase: FindLyricsUseCase,
    private val lyricsBridge: LyricsEditorBridge,
    private val artworkDownloader: ArtworkDownloader,
    private val images: ImageSource,
    private val settingsRepository: SettingsRepository,
    private val player: PlayerController,
    strings: StringProvider,
    private val analytics: Analytics,
    reporter: EditReporter,
    savedState: SavedStateHandle,
) : BaseViewModel<EditorIntent, EditorState, EditorEffect>(EditorState(ref)) {

    private val visit = reporter.visit(ref, source)
    private val texts = EditorMessages(strings)
    private val pendingFields = PendingFields(savedState)

    private val historySession =
        EditorHistorySession(
            loadHistory = { loadEditHistory(ref, it) },
            restore = { restoreWithAccess(it, RestoreKind.History) },
            afterRestore = {
                pendingFields.clear()
                reloadAfterWrite()
            },
            undo = { undo(it) },
            messages = texts,
            launch = { onError, block -> launch(onError, block) },
            current = { currentState },
            update = { reducer -> setState(reducer) },
            show = { showMessage(it) },
            send = { sendEffect(it) },
        )

    init {
        settingsRepository.settings
            .onEach { setState { copy(settings = it) } }
            .launchIn(viewModelScope)
        player.state
            .onEach { playback ->
                setState {
                    copy(isPlayingThis = playback.isPlaying && playback.current?.ref == ref)
                }
            }
            .launchIn(viewModelScope)
        lyricsBridge.editorResults
            .onEach { result ->
                if (result.ref == ref) {
                    lyricsBridge.consumeEditorResult(ref)
                    applyEditedLyrics(result.formattedLyrics)
                }
            }
            .launchIn(viewModelScope)
        load(restorePending = true)
    }

    override fun handleIntent(intent: EditorIntent) {
        when (intent) {
            EditorIntent.Reload -> load(restorePending = false)
            is EditorIntent.SetField -> editDraft { set(intent.key, intent.values) }
            is EditorIntent.SetPosition ->
                currentState.positionValues(intent.field, intent.position)?.let { values ->
                    editDraft { setAll(values) }
                }

            is EditorIntent.Revert ->
                editDraft { intent.keys.fold(this) { draft, key -> draft.revert(key) } }

            EditorIntent.RevertAll -> editDraft { revertAll() }
            EditorIntent.Discard -> {
                currentState.draft?.let(visit::discarded)
                editDraft { revertAll() }
            }

            is EditorIntent.SetCoverFromUri ->
                setCover(ValueOrigin.Manual) {
                    images.read(intent.uri)?.let { it.bytes to it.mimeType }
                }

            EditorIntent.RemoveCover -> {
                visit.coverChosen(ValueOrigin.Manual)
                editDraft { removeCover() }
            }

            EditorIntent.RevertCover -> editDraft { revertCover() }
            EditorIntent.Save -> save()
            EditorIntent.FindLyrics -> findLyrics()
            EditorIntent.OpenLyricsEditor -> openLyricsEditor()
            is EditorIntent.ApplyLookup -> applyLookup(intent)
            EditorIntent.Play -> play()
            EditorIntent.OpenHistory -> historySession.open()
            EditorIntent.CloseHistory -> historySession.close()
            is EditorIntent.RestoreVersion -> historySession.restoreVersion(intent.id)
        }
    }

    private fun load(restorePending: Boolean) =
        launch(
            onError = {
                setState { copy(status = EditorStatus.Failed(it.message.orEmpty())) }
                reportLoadFailure(LoadFailure.Failed)
            }
        ) {
            setState { copy(status = EditorStatus.Loading) }
            when (val result = loadTrack(ref)) {
                is LoadTrackResult.Loaded -> {
                    val loaded = result.track
                    visit.opened(loaded)
                    var draft = TagDraft(loaded.snapshot)
                    if (restorePending) pendingFields.restore()?.let { draft = draft.setAll(it) }
                    lyricsBridge.consumeEditorResult(ref)?.let { edited ->
                        draft = draft.withEditedLyrics(edited, ::suggestedByLyricsEditor)
                    }
                    // Inspect cover artwork before entering Ready state so the editor composes once
                    // with its accent color instead of recomposing and remeasuring every field
                    // afterward.
                    val coverInfo = draft.cover?.let { images.inspect(it.data) }
                    setState {
                        copy(
                            status = EditorStatus.Ready,
                            loaded = loaded,
                            draft = draft,
                            coverInfo = coverInfo,
                            positionStyle =
                                TrackPositions.detectStyle(
                                    loaded.snapshot.tags,
                                    loaded.fileExtension,
                                ),
                        )
                    }
                }

                else -> {
                    val (status, failure) = result.unloaded()
                    setState { copy(status = status) }
                    reportLoadFailure(failure)
                }
            }
        }

    /**
     * Logs load failures asynchronously so reading file metadata for analytics never affects the
     * load outcome.
     */
    private fun reportLoadFailure(failure: LoadFailure) {
        if (!analytics.isAvailable) return
        launch(onError = { visit.failedToLoad(failure, displayName = null) }) {
            visit.failedToLoad(failure, fileInfo.describe(ref)?.displayName)
        }
    }

    private fun editDraft(transform: TagDraft.() -> TagDraft) {
        val draft = currentState.draft ?: return
        val coverBefore = draft.cover
        val edited = draft.transform()
        setState { copy(draft = edited) }
        pendingFields.save(edited)
        if (edited.cover !== coverBefore) inspectCover()
    }

    private fun setCover(origin: ValueOrigin, source: suspend () -> Pair<ByteArray, String>?) =
        launch(onError = { setState { copy(loadingCover = false) } }) {
            setState { copy(loadingCover = true) }
            val picked = source()
            setState { copy(loadingCover = false) }
            if (picked == null) {
                showMessage(texts.coverUnreadable())
                return@launch
            }
            val (bytes, mime) = picked
            visit.coverChosen(origin)
            editDraft { replaceCover(EmbeddedPicture(bytes, mime, type = PictureType.FrontCover)) }
        }

    private fun inspectCover() = launch {
        val cover = currentState.draft?.cover
        val info = cover?.let { images.inspect(it.data) }
        if (currentState.draft?.cover === cover) setState { copy(coverInfo = info) }
    }

    private fun save() {
        val draft = currentState.draft ?: return
        if (!draft.isDirty || currentState.saving) return
        launch(
            onError = {
                setState { copy(saving = false) }
                showMessage(texts.saveFailed(it))
            }
        ) {
            setState { copy(saving = true) }
            val settings = settingsRepository.settings.first()
            val changes =
                draft.changes.withMultiValueMode(
                    settings.multiValueMode,
                    settings.multiValueSeparator,
                )

            val access = requestWriteAccess()
            if (access != AccessResult.Granted) {
                visit.notAllowed(draft, access)
                setState { copy(saving = false) }
                showMessage(texts.notAllowed(access))
                return@launch
            }
            val outcome = saveChanges(ref, changes)
            visit.saved(draft, outcome, previousSaves = settings.successfulSaves)
            handleSaveOutcome(outcome)
        }
    }

    private suspend fun handleSaveOutcome(outcome: SaveOutcome) {
        if (outcome is SaveOutcome.Saved) {
            pendingFields.clear()
            reloadAfterWrite()
            settingsRepository.update { it.copy(successfulSaves = it.successfulSaves + 1) }
            showMessage(texts.saved(outcome) { undo(outcome.backupId) })
            return
        }
        // The editor stays open on any failure so the user does not lose the draft.
        setState { copy(saving = false) }
        texts.notSaved(outcome) { save() }?.let(::showMessage)
    }

    /** Reloads the file after saving so the editor reflects what was actually written to disk. */
    private suspend fun reloadAfterWrite() {
        when (val result = loadTrack(ref)) {
            is LoadTrackResult.Loaded -> {
                lyricsBridge.notifyFileSaved(ref)
                setState {
                    copy(
                        saving = false,
                        loaded = result.track,
                        draft = TagDraft(result.track.snapshot),
                    )
                }
            }

            else -> setState { copy(saving = false) }
        }
        inspectCover()
    }

    private suspend fun requestWriteAccess(): AccessResult =
        if (writeAccess.canWrite(listOf(ref))) AccessResult.Granted
        else writeAccess.request(listOf(ref))

    private suspend fun restoreWithAccess(id: BackupId, kind: RestoreKind): RestoreOutcome {
        val outcome =
            if (requestWriteAccess() == AccessResult.Granted) restoreBackup(id)
            else RestoreOutcome.NeedsAccess
        visit.restored(kind, outcome)
        return outcome
    }

    private fun undo(backupId: BackupId) = launch {
        val outcome = restoreWithAccess(backupId, RestoreKind.Undo)
        if (outcome is RestoreOutcome.Restored) {
            pendingFields.clear()
            reloadAfterWrite()
        }
        showMessage(texts.undone(outcome))
    }

    private fun findLyrics() {
        val state = currentState
        if (state.draft == null) return
        val startedAt = TimeSource.Monotonic.markNow()
        fun report(result: LyricsSearchResult) =
            analytics.log(AnalyticsEvent.LyricsSearch(result, startedAt.elapsedNow()))
        val query = state.lyricsQuery()
        if (query == null) {
            report(LyricsSearchResult.MissingInfo)
            showMessage(texts.lyricsNeedTitleArtist())
            return
        }
        launch(onError = { setState { copy(findingLyrics = false) } }) {
            setState { copy(findingLyrics = true) }
            val result = findLyricsUseCase(query)
            setState { copy(findingLyrics = false) }
            report(result.reported())
            if (result !is LyricsResult.Found) {
                texts.lyricsMissing(result)?.let(::showMessage)
                return@launch
            }
            val fields =
                result.lyrics.tagFields(
                    settings = currentState.settings,
                    metadata = state.lyricsMetadata(),
                )
            if (fields.isEmpty()) {
                showMessage(texts.lyricsInstrumental())
                return@launch
            }
            visit.suggested(fields, ValueOrigin.LyricsSearch)
            editDraft { setAll(fields) }
            showMessage(
                texts.lyricsFound(result) {
                    handleIntent(EditorIntent.Revert(listOf(TagField.Lyrics.key)))
                }
            )
        }
    }

    private fun openLyricsEditor() {
        val state = currentState
        val draft = state.draft ?: return
        val lyricsText = draft.tags.first(TagField.Lyrics.key).orEmpty()
        lyricsBridge.openFromEditor(ref, lyricsText, state.lyricsMetadata())
        sendEffect(EditorEffect.OpenLyricsEditor)
    }

    private fun applyEditedLyrics(formattedLyrics: String) {
        if (currentState.draft == null) return
        editDraft { withEditedLyrics(formattedLyrics, ::suggestedByLyricsEditor) }
    }

    private fun suggestedByLyricsEditor(fields: Map<String, List<String>>) =
        visit.suggested(fields, ValueOrigin.LyricsEditor)

    private fun applyLookup(intent: EditorIntent.ApplyLookup) {
        visit.suggested(intent.fields, ValueOrigin.Lookup)
        if (intent.fields.isNotEmpty()) editDraft { setAll(intent.fields) }
        val url = intent.coverUrl
        if (url != null) {
            setCover(ValueOrigin.Lookup) {
                artworkDownloader.download(url)?.let { it.bytes to it.mimeType }
            }
        }
        showMessage(texts.lookupApplied())
    }

    private fun play() {
        val track = currentState.loaded?.track
        if (track == null) {
            showMessage(texts.playUnavailable())
            return
        }
        if (currentState.isPlayingThis) {
            player.togglePlayPause()
        } else {
            player.play(listOf(track))
            analytics.log(AnalyticsEvent.PlaybackStart(Source.Editor, songs = 1, shuffle = false))
        }
    }
}

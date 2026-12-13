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
import com.bobbyesp.metadator.core.domain.editor.LoadedTrack
import com.bobbyesp.metadator.core.domain.editor.Position
import com.bobbyesp.metadator.core.domain.editor.PositionStyle
import com.bobbyesp.metadator.core.domain.editor.TagDraft
import com.bobbyesp.metadator.core.domain.editor.TrackPositions
import com.bobbyesp.metadator.core.domain.editor.withMultiValueMode
import com.bobbyesp.metadator.core.domain.lyrics.FindLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.LyricsEditorBridge
import com.bobbyesp.metadator.core.domain.lyrics.lyricsTagFields
import com.bobbyesp.metadator.core.domain.lyrics.tagFields
import com.bobbyesp.metadator.core.domain.save.EditHistoryEntry
import com.bobbyesp.metadator.core.domain.save.LoadEditHistoryUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.AudioFileInfo
import com.bobbyesp.metadator.library.api.WriteAccess
import com.bobbyesp.metadator.lookup.api.ArtworkDownloader
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import com.bobbyesp.metadator.lyrics.api.LyricsQuery
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import com.bobbyesp.metadator.player.api.PlayerController
import com.bobbyesp.metadator.tags.api.BackupId
import com.bobbyesp.metadator.tags.api.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.PictureType
import com.bobbyesp.metadator.tags.api.TagField
import kotlin.time.TimeSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

sealed interface EditorStatus {
    data object Loading : EditorStatus

    data object Ready : EditorStatus

    data object NotFound : EditorStatus

    data object AccessDenied : EditorStatus

    data object Unsupported : EditorStatus

    data class Failed(val message: String) : EditorStatus
}

data class EditorState(
    val ref: ContentRef,
    val status: EditorStatus = EditorStatus.Loading,
    val loaded: LoadedTrack? = null,
    val draft: TagDraft? = null,
    val positionStyle: PositionStyle = PositionStyle.Combined,
    val coverInfo: ImageInfo? = null,
    val saving: Boolean = false,
    val findingLyrics: Boolean = false,
    val loadingCover: Boolean = false,
    val settings: UserSettings = UserSettings(),
    val isPlayingThis: Boolean = false,
    /** Edit history state while the history sheet is open, or null when closed. */
    val history: HistoryState? = null,
) {
    val isDirty: Boolean
        get() = draft?.isDirty == true

    val title: String
        get() =
            draft?.tags?.first(TagField.Title.key)?.takeIf { it.isNotBlank() }
                ?: loaded?.track?.title
                ?: loaded?.file?.displayName.orEmpty()

    val artist: String?
        get() = draft?.tags?.get(TagField.Artist.key)?.joinToString(", ")?.ifBlank { null }

    fun position(field: TagField): Position =
        draft?.let { TrackPositions.read(it.tags, field) } ?: Position()
}

/** State for the edit history sheet, where [entries] is null while loading. */
data class HistoryState(
    val entries: List<EditHistoryEntry>? = null,
    val failed: Boolean = false,
    /** Backup currently being restored, or null when idle. */
    val restoring: BackupId? = null,
)

sealed interface EditorIntent {
    data object Reload : EditorIntent

    data class SetField(val key: String, val values: List<String>) : EditorIntent

    data class SetPosition(val field: TagField, val position: Position) : EditorIntent

    data class Revert(val keys: List<String>) : EditorIntent

    data object RevertAll : EditorIntent

    /** Reverts all unsaved edits when leaving the editor. */
    data object Discard : EditorIntent

    data class SetCoverFromUri(val uri: String) : EditorIntent

    data object RemoveCover : EditorIntent

    data object RevertCover : EditorIntent

    data object Save : EditorIntent

    data object FindLyrics : EditorIntent

    data object OpenLyricsEditor : EditorIntent

    data class ApplyLookup(val fields: Map<String, List<String>>, val coverUrl: String?) :
        EditorIntent

    data object Play : EditorIntent

    data object OpenHistory : EditorIntent

    data object CloseHistory : EditorIntent

    data class RestoreVersion(val id: BackupId) : EditorIntent
}

sealed interface EditorEffect {
    data object Close : EditorEffect

    /** Dismisses the history sheet after a version is restored or when the file disappears. */
    data object CloseHistory : EditorEffect

    data object OpenLyricsEditor : EditorEffect
}

class EditorViewModel(
    private val ref: ContentRef,
    source: Source,
    private val loadTrack: LoadTrackUseCase,
    private val saveChanges: SaveTagChangesUseCase,
    private val restoreBackup: RestoreBackupUseCase,
    private val loadEditHistory: LoadEditHistoryUseCase,
    private val writeAccess: WriteAccess,
    private val fileInfo: AudioFileInfo,
    private val findLyricsUseCase: FindLyricsUseCase,
    private val lyricsBridge: LyricsEditorBridge,
    private val artworkDownloader: ArtworkDownloader,
    private val images: ImageSource,
    private val settingsRepository: SettingsRepository,
    private val player: PlayerController,
    private val strings: StringProvider,
    private val analytics: Analytics,
    reporter: EditReporter,
    private val savedState: SavedStateHandle,
) : BaseViewModel<EditorIntent, EditorState, EditorEffect>(EditorState(ref)) {

    private val visit = reporter.visit(ref, source)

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
            is EditorIntent.SetPosition -> {
                val draft = currentState.draft ?: return
                val values =
                    TrackPositions.write(
                        draft.tags,
                        intent.field,
                        intent.position,
                        currentState.positionStyle,
                    )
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
            EditorIntent.OpenHistory -> loadHistory()
            EditorIntent.CloseHistory -> {
                historyJob?.cancel()
                setState { copy(history = null) }
            }

            is EditorIntent.RestoreVersion -> restoreVersion(intent.id)
        }
    }

    private var historyJob: Job? = null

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
                    if (restorePending) restorePendingFields()?.let { draft = draft.setAll(it) }
                    lyricsBridge.consumeEditorResult(ref)?.let { edited ->
                        draft = applyLyricsResultToDraft(draft, edited)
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

                LoadTrackResult.NotFound -> {
                    setState { copy(status = EditorStatus.NotFound) }
                    reportLoadFailure(LoadFailure.FileGone)
                }

                LoadTrackResult.AccessDenied -> {
                    setState { copy(status = EditorStatus.AccessDenied) }
                    reportLoadFailure(LoadFailure.AccessDenied)
                }

                LoadTrackResult.Unsupported -> {
                    setState { copy(status = EditorStatus.Unsupported) }
                    reportLoadFailure(LoadFailure.Unsupported)
                }

                is LoadTrackResult.Failed -> {
                    setState { copy(status = EditorStatus.Failed(result.message)) }
                    reportLoadFailure(LoadFailure.Failed)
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
        persistPendingFields(edited)
        if (edited.cover !== coverBefore) inspectCover()
    }

    private fun setCover(origin: ValueOrigin, source: suspend () -> Pair<ByteArray, String>?) =
        launch(onError = { setState { copy(loadingCover = false) } }) {
            setState { copy(loadingCover = true) }
            val picked = source()
            setState { copy(loadingCover = false) }
            if (picked == null) {
                showMessage(UiMessage(strings.get(CoreUiR.string.cover_unreadable)))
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
                showMessage(
                    UiMessage(strings.get(R.string.save_failed, it.message.orEmpty()), long = true)
                )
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
                val message =
                    if (access == AccessResult.ReadOnly) R.string.write_access_read_only
                    else R.string.write_access_denied
                showMessage(UiMessage(strings.get(message), long = true))
                return@launch
            }
            val outcome = saveChanges(ref, changes)
            visit.saved(draft, outcome, previousSaves = settings.successfulSaves)
            handleSaveOutcome(outcome)
        }
    }

    private suspend fun handleSaveOutcome(outcome: SaveOutcome) {
        when (outcome) {
            is SaveOutcome.Saved -> {
                clearPendingFields()
                reloadAfterWrite()
                settingsRepository.update { it.copy(successfulSaves = it.successfulSaves + 1) }
                val unstored = buildList {
                    addAll(outcome.notStored)
                    if (outcome.coverNotStored) add(strings.get(CoreUiR.string.cover))
                }
                val text =
                    if (unstored.isEmpty()) strings.get(R.string.saved)
                    else strings.get(R.string.saved_some_unsupported, unstored.joinToString(", "))
                showMessage(
                    UiMessage(
                        text = text,
                        actionLabel = strings.get(R.string.undo),
                        onAction = { undo(outcome.backupId) },
                    )
                )
            }

            SaveOutcome.NothingToSave -> setState { copy(saving = false) }
            SaveOutcome.NeedsAccess -> {
                setState { copy(saving = false) }
                showMessage(UiMessage(strings.get(R.string.write_access_denied), long = true))
            }

            SaveOutcome.Refused -> {
                setState { copy(saving = false) }
                showMessage(UiMessage(strings.get(R.string.write_refused), long = true))
            }

            SaveOutcome.FileGone -> {
                // Keep the editor open so the user does not lose their draft on a transient error.
                setState { copy(saving = false) }
                showMessage(
                    UiMessage(
                        text = strings.get(R.string.file_gone_title),
                        actionLabel = strings.get(R.string.retry),
                        onAction = { save() },
                        long = true,
                    )
                )
            }

            SaveOutcome.Unsupported -> {
                setState { copy(saving = false) }
                showMessage(UiMessage(strings.get(R.string.format_unsupported), long = true))
            }

            is SaveOutcome.Failed -> {
                setState { copy(saving = false) }
                showMessage(
                    UiMessage(
                        strings.get(
                            if (outcome.restored) R.string.save_failed_restored
                            else R.string.save_failed,
                            outcome.message,
                        ),
                        long = true,
                    )
                )
            }
        }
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
        val message =
            when (restoreWithAccess(backupId, RestoreKind.Undo)) {
                is RestoreOutcome.Restored -> {
                    clearPendingFields()
                    reloadAfterWrite()
                    R.string.undone
                }

                RestoreOutcome.BackupGone -> R.string.undo_unavailable
                RestoreOutcome.NeedsAccess -> R.string.write_access_denied
                RestoreOutcome.Refused -> R.string.write_refused
                RestoreOutcome.FileGone -> R.string.file_gone_title
                is RestoreOutcome.Failed -> R.string.undo_failed
            }
        showMessage(UiMessage(strings.get(message)))
    }

    private fun loadHistory() {
        val current = currentState.loaded?.snapshot ?: return
        historyJob?.cancel()
        // Preserve already-loaded history entries during a refresh (for example after a window
        // resize).
        setState { copy(history = history?.copy(failed = false) ?: HistoryState()) }
        historyJob =
            launch(onError = { setState { copy(history = history?.copy(failed = true)) } }) {
                val entries = loadEditHistory(ref, current)
                setState { copy(history = history?.copy(entries = entries)) }
            }
    }

    private fun restoreVersion(id: BackupId) {
        if (currentState.history?.restoring != null) return
        fun setRestoring(value: BackupId?) = setState {
            copy(history = history?.copy(restoring = value))
        }
        launch(
            onError = {
                setRestoring(null)
                showMessage(UiMessage(strings.get(R.string.history_restore_failed), long = true))
            }
        ) {
            setRestoring(id)
            when (val outcome = restoreWithAccess(id, RestoreKind.History)) {
                is RestoreOutcome.Restored -> {
                    clearPendingFields()
                    reloadAfterWrite()
                    setRestoring(null)
                    sendEffect(EditorEffect.CloseHistory)
                    val previous = outcome.previous
                    showMessage(
                        UiMessage(
                            text = strings.get(R.string.history_restored),
                            actionLabel = previous?.let { strings.get(R.string.undo) },
                            onAction = previous?.let { { undo(it) } },
                        )
                    )
                }

                RestoreOutcome.BackupGone -> {
                    setRestoring(null)
                    showMessage(UiMessage(strings.get(R.string.undo_unavailable)))
                    loadHistory()
                }

                RestoreOutcome.NeedsAccess -> {
                    setRestoring(null)
                    showMessage(UiMessage(strings.get(R.string.write_access_denied), long = true))
                }

                RestoreOutcome.Refused -> {
                    setRestoring(null)
                    showMessage(UiMessage(strings.get(R.string.write_refused), long = true))
                }

                RestoreOutcome.FileGone -> {
                    setRestoring(null)
                    setState { copy(status = EditorStatus.NotFound) }
                    sendEffect(EditorEffect.CloseHistory)
                }

                is RestoreOutcome.Failed -> {
                    setRestoring(null)
                    showMessage(
                        UiMessage(strings.get(R.string.history_restore_failed), long = true)
                    )
                }
            }
        }
    }

    private fun findLyrics() {
        val state = currentState
        val draft = state.draft ?: return
        val title = draft.tags.first(TagField.Title.key).orEmpty()
        val artist = draft.tags[TagField.Artist.key].firstOrNull().orEmpty()
        val startedAt = TimeSource.Monotonic.markNow()
        fun report(result: LyricsSearchResult) =
            analytics.log(AnalyticsEvent.LyricsSearch(result, startedAt.elapsedNow()))
        if (title.isBlank() || artist.isBlank()) {
            report(LyricsSearchResult.MissingInfo)
            showMessage(UiMessage(strings.get(R.string.lyrics_need_title_artist)))
            return
        }
        launch(onError = { setState { copy(findingLyrics = false) } }) {
            setState { copy(findingLyrics = true) }
            val result =
                findLyricsUseCase(
                    LyricsQuery(
                        title = title,
                        artist = artist,
                        album = draft.tags.first(TagField.Album.key),
                        durationMs =
                            state.loaded?.audio?.durationMs ?: state.loaded?.track?.durationMs,
                    )
                )
            setState { copy(findingLyrics = false) }
            report(result.reported())
            when (result) {
                is LyricsResult.Found -> {
                    val fields =
                        result.lyrics.tagFields(
                            settings = currentState.settings,
                            metadata = currentLyricsMetadata(state),
                        )
                    if (fields.isEmpty()) {
                        showMessage(UiMessage(strings.get(R.string.lyrics_instrumental)))
                    } else {
                        visit.suggested(fields, ValueOrigin.LyricsSearch)
                        editDraft { setAll(fields) }
                        showMessage(
                            UiMessage(
                                strings.get(
                                    if (result.lyrics.synced.isNullOrBlank())
                                        R.string.lyrics_found_plain
                                    else R.string.lyrics_found_synced
                                ),
                                actionLabel = strings.get(R.string.undo),
                                onAction = {
                                    handleIntent(EditorIntent.Revert(listOf(TagField.Lyrics.key)))
                                },
                            )
                        )
                    }
                }

                LyricsResult.NotFound ->
                    showMessage(UiMessage(strings.get(R.string.lyrics_not_found)))

                LyricsResult.Offline -> showMessage(UiMessage(strings.get(R.string.offline)))
                is LyricsResult.Failed ->
                    showMessage(UiMessage(strings.get(R.string.lyrics_failed)))
            }
        }
    }

    private fun openLyricsEditor() {
        val state = currentState
        val draft = state.draft ?: return
        val lyricsText = draft.tags.first(TagField.Lyrics.key).orEmpty()
        lyricsBridge.openFromEditor(ref, lyricsText, currentLyricsMetadata(state))
        sendEffect(EditorEffect.OpenLyricsEditor)
    }

    private fun applyEditedLyrics(formattedLyrics: String) {
        if (currentState.draft == null) return
        editDraft { applyLyricsResultToDraft(this, formattedLyrics) }
    }

    private fun applyLyricsResultToDraft(draft: TagDraft, formattedLyrics: String): TagDraft {
        val fields = lyricsTagFields(formattedLyrics)
        return if (fields.isEmpty()) {
            draft.set(TagField.Lyrics.key, emptyList())
        } else {
            visit.suggested(fields, ValueOrigin.LyricsEditor)
            draft.setAll(fields)
        }
    }

    private fun currentLyricsMetadata(state: EditorState): LyricsMetadata {
        val draft = state.draft
        return LyricsMetadata(
            title = draft?.tags?.first(TagField.Title.key) ?: state.loaded?.track?.title.orEmpty(),
            artist =
                draft?.tags?.get(TagField.Artist.key)?.joinToString(", ").orEmpty().ifBlank {
                    state.loaded?.track?.artist.orEmpty()
                },
            album = draft?.tags?.first(TagField.Album.key) ?: state.loaded?.track?.album,
            durationMs = state.loaded?.audio?.durationMs ?: state.loaded?.track?.durationMs,
        )
    }

    private fun applyLookup(intent: EditorIntent.ApplyLookup) {
        visit.suggested(intent.fields, ValueOrigin.Lookup)
        if (intent.fields.isNotEmpty()) editDraft { setAll(intent.fields) }
        val url = intent.coverUrl
        if (url != null) {
            setCover(ValueOrigin.Lookup) {
                artworkDownloader.download(url)?.let { it.bytes to it.mimeType }
            }
        }
        showMessage(UiMessage(strings.get(R.string.lookup_applied)))
    }

    private fun play() {
        val track = currentState.loaded?.track
        if (track == null) {
            showMessage(UiMessage(strings.get(R.string.play_unavailable)))
            return
        }
        if (currentState.isPlayingThis) {
            player.togglePlayPause()
        } else {
            player.play(listOf(track))
            analytics.log(AnalyticsEvent.PlaybackStart(Source.Editor, songs = 1, shuffle = false))
        }
    }

    // Persist unsaved text edits across process death in SavedStateHandle; pending cover images
    // are omitted because raw image bytes exceed Bundle limits.

    private fun persistPendingFields(draft: TagDraft) {
        savedState[KEY_PENDING] =
            if (draft.changes.fields.isEmpty()) null
            else Json.encodeToString(pendingSerializer, draft.changes.fields)
    }

    private fun restorePendingFields(): Map<String, List<String>>? =
        savedState.get<String>(KEY_PENDING)?.let {
            runCatching { Json.decodeFromString(pendingSerializer, it) }.getOrNull()
        }

    private fun clearPendingFields() {
        savedState[KEY_PENDING] = null
    }

    private fun LyricsResult.reported(): LyricsSearchResult =
        when (this) {
            is LyricsResult.Found ->
                when {
                    !lyrics.synced.isNullOrBlank() -> LyricsSearchResult.Synced
                    lyrics.preferred != null -> LyricsSearchResult.Plain
                    else -> LyricsSearchResult.Instrumental
                }

            LyricsResult.NotFound -> LyricsSearchResult.NotFound
            LyricsResult.Offline -> LyricsSearchResult.Offline
            is LyricsResult.Failed -> LyricsSearchResult.Failed
        }

    private companion object {
        const val KEY_PENDING = "pending_fields"
        val pendingSerializer =
            MapSerializer(String.serializer(), ListSerializer(String.serializer()))
    }
}

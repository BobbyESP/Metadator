/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.LoadFailure
import com.bobbyesp.metadator.analytics.api.RestoreKind
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.analytics.api.ValueOrigin
import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.domain.analytics.EditReporter
import com.bobbyesp.metadator.core.domain.editor.LoadTrackResult
import com.bobbyesp.metadator.core.domain.editor.LoadTrackUseCase
import com.bobbyesp.metadator.core.domain.editor.TagDraft
import com.bobbyesp.metadator.core.domain.editor.TrackPositions
import com.bobbyesp.metadator.core.domain.lyrics.FindLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.LyricsEditorBridge
import com.bobbyesp.metadator.core.domain.save.LoadEditHistoryUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.metadator.feature.editor.history.EditorHistorySession
import com.bobbyesp.metadator.feature.editor.session.EditorCoverSession
import com.bobbyesp.metadator.feature.editor.session.EditorLyricsSearch
import com.bobbyesp.metadator.feature.editor.session.EditorMessages
import com.bobbyesp.metadator.feature.editor.session.EditorWriteSession
import com.bobbyesp.metadator.feature.editor.session.PendingFields
import com.bobbyesp.metadator.feature.editor.session.ViewModelLaunch
import com.bobbyesp.metadator.feature.editor.session.WriteGate
import com.bobbyesp.metadator.feature.editor.session.lyricsMetadata
import com.bobbyesp.metadator.feature.editor.session.withEditedLyrics
import com.bobbyesp.metadator.library.api.AudioFileInfo
import com.bobbyesp.metadator.library.api.WriteAccess
import com.bobbyesp.metadator.lookup.api.ArtworkDownloader
import com.bobbyesp.metadator.player.api.PlayerController
import com.bobbyesp.metadator.tags.api.model.TagField
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

class EditorViewModel(
    private val ref: ContentRef,
    source: Source,
    private val loadTrack: LoadTrackUseCase,
    saveChanges: SaveTagChangesUseCase,
    restoreBackup: RestoreBackupUseCase,
    loadEditHistory: LoadEditHistoryUseCase,
    writeAccess: WriteAccess,
    private val fileInfo: AudioFileInfo,
    findLyricsUseCase: FindLyricsUseCase,
    private val lyricsBridge: LyricsEditorBridge,
    private val artworkDownloader: ArtworkDownloader,
    private val images: ImageSource,
    settingsRepository: SettingsRepository,
    private val player: PlayerController,
    strings: StringProvider,
    private val analytics: Analytics,
    reporter: EditReporter,
    savedState: SavedStateHandle,
) : BaseViewModel<EditorIntent, EditorState, EditorEffect>(EditorState(ref)) {

    private val visit = reporter.visit(ref, source)
    private val texts = EditorMessages(strings)
    private val pendingFields = PendingFields(savedState)
    private var loadJob: Job? = null

    private val launcher: ViewModelLaunch = { onError, block -> launch(onError, block) }
    private val writeGate = WriteGate { busy -> setState { copy(saving = busy) } }

    private val covers =
        EditorCoverSession(
            images = images,
            visit = visit,
            messages = texts,
            editDraft = { editDraft(it) },
            launch = launcher,
            current = { currentState },
            update = { reducer -> setState(reducer) },
            show = { showMessage(it) },
        )

    private val writes =
        EditorWriteSession(
            ref = ref,
            loadTrack = loadTrack,
            saveChanges = saveChanges,
            restoreBackup = restoreBackup,
            writeAccess = writeAccess,
            settingsRepository = settingsRepository,
            lyricsBridge = lyricsBridge,
            visit = visit,
            pendingFields = pendingFields,
            covers = covers,
            gate = writeGate,
            messages = texts,
            launch = launcher,
            current = { currentState },
            update = { reducer -> setState(reducer) },
            show = { showMessage(it) },
        )

    private val historySession =
        EditorHistorySession(
            loadHistory = { loadEditHistory(ref, it) },
            restore = { writes.restore(it, RestoreKind.History) },
            gate = writeGate,
            undo = { writes.undo(it) },
            messages = texts,
            launch = launcher,
            current = { currentState },
            update = { reducer -> setState(reducer) },
            show = { showMessage(it) },
            send = { sendEffect(it) },
        )

    private val lyricsSearch =
        EditorLyricsSearch(
            findLyrics = findLyricsUseCase,
            analytics = analytics,
            visit = visit,
            messages = texts,
            editDraft = { editDraft(it) },
            launch = launcher,
            current = { currentState },
            update = { reducer -> setState(reducer) },
            show = { showMessage(it) },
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
                // Results that arrive before the file is ready stay in the bridge for load() to
                // take.
                if (
                    result.ref == ref &&
                        currentState.status == EditorStatus.Ready &&
                        currentState.draft != null
                ) {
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

            EditorIntent.RevertAll -> {
                covers.cancel()
                editDraft { revertAll() }
            }

            EditorIntent.Discard -> {
                covers.cancel()
                currentState.draft?.let(visit::discarded)
                editDraft { revertAll() }
            }

            is EditorIntent.SetCoverFromUri ->
                covers.choose(ValueOrigin.Manual) {
                    images.read(intent.uri)?.let { it.bytes to it.mimeType }
                }

            EditorIntent.RemoveCover -> {
                covers.cancel()
                visit.coverChosen(ValueOrigin.Manual)
                editDraft { removeCover() }
            }

            EditorIntent.RevertCover -> {
                covers.cancel()
                editDraft { revertCover() }
            }

            EditorIntent.Save -> writes.save()
            EditorIntent.FindLyrics -> lyricsSearch.start()
            EditorIntent.OpenLyricsEditor -> openLyricsEditor()
            is EditorIntent.ApplyLookup -> applyLookup(intent)
            EditorIntent.Play -> play()
            EditorIntent.OpenHistory -> historySession.open()
            EditorIntent.CloseHistory -> historySession.close()
            is EditorIntent.RestoreVersion -> historySession.restoreVersion(intent.id)
        }
    }

    private fun load(restorePending: Boolean) {
        loadJob?.cancel()
        covers.reset()
        lyricsSearch.cancel()
        setState { copy(status = EditorStatus.Loading, findingLyrics = false) }
        loadJob =
            launch(
                onError = {
                    setState { copy(status = EditorStatus.Failed(it.message.orEmpty())) }
                    reportLoadFailure(LoadFailure.Failed)
                }
            ) {
                when (val result = loadTrack(ref)) {
                    is LoadTrackResult.Loaded -> {
                        val loaded = result.track
                        visit.opened(loaded)
                        // Inspect cover artwork before entering Ready state so the editor composes
                        // once with its accent color instead of recomposing and remeasuring every
                        // field afterward.
                        val coverInfo = loaded.snapshot.frontCover?.let { images.inspect(it.data) }
                        // Nothing may suspend between here and Ready, or lyrics delivered in the
                        // meantime would be neither taken here nor by the collector.
                        var draft = TagDraft(loaded.snapshot)
                        if (restorePending)
                            pendingFields.restore()?.let { draft = draft.setAll(it) }
                        lyricsBridge.consumeEditorResult(ref)?.let { edited ->
                            draft = draft.withEditedLyrics(edited, ::suggestedByLyricsEditor)
                            pendingFields.save(draft)
                        }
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
        if (edited.cover !== coverBefore) covers.inspect()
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
        val hasFields = intent.fields.isNotEmpty()
        visit.suggested(intent.fields, ValueOrigin.Lookup)
        if (hasFields) editDraft { setAll(intent.fields) }
        val url = intent.coverUrl
        if (url != null) {
            covers.choose(
                origin = ValueOrigin.Lookup,
                onApplied = if (hasFields) null else ({ showMessage(texts.lookupApplied()) }),
            ) {
                artworkDownloader.download(url)?.let { it.bytes to it.mimeType }
            }
        }
        if (hasFields) showMessage(texts.lookupApplied())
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

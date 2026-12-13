/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.Field
import com.bobbyesp.metadator.analytics.api.LyricsFormatWire
import com.bobbyesp.metadator.analytics.api.LyricsKind
import com.bobbyesp.metadator.analytics.api.LyricsPublishResult
import com.bobbyesp.metadator.analytics.api.SaveKind
import com.bobbyesp.metadator.analytics.api.SaveResult
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.analytics.api.ValueOrigin
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.domain.analytics.SaveRecorder
import com.bobbyesp.metadator.core.domain.editor.LoadTrackResult
import com.bobbyesp.metadator.core.domain.editor.LoadTrackUseCase
import com.bobbyesp.metadator.core.domain.editor.LoadedTrack
import com.bobbyesp.metadator.core.domain.lyrics.FindLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.LyricsEditorBridge
import com.bobbyesp.metadator.core.domain.lyrics.LyricsTextFiles
import com.bobbyesp.metadator.core.domain.lyrics.PublishLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.PublishValidationError
import com.bobbyesp.metadator.core.domain.lyrics.formatLyricsForSettings
import com.bobbyesp.metadator.core.domain.lyrics.lyricsTagFields
import com.bobbyesp.metadator.core.domain.lyrics.serialize
import com.bobbyesp.metadator.core.domain.lyrics.toLrcExportOptions
import com.bobbyesp.metadator.core.domain.lyrics.toLyricsFormat
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.core.ui.artwork.ArtworkAccentSource
import com.bobbyesp.metadator.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.WriteAccess
import com.bobbyesp.metadator.lyrics.api.LrcExportOptions
import com.bobbyesp.metadator.lyrics.api.LyricsDiagnostic
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsDocumentEditor
import com.bobbyesp.metadator.lyrics.api.LyricsEditHistory
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import com.bobbyesp.metadator.lyrics.api.LyricsQuery
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import com.bobbyesp.metadator.lyrics.api.LyricsTokenizer
import com.bobbyesp.metadator.lyrics.api.LyricsType
import com.bobbyesp.metadator.lyrics.api.LyricsValidator
import com.bobbyesp.metadator.lyrics.api.Lyricsfile
import com.bobbyesp.metadator.lyrics.api.LyricsfileParseResult
import com.bobbyesp.metadator.lyrics.api.PublishLyricsResult
import com.bobbyesp.metadator.lyrics.api.PublishProgress
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import com.bobbyesp.metadator.player.api.AudioPreviewPlayer
import com.bobbyesp.metadator.player.api.AudioPreviewPlayerFactory
import com.bobbyesp.metadator.player.api.PreviewPlaybackState
import com.bobbyesp.metadator.tags.api.TagChanges
import com.bobbyesp.metadator.tags.api.TagField
import kotlin.time.TimeSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext

enum class LyricsEditorTab {
    Edit,
    Sync,
    Review,
}

enum class EditInputMode {
    Lines,
    Bulk,
}

enum class SyncGranularity {
    Lines,
    Words,
}

sealed interface LyricsEditorStatus {
    data object Loading : LyricsEditorStatus

    data object Ready : LyricsEditorStatus

    data object NotFound : LyricsEditorStatus

    data object AccessDenied : LyricsEditorStatus

    data object Unsupported : LyricsEditorStatus

    data class Failed(val message: String) : LyricsEditorStatus
}

data class PublishUiState(
    val open: Boolean = false,
    val progress: PublishProgress? = null,
    val errors: List<PublishValidationError> = emptyList(),
)

data class LyricsEditorState(
    val ref: ContentRef,
    val returnToEditor: Boolean = false,
    val status: LyricsEditorStatus = LyricsEditorStatus.Loading,
    val loaded: LoadedTrack? = null,
    val accentColor: Int? = null,
    val baseline: LyricsDocument? = null,
    val history: LyricsEditHistory = LyricsEditHistory(),
    val activeTab: LyricsEditorTab = LyricsEditorTab.Edit,
    val editInputMode: EditInputMode = EditInputMode.Lines,
    val syncGranularity: SyncGranularity = SyncGranularity.Lines,
    val activeLineIndex: Int = 0,
    val activeSegmentIndex: Int = 0,
    val syllableEditorLineIndex: Int? = null,
    val timingDialogLineIndex: Int? = null,
    val bulkTextDraft: String? = null,
    val playback: PreviewPlaybackState = PreviewPlaybackState(),
    val loopActiveLine: Boolean = false,
    val outputFormat: LyricsFormat = LyricsFormat.EnhancedLrc,
    val lrcOptions: LrcExportOptions = LrcExportOptions(),
    val tapOffsetMs: Int = 0,
    val diagnostics: List<LyricsDiagnostic> = emptyList(),
    val formattedOutput: String = "",
    val findingOnline: Boolean = false,
    val saving: Boolean = false,
    val publish: PublishUiState = PublishUiState(),
    val settings: UserSettings = UserSettings(),
) {
    val document: LyricsDocument
        get() = history.current

    val isDirty: Boolean
        get() = baseline != null && document != baseline

    val title: String
        get() =
            document.metadata.title.ifBlank {
                loaded?.track?.title ?: loaded?.file?.displayName.orEmpty()
            }

    val artist: String?
        get() = document.metadata.artist.ifBlank { loaded?.track?.artist }

    val bulkHasSyncedSyntax: Boolean
        get() {
            val raw = bulkTextDraft ?: return false
            return LyricsFormat.detect(raw) != LyricsFormat.Plain
        }

    val syncedLinesCount: Int
        get() = document.lines.count { it.isTimed }

    val totalLinesCount: Int
        get() = document.lines.size
}

sealed interface LyricsEditorIntent {
    data object Reload : LyricsEditorIntent

    data class SelectTab(val tab: LyricsEditorTab) : LyricsEditorIntent

    data class SetEditInputMode(val mode: EditInputMode) : LyricsEditorIntent

    data class SetSyncGranularity(val granularity: SyncGranularity) : LyricsEditorIntent

    data class SelectLine(val index: Int) : LyricsEditorIntent

    data class SelectSegment(val lineIndex: Int, val segmentIndex: Int) : LyricsEditorIntent

    data class OpenSyllableEditor(val lineIndex: Int) : LyricsEditorIntent

    data object CloseSyllableEditor : LyricsEditorIntent

    data class OpenTimingDialog(val lineIndex: Int) : LyricsEditorIntent

    data object CloseTimingDialog : LyricsEditorIntent

    data class ConvertType(val type: LyricsType) : LyricsEditorIntent

    data class SetInstrumental(val instrumental: Boolean) : LyricsEditorIntent

    data class UpdateLineText(val index: Int, val text: String) : LyricsEditorIntent

    data class InsertLine(val index: Int, val text: String = "") : LyricsEditorIntent

    data class DeleteLine(val index: Int) : LyricsEditorIntent

    data class DuplicateLine(val index: Int) : LyricsEditorIntent

    data class SplitLine(val index: Int, val cursor: Int) : LyricsEditorIntent

    data class MergeWithNext(val index: Int) : LyricsEditorIntent

    data class MoveLine(val from: Int, val to: Int) : LyricsEditorIntent

    data class UpdateBulkText(val rawText: String) : LyricsEditorIntent

    data object ParseRawFromBulk : LyricsEditorIntent

    data class SplitSegment(val lineIndex: Int, val segmentIndex: Int, val splitAt: Int) :
        LyricsEditorIntent

    data class MergeSegments(val lineIndex: Int, val firstSegmentIndex: Int) : LyricsEditorIntent

    data class AutoSplitSegment(val lineIndex: Int, val segmentIndex: Int) : LyricsEditorIntent

    data class UpdateLineTiming(val lineIndex: Int, val startMs: Long?, val endMs: Long?) :
        LyricsEditorIntent

    data class UpdateSegmentTiming(
        val lineIndex: Int,
        val segmentIndex: Int,
        val startMs: Long?,
        val endMs: Long?,
    ) : LyricsEditorIntent

    data class ClearLineTiming(val lineIndex: Int) : LyricsEditorIntent

    data class ClearLineWordTimings(val lineIndex: Int) : LyricsEditorIntent

    data object ClearAllTimings : LyricsEditorIntent

    data class ShiftTimestamps(val deltaMs: Long, val fromLineIndex: Int) : LyricsEditorIntent

    data object SortByTimestamp : LyricsEditorIntent

    data object Undo : LyricsEditorIntent

    data object Redo : LyricsEditorIntent

    data object SyncTouchDown : LyricsEditorIntent

    data class SyncTouchUp(val heldMs: Long) : LyricsEditorIntent

    data object SyncStepBack : LyricsEditorIntent

    data object SyncSetEndAndAdvance : LyricsEditorIntent

    data object SyncUndoLastStep : LyricsEditorIntent

    data class SyncNudgeLine(val lineIndex: Int, val deltaMs: Long) : LyricsEditorIntent

    data class SyncNudgeSegment(val lineIndex: Int, val segmentIndex: Int, val deltaMs: Long) :
        LyricsEditorIntent

    data object PreviewPlayPause : LyricsEditorIntent

    data class PreviewSeekTo(val positionMs: Long) : LyricsEditorIntent

    data class PreviewSeekBy(val deltaMs: Long) : LyricsEditorIntent

    data class PreviewSetSpeed(val speed: Float) : LyricsEditorIntent

    data object ToggleLoopActiveLine : LyricsEditorIntent

    data class SetOutputFormat(val format: LyricsFormat) : LyricsEditorIntent

    data class SetLrcOptions(val options: LrcExportOptions) : LyricsEditorIntent

    data class SetTapOffsetMs(val offsetMs: Int) : LyricsEditorIntent

    data object FindOnline : LyricsEditorIntent

    data class ImportText(val rawText: String) : LyricsEditorIntent

    data class ImportFromUri(val uri: String) : LyricsEditorIntent

    data class ExportToUri(val uri: String) : LyricsEditorIntent

    data object OpenPublishSheet : LyricsEditorIntent

    data object ClosePublishSheet : LyricsEditorIntent

    data object PublishToLrcLib : LyricsEditorIntent

    data object CancelPublish : LyricsEditorIntent

    data object SaveOrApply : LyricsEditorIntent
}

sealed interface LyricsEditorEffect {
    data object Close : LyricsEditorEffect
}

class LyricsEditorViewModel(
    private val ref: ContentRef,
    private val source: Source,
    private val returnToEditor: Boolean,
    private val loadTrack: LoadTrackUseCase,
    private val saveChanges: SaveTagChangesUseCase,
    private val restoreBackup: RestoreBackupUseCase,
    private val writeAccess: WriteAccess,
    private val findLyricsUseCase: FindLyricsUseCase,
    private val publishLyricsUseCase: PublishLyricsUseCase,
    private val lyricsTextFiles: LyricsTextFiles,
    private val bridge: LyricsEditorBridge,
    private val settingsRepository: SettingsRepository,
    private val previewPlayerFactory: AudioPreviewPlayerFactory,
    private val accents: ArtworkAccentSource,
    private val strings: StringProvider,
    private val analytics: Analytics,
    private val saveRecorder: SaveRecorder,
    private val dispatchers: AppDispatchers,
    private val savedState: SavedStateHandle,
) :
    BaseViewModel<LyricsEditorIntent, LyricsEditorState, LyricsEditorEffect>(
        LyricsEditorState(ref = ref, returnToEditor = returnToEditor)
    ) {

    private val previewPlayer: AudioPreviewPlayer = previewPlayerFactory.create()
    private val openedAt = TimeSource.Monotonic.markNow()
    private var lastSyncedStep: Pair<Int, Int>? = null
    private var publishJob: Job? = null
    private var initializedOptions = false

    init {
        previewPlayer.state
            .onEach { playback -> setState { copy(playback = playback) } }
            .launchIn(viewModelScope)

        settingsRepository.settings
            .onEach { settings ->
                setState {
                    val format =
                        if (!initializedOptions) settings.preferredLyricsFormat.toLyricsFormat()
                        else outputFormat
                    val lrcOpts =
                        if (!initializedOptions) settings.toLrcExportOptions() else lrcOptions
                    val tapOffset =
                        if (!initializedOptions) settings.lyricsTapOffsetMs else tapOffsetMs
                    initializedOptions = true
                    copy(
                        settings = settings,
                        outputFormat = format,
                        lrcOptions = lrcOpts,
                        tapOffsetMs = tapOffset,
                    )
                }
                refreshReviewArtifacts()
            }
            .launchIn(viewModelScope)

        load(restorePending = true)
    }

    /** Direct synchronous clock read for zero-latency touch-down Sync taps. */
    fun exactAudioPositionMs(): Long = previewPlayer.exactPositionMs()

    override fun onCleared() {
        previewPlayer.release()
        super.onCleared()
    }

    override fun handleIntent(intent: LyricsEditorIntent) {
        when (intent) {
            LyricsEditorIntent.Reload -> load(restorePending = false)
            is LyricsEditorIntent.SelectTab -> {
                if (
                    currentState.editInputMode == EditInputMode.Bulk &&
                        intent.tab != LyricsEditorTab.Edit
                ) {
                    commitBulkDraft()
                }
                setState { copy(activeTab = intent.tab) }
                if (intent.tab == LyricsEditorTab.Review) {
                    previewPlayer.setLoopRange(null)
                    setState { copy(loopActiveLine = false) }
                    refreshReviewArtifacts()
                }
            }

            is LyricsEditorIntent.SetEditInputMode -> {
                if (intent.mode == EditInputMode.Bulk) {
                    setState {
                        copy(
                            editInputMode = EditInputMode.Bulk,
                            bulkTextDraft = document.toPlainString(),
                        )
                    }
                } else {
                    commitBulkDraft()
                    setState { copy(editInputMode = EditInputMode.Lines, bulkTextDraft = null) }
                }
            }

            is LyricsEditorIntent.SetSyncGranularity -> {
                if (
                    intent.granularity == SyncGranularity.Words &&
                        currentState.document.type != LyricsType.WordSynced
                ) {
                    editDocument { LyricsDocumentEditor.convertType(it, LyricsType.WordSynced) }
                }
                setState {
                    copy(
                        syncGranularity = intent.granularity,
                        activeSegmentIndex = 0,
                    )
                }
            }

            is LyricsEditorIntent.SelectLine -> {
                val safe =
                    if (currentState.document.lines.isEmpty()) 0
                    else intent.index.coerceIn(currentState.document.lines.indices)
                setState { copy(activeLineIndex = safe, activeSegmentIndex = 0) }
                updateLoopRangeForActiveLine()
            }

            is LyricsEditorIntent.SelectSegment -> {
                val lineIdx =
                    intent.lineIndex.coerceIn(
                        0,
                        currentState.document.lines.lastIndex.coerceAtLeast(0),
                    )
                val segCount = currentState.document.lines.getOrNull(lineIdx)?.segments?.size ?: 0
                val segIdx = if (segCount == 0) 0 else intent.segmentIndex.coerceIn(0, segCount - 1)
                setState { copy(activeLineIndex = lineIdx, activeSegmentIndex = segIdx) }
                updateLoopRangeForActiveLine()
            }

            is LyricsEditorIntent.OpenSyllableEditor -> {
                if (currentState.document.type != LyricsType.WordSynced) {
                    editDocument { LyricsDocumentEditor.convertType(it, LyricsType.WordSynced) }
                }
                setState { copy(syllableEditorLineIndex = intent.lineIndex) }
            }

            LyricsEditorIntent.CloseSyllableEditor ->
                setState { copy(syllableEditorLineIndex = null) }

            is LyricsEditorIntent.OpenTimingDialog ->
                setState { copy(timingDialogLineIndex = intent.lineIndex) }

            LyricsEditorIntent.CloseTimingDialog -> setState { copy(timingDialogLineIndex = null) }

            is LyricsEditorIntent.ConvertType -> {
                editDocument { LyricsDocumentEditor.convertType(it, intent.type) }
                val updatedFormat =
                    when (intent.type) {
                        LyricsType.Plain -> LyricsFormat.Plain
                        LyricsType.LineSynced ->
                            if (
                                currentState.outputFormat == LyricsFormat.Plain ||
                                    currentState.outputFormat == LyricsFormat.EnhancedLrc
                            ) {
                                LyricsFormat.StandardLrc
                            } else {
                                currentState.outputFormat
                            }
                        LyricsType.WordSynced ->
                            if (
                                currentState.outputFormat == LyricsFormat.Plain ||
                                    currentState.outputFormat == LyricsFormat.StandardLrc
                            ) {
                                LyricsFormat.EnhancedLrc
                            } else {
                                currentState.outputFormat
                            }
                    }
                setState {
                    copy(
                        outputFormat = updatedFormat,
                        syncGranularity =
                            if (intent.type == LyricsType.WordSynced) SyncGranularity.Words
                            else SyncGranularity.Lines,
                        activeSegmentIndex = 0,
                    )
                }
                refreshReviewArtifacts()
            }

            is LyricsEditorIntent.SetInstrumental -> {
                editDocument { doc ->
                    doc.copy(metadata = doc.metadata.copy(instrumental = intent.instrumental))
                }
            }

            is LyricsEditorIntent.UpdateLineText ->
                editDocument { LyricsDocumentEditor.updateLineText(it, intent.index, intent.text) }

            is LyricsEditorIntent.InsertLine -> {
                editDocument { LyricsDocumentEditor.insertLine(it, intent.index, intent.text) }
                setState {
                    copy(
                        activeLineIndex =
                            intent.index.coerceIn(0, document.lines.lastIndex.coerceAtLeast(0)),
                        activeSegmentIndex = 0,
                    )
                }
            }

            is LyricsEditorIntent.DeleteLine -> {
                editDocument { LyricsDocumentEditor.deleteLine(it, intent.index) }
                setState {
                    copy(
                        activeLineIndex =
                            activeLineIndex.coerceIn(0, document.lines.lastIndex.coerceAtLeast(0)),
                        activeSegmentIndex = 0,
                    )
                }
            }

            is LyricsEditorIntent.DuplicateLine -> {
                editDocument { LyricsDocumentEditor.duplicateLine(it, intent.index) }
                setState {
                    copy(
                        activeLineIndex = (intent.index + 1).coerceAtMost(document.lines.lastIndex)
                    )
                }
            }

            is LyricsEditorIntent.SplitLine ->
                editDocument { LyricsDocumentEditor.splitLine(it, intent.index, intent.cursor) }

            is LyricsEditorIntent.MergeWithNext ->
                editDocument { LyricsDocumentEditor.mergeWithNext(it, intent.index) }

            is LyricsEditorIntent.MoveLine -> {
                editDocument { LyricsDocumentEditor.moveLine(it, intent.from, intent.to) }
                setState {
                    copy(
                        activeLineIndex =
                            intent.to.coerceIn(0, document.lines.lastIndex.coerceAtLeast(0))
                    )
                }
            }

            is LyricsEditorIntent.UpdateBulkText -> {
                setState { copy(bulkTextDraft = intent.rawText) }
                editDocument { LyricsDocumentEditor.replaceFromBulkText(it, intent.rawText) }
            }

            LyricsEditorIntent.ParseRawFromBulk -> {
                val raw = currentState.bulkTextDraft ?: return
                applyImportedText(raw)
                setState { copy(editInputMode = EditInputMode.Lines, bulkTextDraft = null) }
            }

            is LyricsEditorIntent.SplitSegment -> {
                val line = currentState.document.lines.getOrNull(intent.lineIndex) ?: return
                val seg = line.segments.getOrNull(intent.segmentIndex) ?: return
                var nextId = currentState.document.nextId()
                val (first, second) = LyricsTokenizer.splitSegment(seg, intent.splitAt) { nextId++ }
                val updated = line.segments.toMutableList()
                updated[intent.segmentIndex] = first
                updated.add(intent.segmentIndex + 1, second)
                editDocument {
                    LyricsDocumentEditor.updateLineSegments(it, intent.lineIndex, updated)
                }
            }

            is LyricsEditorIntent.MergeSegments -> {
                val line = currentState.document.lines.getOrNull(intent.lineIndex) ?: return
                val first = line.segments.getOrNull(intent.firstSegmentIndex) ?: return
                val second = line.segments.getOrNull(intent.firstSegmentIndex + 1) ?: return
                val merged = LyricsTokenizer.mergeSegments(first, second)
                val updated = line.segments.toMutableList()
                updated[intent.firstSegmentIndex] = merged
                updated.removeAt(intent.firstSegmentIndex + 1)
                editDocument {
                    LyricsDocumentEditor.updateLineSegments(it, intent.lineIndex, updated)
                }
            }

            is LyricsEditorIntent.AutoSplitSegment -> {
                val line = currentState.document.lines.getOrNull(intent.lineIndex) ?: return
                val seg = line.segments.getOrNull(intent.segmentIndex) ?: return
                val breaks = LyricsTokenizer.suggestSyllableBreaks(seg.text)
                if (breaks.isEmpty()) return
                var nextId = currentState.document.nextId()
                var current = seg
                val built = mutableListOf<com.bobbyesp.metadator.lyrics.api.LyricSegment>()
                var consumed = 0
                for (b in breaks) {
                    val localSplit = (b - consumed).coerceAtLeast(1)
                    if (localSplit >= current.text.trimEnd().length) break
                    val (left, right) =
                        LyricsTokenizer.splitSegment(current, localSplit) { nextId++ }
                    built += left
                    current = right
                    consumed += left.text.length
                }
                built += current
                val updated = line.segments.toMutableList()
                updated.removeAt(intent.segmentIndex)
                updated.addAll(intent.segmentIndex, built)
                editDocument {
                    LyricsDocumentEditor.updateLineSegments(it, intent.lineIndex, updated)
                }
            }

            is LyricsEditorIntent.UpdateLineTiming ->
                editDocument {
                    LyricsDocumentEditor.setLineTiming(
                        it,
                        intent.lineIndex,
                        intent.startMs,
                        intent.endMs,
                    )
                }

            is LyricsEditorIntent.UpdateSegmentTiming ->
                editDocument {
                    LyricsDocumentEditor.setSegmentTiming(
                        it,
                        intent.lineIndex,
                        intent.segmentIndex,
                        intent.startMs,
                        intent.endMs,
                    )
                }

            is LyricsEditorIntent.ClearLineTiming ->
                editDocument { LyricsDocumentEditor.clearLineTiming(it, intent.lineIndex) }

            is LyricsEditorIntent.ClearLineWordTimings ->
                editDocument { LyricsDocumentEditor.clearLineWordTimings(it, intent.lineIndex) }

            LyricsEditorIntent.ClearAllTimings ->
                editDocument { LyricsDocumentEditor.clearAllTimings(it) }

            is LyricsEditorIntent.ShiftTimestamps ->
                editDocument {
                    LyricsDocumentEditor.shiftAllTimestamps(
                        it,
                        intent.deltaMs,
                        intent.fromLineIndex,
                    )
                }

            LyricsEditorIntent.SortByTimestamp ->
                editDocument { LyricsDocumentEditor.sortByTimestamp(it) }

            LyricsEditorIntent.Undo -> undoDocument()
            LyricsEditorIntent.Redo -> redoDocument()

            LyricsEditorIntent.SyncTouchDown -> handleSyncTouchDown()
            is LyricsEditorIntent.SyncTouchUp -> handleSyncTouchUp(intent.heldMs)
            LyricsEditorIntent.SyncStepBack -> {
                previewPlayer.seekBy(-STEP_BACK_MS)
                val target = lastSyncedStep
                if (target != null) {
                    setState {
                        copy(activeLineIndex = target.first, activeSegmentIndex = target.second)
                    }
                    updateLoopRangeForActiveLine()
                }
            }

            LyricsEditorIntent.SyncSetEndAndAdvance -> handleSetEndAndAdvance()
            LyricsEditorIntent.SyncUndoLastStep -> {
                if (currentState.history.canUndo) {
                    undoDocument()
                    lastSyncedStep?.let { (l, s) ->
                        setState { copy(activeLineIndex = l, activeSegmentIndex = s) }
                    }
                }
            }

            is LyricsEditorIntent.SyncNudgeLine ->
                editDocument {
                    LyricsDocumentEditor.nudgeLine(it, intent.lineIndex, intent.deltaMs)
                }

            is LyricsEditorIntent.SyncNudgeSegment ->
                editDocument {
                    LyricsDocumentEditor.nudgeSegment(
                        it,
                        intent.lineIndex,
                        intent.segmentIndex,
                        intent.deltaMs,
                    )
                }

            LyricsEditorIntent.PreviewPlayPause -> previewPlayer.togglePlayPause()
            is LyricsEditorIntent.PreviewSeekTo -> previewPlayer.seekTo(intent.positionMs)
            is LyricsEditorIntent.PreviewSeekBy -> previewPlayer.seekBy(intent.deltaMs)
            is LyricsEditorIntent.PreviewSetSpeed -> previewPlayer.setSpeed(intent.speed)
            LyricsEditorIntent.ToggleLoopActiveLine -> {
                val next = !currentState.loopActiveLine
                setState { copy(loopActiveLine = next) }
                updateLoopRangeForActiveLine()
            }

            is LyricsEditorIntent.SetOutputFormat -> {
                setState { copy(outputFormat = intent.format) }
                refreshReviewArtifacts()
            }

            is LyricsEditorIntent.SetLrcOptions -> {
                setState { copy(lrcOptions = intent.options) }
                refreshReviewArtifacts()
            }

            is LyricsEditorIntent.SetTapOffsetMs -> {
                val clamped = intent.offsetMs.coerceIn(0, MAX_TAP_OFFSET_MS)
                setState { copy(tapOffsetMs = clamped) }
                launch {
                    settingsRepository.update { it.copy(lyricsTapOffsetMs = clamped) }
                }
            }

            LyricsEditorIntent.FindOnline -> findOnline()
            is LyricsEditorIntent.ImportText -> applyImportedText(intent.rawText)
            is LyricsEditorIntent.ImportFromUri -> importFromUri(intent.uri)
            is LyricsEditorIntent.ExportToUri -> exportToUri(intent.uri)
            LyricsEditorIntent.OpenPublishSheet -> {
                val errors = publishLyricsUseCase.validate(currentState.document)
                setState {
                    copy(publish = PublishUiState(open = true, progress = null, errors = errors))
                }
            }

            LyricsEditorIntent.ClosePublishSheet -> {
                publishJob?.cancel()
                setState { copy(publish = PublishUiState()) }
            }

            LyricsEditorIntent.PublishToLrcLib -> publishToLrcLib()
            LyricsEditorIntent.CancelPublish -> {
                publishJob?.cancel()
                setState { copy(publish = publish.copy(progress = null)) }
            }

            LyricsEditorIntent.SaveOrApply -> saveOrApply()
        }
    }

    private fun load(restorePending: Boolean) =
        launch(
            onError = {
                setState { copy(status = LyricsEditorStatus.Failed(it.message.orEmpty())) }
            }
        ) {
            setState { copy(status = LyricsEditorStatus.Loading) }
            when (val result = loadTrack(ref)) {
                is LoadTrackResult.Loaded -> {
                    val loaded = result.track
                    val tags = loaded.snapshot.tags
                    val fallbackMeta =
                        LyricsMetadata(
                            title =
                                tags.first(TagField.Title.key)?.takeIf { it.isNotBlank() }
                                    ?: loaded.track?.title
                                    ?: loaded.file?.displayName.orEmpty(),
                            artist =
                                tags[TagField.Artist.key].firstOrNull().orEmpty().ifBlank {
                                    loaded.track?.artist.orEmpty()
                                },
                            album = tags.first(TagField.Album.key) ?: loaded.track?.album,
                            durationMs =
                                loaded.audio?.durationMs?.takeIf { it > 0L }
                                    ?: loaded.track?.durationMs,
                        )
                    val handoff = if (returnToEditor) bridge.consumeEditorDraft(ref) else null
                    val baseText = handoff?.lyricsText ?: tags.first(TagField.Lyrics.key).orEmpty()
                    val baseMeta = handoff?.metadata ?: fallbackMeta
                    val baselineDoc = SongLyrics.parseToDocument(baseText, baseMeta)
                    val restoredDoc = if (restorePending) restorePendingDocument(baseMeta) else null
                    val activeDoc = restoredDoc ?: baselineDoc
                    val initialFormat =
                        settingsRepository.settings.first().preferredLyricsFormat.toLyricsFormat()
                    val detected = LyricsFormat.detect(baseText)
                    val resolvedFormat =
                        if (baseText.isNotBlank() && detected != LyricsFormat.Plain) detected
                        else initialFormat
                    val accent = loaded.snapshot.frontCover?.data?.let { accents.fromBytes(it) }
                    previewPlayer.load(ref)
                    setState {
                        copy(
                            status = LyricsEditorStatus.Ready,
                            loaded = loaded,
                            accentColor = accent,
                            baseline = baselineDoc,
                            history = LyricsEditHistory(current = activeDoc),
                            outputFormat = resolvedFormat,
                            syncGranularity =
                                if (activeDoc.type == LyricsType.WordSynced) SyncGranularity.Words
                                else SyncGranularity.Lines,
                            activeLineIndex = 0,
                            activeSegmentIndex = 0,
                        )
                    }
                    refreshReviewArtifacts()
                }

                LoadTrackResult.NotFound -> setState { copy(status = LyricsEditorStatus.NotFound) }
                LoadTrackResult.AccessDenied ->
                    setState { copy(status = LyricsEditorStatus.AccessDenied) }
                LoadTrackResult.Unsupported ->
                    setState { copy(status = LyricsEditorStatus.Unsupported) }
                is LoadTrackResult.Failed ->
                    setState { copy(status = LyricsEditorStatus.Failed(result.message)) }
            }
        }

    private fun handleSyncTouchDown() {
        val state = currentState
        val lines = state.document.lines
        if (lines.isEmpty()) return
        val lineIdx = state.activeLineIndex.coerceIn(lines.indices)
        val rawNow = previewPlayer.exactPositionMs()

        when (state.syncGranularity) {
            SyncGranularity.Lines -> {
                lastSyncedStep = lineIdx to 0
                editDocument {
                    LyricsDocumentEditor.stampLineStart(it, lineIdx, rawNow, state.tapOffsetMs)
                }
            }

            SyncGranularity.Words -> {
                var doc = state.document
                val line = doc.lines[lineIdx]
                if (line.segments.isEmpty()) {
                    var nextId = doc.nextId()
                    val tokens = LyricsTokenizer.tokenizeLine(line.text) { nextId++ }
                    doc = LyricsDocumentEditor.updateLineSegments(doc, lineIdx, tokens)
                    editDocument { doc }
                }
                val segCount = doc.lines[lineIdx].segments.size
                if (segCount == 0) return
                val segIdx = state.activeSegmentIndex.coerceIn(0, segCount - 1)
                lastSyncedStep = lineIdx to segIdx
                editDocument {
                    LyricsDocumentEditor.stampSegmentStart(
                        it,
                        lineIdx,
                        segIdx,
                        rawNow,
                        state.tapOffsetMs,
                    )
                }
            }
        }
    }

    private fun handleSyncTouchUp(heldMs: Long) {
        val state = currentState
        val lines = state.document.lines
        if (lines.isEmpty()) return
        val lineIdx = state.activeLineIndex.coerceIn(lines.indices)
        val rawNow = previewPlayer.exactPositionMs()

        when (state.syncGranularity) {
            SyncGranularity.Lines -> {
                if (heldMs >= HOLD_END_THRESHOLD_MS) {
                    editDocument {
                        LyricsDocumentEditor.stampLineEnd(it, lineIdx, rawNow, state.tapOffsetMs)
                    }
                }
                advanceToNextLine(lineIdx)
            }

            SyncGranularity.Words -> {
                val segCount = lines[lineIdx].segments.size
                if (segCount == 0) {
                    advanceToNextLine(lineIdx)
                    return
                }
                val segIdx = state.activeSegmentIndex.coerceIn(0, segCount - 1)
                if (heldMs >= HOLD_END_THRESHOLD_MS) {
                    editDocument {
                        LyricsDocumentEditor.stampSegmentEnd(
                            it,
                            lineIdx,
                            segIdx,
                            rawNow,
                            state.tapOffsetMs,
                        )
                    }
                }
                advanceToNextSegment(lineIdx, segIdx)
            }
        }
    }

    private fun handleSetEndAndAdvance() {
        val state = currentState
        val lines = state.document.lines
        if (lines.isEmpty()) return
        val lineIdx = state.activeLineIndex.coerceIn(lines.indices)
        val rawNow = previewPlayer.exactPositionMs()
        when (state.syncGranularity) {
            SyncGranularity.Lines -> {
                lastSyncedStep = lineIdx to 0
                editDocument {
                    LyricsDocumentEditor.stampLineEnd(it, lineIdx, rawNow, state.tapOffsetMs)
                }
                advanceToNextLine(lineIdx)
            }

            SyncGranularity.Words -> {
                val segCount = lines[lineIdx].segments.size
                val segIdx = state.activeSegmentIndex.coerceIn(0, (segCount - 1).coerceAtLeast(0))
                if (segCount > 0) {
                    lastSyncedStep = lineIdx to segIdx
                    editDocument {
                        LyricsDocumentEditor.stampSegmentEnd(
                            it,
                            lineIdx,
                            segIdx,
                            rawNow,
                            state.tapOffsetMs,
                        )
                    }
                    advanceToNextSegment(lineIdx, segIdx)
                } else {
                    advanceToNextLine(lineIdx)
                }
            }
        }
    }

    private fun advanceToNextLine(fromIndex: Int) {
        val lines = currentState.document.lines
        var next = fromIndex + 1
        while (next < lines.size && lines[next].text.isBlank()) next++
        if (next < lines.size) {
            setState { copy(activeLineIndex = next, activeSegmentIndex = 0) }
            updateLoopRangeForActiveLine()
        }
    }

    private fun advanceToNextSegment(lineIdx: Int, segIdx: Int) {
        val lines = currentState.document.lines
        val segCount = lines.getOrNull(lineIdx)?.segments?.size ?: 0
        if (segIdx + 1 < segCount) {
            setState { copy(activeSegmentIndex = segIdx + 1) }
        } else {
            advanceToNextLine(lineIdx)
        }
    }

    private fun updateLoopRangeForActiveLine() {
        val state = currentState
        if (!state.loopActiveLine) {
            previewPlayer.setLoopRange(null)
            return
        }
        val lines = state.document.lines
        val line =
            lines.getOrNull(state.activeLineIndex)
                ?: run {
                    previewPlayer.setLoopRange(null)
                    return
                }
        val start =
            line.startMs
                ?: run {
                    previewPlayer.setLoopRange(null)
                    return
                }
        val end =
            line.endMs
                ?: lines.getOrNull(state.activeLineIndex + 1)?.startMs?.takeIf { it > start }
                ?: (start + DEFAULT_LOOP_SPAN_MS)
        previewPlayer.setLoopRange(start..end.coerceAtLeast(start + 300L))
    }

    private fun commitBulkDraft() {
        val draft = currentState.bulkTextDraft ?: return
        editDocument { LyricsDocumentEditor.replaceFromBulkText(it, draft) }
    }

    private fun editDocument(transform: (LyricsDocument) -> LyricsDocument) {
        val updated = currentState.history.apply(transform)
        if (updated === currentState.history) return
        setState { copy(history = updated) }
        persistPendingDocument(updated.current)
        refreshReviewArtifacts()
    }

    private fun undoDocument() {
        val next = currentState.history.undo()
        if (next === currentState.history) return
        setState {
            copy(
                history = next,
                bulkTextDraft =
                    if (editInputMode == EditInputMode.Bulk) next.current.toPlainString() else null,
            )
        }
        persistPendingDocument(next.current)
        refreshReviewArtifacts()
    }

    private fun redoDocument() {
        val next = currentState.history.redo()
        if (next === currentState.history) return
        setState {
            copy(
                history = next,
                bulkTextDraft =
                    if (editInputMode == EditInputMode.Bulk) next.current.toPlainString() else null,
            )
        }
        persistPendingDocument(next.current)
        refreshReviewArtifacts()
    }

    private fun refreshReviewArtifacts() {
        val state = currentState
        val doc = state.document
        val format = state.outputFormat
        val lrcOpts = state.lrcOptions
        launch {
            val (diags, formatted) =
                withContext(dispatchers.default) {
                    val d = LyricsValidator.validate(doc, format)
                    val out = doc.serialize(format, lrcOpts)
                    d to out
                }
            if (
                currentState.document == doc &&
                    currentState.outputFormat == format &&
                    currentState.lrcOptions == lrcOpts
            ) {
                setState { copy(diagnostics = diags, formattedOutput = formatted) }
            }
        }
    }

    private fun findOnline() {
        val state = currentState
        val meta = state.document.metadata
        if (meta.title.isBlank() || meta.artist.isBlank()) {
            showMessage(UiMessage(strings.get(R.string.lyrics_editor_need_title_artist)))
            return
        }
        if (state.findingOnline) return
        launch(
            onError = {
                setState { copy(findingOnline = false) }
                showMessage(UiMessage(strings.get(R.string.lyrics_editor_find_failed)))
            }
        ) {
            setState { copy(findingOnline = true) }
            val result =
                findLyricsUseCase(
                    LyricsQuery(
                        title = meta.title,
                        artist = meta.artist,
                        album = meta.album,
                        durationMs = meta.durationMs,
                    )
                )
            setState { copy(findingOnline = false) }
            when (result) {
                is LyricsResult.Found -> {
                    val formatted =
                        formatLyricsForSettings(
                            lyrics = result.lyrics,
                            settings =
                                state.settings.copy(
                                    preferredLyricsFormat = state.settings.preferredLyricsFormat
                                ),
                            metadata = meta,
                        )
                    val raw = result.lyrics.lyricsfile ?: formatted
                    if (raw == null && result.lyrics.instrumental) {
                        editDocument { it.copy(metadata = it.metadata.copy(instrumental = true)) }
                        showMessage(
                            UiMessage(strings.get(R.string.lyrics_editor_found_instrumental))
                        )
                    } else if (raw != null) {
                        applyImportedText(raw)
                        showMessage(UiMessage(strings.get(R.string.lyrics_editor_found_online)))
                    } else {
                        showMessage(UiMessage(strings.get(R.string.lyrics_editor_not_found)))
                    }
                }

                LyricsResult.NotFound ->
                    showMessage(UiMessage(strings.get(R.string.lyrics_editor_not_found)))
                LyricsResult.Offline ->
                    showMessage(UiMessage(strings.get(R.string.lyrics_editor_offline)))
                is LyricsResult.Failed ->
                    showMessage(UiMessage(strings.get(R.string.lyrics_editor_find_failed)))
            }
        }
    }

    private fun applyImportedText(rawText: String) {
        val meta = currentState.document.metadata
        val detected = LyricsFormat.detect(rawText)
        val imported = SongLyrics.parseToDocument(rawText, meta)
        editDocument { imported }
        val targetFormat =
            when (detected) {
                LyricsFormat.Plain -> LyricsFormat.Plain
                else -> currentState.outputFormat.takeIf { it != LyricsFormat.Plain } ?: detected
            }
        setState {
            copy(
                activeLineIndex = 0,
                activeSegmentIndex = 0,
                outputFormat = targetFormat,
                syncGranularity =
                    if (imported.type == LyricsType.WordSynced) SyncGranularity.Words
                    else SyncGranularity.Lines,
            )
        }
    }

    private fun importFromUri(uri: String) = launch {
        val text = lyricsTextFiles.read(uri)
        if (text.isNullOrBlank()) {
            showMessage(UiMessage(strings.get(R.string.lyrics_editor_import_failed)))
            return@launch
        }
        applyImportedText(text)
        showMessage(UiMessage(strings.get(R.string.lyrics_editor_imported)))
    }

    private fun exportToUri(uri: String) = launch {
        val content =
            withContext(dispatchers.default) {
                currentState.document.serialize(currentState.outputFormat, currentState.lrcOptions)
            }
        val ok = lyricsTextFiles.write(uri, content)
        showMessage(
            UiMessage(
                strings.get(
                    if (ok) R.string.lyrics_editor_exported
                    else R.string.lyrics_editor_export_failed
                )
            )
        )
    }

    private fun publishToLrcLib() {
        val state = currentState
        if (state.publish.progress != null) return
        val doc = state.document
        val errors = publishLyricsUseCase.validate(doc)
        if (errors.isNotEmpty()) {
            setState { copy(publish = publish.copy(errors = errors)) }
            return
        }
        val started = TimeSource.Monotonic.markNow()
        val kind = doc.toAnalyticsKind()
        publishJob =
            launch(
                onError = {
                    setState { copy(publish = publish.copy(progress = null)) }
                    analytics.log(
                        AnalyticsEvent.LyricsPublish(
                            LyricsPublishResult.Failed,
                            kind,
                            started.elapsedNow(),
                        )
                    )
                    showMessage(UiMessage(strings.get(R.string.lyrics_publish_failed), long = true))
                }
            ) {
                val result =
                    publishLyricsUseCase(doc) { stage ->
                        setState { copy(publish = publish.copy(progress = stage)) }
                    }
                setState { copy(publish = publish.copy(progress = null)) }
                val outcomeWire =
                    when (result) {
                        PublishLyricsResult.Published -> LyricsPublishResult.Published
                        is PublishLyricsResult.ValidationError ->
                            LyricsPublishResult.ValidationError
                        is PublishLyricsResult.RateLimited -> LyricsPublishResult.RateLimited
                        PublishLyricsResult.Offline -> LyricsPublishResult.Offline
                        is PublishLyricsResult.Failed -> LyricsPublishResult.Failed
                    }
                analytics.log(AnalyticsEvent.LyricsPublish(outcomeWire, kind, started.elapsedNow()))
                when (result) {
                    PublishLyricsResult.Published -> {
                        setState { copy(publish = PublishUiState()) }
                        showMessage(UiMessage(strings.get(R.string.lyrics_publish_success)))
                    }

                    is PublishLyricsResult.ValidationError ->
                        showMessage(
                            UiMessage(
                                strings.get(
                                    R.string.lyrics_publish_validation_failed,
                                    result.message,
                                ),
                                long = true,
                            )
                        )

                    is PublishLyricsResult.RateLimited ->
                        showMessage(
                            UiMessage(
                                strings.get(R.string.lyrics_publish_rate_limited),
                                long = true,
                            )
                        )

                    PublishLyricsResult.Offline ->
                        showMessage(UiMessage(strings.get(R.string.lyrics_editor_offline)))

                    is PublishLyricsResult.Failed ->
                        showMessage(
                            UiMessage(
                                strings.get(R.string.lyrics_publish_failed_reason, result.message),
                                long = true,
                            )
                        )
                }
            }
    }

    private fun saveOrApply() {
        val state = currentState
        if (state.saving) return
        if (state.editInputMode == EditInputMode.Bulk) commitBulkDraft()
        val currentDoc = currentState.document
        val formatted = currentDoc.serialize(currentState.outputFormat, currentState.lrcOptions)

        if (returnToEditor) {
            clearPendingDocument()
            bridge.deliverToEditor(ref, formatted)
            sendEffect(LyricsEditorEffect.Close)
            return
        }

        launch(
            onError = {
                setState { copy(saving = false) }
                showMessage(
                    UiMessage(
                        strings.get(R.string.lyrics_editor_save_failed, it.message.orEmpty()),
                        long = true,
                    )
                )
            }
        ) {
            setState { copy(saving = true) }
            val access =
                if (writeAccess.canWrite(listOf(ref))) AccessResult.Granted
                else writeAccess.request(listOf(ref))
            if (access != AccessResult.Granted) {
                setState { copy(saving = false) }
                val msg =
                    if (access == AccessResult.ReadOnly) R.string.lyrics_editor_read_only
                    else R.string.lyrics_editor_write_denied
                showMessage(UiMessage(strings.get(msg), long = true))
                return@launch
            }
            val fields =
                if (formatted.isBlank()) mapOf(TagField.Lyrics.key to emptyList())
                else lyricsTagFields(formatted)
            val outcome = saveChanges(ref, TagChanges(fields = fields))
            reportSave(outcome, currentDoc, currentState.outputFormat)
            when (outcome) {
                is SaveOutcome.Saved -> {
                    clearPendingDocument()
                    val savedSaves = settingsRepository.settings.first().successfulSaves
                    saveRecorder.record(
                        kind = SaveKind.LyricsEditor,
                        songs = 1,
                        previousSaves = savedSaves,
                    )
                    analytics.log(
                        AnalyticsEvent.FieldSave(
                            Field.Lyrics,
                            ValueOrigin.LyricsEditor,
                            SaveKind.LyricsEditor,
                        )
                    )
                    settingsRepository.update { it.copy(successfulSaves = it.successfulSaves + 1) }
                    bridge.notifyFileSaved(ref)
                    setState { copy(saving = false, baseline = currentDoc) }
                    showMessage(
                        UiMessage(
                            text = strings.get(R.string.lyrics_editor_saved),
                            actionLabel = strings.get(R.string.lyrics_editor_undo_save),
                            onAction = { undoSavedFile(outcome.backupId) },
                        )
                    )
                }

                SaveOutcome.NothingToSave -> {
                    setState { copy(saving = false, baseline = currentDoc) }
                    showMessage(UiMessage(strings.get(R.string.lyrics_editor_nothing_changed)))
                }

                SaveOutcome.NeedsAccess -> {
                    setState { copy(saving = false) }
                    showMessage(
                        UiMessage(strings.get(R.string.lyrics_editor_write_denied), long = true)
                    )
                }

                SaveOutcome.Refused -> {
                    setState { copy(saving = false) }
                    showMessage(
                        UiMessage(strings.get(R.string.lyrics_editor_write_refused), long = true)
                    )
                }

                SaveOutcome.FileGone -> {
                    setState { copy(saving = false) }
                    showMessage(
                        UiMessage(strings.get(R.string.lyrics_editor_file_gone), long = true)
                    )
                }

                SaveOutcome.Unsupported -> {
                    setState { copy(saving = false) }
                    showMessage(
                        UiMessage(strings.get(R.string.lyrics_editor_unsupported), long = true)
                    )
                }

                is SaveOutcome.Failed -> {
                    setState { copy(saving = false) }
                    showMessage(
                        UiMessage(
                            strings.get(R.string.lyrics_editor_save_failed, outcome.message),
                            long = true,
                        )
                    )
                }
            }
        }
    }

    private fun undoSavedFile(backupId: com.bobbyesp.metadator.tags.api.BackupId) = launch {
        val access =
            if (writeAccess.canWrite(listOf(ref))) AccessResult.Granted
            else writeAccess.request(listOf(ref))
        val outcome =
            if (access == AccessResult.Granted) restoreBackup(backupId)
            else RestoreOutcome.NeedsAccess
        if (outcome is RestoreOutcome.Restored) {
            bridge.notifyFileSaved(ref)
            load(restorePending = false)
            showMessage(UiMessage(strings.get(R.string.lyrics_editor_undone)))
        } else {
            showMessage(UiMessage(strings.get(R.string.lyrics_editor_undo_failed)))
        }
    }

    private fun reportSave(outcome: SaveOutcome, doc: LyricsDocument, format: LyricsFormat) {
        val res =
            when (outcome) {
                is SaveOutcome.Saved ->
                    if (outcome.notStored.isEmpty() && !outcome.coverNotStored) SaveResult.Saved
                    else SaveResult.PartlyStored
                SaveOutcome.NothingToSave -> SaveResult.Saved
                SaveOutcome.NeedsAccess -> SaveResult.AccessDenied
                SaveOutcome.Refused -> SaveResult.Refused
                SaveOutcome.FileGone -> SaveResult.FileGone
                SaveOutcome.Unsupported -> SaveResult.Unsupported
                is SaveOutcome.Failed ->
                    if (outcome.restored) SaveResult.FailedRestored else SaveResult.Failed
            }
        analytics.log(
            AnalyticsEvent.LyricsEditorSave(
                result = res,
                source = source,
                kind = doc.toAnalyticsKind(),
                lyricsFormat = format.toWire(),
                duration = openedAt.elapsedNow(),
            )
        )
    }

    private fun persistPendingDocument(doc: LyricsDocument) {
        val yaml = Lyricsfile.write(doc)
        // Guard against Android's 1 MB Binder transaction limit.
        savedState[KEY_DRAFT_YAML] = if (yaml.length <= MAX_SAVED_STATE_CHARS) yaml else null
    }

    private fun restorePendingDocument(fallbackMeta: LyricsMetadata): LyricsDocument? {
        val raw = savedState.get<String>(KEY_DRAFT_YAML) ?: return null
        return when (val parsed = Lyricsfile.parse(raw)) {
            is LyricsfileParseResult.Success ->
                parsed.document.copy(
                    metadata =
                        parsed.document.metadata.copy(
                            title = parsed.document.metadata.title.ifBlank { fallbackMeta.title },
                            artist =
                                parsed.document.metadata.artist.ifBlank { fallbackMeta.artist },
                            album = parsed.document.metadata.album ?: fallbackMeta.album,
                            durationMs =
                                parsed.document.metadata.durationMs ?: fallbackMeta.durationMs,
                        )
                )
            is LyricsfileParseResult.Failure -> null
        }
    }

    private fun clearPendingDocument() {
        savedState[KEY_DRAFT_YAML] = null
    }

    private companion object {
        const val KEY_DRAFT_YAML = "lyrics_draft_yaml"
        const val MAX_SAVED_STATE_CHARS = 250_000
        const val STEP_BACK_MS = 2_000L
        const val HOLD_END_THRESHOLD_MS = 220L
        const val DEFAULT_LOOP_SPAN_MS = 4_000L
        const val MAX_TAP_OFFSET_MS = 300
    }
}

private fun LyricsDocument.toAnalyticsKind(): LyricsKind =
    when {
        metadata.instrumental || !hasContent -> LyricsKind.None
        type == LyricsType.WordSynced -> LyricsKind.WordSynced
        type == LyricsType.LineSynced -> LyricsKind.LineSynced
        else -> LyricsKind.Plain
    }

private fun LyricsFormat.toWire(): LyricsFormatWire =
    when (this) {
        LyricsFormat.Plain -> LyricsFormatWire.Plain
        LyricsFormat.StandardLrc -> LyricsFormatWire.StandardLrc
        LyricsFormat.EnhancedLrc -> LyricsFormatWire.EnhancedLrc
        LyricsFormat.Ttml -> LyricsFormatWire.Ttml
        LyricsFormat.Lyricsfile -> LyricsFormatWire.Lyricsfile
    }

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
import com.bobbyesp.metadator.core.domain.batch.BatchEdit
import com.bobbyesp.metadator.core.domain.batch.BatchItem
import com.bobbyesp.metadator.core.domain.batch.BatchProgress
import com.bobbyesp.metadator.core.domain.batch.BatchRunner
import com.bobbyesp.metadator.core.domain.batch.BatchSummary
import com.bobbyesp.metadator.core.domain.batch.FieldTransform
import com.bobbyesp.metadator.core.domain.batch.FileNamePattern
import com.bobbyesp.metadator.core.domain.batch.TrackNumbering
import com.bobbyesp.metadator.core.domain.batch.numberingOrder
import com.bobbyesp.metadator.core.domain.batch.summarize
import com.bobbyesp.metadator.core.domain.editor.Position
import com.bobbyesp.metadator.core.domain.editor.withMultiValueMode
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.core.model.WriteCacheRecommendation
import com.bobbyesp.metadator.core.model.WriteMode
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.AudioFileInfo
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.library.api.WriteAccess
import com.bobbyesp.metadator.tags.api.ArtworkChange
import com.bobbyesp.metadator.tags.api.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.PictureType
import com.bobbyesp.metadator.tags.api.TagField
import com.bobbyesp.metadator.tags.api.TagMap
import com.bobbyesp.metadator.tags.api.TagReadResult
import com.bobbyesp.metadator.tags.api.TagReader
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** Distinct tag value paired with how many selected songs share it. */
data class ValueCount(val values: List<String>, val songs: Int)

/** Aggregate state of a tag field across the selection, whether shared, mixed, or empty. */
sealed interface CommonValue {
    data class Same(val values: List<String>) : CommonValue

    /** [top] holds the most frequent values while [distinct] counts all unique non-empty values. */
    data class Mixed(val distinct: Int, val top: List<ValueCount>, val empty: Int) : CommonValue

    data object Empty : CommonValue
}

/**
 * Loaded file entry for the batch editor. [tags] omits lyrics and oversized values so large batches
 * do not hold unused blobs in memory; saving rereads the full file so nothing is lost.
 */
data class BatchFile(
    val item: BatchItem,
    val title: String,
    val artist: String?,
    val artwork: String?,
    val tags: TagMap,
) {
    val key: String
        get() = item.ref.uri
}

/** Header summary computed for the loaded batch selection. */
data class BatchOverview(
    val albums: Int = 0,
    val artists: Int = 0,
    /** File extensions paired with song counts, ordered most common first. */
    val formats: List<Pair<String, Int>> = emptyList(),
    /** Up to three distinct album covers representing the selection. */
    val covers: List<String> = emptyList(),
    /** Cover URI used for dynamic accent theming, populated only when all songs share one album. */
    val accentCover: String? = null,
)

enum class BatchStage {
    Edit,
    Review,
}

enum class ReviewFilter {
    Changing,
    Unchanged,
    All,
}

/** Review list entry where [index] is the song's write order, or -1 when excluded. */
data class ReviewRow(val file: BatchFile, val index: Int, val changes: Boolean?)

/** Active batch tool configurations, where a null field disables that tool. */
data class BatchTools(
    val numbering: TrackNumbering? = null,
    val disc: Position? = null,
    val usePattern: Boolean = false,
    val pattern: String = FileNamePattern.Suggestions.first(),
    val cleanUp: FieldTransform.CleanUp? = null,
    val findReplace: FieldTransform.FindReplace? = null,
    val copyField: FieldTransform.CopyField? = null,
    val changeCase: FieldTransform.ChangeCase? = null,
) {
    val fileNamePattern: FileNamePattern?
        get() = FileNamePattern(pattern).takeIf { usePattern && it.isValid }

    /**
     * Active transforms in execution order (clean up, find/replace, copy, then case) so copied
     * values are also cased.
     */
    val transforms: List<FieldTransform>
        get() = listOfNotNull(cleanUp, findReplace, copyField, changeCase)
}

data class BatchState(
    val loading: Boolean = true,
    val read: Int = 0,
    val total: Int = 0,
    /** Display names of unreadable files omitted from the batch. */
    val unreadable: List<String> = emptyList(),
    val files: List<BatchFile> = emptyList(),
    val overview: BatchOverview = BatchOverview(),
    val common: Map<String, CommonValue> = emptyMap(),
    /** Pending field overrides; omitted keys preserve each file's existing value. */
    val edits: Map<String, List<String>> = emptyMap(),
    /** User-added custom tag keys beyond the standard offered fields. */
    val customKeys: List<String> = emptyList(),
    val cover: ArtworkChange = ArtworkChange.Unchanged,
    val tools: BatchTools = BatchTools(),
    /** URIs of songs excluded from the batch write. */
    val excluded: Set<String> = emptySet(),
    /** Included songs sorted in the order used for track numbering and writing. */
    val targets: List<BatchFile> = emptyList(),
    val summary: BatchSummary? = null,
    val reviewFilter: ReviewFilter = ReviewFilter.All,
    /**
     * Pre-filtered review rows built off the main thread so composition never scans thousands of
     * files.
     */
    val reviewRows: List<ReviewRow> = emptyList(),
    val stage: BatchStage = BatchStage.Edit,
    val progress: BatchProgress? = null,
    val separator: String = "; ",
    val colorFromCover: Boolean = true,
    val writeMode: WriteMode = WriteMode.Safe,
    val writeCacheLimitMb: Int = UserSettings.DEFAULT_WRITE_CACHE_MB,
    val cacheRecommendation: WriteCacheRecommendation =
        WriteCacheRecommendation.forLibrary(emptyList()),
    val showWriteModeGuide: Boolean = false,
) {
    val edit: BatchEdit =
        BatchEdit(
            fields = edits,
            artwork = cover,
            numbering = tools.numbering,
            fileNamePattern = tools.fileNamePattern,
            transforms = tools.transforms,
            disc = tools.disc,
        )

    val hasChanges: Boolean
        get() = !edit.isEmpty

    val canApply: Boolean
        get() = hasChanges && targets.isNotEmpty() && progress?.isRunning != true

    /** All displayed field keys, standard fields first followed by custom keys. */
    val fieldKeys: List<String>
        get() = BatchViewModel.FieldGroups.flatMap { it.fields }.map { it.key } + customKeys
}

sealed interface BatchIntent {
    data class SetField(val key: String, val values: List<String>) : BatchIntent

    data class ResetField(val key: String) : BatchIntent

    data class AddCustomKey(val key: String) : BatchIntent

    data class SetCoverFromUri(val uri: String) : BatchIntent

    data object RemoveCovers : BatchIntent

    data object KeepCovers : BatchIntent

    data class SetTools(val tools: BatchTools) : BatchIntent

    data class SetExcluded(val key: String, val excluded: Boolean) : BatchIntent

    data class IncludeAll(val included: Boolean) : BatchIntent

    data object ResetAll : BatchIntent

    data class ShowStage(val stage: BatchStage) : BatchIntent

    data class SetReviewFilter(val filter: ReviewFilter) : BatchIntent

    data object Apply : BatchIntent

    data object Cancel : BatchIntent

    data object UndoAll : BatchIntent

    data object Dismiss : BatchIntent

    data class ConfirmWriteModeGuide(val mode: WriteMode, val cacheLimitMb: Int) : BatchIntent

    data object DismissWriteModeGuide : BatchIntent
}

sealed interface BatchEffect {
    data object Close : BatchEffect
}

class BatchViewModel(
    refs: List<String>,
    private val source: Source,
    private val reader: TagReader,
    private val library: AudioLibrary,
    private val fileInfo: AudioFileInfo,
    private val runner: BatchRunner,
    private val restore: RestoreBackupUseCase,
    private val writeAccess: WriteAccess,
    private val settings: SettingsRepository,
    private val images: CoverReader,
    private val strings: StringProvider,
    private val reporter: BatchReporter,
    private val dispatchers: AppDispatchers,
    private val savedState: SavedStateHandle,
) : BaseViewModel<BatchIntent, BatchState, BatchEffect>(BatchState(total = refs.distinct().size)) {

    private val refs: List<String> = refs.distinct()

    private var summaryJob: Job? = null
    private var applyJob: Job? = null

    /**
     * Stable session ID for cache files (such as a picked cover) that must survive process death.
     */
    private val session: String =
        savedState.get<String>(KEY_SESSION)
            ?: UUID.randomUUID().toString().also { savedState[KEY_SESSION] = it }

    /** Maps each song URI to its index in [refs] so excluded songs are saved as compact indices. */
    private val positions: Map<String, Int> by lazy {
        HashMap<String, Int>(refs.size * 2).also { map ->
            refs.forEachIndexed { index, uri -> map.putIfAbsent(uri, index) }
        }
    }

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
                        images.keep(session, image.first)
                        savedState[KEY_COVER] = "$COVER_REPLACE${image.second}"
                        refreshSummary(debounce = false)
                    }
                }

            BatchIntent.RemoveCovers -> {
                setState { copy(cover = ArtworkChange.Remove) }
                forgetCover(COVER_REMOVE)
                refreshSummary(debounce = false)
            }

            BatchIntent.KeepCovers -> {
                setState { copy(cover = ArtworkChange.Unchanged) }
                forgetCover(null)
                refreshSummary(debounce = false)
            }

            is BatchIntent.SetTools -> {
                val reorder = intent.tools.numbering?.order != currentState.tools.numbering?.order
                setState { copy(tools = intent.tools) }
                savedState[KEY_TOOLS] = BatchToolsCodec.encode(intent.tools)
                if (reorder) retarget() else refreshSummary(debounce = true)
            }

            is BatchIntent.SetExcluded -> {
                setState {
                    val updatedExcluded =
                        if (intent.excluded) excluded + intent.key else excluded - intent.key
                    val updatedTargets =
                        when {
                            intent.excluded -> targets.filterNot { it.key == intent.key }
                            tools.numbering?.order == null ->
                                files.filter { it.key !in updatedExcluded }
                            else -> targets
                        }
                    copy(excluded = updatedExcluded, targets = updatedTargets)
                }
                persistExcluded()
                retarget()
            }

            is BatchIntent.IncludeAll -> {
                setState {
                    val updatedExcluded =
                        if (intent.included) emptySet() else files.map { it.key }.toSet()
                    val updatedTargets =
                        when {
                            !intent.included -> emptyList()
                            tools.numbering?.order == null -> files
                            else -> targets
                        }
                    copy(excluded = updatedExcluded, targets = updatedTargets)
                }
                persistExcluded()
                retarget()
            }

            BatchIntent.ResetAll -> {
                setState {
                    copy(
                        edits = emptyMap(),
                        cover = ArtworkChange.Unchanged,
                        tools = BatchTools(pattern = tools.pattern),
                        excluded = emptySet(),
                        targets = files,
                    )
                }
                forgetCover(null)
                persistPending()
                retarget()
            }

            is BatchIntent.ShowStage -> {
                savedState[KEY_STAGE] = intent.stage.name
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
                clearPending()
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
        persistPending()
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
        persistPending()
    }

    private fun load() =
        launch(onError = { setState { copy(loading = false) } }) {
            val gate = Semaphore(PARALLEL_READS)
            val done = AtomicInteger()
            val unreadable = java.util.Collections.synchronizedList(mutableListOf<String>())
            val files = coroutineScope {
                refs
                    .map { uri ->
                        async {
                            gate.withPermit {
                                val file = read(uri) { unreadable += it }
                                val read = done.incrementAndGet()
                                if (read % PROGRESS_STEP == 0) setState { copy(read = read) }
                                file
                            }
                        }
                    }
                    .awaitAll()
                    .filterNotNull()
            }
            val (overview, common, recommendation) =
                withContext(dispatchers.default) {
                    val tracks = runCatching {
                        library.observeTracks().first()
                    }
                        .getOrDefault(emptyList())
                    Triple(
                        overviewOf(files),
                        (currentState.fieldKeys).associateWith { commonValue(files, it) },
                        WriteCacheRecommendation.forLibrary(tracks),
                    )
                }
            setState {
                copy(
                    loading = false,
                    read = refs.size,
                    files = files,
                    unreadable = unreadable.toList(),
                    overview = overview,
                    common = common,
                    cacheRecommendation = recommendation,
                )
            }
            retarget()
        }

    private suspend fun read(uri: String, onUnreadable: (String) -> Unit): BatchFile? {
        val ref = ContentRef(uri)
        val track = library.findByRef(ref)
        val name =
            track?.displayName ?: fileInfo.describe(ref)?.displayName ?: uri.substringAfterLast('/')
        val tags =
            (reader.read(ref, includePictures = false) as? TagReadResult.Success)?.snapshot?.tags
        if (tags == null) {
            onUnreadable(name)
            return null
        }
        return BatchFile(
            item = BatchItem(ref, name),
            title = tags.first(TagField.Title.key) ?: track?.title ?: name,
            artist = tags[TagField.Artist.key].joinToString().ifEmpty { track?.artist },
            artwork = track?.artworkRef?.uri,
            tags = tags.slim(),
        )
    }

    /** Rebuilds the ordered target list, summary, and pre-filtered review rows off Main. */
    private fun retarget() {
        summaryJob?.cancel()
        summaryJob = viewModelScope.launch {
            val state = currentState
            val targets =
                withContext(dispatchers.default) {
                    val included = state.files.filter { it.key !in state.excluded }
                    val order = state.tools.numbering?.order
                    if (order == null) included
                    else numberingOrder(included, order, { it.item.displayName }, { it.tags })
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
            if (debounce) delay(SUMMARY_DEBOUNCE_MS)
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
            clearPending()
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

    // Persist pending edits, tools, stage, exclusions, and cover across process death. Picked
    // covers are stored on disk because they exceed Bundle limits, and exclusions are saved as
    // indices into refs so large selections stay small.

    private fun persistPending() {
        val state = currentState
        savedState[KEY_EDITS] =
            if (state.edits.isEmpty()) null else Json.encodeToString(editsSerializer, state.edits)
        savedState[KEY_CUSTOM] = state.customKeys.ifEmpty { null }?.let { ArrayList(it) }
        savedState[KEY_TOOLS] = BatchToolsCodec.encode(state.tools)
    }

    private fun persistExcluded() {
        val excluded = currentState.excluded
        savedState[KEY_EXCLUDED] =
            if (excluded.isEmpty()) null
            else excluded.mapNotNull { positions[it] }.sorted().toIntArray()
    }

    private fun forgetCover(mode: String?) {
        savedState[KEY_COVER] = mode
        images.forget(session)
    }

    private fun restorePending() {
        val edits =
            savedState.get<String>(KEY_EDITS)?.let {
                runCatching { Json.decodeFromString(editsSerializer, it) }.getOrNull()
            }
        val custom = savedState.get<ArrayList<String>>(KEY_CUSTOM)
        val tools = savedState.get<String>(KEY_TOOLS)?.let(BatchToolsCodec::decode)
        val excluded =
            savedState.get<IntArray>(KEY_EXCLUDED)?.asList()?.mapNotNullTo(mutableSetOf()) {
                refs.getOrNull(it)
            }
        val stage =
            savedState.get<String>(KEY_STAGE)?.let { name ->
                BatchStage.entries.firstOrNull { it.name == name }
            }
        setState {
            copy(
                edits = edits.orEmpty(),
                customKeys = custom.orEmpty(),
                tools = tools ?: this.tools,
                excluded = excluded.orEmpty(),
                stage = stage ?: this.stage,
                cover =
                    if (savedState.get<String>(KEY_COVER) == COVER_REMOVE) ArtworkChange.Remove
                    else cover,
            )
        }
        val mime = savedState.get<String>(KEY_COVER)?.removePrefix(COVER_REPLACE)
        if (savedState.get<String>(KEY_COVER)?.startsWith(COVER_REPLACE) == true && mime != null) {
            launch {
                val bytes = images.kept(session)
                if (bytes == null) {
                    // Drop the pending cover flag if Android evicted the cached image file.
                    savedState[KEY_COVER] = null
                    return@launch
                }
                val picture = EmbeddedPicture(bytes, mime, type = PictureType.FrontCover)
                setState { copy(cover = ArtworkChange.Replace(picture)) }
                refreshSummary(debounce = false)
            }
        }
    }

    private fun clearPending() {
        listOf(KEY_EDITS, KEY_CUSTOM, KEY_TOOLS, KEY_EXCLUDED, KEY_STAGE).forEach {
            savedState[it] = null
        }
        forgetCover(null)
    }

    override fun onCleared() {
        images.forget(session)
        super.onCleared()
    }

    companion object {
        data class FieldGroup(val title: Int, val fields: List<TagField>)

        /**
         * Standard field groups suitable for multi-track editing, omitting per-track fields like
         * title, track number, and lyrics.
         */
        val FieldGroups =
            listOf(
                FieldGroup(
                    R.string.batch_group_album,
                    listOf(
                        TagField.Album,
                        TagField.AlbumArtist,
                        TagField.Date,
                        TagField.Genre,
                        TagField.Label,
                        TagField.Copyright,
                    ),
                ),
                FieldGroup(
                    R.string.batch_group_credits,
                    listOf(
                        TagField.Artist,
                        TagField.Composer,
                        TagField.Lyricist,
                        TagField.Conductor,
                        TagField.Performer,
                        TagField.Remixer,
                    ),
                ),
                FieldGroup(R.string.batch_group_more, listOf(TagField.Grouping, TagField.Comment)),
            )

        /**
         * Fields available to text transformation tools, including titles alongside the offered
         * groups.
         */
        val ToolFields: List<TagField> = listOf(TagField.Title) + FieldGroups.flatMap { it.fields }

        private const val PARALLEL_READS = 4
        private const val PROGRESS_STEP = 8
        private const val SUMMARY_DEBOUNCE_MS = 250L
        private const val TOP_VALUES = 8
        private const val MAX_KEPT_LENGTH = 2_048

        private const val KEY_EDITS = "batch_edits"
        private const val KEY_CUSTOM = "batch_custom_keys"
        private const val KEY_TOOLS = "batch_tools"
        private const val KEY_EXCLUDED = "batch_excluded"
        private const val KEY_STAGE = "batch_stage"
        private const val KEY_COVER = "batch_cover"
        private const val KEY_SESSION = "batch_session"
        private const val COVER_REMOVE = "remove"
        private const val COVER_REPLACE = "replace:"

        private val editsSerializer =
            MapSerializer(String.serializer(), ListSerializer(String.serializer()))

        private fun TagMap.slim(): TagMap =
            TagMap.of(
                toMap().filter { (key, values) ->
                    key != TagField.Lyrics.key && values.sumOf { it.length } <= MAX_KEPT_LENGTH
                }
            )

        internal fun commonValue(files: List<BatchFile>, key: String): CommonValue {
            val counts = HashMap<List<String>, Int>()
            files.forEach { file ->
                val values = file.tags[key]
                counts[values] = (counts[values] ?: 0) + 1
            }
            val empty = counts[emptyList()] ?: 0
            return when {
                counts.isEmpty() || (counts.size == 1 && empty > 0) -> CommonValue.Empty
                counts.size == 1 -> CommonValue.Same(counts.keys.single())
                else ->
                    CommonValue.Mixed(
                        distinct = counts.size - (if (empty > 0) 1 else 0),
                        top =
                            counts.entries
                                .filter { it.key.isNotEmpty() }
                                .sortedByDescending { it.value }
                                .take(TOP_VALUES)
                                .map { ValueCount(it.key, it.value) },
                        empty = empty,
                    )
            }
        }

        internal fun overviewOf(files: List<BatchFile>): BatchOverview {
            val albums = files.groupBy { it.tags.first(TagField.Album.key) }
            val artists =
                files
                    .map {
                        it.tags.first(TagField.AlbumArtist.key)
                            ?: it.tags.first(TagField.Artist.key)
                    }
                    .filterNotNull()
                    .toSet()
            val formats =
                files
                    .groupingBy { it.item.extension?.uppercase() ?: "?" }
                    .eachCount()
                    .entries
                    .sortedByDescending { it.value }
                    .map { it.key to it.value }
            val covers =
                albums.values
                    .sortedByDescending { it.size }
                    .mapNotNull { songs -> songs.firstNotNullOfOrNull { it.artwork } }
                    .distinct()
                    .take(3)
            return BatchOverview(
                albums = albums.keys.count { it != null },
                artists = artists.size,
                formats = formats,
                covers = covers,
                accentCover =
                    if (albums.size == 1 && albums.keys.single() != null) covers.firstOrNull()
                    else null,
            )
        }

        internal fun buildReviewRows(
            targets: List<BatchFile>,
            files: List<BatchFile>,
            excluded: Set<String>,
            summary: BatchSummary?,
            filter: ReviewFilter,
        ): List<ReviewRow> {
            val targetRows =
                targets
                    .filter { it.key !in excluded }
                    .mapIndexed { index, file ->
                        ReviewRow(file, index, summary?.changed?.getOrNull(index))
                    }
            val targetKeys = targetRows.mapTo(HashSet(targetRows.size)) { it.file.key }
            val excludedRows =
                if (excluded.isEmpty()) emptyList()
                else
                    files
                        .filter { it.key in excluded && it.key !in targetKeys }
                        .map { ReviewRow(it, -1, null) }
            return when (filter) {
                ReviewFilter.Changing -> targetRows.filter { it.changes != false }
                ReviewFilter.Unchanged -> targetRows.filter { it.changes == false } + excludedRows
                ReviewFilter.All -> targetRows + excludedRows
            }
        }
    }
}

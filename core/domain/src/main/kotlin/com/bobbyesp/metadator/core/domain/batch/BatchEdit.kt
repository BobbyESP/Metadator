/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.batch

import com.bobbyesp.metadator.core.domain.editor.Position
import com.bobbyesp.metadator.core.domain.editor.TrackPositions
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.tags.api.backup.BackupId
import com.bobbyesp.metadator.tags.api.backup.BatchId
import com.bobbyesp.metadator.tags.api.backup.TagBackupStore
import com.bobbyesp.metadator.tags.api.model.ArtworkChange
import com.bobbyesp.metadator.tags.api.model.TagChanges
import com.bobbyesp.metadator.tags.api.model.TagField
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A file in a batch, pairing its [ref] with its [displayName] for patterns and reporting. */
data class BatchItem(val ref: ContentRef, val displayName: String) {
    val extension: String?
        get() = displayName.substringAfterLast('.', "").lowercase().ifEmpty { null }
}

/** One edit applied to every file of a batch. */
data class BatchEdit(
    /** Set on every file. An empty list removes the field. */
    val fields: Map<String, List<String>> = emptyMap(),
    val artwork: ArtworkChange = ArtworkChange.Unchanged,
    /** Numbers the files in the order given. */
    val numbering: TrackNumbering? = null,
    /**
     * Extracts fields from each file's name first so later fields and transforms see those values.
     */
    val fileNamePattern: FileNamePattern? = null,
    /** Applied in order after [fields], on each file's values at the moment it is written. */
    val transforms: List<FieldTransform> = emptyList(),
    /** The same disc for every file, written the way each format stores positions. */
    val disc: Position? = null,
) {
    val isEmpty: Boolean
        get() =
            fields.isEmpty() &&
                artwork == ArtworkChange.Unchanged &&
                numbering == null &&
                fileNamePattern == null &&
                transforms.none { it.isValid } &&
                disc == null
}

data class TrackNumbering(
    val startAt: Int = 1,
    val writeTotal: Boolean = true,
    val order: NumberingOrder = NumberingOrder.Current,
)

/** The order files are numbered in. */
enum class NumberingOrder {
    /** As they were selected. */
    Current,
    FileName,
    /** By disc, then by the track number they have now. */
    TrackNumber,
    Title,
}

/** Sorts [items] into the specified numbering [order], preserving original order for ties. */
fun <T> numberingOrder(
    items: List<T>,
    order: NumberingOrder,
    name: (T) -> String,
    tags: (T) -> TagMap,
): List<T> =
    when (order) {
        NumberingOrder.Current -> items
        NumberingOrder.FileName -> items.sortedWith(compareBy(NaturalOrder, name))
        NumberingOrder.Title ->
            items.sortedWith(
                compareBy(NaturalOrder) { tags(it).first(TagField.Title.key) ?: name(it) }
            )
        NumberingOrder.TrackNumber ->
            items.sortedWith(
                compareBy<T>(
                    { positionNumber(tags(it), TagField.DiscNumber) },
                    { positionNumber(tags(it), TagField.TrackNumber) },
                )
            )
    }

private fun positionNumber(tags: TagMap, field: TagField): Int =
    TrackPositions.read(tags, field).number.takeWhile { it.isDigit() }.toIntOrNull()
        ?: Int.MAX_VALUE

/** Compares strings using natural numeric order so `"2 - x"` sorts before `"10 - x"`. */
internal object NaturalOrder : Comparator<String> {
    private val CHUNK = Regex("\\d+|\\D+")

    override fun compare(a: String, b: String): Int {
        val left = CHUNK.findAll(a.lowercase()).map { it.value }.iterator()
        val right = CHUNK.findAll(b.lowercase()).map { it.value }.iterator()
        while (left.hasNext() && right.hasNext()) {
            val x = left.next()
            val y = right.next()
            val result =
                if (x.first().isDigit() && y.first().isDigit()) {
                    val trimmedX = x.trimStart('0')
                    val trimmedY = y.trimStart('0')
                    if (trimmedX.length != trimmedY.length) trimmedX.length - trimmedY.length
                    else trimmedX.compareTo(trimmedY)
                } else x.compareTo(y)
            if (result != 0) return result
        }
        return if (left.hasNext()) 1 else if (right.hasNext()) -1 else 0
    }
}

/**
 * The changes [edit] makes to the file at [index] of [count], given its current tags. Only keys
 * whose values end up different are in it.
 */
fun BatchEdit.changesFor(
    item: BatchItem,
    index: Int,
    count: Int,
    snapshot: TagSnapshot,
): TagChanges {
    val original = snapshot.tags
    var tags = original
    fileNamePattern?.parse(item.displayName)?.forEach { (key, values) ->
        tags = tags.with(key, values)
    }
    fields.forEach { (key, values) -> tags = tags.with(key, values) }
    transforms.filter { it.isValid }.forEach { tags = it.apply(tags) }
    val positions = linkedMapOf<String, List<String>>()
    val style by lazy { TrackPositions.detectStyle(original, item.extension) }
    numbering?.let { numbering ->
        val current = TrackPositions.read(tags, TagField.TrackNumber)
        positions +=
            TrackPositions.write(
                tags,
                TagField.TrackNumber,
                Position(
                    number = (numbering.startAt + index).toString(),
                    total =
                        if (numbering.writeTotal) (numbering.startAt + count - 1).toString()
                        else current.total,
                ),
                style,
            )
    }
    disc?.let { positions += TrackPositions.write(tags, TagField.DiscNumber, it, style) }
    positions.forEach { (key, values) -> tags = tags.with(key, values) }
    val keys = (original.keys + tags.keys)
    val changed = keys.filter { original[it] != tags[it] }.associateWith { tags[it] }
    return TagChanges(fields = changed, artwork = artwork)
}

data class BatchItemResult(val item: BatchItem, val outcome: SaveOutcome)

data class BatchProgress(
    val total: Int,
    val results: List<BatchItemResult> = emptyList(),
    val isRunning: Boolean = true,
    val wasCancelled: Boolean = false,
    /** Backups dropped for lack of space while the batch ran, whose songs cannot be undone. */
    val droppedBackups: Set<BackupId> = emptySet(),
) {
    val done: Int
        get() = results.size

    val fraction: Float
        get() = if (total == 0) 1f else done.toFloat() / total

    val saved: List<BatchItemResult>
        get() = results.filter { it.outcome is SaveOutcome.Saved }

    /** Songs that saved, but whose format could not retain one or more changed fields or cover. */
    val partiallyStored: List<BatchItemResult>
        get() = results.filter {
            val saved = it.outcome as? SaveOutcome.Saved
            saved != null && (saved.notStored.isNotEmpty() || saved.coverNotStored)
        }

    val failed: List<BatchItemResult>
        get() = results.filter {
            it.outcome !is SaveOutcome.Saved && it.outcome != SaveOutcome.NothingToSave
        }

    /** What undoing the batch restores. */
    val backups: List<BackupId>
        get() = savedBackups.filterNot { it in droppedBackups }

    internal val savedBackups: List<BackupId>
        get() = results.mapNotNull { (it.outcome as? SaveOutcome.Saved)?.backupId }
}

/**
 * Runs batch edits in the application's scope, so leaving the screen does not stop one halfway. One
 * batch at a time; its progress is observable until the next one starts.
 */
class BatchRunner(
    private val scope: CoroutineScope,
    private val save: SaveTagChangesUseCase,
    private val backups: TagBackupStore,
) {
    private val _progress = MutableStateFlow<BatchProgress?>(null)
    val progress: StateFlow<BatchProgress?> = _progress.asStateFlow()

    private var job: Job? = null
    private var batch = BatchId(0)

    /** True once nobody can undo the batch, which may happen while it is still running. */
    @Volatile private var isDismissed = true

    /** Still true after [cancel] until the file being written is done. */
    val isRunning: Boolean
        get() = job?.isCompleted == false

    /**
     * [finalize] adjusts each file's changes just before writing, e.g. for multi-value mode.
     * [onFinished] is told how the batch ended, even if its screen is gone by then.
     *
     * @return `true` when this batch started, or `false` if another batch is already running.
     */
    fun start(
        items: List<BatchItem>,
        edit: BatchEdit,
        onFinished: (BatchProgress) -> Unit = {},
        finalize: (TagChanges) -> TagChanges = { it },
    ): Boolean =
        start(items, onFinished) { index, item, snapshot ->
            finalize(edit.changesFor(item, index, items.size, snapshot))
        }

    /** For a batch whose files each get their own changes, such as the lyrics found for them. */
    fun start(
        items: List<BatchItem>,
        onFinished: (BatchProgress) -> Unit = {},
        changesFor: (index: Int, item: BatchItem, snapshot: TagSnapshot) -> TagChanges,
    ): Boolean =
        start(items, onFinished, prepare = { index, item -> index to item }) { (index, item), tags
            ->
            changesFor(index, item, tags)
        }

    /**
     * Runs a batch whose changes are stored externally until needed. [prepare] loads data for one
     * file right before writing so only a single file's payload is held in memory at a time.
     *
     * @return `true` when this batch started, or `false` if another batch is already running.
     */
    fun <T> start(
        items: List<BatchItem>,
        onFinished: (BatchProgress) -> Unit = {},
        prepare: suspend (index: Int, item: BatchItem) -> T,
        changesFor: (prepared: T, snapshot: TagSnapshot) -> TagChanges,
    ): Boolean {
        if (isRunning) return false
        releaseBackups(batch)
        val batch = BatchId(batch.value + 1).also { batch = it }
        isDismissed = false
        _progress.value = BatchProgress(total = items.size)
        job =
            scope
                .launch {
                    try {
                        items.forEachIndexed { index, item ->
                            if (!isActive) return@forEachIndexed
                            val prepared = prepare(index, item)
                            // Let the current file finish writing and backing up even if cancelled
                            // so
                            // its result and backup are recorded for undo.
                            withContext(NonCancellable) {
                                val outcome =
                                    save(item.ref, batch) { snapshot ->
                                        changesFor(prepared, snapshot)
                                    }
                                _progress.update {
                                    it?.copy(results = it.results + BatchItemResult(item, outcome))
                                }
                            }
                        }
                    } finally {
                        withContext(NonCancellable) { noteDroppedBackups(batch) }
                    }
                }
                .also { launched ->
                    launched.invokeOnCompletion {
                        _progress.updateAndGet { it?.copy(isRunning = false) }?.let(onFinished)
                        if (isDismissed) releaseBackups(batch)
                    }
                }
        return true
    }

    fun cancel() {
        if (!isRunning) return
        _progress.update { it?.copy(wasCancelled = true) }
        job?.cancel()
    }

    /** Call when the batch's undo is no longer offered. Its backups are released once it ends. */
    fun clear() {
        isDismissed = true
        if (isRunning) return
        _progress.value = null
        releaseBackups(batch)
    }

    private suspend fun noteDroppedBackups(batch: BatchId) {
        val kept =
            try {
                backups.kept(batch)
            } catch (_: Exception) {
                return
            }
        _progress.update { it?.copy(droppedBackups = it.savedBackups.toSet() - kept) }
    }

    private fun releaseBackups(batch: BatchId) {
        scope.launch {
            try {
                backups.release(batch)
            } catch (_: Exception) {
                // The next save prunes what this one could not.
            }
        }
    }
}

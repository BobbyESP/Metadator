/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.state

import com.bobbyesp.metadator.core.domain.batch.BatchEdit
import com.bobbyesp.metadator.core.domain.batch.BatchItem
import com.bobbyesp.metadator.core.domain.batch.BatchProgress
import com.bobbyesp.metadator.core.domain.batch.BatchSummary
import com.bobbyesp.metadator.core.domain.batch.FieldTransform
import com.bobbyesp.metadator.core.domain.batch.FileNamePattern
import com.bobbyesp.metadator.core.domain.batch.TrackNumbering
import com.bobbyesp.metadator.core.domain.editor.Position
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.core.model.WriteCacheRecommendation
import com.bobbyesp.metadator.core.model.WriteMode
import com.bobbyesp.metadator.feature.batch.edit.FieldGroups
import com.bobbyesp.metadator.tags.api.model.ArtworkChange
import com.bobbyesp.metadator.tags.api.model.TagMap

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
    val loadingCover: Boolean = false,
    val applying: Boolean = false,
    val undoing: Boolean = false,
    val otherBatchRunning: Boolean = false,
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
        get() =
            hasChanges &&
                targets.isNotEmpty() &&
                progress == null &&
                !loadingCover &&
                !applying &&
                !undoing &&
                !otherBatchRunning

    /** True once applying, writing, or undoing has started so pending edits stay frozen. */
    val isLocked: Boolean
        get() = applying || undoing || progress != null

    /** All displayed field keys, standard fields first followed by custom keys. */
    val fieldKeys: List<String>
        get() = FieldGroups.flatMap { it.fields }.map { it.key } + customKeys
}

internal fun BatchState.withExcluded(key: String, isExcluded: Boolean): BatchState {
    val updatedExcluded = if (isExcluded) excluded + key else excluded - key
    val updatedTargets =
        when {
            isExcluded -> targets.filterNot { it.key == key }
            tools.numbering?.order == null -> files.filter { it.key !in updatedExcluded }
            else -> targets
        }
    return copy(excluded = updatedExcluded, targets = updatedTargets)
}

internal fun BatchState.withAllIncluded(included: Boolean): BatchState {
    val updatedExcluded = if (included) emptySet() else files.map { it.key }.toSet()
    val updatedTargets =
        when {
            !included -> emptyList()
            tools.numbering?.order == null -> files
            else -> targets
        }
    return copy(excluded = updatedExcluded, targets = updatedTargets)
}

/** Drops every pending edit, tool and exclusion, keeping the file name pattern the user typed. */
internal fun BatchState.reset(): BatchState =
    copy(
        edits = emptyMap(),
        cover = ArtworkChange.Unchanged,
        tools = BatchTools(pattern = tools.pattern),
        excluded = emptySet(),
        targets = files,
    )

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

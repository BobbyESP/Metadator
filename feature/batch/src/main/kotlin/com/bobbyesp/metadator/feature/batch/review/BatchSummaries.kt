/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.review

import com.bobbyesp.metadator.core.domain.batch.BatchSummary
import com.bobbyesp.metadator.core.domain.batch.NumberingOrder
import com.bobbyesp.metadator.core.domain.batch.numberingOrder
import com.bobbyesp.metadator.feature.batch.lyrics.songs
import com.bobbyesp.metadator.feature.batch.state.BatchFile
import com.bobbyesp.metadator.feature.batch.state.BatchOverview
import com.bobbyesp.metadator.feature.batch.state.CommonValue
import com.bobbyesp.metadator.feature.batch.state.ReviewFilter
import com.bobbyesp.metadator.feature.batch.state.ReviewRow
import com.bobbyesp.metadator.feature.batch.state.ValueCount
import com.bobbyesp.metadator.tags.api.model.TagField
import kotlinx.coroutines.flow.first

private const val TOP_VALUES = 8

/** The songs that get written, in the order the track numbers follow. */
internal fun orderedTargets(
    files: List<BatchFile>,
    excluded: Set<String>,
    order: NumberingOrder?,
): List<BatchFile> {
    val included = files.filter { it.key !in excluded }
    return if (order == null) included
    else numberingOrder(included, order, { it.item.displayName }, { it.tags })
}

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
                it.tags.first(TagField.AlbumArtist.key) ?: it.tags.first(TagField.Artist.key)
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
            if (albums.size == 1 && albums.keys.single() != null) covers.firstOrNull() else null,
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

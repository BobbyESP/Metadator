/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.batch

import com.bobbyesp.metadator.tags.api.model.ArtworkChange
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot

/** A field as it is and as an edit would leave it. An empty [after] removes it. */
data class FieldChange(val key: String, val before: List<String>, val after: List<String>)

/**
 * What an edit would do to one file, from the tags read when the batch was opened. The write
 * computes it again from the file as it is then, so this is a preview, never what is saved.
 */
fun BatchEdit.preview(item: BatchItem, index: Int, count: Int, tags: TagMap): List<FieldChange> =
    changesFor(item, index, count, TagSnapshot(tags, emptyList())).fields.map { (key, after) ->
        FieldChange(key, tags[key], after)
    }

/** How many files an edit changes, and how many of them each key. */
data class BatchSummary(
    val songs: Int,
    val changedSongs: Int,
    /** Per key, in the order first met. */
    val perKey: Map<String, Int>,
    /** Count of files whose cover changes (either all files or none). */
    val coverSongs: Int,
    /** Parallel list indicating whether each file in the batch has any changes. */
    val changed: List<Boolean> = emptyList(),
) {
    val unchangedSongs: Int
        get() = songs - changedSongs
}

/** One pass over [files] in the order they will be written. */
fun BatchEdit.summarize(files: List<Pair<BatchItem, TagMap>>): BatchSummary {
    val perKey = linkedMapOf<String, Int>()
    val coversChange = artwork != ArtworkChange.Unchanged
    val changed = files.mapIndexed { index, (item, tags) ->
        val fields = changesFor(item, index, files.size, TagSnapshot(tags, emptyList())).fields
        fields.keys.forEach { perKey[it] = (perKey[it] ?: 0) + 1 }
        fields.isNotEmpty() || coversChange
    }
    return BatchSummary(
        songs = files.size,
        changedSongs = changed.count { it },
        perKey = perKey,
        coverSongs = if (coversChange) files.size else 0,
        changed = changed,
    )
}

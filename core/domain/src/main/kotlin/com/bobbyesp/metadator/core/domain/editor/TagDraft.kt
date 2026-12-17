/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.editor

import com.bobbyesp.metadator.tags.api.model.ArtworkChange
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.TagChanges
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import com.bobbyesp.metadator.tags.api.model.diff

/**
 * Working copy of a file's tags in the editor, pairing the original snapshot with the user's edits
 * so saves always write only the diff rather than the full form.
 */
data class TagDraft(
    val original: TagSnapshot,
    val tags: TagMap = original.tags,
    val artwork: ArtworkChange = ArtworkChange.Unchanged,
) {
    val changes: TagChanges by lazy {
        TagChanges(fields = diff(original.tags, tags), artwork = artwork)
    }

    val isDirty: Boolean
        get() = !changes.isEmpty

    val changedKeys: Set<String>
        get() = changes.changedKeys

    /** The cover as it will be after saving. */
    val cover: EmbeddedPicture?
        get() =
            when (val change = artwork) {
                ArtworkChange.Unchanged -> original.frontCover
                ArtworkChange.Remove -> null
                is ArtworkChange.Replace -> change.picture
            }

    val isCoverChanged: Boolean
        get() = artwork != ArtworkChange.Unchanged

    fun isChanged(key: String): Boolean = original.tags[key] != tags[key]

    fun set(key: String, values: List<String>): TagDraft = copy(tags = tags.with(key, values))

    fun setAll(values: Map<String, List<String>>): TagDraft =
        copy(tags = values.entries.fold(tags) { map, (key, value) -> map.with(key, value) })

    fun revert(key: String): TagDraft = copy(tags = tags.with(key, original.tags[key]))

    fun replaceCover(picture: EmbeddedPicture): TagDraft =
        copy(artwork = ArtworkChange.Replace(picture))

    fun removeCover(): TagDraft =
        copy(
            artwork =
                if (original.frontCover == null) ArtworkChange.Unchanged else ArtworkChange.Remove
        )

    fun revertCover(): TagDraft = copy(artwork = ArtworkChange.Unchanged)

    fun revertAll(): TagDraft = TagDraft(original)

    /**
     * Moves the edits made since [sent] was handed to a write onto [written], the file as that
     * write left it. What [sent] already held belongs to the write and is not repeated.
     */
    fun rebasedOnto(written: TagSnapshot, sent: TagDraft): TagDraft {
        var rebased = TagDraft(written)
        (tags.keys + sent.tags.keys)
            .filter { tags[it] != sent.tags[it] }
            .forEach { rebased = rebased.set(it, tags[it]) }
        if (artwork == sent.artwork) return rebased
        val wanted = cover
        return when (wanted) {
            null -> rebased.removeCover()
            written.frontCover -> rebased
            else -> rebased.replaceCover(wanted)
        }
    }
}

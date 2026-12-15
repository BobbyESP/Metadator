/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.edit

import com.bobbyesp.metadator.feature.batch.R
import com.bobbyesp.metadator.tags.api.model.TagField

internal data class FieldGroup(val title: Int, val fields: List<TagField>)

/**
 * Standard field groups suitable for multi-track editing, omitting per-track fields like title,
 * track number, and lyrics.
 */
internal val FieldGroups =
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

/** Fields available to text transformation tools, including titles alongside the offered groups. */
internal val ToolFields: List<TagField> = listOf(TagField.Title) + FieldGroups.flatMap { it.fields }

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.tags.api.model

/** A file's editable tags and embedded pictures at a single point in time. */
data class TagSnapshot(val tags: TagMap, val pictures: List<EmbeddedPicture>) {
    val frontCover: EmbeddedPicture?
        get() = pictures.firstOrNull { it.type == PictureType.FrontCover } ?: pictures.firstOrNull()

    companion object {
        val Empty = TagSnapshot(TagMap.Empty, emptyList())
    }
}

/** The audio stream, read-only. */
data class AudioProperties(
    val durationMs: Long,
    val bitrateKbps: Int,
    val sampleRateHz: Int,
    val channels: Int,
)

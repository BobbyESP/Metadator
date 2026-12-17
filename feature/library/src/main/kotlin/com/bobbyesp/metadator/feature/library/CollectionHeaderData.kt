/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library

import com.bobbyesp.metadator.core.model.CollectionType
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.core.navigation.Collection
import com.bobbyesp.metadator.core.navigation.CollectionPreview

/** What a collection page's header shows, which is known before its songs have loaded. */
internal data class CollectionHeaderData(
    val type: CollectionType,
    val key: String,
    val title: String,
    val subtitle: String?,
    val songs: Int,
    val artwork: String?,
) {
    val coverKey: String
        get() = coverKey(type, key)
}

/** The header from the loaded collection when there is one, otherwise from what the key carries. */
internal fun collectionHeader(key: Collection, page: CollectionPage): CollectionHeaderData {
    val loaded = (page as? CollectionPage.Ready)?.collection
    return if (loaded != null) {
        CollectionHeaderData(
            type = key.type,
            key = key.key,
            title = loaded.title,
            subtitle = loaded.subtitle(),
            songs = loaded.tracks.size,
            artwork = loaded.artworkRef?.uri,
        )
    } else {
        CollectionHeaderData(
            type = key.type,
            key = key.key,
            title = key.title,
            subtitle = key.preview.subtitle,
            songs = key.preview.songs,
            artwork = key.preview.artwork,
        )
    }
}

internal fun TrackCollection.subtitle(): String? =
    (this as? TrackCollection.Album)?.let {
        listOfNotNull(it.artist, it.year?.toString()).joinToString(" · ").ifEmpty { null }
    }

internal fun TrackCollection.preview(accent: Int?) =
    CollectionPreview(
        artwork = artworkRef?.uri,
        subtitle = subtitle(),
        songs = tracks.size,
        accent = accent,
    )

/** Up to four different covers of the collection's songs, for a collage. */
internal fun TrackCollection.collageCovers(): List<String> =
    tracks.asSequence().mapNotNull { it.artworkRef?.uri }.distinct().take(MaxCollageCovers).toList()

private const val MaxCollageCovers = 4

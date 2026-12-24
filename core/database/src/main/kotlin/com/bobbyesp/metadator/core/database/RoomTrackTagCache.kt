/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.database

import com.bobbyesp.metadator.core.common.StringPool
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.library.api.CachedTrackTags
import com.bobbyesp.metadator.library.api.FileTrackTags
import com.bobbyesp.metadator.library.api.TrackTagCache

class RoomTrackTagCache(private val dao: TrackTagsDao) : TrackTagCache {

    /** Reads in pages so the rows of a large library are not all in memory beside their copies. */
    override suspend fun all(): List<CachedTrackTags> {
        val pool = StringPool()
        val entries = ArrayList<CachedTrackTags>()
        var last = Long.MIN_VALUE
        do {
            val rows = dao.after(last, PAGE_SIZE)
            rows.mapTo(entries) { it.toCachedTags(pool) }
            last = rows.lastOrNull()?.trackId ?: last
        } while (rows.size == PAGE_SIZE)
        return entries
    }

    private fun TrackTagsEntity.toCachedTags(pool: StringPool) =
        CachedTrackTags(
            id = TrackId(trackId),
            dateModifiedEpochSeconds = dateModified,
            sizeBytes = sizeBytes,
            tags =
                FileTrackTags(
                    artist = pool.of(artist),
                    album = pool.of(album),
                    albumArtist = pool.of(albumArtist),
                    year = year,
                    trackNumber = trackNumber,
                    discNumber = discNumber,
                    genre = pool.of(genre),
                ),
        )

    override suspend fun put(entries: List<CachedTrackTags>) =
        dao.upsert(
            entries.map { entry ->
                TrackTagsEntity(
                    trackId = entry.id.value,
                    dateModified = entry.dateModifiedEpochSeconds,
                    sizeBytes = entry.sizeBytes,
                    artist = entry.tags.artist,
                    album = entry.tags.album,
                    albumArtist = entry.tags.albumArtist,
                    year = entry.tags.year,
                    trackNumber = entry.tags.trackNumber,
                    discNumber = entry.tags.discNumber,
                    genre = entry.tags.genre,
                )
            }
        )

    override suspend fun remove(ids: Collection<TrackId>) {
        // SQLite caps the variables of one statement at 999 on older Android versions.
        ids.map { it.value }.chunked(MAX_VARIABLES).forEach { dao.delete(it) }
    }

    private companion object {
        const val MAX_VARIABLES = 900
        const val PAGE_SIZE = 2_000
    }
}

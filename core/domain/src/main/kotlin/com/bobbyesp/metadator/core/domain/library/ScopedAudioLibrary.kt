/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.library

import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.library.api.AudioFolder
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.library.api.AudioQuery
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * A library without the folders the user left out. Every list of songs comes through here, so a
 * folder disappears from every tab, from search and from "Needs attention" at once, and comes back
 * as soon as it is put back: the source is not asked again.
 *
 * Only lists are narrowed. A song asked for by id or by file is still found, so one opened from
 * another app edits as ever.
 */
class ScopedAudioLibrary(
    private val source: AudioLibrary,
    private val settings: SettingsRepository,
) : AudioLibrary {

    override fun observeTracks(): Flow<List<Track>> =
        combine(source.observeTracks(), settings.excludedFolders()) { tracks, excluded ->
            if (excluded.isEmpty()) tracks
            else tracks.filterNot { isFolderExcluded(it.folder, excluded) }
        }

    override fun observeFolders(): Flow<List<AudioFolder>> = source.observeFolders()

    override suspend fun track(id: TrackId): Track? = source.track(id)

    override suspend fun findByRef(ref: ContentRef): Track? = source.findByRef(ref)

    override suspend fun refresh() = source.refresh()
}

private fun SettingsRepository.excludedFolders(): Flow<Set<String>> =
    settings.map { it.excludedFolders }.distinctUntilChanged()

/** What the user's settings say counts as a song, for the source of a library to follow. */
fun SettingsRepository.audioQuery(): Flow<AudioQuery> =
    settings.map { AudioQuery(includeNonMusic = it.includeNonMusic) }.distinctUntilChanged()

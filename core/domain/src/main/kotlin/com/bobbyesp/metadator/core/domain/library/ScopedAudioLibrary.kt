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
import com.bobbyesp.metadator.tags.api.model.isEditable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Filters the library to exclude hidden folders and unsupported formats (unless enabled). Because
 * every track list flows through here, toggling a folder or format updates all tabs, search, and
 * "Needs attention" immediately without re-querying [source].
 *
 * Sits above [TagCompletedAudioLibrary] (see [deviceLibrary]) so excluded songs retain their cached
 * file tags.
 *
 * Direct lookups by ID or [ContentRef] remain unfiltered so files opened from other apps still load
 * normally.
 */
class ScopedAudioLibrary(
    private val source: AudioLibrary,
    private val settings: SettingsRepository,
) : AudioLibrary {

    override fun observeTracks(): Flow<List<Track>> =
        combine(source.observeTracks(), scope()) { tracks, scope ->
            tracks.filter { scope.admits(it) }
        }

    /**
     * Reports folder counts before folder exclusions so hidden folders can still be re-included,
     * while omitting folders that contain only unsupported formats. Uses [source]'s folder counts
     * directly instead of scanning tracks so listing folders never triggers file tag reads.
     */
    override fun observeFolders(): Flow<List<AudioFolder>> =
        combine(
            source.observeFolders(),
            settings.settings.map { it.showUnsupportedFormats }.distinctUntilChanged(),
        ) { folders, showUnsupported ->
            if (showUnsupported) folders
            else
                folders.mapNotNull { folder ->
                    folder
                        .takeIf { it.editableTrackCount > 0 }
                        ?.copy(trackCount = folder.editableTrackCount)
                }
        }

    override suspend fun track(id: TrackId): Track? = source.track(id)

    override suspend fun findByRef(ref: ContentRef): Track? = source.findByRef(ref)

    override suspend fun refresh() = source.refresh()

    private fun scope(): Flow<Scope> =
        settings.settings
            .map { Scope(it.excludedFolders, it.showUnsupportedFormats) }
            .distinctUntilChanged()

    private data class Scope(val excludedFolders: Set<String>, val showUnsupported: Boolean) {
        fun admits(track: Track): Boolean =
            (showUnsupported || track.isEditable) &&
                (excludedFolders.isEmpty() || !isFolderExcluded(track.folder, excludedFolders))
    }
}

/** What the user's settings say counts as a song, for the source of a library to follow. */
fun SettingsRepository.audioQuery(): Flow<AudioQuery> =
    settings
        .map {
            AudioQuery(
                includeNonMusic = it.includeNonMusic,
                includeSystemSounds = it.includeSystemSounds,
            )
        }
        .distinctUntilChanged()

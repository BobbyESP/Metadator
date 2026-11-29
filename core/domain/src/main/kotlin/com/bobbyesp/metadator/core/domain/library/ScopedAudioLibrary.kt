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
import com.bobbyesp.metadator.tags.api.isEditable
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

/**
 * A library without the folders the user left out, and without the files the app cannot edit unless
 * the user asked for them. Every list of songs comes through here, so a folder or a format
 * disappears from every tab, from search and from "Needs attention" at once, and comes back as soon
 * as it is put back: the source is not asked again.
 *
 * Only lists are narrowed. A song asked for by id or by file is still found, so one opened from
 * another app edits as ever.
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
     * Counts what the library lists before the folder exclusions, so a folder left out can be put
     * back, but not the files that are never listed: a folder of MIDI files is not a folder of
     * songs.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeFolders(): Flow<List<AudioFolder>> =
        settings.settings
            .map { it.showUnsupportedFormats }
            .distinctUntilChanged()
            .flatMapLatest { showUnsupported ->
                if (showUnsupported) source.observeFolders()
                else
                    source.observeTracks().map { tracks ->
                        tracks
                            .filter { it.isEditable }
                            .mapNotNull { it.folder }
                            .groupingBy { it }
                            .eachCount()
                            .map { (path, count) -> AudioFolder(path, count) }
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

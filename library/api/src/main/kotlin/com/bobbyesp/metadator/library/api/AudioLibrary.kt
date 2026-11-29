/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.library.api

import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import kotlinx.coroutines.flow.Flow

/** The songs on the device, kept up to date as files come and go. */
interface AudioLibrary {
    /** Every song, re-emitted whenever the library changes. Needs the audio permission. */
    fun observeTracks(): Flow<List<Track>>

    /**
     * The folders that hold songs, with how many each holds, re-emitted whenever the library
     * changes. Counts what the library lists before the user's exclusions: a folder left out must
     * stay in this list, or it could not be put back.
     */
    fun observeFolders(): Flow<List<AudioFolder>>

    suspend fun track(id: TrackId): Track?

    /** The library's entry for a file opened from elsewhere, when it is in the library. */
    suspend fun findByRef(ref: ContentRef): Track?

    /** Asks the system to look at the music folders again. */
    suspend fun refresh()
}

/**
 * A folder of songs. [path] is relative to the storage volume (`Music/Podcasts/`) and only tells
 * folders apart: it is never used to open a file.
 */
data class AudioFolder(val path: String, val trackCount: Int)

/**
 * Which audio the library lists. It is the one place that says what counts as a song, so a new way
 * to narrow or widen the list is a field here, not a change to every caller. Music is always
 * listed; each field adds a kind of audio to it.
 */
data class AudioQuery(
    /**
     * Recordings, podcasts, audiobooks and other audio that is not flagged as music and is not a
     * ringtone, an alarm or a notification sound.
     */
    val includeNonMusic: Boolean = false,
    /** Ringtones, alarms and notification sounds. */
    val includeSystemSounds: Boolean = false,
)

/** What can be known about any file the app is handed, library or not. */
interface AudioFileInfo {
    suspend fun describe(ref: ContentRef): FileDescription?
}

data class FileDescription(
    val displayName: String,
    val sizeBytes: Long?,
    val mimeType: String?,
    val lastModifiedMillis: Long?,
    /** Where the file is, for showing only. */
    val location: String?,
)

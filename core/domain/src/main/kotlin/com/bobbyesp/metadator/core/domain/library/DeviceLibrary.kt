/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.library

import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.library.api.TrackTagCache
import com.bobbyesp.metadator.tags.api.TagReader

/**
 * The library the app shows: [source]'s songs, completed from their files, then narrowed to what
 * the user wants listed. The narrowing comes last so that the completing library still sees a song
 * the user hides, and keeps the tags read from its file instead of forgetting them and reading the
 * file again when the song is shown again.
 */
fun deviceLibrary(
    source: AudioLibrary,
    settings: SettingsRepository,
    reader: TagReader,
    cache: TrackTagCache,
): AudioLibrary =
    ScopedAudioLibrary(
        source = TagCompletedAudioLibrary(source = source, reader = reader, cache = cache),
        settings = settings,
    )

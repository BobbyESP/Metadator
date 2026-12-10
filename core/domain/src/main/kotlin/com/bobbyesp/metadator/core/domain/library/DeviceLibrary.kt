/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.library

import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.library.api.TrackTagCache
import com.bobbyesp.metadator.tags.api.TagReader

/**
 * Builds the app's audio library by completing missing tags from [source]'s files and then
 * filtering to the user's visible scope. Scoping sits outside tag completion so hidden songs still
 * retain their cached file tags instead of being evicted and re-read when shown again.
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

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.library

import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.library.api.TrackTagCache
import com.bobbyesp.metadator.tags.api.TagReader
import kotlinx.coroutines.CoroutineScope

/**
 * Builds the app's audio library by completing missing tags from [source]'s files and then
 * filtering to the user's visible scope. Scoping sits outside tag completion so hidden songs still
 * retain their cached file tags instead of being evicted and re-read when shown again.
 *
 * When [scope] is given, [SharedAudioLibrary] sits outermost so concurrent screens share one active
 * upstream query and tag-completion pass instead of duplicating both.
 */
fun deviceLibrary(
    source: AudioLibrary,
    settings: SettingsRepository,
    reader: TagReader,
    cache: TrackTagCache,
    scope: CoroutineScope? = null,
): AudioLibrary {
    val scoped: AudioLibrary =
        ScopedAudioLibrary(
            source = TagCompletedAudioLibrary(source = source, reader = reader, cache = cache),
            settings = settings,
        )
    return if (scope != null) SharedAudioLibrary(scoped, scope) else scoped
}

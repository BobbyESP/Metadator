/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.navigation

import androidx.navigation3.runtime.NavKey
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.core.model.CollectionType
import kotlinx.serialization.Serializable

/*
 * Every destination of the app. They live together because features may not depend on each
 * other: a feature reaches another only through these keys. Keys carry ids, never models, so a
 * back stack restored after process death reloads fresh data.
 */

/** The library: songs, albums, artists and folders. The root of the stack. */
@Serializable data object Library : NavKey

/** The songs of an album, an artist or a folder. */
@Serializable
data class Collection(val type: CollectionType, val key: String, val title: String) : NavKey

/**
 * The tag editor for one file, by its `content://` URI. The same file is the same destination
 * wherever it was opened from, so [source] is left out of what tells keys apart.
 */
@Serializable
class Editor(val uri: String, val source: Source = Source.Other) : NavKey {
    override fun equals(other: Any?) = other is Editor && other.uri == uri

    override fun hashCode() = uri.hashCode()

    override fun toString() = "Editor(uri=$uri)"
}

/** Editing several files at once. */
@Serializable
data class BatchEditor(val files: FileList, val source: Source = Source.Other) : NavKey {
    constructor(
        uris: List<String>,
        source: Source = Source.Other,
    ) : this(FileList.of(uris), source)

    val uris: List<String>
        get() = files.uris
}

/** Finding the lyrics of several files online, and writing the ones the user keeps. */
@Serializable
data class BatchLyrics(val files: FileList, val source: Source = Source.Other) : NavKey {
    constructor(
        uris: List<String>,
        source: Source = Source.Other,
    ) : this(FileList.of(uris), source)

    val uris: List<String>
        get() = files.uris
}

@Serializable data object Settings : NavKey

@Serializable data object AppearanceSettings : NavKey

@Serializable data object EditorSettings : NavKey

@Serializable data object LibrarySettings : NavKey

@Serializable data object LookupSettings : NavKey

@Serializable data object About : NavKey

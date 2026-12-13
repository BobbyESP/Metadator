/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.navigation

import androidx.navigation3.runtime.NavKey
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.core.model.CollectionType
import kotlinx.serialization.Serializable

/*
 * All navigation destinations live here so feature modules never depend on each other and navigate
 * only through keys. Keys carry IDs rather than models so a back stack restored after process death
 * reloads fresh data.
 */

/** Root library destination showing songs, albums, artists, and folders. */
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

/**
 * Dedicated lyrics editor, syncer, and previewer for one file. [returnToEditor] distinguishes a
 * handoff session opened from the tag editor from standalone editing opened from the player or
 * library.
 */
@Serializable
class LyricsEditor(
    val uri: String,
    val source: Source = Source.Other,
    val returnToEditor: Boolean = false,
) : NavKey {
    override fun equals(other: Any?) =
        other is LyricsEditor && other.uri == uri && other.returnToEditor == returnToEditor

    override fun hashCode() = 31 * uri.hashCode() + returnToEditor.hashCode()

    override fun toString() = "LyricsEditor(uri=$uri, returnToEditor=$returnToEditor)"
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

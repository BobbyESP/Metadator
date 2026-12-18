/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.navigation

import androidx.navigation3.runtime.NavKey
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.core.model.CollectionType
import kotlinx.serialization.Serializable

/** Shared scene keys linking list and detail entries in two-pane navigation. */
object SceneKeys {
    const val Library = "library"
    const val Settings = "settings"
}

/*
 * All navigation destinations live here so feature modules never depend on each other and navigate
 * only through keys. Keys carry IDs rather than models so a back stack restored after process death
 * reloads fresh data.
 */

/** Root library destination showing songs, albums, artists, and folders. */
@Serializable data object Library : NavKey

/**
 * What the library already knows about a collection when it is opened, so its page can show the
 * header on the first frame while the songs load. A few short strings and numbers, never a model.
 */
@Serializable
data class CollectionPreview(
    val artwork: String? = null,
    val subtitle: String? = null,
    val songs: Int = 0,
    /** The cover's accent color as an ARGB int, when the library had already worked it out. */
    val accent: Int? = null,
)

/**
 * The songs of an album, an artist or a folder. The same collection is the same destination
 * whatever [preview] it was opened with, so only [type] and [key] tell keys apart.
 */
@Serializable
class Collection(
    val type: CollectionType,
    val key: String,
    val title: String,
    val preview: CollectionPreview = CollectionPreview(),
) : NavKey {
    override fun equals(other: Any?) = other is Collection && other.type == type && other.key == key

    override fun hashCode() = 31 * type.hashCode() + key.hashCode()

    override fun toString() = "Collection(type=$type, key=$key)"
}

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

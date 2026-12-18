/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.tags.api.model

import com.bobbyesp.metadator.core.model.Track

/**
 * The single source of truth for audio formats whose tags the app can read and write. Matches the
 * formats enabled in the bundled TagLib (excluding Speex, Musepack, and TrueAudio) minus tracker
 * modules (`mod`, `xm`…), which only support title and comment.
 *
 * A file is editable if either its extension or its MIME type matches. Because MediaStore derives
 * MIME types from extensions and often reports generic or non-standard values (such as
 * `application/octet-stream` or `audio/x-…`), a file is marked unsupported only when both disagree.
 */
object EditableFormats {

    val extensions: Set<String> =
        setOf(
            "mp3",
            "mp2",
            "aac",
            "m4a",
            "m4b",
            "m4p",
            "m4r",
            "mp4",
            "flac",
            "ogg",
            "oga",
            "opus",
            "wav",
            "aif",
            "aiff",
            "aifc",
            "wma",
            "asf",
            "ape",
            "wv",
            "dsf",
            "dff",
            "mka",
        )

    val mimeTypes: Set<String> =
        setOf(
            "audio/mpeg",
            "audio/mp3",
            "audio/x-mpeg",
            "audio/mpeg3",
            "audio/x-mpeg-3",
            "audio/aac",
            "audio/aacp",
            "audio/x-aac",
            "audio/mp4",
            "audio/mp4a-latm",
            "audio/m4a",
            "audio/x-m4a",
            "audio/x-m4b",
            "audio/flac",
            "audio/x-flac",
            "audio/ogg",
            "application/ogg",
            "audio/vorbis",
            "audio/opus",
            "audio/x-opus+ogg",
            "audio/wav",
            "audio/x-wav",
            "audio/wave",
            "audio/vnd.wave",
            "audio/aiff",
            "audio/x-aiff",
            "audio/x-ms-wma",
            "audio/x-ape",
            "audio/x-wavpack",
            "audio/x-dsf",
            "audio/x-matroska",
        )

    /** [extension] is the file's, with or without the dot, in any case. [mimeType] may be null. */
    fun canEdit(extension: String?, mimeType: String?): Boolean =
        extension?.trimStart('.')?.lowercase() in extensions ||
            mimeType?.substringBefore(';')?.trim()?.lowercase() in mimeTypes

    /**
     * [canEdit] for a file known only by its name, so that a source that never builds a [Track]
     * (the library counting its folders) decides as the song lists do.
     */
    fun canEditFile(fileName: String, mimeType: String?): Boolean =
        canEdit(fileName.substringAfterLast('.', missingDelimiterValue = ""), mimeType)
}

/** Whether the app can read and write this song's tags (see [EditableFormats]). */
val Track.isEditable: Boolean
    get() = EditableFormats.canEditFile(displayName, mimeType)

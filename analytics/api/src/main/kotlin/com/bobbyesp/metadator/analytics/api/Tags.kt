/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.analytics.api

import com.bobbyesp.metadator.core.model.TrackField
import com.bobbyesp.metadator.tags.api.model.TagField
import com.bobbyesp.metadator.tags.api.model.TagMap

/**
 * What a file is, by its extension. The formats the app cannot edit are told apart too, to know
 * which ones people try to open; an extension nobody listed is [Other], never its own text.
 */
enum class AudioFormat(
    override val wire: String,
    val isLossless: Boolean,
    private vararg val extensions: String,
) : WireValue {
    Mp3("mp3", false, "mp3"),
    Mp2("mp2", false, "mp2"),
    Aac("aac", false, "aac"),

    /** AAC or ALAC, which cannot be distinguished by extension alone. */
    Mp4("mp4", false, "m4a", "m4p", "m4r", "mp4"),
    Audiobook("m4b", false, "m4b"),
    Flac("flac", true, "flac"),
    Ogg("ogg", false, "ogg", "oga"),
    Opus("opus", false, "opus"),
    Wav("wav", true, "wav"),
    Aiff("aiff", true, "aif", "aiff", "aifc"),
    Wma("wma", false, "wma", "asf"),
    Ape("ape", true, "ape"),
    WavPack("wavpack", true, "wv"),
    Dsd("dsd", true, "dsf", "dff"),
    Matroska("mka", false, "mka"),
    Midi("midi", false, "mid", "midi", "rmi", "xmf", "mxmf", "imy", "rtttl", "rtx", "ota"),
    Amr("amr", false, "amr", "awb"),
    ThreeGp("3gp", false, "3gp", "3gpp", "3ga"),
    WebM("webm", false, "webm", "weba"),
    Dolby("dolby", false, "ac3", "eac3", "ec3", "ac4"),
    Dts("dts", false, "dts"),
    Musepack("musepack", false, "mpc"),
    Speex("speex", false, "spx"),
    TrueAudio("tta", true, "tta"),
    Tracker("tracker", false, "mod", "xm", "it", "s3m"),
    Other("other", false),

    /** The file has no extension, or its name is not known. */
    Unknown("unknown", false);

    companion object {
        private val byExtension =
            entries.flatMap { format -> format.extensions.map { it to format } }.toMap()

        /** [extension] has no dot, in any case. */
        fun of(extension: String?): AudioFormat =
            if (extension.isNullOrBlank()) Unknown else byExtension[extension.lowercase()] ?: Other
    }
}

/** A tag, by what it is. A key the app has no name for is [Custom], never its own text. */
enum class Field(override val wire: String) : WireValue {
    Title("title"),
    Artist("artist"),
    Album("album"),
    AlbumArtist("album_artist"),
    Date("date"),
    Genre("genre"),
    Track("track"),
    Disc("disc"),
    Composer("composer"),
    Lyricist("lyricist"),
    Conductor("conductor"),
    Remixer("remixer"),
    Performer("performer"),
    Comment("comment"),
    Lyrics("lyrics"),
    Bpm("bpm"),
    Isrc("isrc"),
    Copyright("copyright"),
    Label("label"),
    Grouping("grouping"),
    Cover("cover"),

    /** The ids a lookup writes, such as MusicBrainz's. */
    Identifier("identifier"),
    Custom("custom"),
    None("none");

    companion object {
        private const val MUSICBRAINZ_PREFIX = "MUSICBRAINZ_"

        fun ofKey(key: String): Field {
            val normalized = TagMap.normalizeKey(key)
            return when {
                normalized in TagField.TrackTotalKeys -> Track
                normalized in TagField.DiscTotalKeys -> Disc
                normalized.startsWith(MUSICBRAINZ_PREFIX) -> Identifier
                else -> TagField.forKey(normalized)?.let { of(it) } ?: Custom
            }
        }

        fun of(field: TagField): Field =
            when (field) {
                TagField.Title -> Title
                TagField.Artist -> Artist
                TagField.Album -> Album
                TagField.AlbumArtist -> AlbumArtist
                TagField.Date -> Date
                TagField.Genre -> Genre
                TagField.TrackNumber -> Track
                TagField.DiscNumber -> Disc
                TagField.Composer -> Composer
                TagField.Lyricist -> Lyricist
                TagField.Conductor -> Conductor
                TagField.Remixer -> Remixer
                TagField.Performer -> Performer
                TagField.Comment -> Comment
                TagField.Lyrics -> Lyrics
                TagField.Bpm -> Bpm
                TagField.Isrc -> Isrc
                TagField.Copyright -> Copyright
                TagField.Label -> Label
                TagField.Grouping -> Grouping
            }

        fun of(field: TrackField): Field =
            when (field) {
                TrackField.Title -> Title
                TrackField.Artist -> Artist
                TrackField.Album -> Album
                TrackField.AlbumArtist -> AlbumArtist
                TrackField.Year -> Date
                TrackField.TrackNumber -> Track
                TrackField.Genre -> Genre
            }
    }
}

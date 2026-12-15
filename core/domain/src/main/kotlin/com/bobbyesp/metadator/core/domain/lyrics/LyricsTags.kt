/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics

import com.bobbyesp.metadator.core.model.PreferredLyricsFormat
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.lyrics.api.Lyrics
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import com.bobbyesp.metadator.lyrics.api.LyricsQuery
import com.bobbyesp.metadator.lyrics.api.LyricsType
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import com.bobbyesp.metadator.lyrics.api.format.Lrc
import com.bobbyesp.metadator.lyrics.api.format.LrcExportOptions
import com.bobbyesp.metadator.lyrics.api.format.Lyricsfile
import com.bobbyesp.metadator.lyrics.api.format.LyricsfileParseResult
import com.bobbyesp.metadator.lyrics.api.format.TimestampPrecision
import com.bobbyesp.metadator.lyrics.api.format.Ttml
import com.bobbyesp.metadator.tags.api.model.TagField

/** Maps [PreferredLyricsFormat] from user preferences into the serializer's [LyricsFormat]. */
fun PreferredLyricsFormat.toLyricsFormat(): LyricsFormat =
    when (this) {
        PreferredLyricsFormat.EnhancedLrc -> LyricsFormat.EnhancedLrc
        PreferredLyricsFormat.StandardLrc -> LyricsFormat.StandardLrc
        PreferredLyricsFormat.Ttml -> LyricsFormat.Ttml
        PreferredLyricsFormat.Lyricsfile -> LyricsFormat.Lyricsfile
    }

/** Builds [LrcExportOptions] from the user's [UserSettings]. */
fun UserSettings.toLrcExportOptions(enhanced: Boolean = true): LrcExportOptions =
    LrcExportOptions(
        includeMetadata = lrcIncludeHeaders,
        precision =
            if (lrcMillisecondPrecision) TimestampPrecision.Milliseconds
            else TimestampPrecision.Centiseconds,
        includeWordEndTimes = lrcIncludeWordEndTimes,
        includeGapMarkers = lrcIncludeGapMarkers,
        enhanced = enhanced,
    )

/**
 * Formats a canonical [LyricsDocument] into the chosen [format] for embedding or sidecar export.
 * Only the timing its type holds is written ([LyricsDocument.projected]).
 */
fun LyricsDocument.serialize(
    format: LyricsFormat,
    lrcOptions: LrcExportOptions = LrcExportOptions(),
): String {
    if (metadata.instrumental && format != LyricsFormat.Lyricsfile && format != LyricsFormat.Ttml) {
        return ""
    }
    val document = projected()
    return when (format) {
        LyricsFormat.Plain -> document.toPlainString()
        LyricsFormat.StandardLrc -> Lrc.write(document, lrcOptions.copy(enhanced = false))
        LyricsFormat.EnhancedLrc -> Lrc.write(document, lrcOptions.copy(enhanced = true))
        LyricsFormat.Ttml -> Ttml.write(document)
        LyricsFormat.Lyricsfile -> Lyricsfile.write(document)
    }
}

/**
 * Formats online [Lyrics] according to [settings] (Issue #95).
 *
 * When a rich Lyricsfile 1.0 YAML document is returned (for example with word-by-word timings), it
 * is parsed and serialized into [UserSettings.preferredLyricsFormat]. Plain-only results remain
 * plain text unless [PreferredLyricsFormat.Lyricsfile] is explicitly selected.
 */
fun formatLyricsForSettings(
    lyrics: Lyrics,
    settings: UserSettings,
    metadata: LyricsMetadata = LyricsMetadata(),
): String? {
    if (lyrics.instrumental) {
        return if (settings.preferredLyricsFormat == PreferredLyricsFormat.Lyricsfile) {
            Lyricsfile.write(
                LyricsDocument(
                    metadata = metadata.copy(instrumental = true),
                    type = LyricsType.Plain,
                )
            )
        } else {
            null
        }
    }

    val rawLyricsfile = lyrics.lyricsfile?.takeIf { it.isNotBlank() }
    if (rawLyricsfile != null) {
        val parsed = Lyricsfile.parse(rawLyricsfile)
        if (parsed is LyricsfileParseResult.Success) {
            val doc = parsed.document
            val merged =
                doc.copy(
                    metadata =
                        doc.metadata.copy(
                            title = doc.metadata.title.ifBlank { metadata.title },
                            artist = doc.metadata.artist.ifBlank { metadata.artist },
                            album = doc.metadata.album ?: metadata.album,
                            durationMs = doc.metadata.durationMs ?: metadata.durationMs,
                            language = doc.metadata.language ?: metadata.language,
                        )
                )
            if (settings.preferredLyricsFormat == PreferredLyricsFormat.Lyricsfile) {
                return Lyricsfile.write(merged.projected())
            }
            if (merged.type != LyricsType.Plain) {
                return merged.serialize(
                    format = settings.preferredLyricsFormat.toLyricsFormat(),
                    lrcOptions = settings.toLrcExportOptions(),
                )
            }
            // Fall through to plain/synced preference when the Lyricsfile has only plain lines.
        }
    }

    val synced = lyrics.synced?.takeIf { it.isNotBlank() }
    if (synced != null) {
        val doc = SongLyrics.parseToDocument(synced, metadata)
        return when (settings.preferredLyricsFormat) {
            PreferredLyricsFormat.EnhancedLrc ->
                if (doc.type == LyricsType.WordSynced) {
                    doc.serialize(LyricsFormat.EnhancedLrc, settings.toLrcExportOptions())
                } else {
                    synced
                }

            PreferredLyricsFormat.StandardLrc ->
                doc.serialize(LyricsFormat.StandardLrc, settings.toLrcExportOptions())

            PreferredLyricsFormat.Ttml -> doc.serialize(LyricsFormat.Ttml)
            PreferredLyricsFormat.Lyricsfile -> doc.serialize(LyricsFormat.Lyricsfile)
        }
    }

    val plain = lyrics.plain?.takeIf { it.isNotBlank() } ?: return null
    return if (settings.preferredLyricsFormat == PreferredLyricsFormat.Lyricsfile) {
        Lyricsfile.write(SongLyrics.parseToDocument(plain, metadata).projected())
    } else {
        plain
    }
}

/**
 * The tag fields that store found lyrics in a file. The editor and the batch both write lyrics
 * through this, so how lyrics are stored is decided here and nowhere else. Empty when there is
 * nothing to store (an instrumental).
 */
fun Lyrics.tagFields(
    settings: UserSettings = UserSettings(),
    metadata: LyricsMetadata = LyricsMetadata(),
): Map<String, List<String>> = lyricsTagFields(formatLyricsForSettings(this, settings, metadata))

/** The same, for lyrics already chosen as the text to store ([Lyrics.preferred]). */
fun lyricsTagFields(text: String?): Map<String, List<String>> =
    text?.takeIf { it.isNotBlank() }?.let { mapOf(TagField.Lyrics.key to listOf(it)) }.orEmpty()

/**
 * The text the lyrics editor opens found [Lyrics] as. A Lyricsfile is taken as it is, since it
 * holds every timing the editor can show.
 */
fun Lyrics.textForEditor(settings: UserSettings, metadata: LyricsMetadata): String? =
    lyricsfile ?: formatLyricsForSettings(this, settings, metadata)

fun LyricsMetadata.toQuery(): LyricsQuery =
    LyricsQuery(title = title, artist = artist, album = album, durationMs = durationMs)

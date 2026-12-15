/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.tags.taglib

import com.bobbyesp.metadator.tags.api.model.TagField
import com.bobbyesp.metadator.tags.api.model.TagMap
import java.util.Locale

/*
 * For the key "LYRICS", TagLib 2 creates an ID3v2 USLT frame whose description is "LYRICS"
 * (`FrameFactory::createFrameForProperty`), which players such as Symfonium display above the
 * lyrics text. Writing under "LYRICS:" produces an undescribed USLT frame (matching other taggers)
 * that reads back as "LYRICS". Only ID3v2 supports frame descriptions, so other formats would
 * store "LYRICS:" as a literal custom key.
 */

internal val LyricsKey = TagField.Lyrics.key

internal const val UndescribedLyricsKey = "LYRICS:"

/** The extensions TagLib opens as a format that keeps its tags in ID3v2 (`fileref_ext.cpp`). */
private val Id3v2Extensions =
    setOf("MP3", "MP2", "AAC", "WAV", "AIF", "AIFF", "AFC", "AIFC", "DSF", "DFF", "DSDIFF")

/** Whether TagLib, which picks the format by the extension first, writes ID3v2 to [path]. */
internal fun keepsTagsInId3v2(path: String?): Boolean {
    val name = path?.substringAfterLast('/') ?: return false
    return name.substringAfterLast('.', "").uppercase(Locale.ROOT) in Id3v2Extensions
}

/**
 * Returns [tags] with its single lyrics value remapped to [UndescribedLyricsKey], or null when
 * lyrics should be left as-is. Returns null if [current] already contains the same text (so TagLib
 * preserves the existing frame and its language) or if multiple lyrics values exist (which TagLib
 * stores in a TXXX frame).
 */
internal fun undescribedLyrics(tags: TagMap, current: List<String>): Map<String, List<String>>? {
    val lyrics = tags[LyricsKey].singleOrNull() ?: return null
    if (lyrics in current) return null
    return tags.toMap() - LyricsKey + (UndescribedLyricsKey to listOf(lyrics))
}

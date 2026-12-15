/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics

import com.bobbyesp.metadator.core.model.PreferredLyricsFormat
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import com.bobbyesp.metadator.lyrics.api.LyricSegment
import com.bobbyesp.metadator.lyrics.api.Lyrics
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import com.bobbyesp.metadator.lyrics.api.LyricsQuery
import com.bobbyesp.metadator.lyrics.api.LyricsType
import com.bobbyesp.metadator.lyrics.api.edit.LyricsDocumentEditor
import com.bobbyesp.metadator.lyrics.api.format.Lyricsfile
import com.bobbyesp.metadator.lyrics.api.format.LyricsfileParseResult
import com.bobbyesp.metadator.lyrics.api.format.Ttml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTagsTest {
    private val yamlWithWords =
        """
        version: '1.0'
        metadata:
          title: Hello
          artist: World
          album: Demo
          duration_ms: 120000
          language: en
        lines:
          - text: Hello world
            start_ms: 1000
            end_ms: 2500
            words:
              - text: 'Hello '
                start_ms: 1000
                end_ms: 1600
              - text: 'world'
                start_ms: 1600
                end_ms: 2500
        plain: |
          Hello world
        """
            .trimIndent()

    private val lyrics =
        Lyrics(
            plain = "Hello world",
            synced = "[00:01.00]Hello world",
            lyricsfile = yamlWithWords,
            hasWordSync = true,
        )

    private val metadata = LyricsMetadata(title = "Hello", artist = "World")

    @Test
    fun `converts LRCLIB lyricsfile to each preferred embedded format`() {
        val enhanced =
            formatLyricsForSettings(
                lyrics,
                UserSettings(preferredLyricsFormat = PreferredLyricsFormat.EnhancedLrc),
                metadata,
            )!!
        assertTrue(enhanced.contains("<00:01.00>Hello <00:01.60>world<00:02.50>"))

        val standard =
            formatLyricsForSettings(
                lyrics,
                UserSettings(preferredLyricsFormat = PreferredLyricsFormat.StandardLrc),
                metadata,
            )!!
        assertTrue(standard.contains("[00:01.00]Hello world"))
        assertTrue(!standard.contains("<00:01.00>"))

        val ttml =
            formatLyricsForSettings(
                lyrics,
                UserSettings(preferredLyricsFormat = PreferredLyricsFormat.Ttml),
                metadata,
            )!!
        assertTrue(Ttml.looksLikeTtml(ttml))
        assertTrue(ttml.contains("itunes:timing=\"Word\""))

        val yaml =
            formatLyricsForSettings(
                lyrics,
                UserSettings(preferredLyricsFormat = PreferredLyricsFormat.Lyricsfile),
                metadata,
            )!!
        assertTrue(Lyricsfile.parse(yaml) is LyricsfileParseResult.Success)
    }

    @Test
    fun `respects LRC header, precision, and gap marker settings`() {
        val formatted =
            formatLyricsForSettings(
                lyrics,
                UserSettings(
                    preferredLyricsFormat = PreferredLyricsFormat.EnhancedLrc,
                    lrcIncludeHeaders = true,
                    lrcMillisecondPrecision = true,
                    lrcIncludeWordEndTimes = false,
                    lrcIncludeGapMarkers = false,
                ),
                metadata,
            )!!

        assertTrue(formatted.contains("[ti:Hello]"))
        assertTrue(formatted.contains("<00:01.000>Hello <00:01.600>world"))
        assertTrue(!formatted.contains("[00:02.500]"))
    }

    @Test
    fun `instrumental returns null except for Lyricsfile`() {
        val inst = Lyrics(plain = null, synced = null, instrumental = true)
        assertNull(formatLyricsForSettings(inst, UserSettings(), metadata))
        val yaml =
            formatLyricsForSettings(
                inst,
                UserSettings(preferredLyricsFormat = PreferredLyricsFormat.Lyricsfile),
                metadata,
            )!!
        assertTrue(yaml.contains("instrumental: true"))
        assertEquals(emptyMap<String, List<String>>(), inst.tagFields())
    }

    private val wordDocument =
        LyricsDocument(
            lines =
                listOf(
                    LyricLineEntry(
                        1,
                        "Hello world",
                        startMs = 1_000,
                        endMs = 2_500,
                        segments =
                            listOf(
                                LyricSegment(2, "Hello ", startMs = 1_000, endMs = 1_600),
                                LyricSegment(3, "world", startMs = 1_600, endMs = 2_500),
                            ),
                    )
                ),
            type = LyricsType.WordSynced,
        )

    @Test
    fun `a document downgraded to line sync is written without word timings`() {
        val doc = LyricsDocumentEditor.convertType(wordDocument, LyricsType.LineSynced)
        assertTrue(doc.lines[0].segments.isNotEmpty())

        val lrc = doc.serialize(LyricsFormat.EnhancedLrc)
        assertTrue(lrc.contains("[00:01.00]Hello world"))
        assertFalse(lrc.contains("<00:01"))

        val yaml = doc.serialize(LyricsFormat.Lyricsfile)
        assertTrue(yaml.contains("start_ms: 1000"))
        assertFalse(yaml.contains("words:"))
    }

    @Test
    fun `a document downgraded to plain is written without timestamps`() {
        val doc = LyricsDocumentEditor.convertType(wordDocument, LyricsType.Plain)

        val lrc = doc.serialize(LyricsFormat.EnhancedLrc)
        assertTrue(lrc.contains("Hello world"))
        assertFalse(lrc.contains("[00:01"))
        val yaml = doc.serialize(LyricsFormat.Lyricsfile)
        assertFalse(yaml.contains("start_ms"))
        assertTrue(yaml.contains("Hello world"))
        assertFalse(doc.serialize(LyricsFormat.Ttml).contains("begin="))
    }

    @Test
    fun `the editor opens a Lyricsfile as it is and other lyrics as the settings write them`() {
        val settings = UserSettings(preferredLyricsFormat = PreferredLyricsFormat.StandardLrc)
        val withFile = Lyrics(plain = null, synced = "[00:01.00]Hi", lyricsfile = yamlWithWords)
        assertEquals(yamlWithWords, withFile.textForEditor(settings, LyricsMetadata()))
        assertEquals(
            "[00:01.00]Hi",
            Lyrics(plain = null, synced = "[00:01.00]Hi").textForEditor(settings, LyricsMetadata()),
        )
        assertNull(
            Lyrics(plain = null, synced = null, instrumental = true)
                .textForEditor(settings, LyricsMetadata())
        )
    }

    @Test
    fun `a song's metadata searches for its lyrics`() {
        val query = LyricsMetadata("Title", "Artist", "Album", 180_000L).toQuery()
        assertEquals(LyricsQuery("Title", "Artist", "Album", 180_000L), query)
    }
}

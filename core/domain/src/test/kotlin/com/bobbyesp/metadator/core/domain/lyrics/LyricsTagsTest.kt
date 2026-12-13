/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics

import com.bobbyesp.metadator.core.model.PreferredLyricsFormat
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.lyrics.api.Lyrics
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import com.bobbyesp.metadator.lyrics.api.Lyricsfile
import com.bobbyesp.metadator.lyrics.api.LyricsfileParseResult
import com.bobbyesp.metadator.lyrics.api.Ttml
import org.junit.Assert.assertEquals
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
}

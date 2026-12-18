/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api

import com.bobbyesp.metadator.lyrics.api.format.Lyricsfile
import com.bobbyesp.metadator.lyrics.api.format.Ttml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SongLyricsTest {
    @Test
    fun `nothing to show is null`() {
        assertNull(SongLyrics.parse(""))
        assertNull(SongLyrics.parse("  \n "))
    }

    @Test
    fun `text without times is plain`() {
        assertEquals(
            SongLyrics.Plain("Just words\nMore words"),
            SongLyrics.parse("Just words\nMore words\n"),
        )
    }

    @Test
    fun `a line lasts until the next one, and the last a while`() {
        val lyrics = SongLyrics.parse("[00:01.00]One\n[00:04.00]Two") as SongLyrics.Synced

        assertEquals(
            listOf(TimedLine(1_000, 4_000, "One"), TimedLine(4_000, 14_000, "Two")),
            lyrics.lines,
        )
        assertFalse(lyrics.isWordByWord)
    }

    @Test
    fun `an empty line is not shown but ends the one before`() {
        val lyrics =
            SongLyrics.parse("[00:01.00]One\n[00:03.00]\n[00:09.00]Two") as SongLyrics.Synced

        assertEquals(listOf("One", "Two"), lyrics.lines.map { it.text })
        assertEquals(3_000L, lyrics.lines.first().endMs)
    }

    @Test
    fun `a word lasts until the next one, and the last until its line ends`() {
        val lyrics =
            SongLyrics.parse("[00:01.00]<00:01.00>One <00:01.50>two\n[00:04.00]Next")
                as SongLyrics.Synced

        assertTrue(lyrics.isWordByWord)
        assertEquals(
            listOf(TimedWord(1_000, 1_500, 0, 3), TimedWord(1_500, 4_000, 4, 7)),
            lyrics.lines.first().words,
        )
    }

    @Test
    fun `an explicit end wins over the next start`() {
        val lyrics =
            SongLyrics.parse("[00:01.00]<00:01.00>One<00:02.00>\n[00:04.00]Next")
                as SongLyrics.Synced

        assertEquals(2_000L, lyrics.lines.first().endMs)
        assertEquals(2_000L, lyrics.lines.first().words.single().endMs)
    }

    @Test
    fun `reads TTML`() {
        val ttml =
            """<tt xmlns="http://www.w3.org/ns/ttml"><body><div>""" +
                """<p begin="1.0s" end="3.0s"><span begin="1.0s" end="1.5s">Hi</span> """ +
                """<span begin="2.0s" end="3.0s">there</span></p></div></body></tt>"""
        val lyrics = SongLyrics.parse(ttml) as SongLyrics.Synced

        assertEquals(
            listOf(
                TimedLine(
                    1_000,
                    3_000,
                    "Hi there",
                    listOf(TimedWord(1_000, 1_500, 0, 2), TimedWord(2_000, 3_000, 3, 8)),
                )
            ),
            lyrics.lines,
        )
    }

    @Test
    fun `XML that cannot be read is shown as it is`() {
        assertEquals(
            SongLyrics.Plain("<tt><body><p>broken"),
            SongLyrics.parse("<tt><body><p>broken"),
        )
    }

    @Test
    fun `untimed leading words and early first words are covered so word zero is never delayed`() {
        val leading =
            SongLyrics.parse("[00:10.00]Oh <00:10.40>my <00:10.80>love\n[00:12.00]Next")
                as SongLyrics.Synced
        assertEquals(
            listOf(
                TimedWord(10_000, 10_400, 0, 2),
                TimedWord(10_400, 10_800, 3, 5),
                TimedWord(10_800, 12_000, 6, 10),
            ),
            leading.lines.first().words,
        )

        val earlyWord =
            SongLyrics.parse("[00:10.50]<00:10.10>First <00:10.60>second") as SongLyrics.Synced
        assertEquals(10_100L, earlyWord.lines.first().startMs)
    }

    @Test
    fun `parses Lyricsfile YAML into word-synced SongLyrics and detects formats`() {
        val yaml =
            """
            version: '1.0'
            metadata:
              title: Song
              artist: Artist
            lines:
              - text: 'Hi there'
                start_ms: 1000
                end_ms: 2000
                words:
                  - text: 'Hi '
                    start_ms: 1000
                    end_ms: 1400
                  - text: 'there'
                    start_ms: 1400
                    end_ms: 2000
            """
                .trimIndent()

        val lyrics = SongLyrics.parse(yaml) as SongLyrics.Synced
        assertTrue(lyrics.isWordByWord)
        assertEquals(LyricsFormat.Lyricsfile, LyricsFormat.detect(yaml))
        assertEquals(LyricsFormat.Ttml, LyricsFormat.detect("<tt><body></body></tt>"))
        assertEquals(
            LyricsFormat.EnhancedLrc,
            LyricsFormat.detect("[00:01.00]<00:01.00>Hi"),
        )
        assertEquals(LyricsFormat.StandardLrc, LyricsFormat.detect("[00:01.00]Hi"))
        assertEquals(LyricsFormat.Plain, LyricsFormat.detect("Just text"))
    }

    @Test
    fun `each format has its sidecar file extension`() {
        assertEquals(
            listOf("txt", "lrc", "lrc", "ttml", "lyricsfile.yaml"),
            LyricsFormat.entries.map { it.fileExtension },
        )
    }
}

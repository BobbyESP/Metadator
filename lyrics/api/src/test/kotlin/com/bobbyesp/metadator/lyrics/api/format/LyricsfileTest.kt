/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api.format

import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import com.bobbyesp.metadator.lyrics.api.LyricSegment
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import com.bobbyesp.metadator.lyrics.api.LyricsType
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsfileTest {

    @Test
    fun `parses official minimal example`() {
        val yaml =
            """
            version: '1.0'

            metadata:
              title: 'Morning Light'
              artist: 'Example Artist'

            plain: |
              Morning light through the window
              A new day begins
            """
                .trimIndent()

        val res = Lyricsfile.parse(yaml) as LyricsfileParseResult.Success
        assertTrue(res.warnings.isEmpty())
        assertEquals(LyricsType.Plain, res.document.type)
        assertEquals("Morning Light", res.document.metadata.title)
        assertEquals("Example Artist", res.document.metadata.artist)
        assertEquals(
            "Morning light through the window\nA new day begins",
            res.document.toPlainString(),
        )
    }

    @Test
    fun `parses official instrumental example`() {
        val yaml =
            """
            version: '1.0'

            metadata:
              title: 'Quiet Transit'
              artist: 'Example Ensemble'
              duration_ms: 240000
              instrumental: true
            """
                .trimIndent()

        val res = Lyricsfile.parse(yaml) as LyricsfileParseResult.Success
        assertTrue(res.warnings.isEmpty())
        assertTrue(res.document.metadata.instrumental)
        assertEquals(240_000L, res.document.metadata.durationMs)
        assertTrue(res.document.lines.isEmpty())
        assertNull(SongLyrics.parse(yaml))
    }

    @Test
    fun `parses official line-synced example`() {
        val yaml =
            """
            version: '1.0'

            metadata:
              title: 'City Signals'
              artist: 'Example Artist'
              duration_ms: 198000
              language: 'en'
              instrumental: false

            lines:
              - text: 'Waiting for the signal'
                start_ms: 12400
                end_ms: 15750
              - text: 'Watching all the lights change'
                start_ms: 15800
                end_ms: 20100

            plain: |
              [Verse]
              Waiting for the signal
              Watching all the lights change
            """
                .trimIndent()

        val res = Lyricsfile.parse(yaml) as LyricsfileParseResult.Success
        assertEquals(LyricsType.LineSynced, res.document.type)
        assertEquals(2, res.document.lines.size)
        assertEquals(12_400L, res.document.lines[0].startMs)
        assertEquals(15_750L, res.document.lines[0].endMs)
        assertTrue(res.document.plainText!!.startsWith("[Verse]"))
    }

    @Test
    fun `parses official overlapping-vocals example without collapsing overlaps`() {
        val yaml =
            """
            version: '1.0'

            metadata:
              title: 'Two Voices'
              artist: 'Example Duo'
              language: 'en'

            lines:
              - text: 'I will follow the river'
                start_ms: 10000
                end_ms: 15000
              - text: 'Follow the river home'
                start_ms: 12500
                end_ms: 16500

            plain: |
              I will follow the river
              Follow the river home
            """
                .trimIndent()

        val res = Lyricsfile.parse(yaml) as LyricsfileParseResult.Success
        assertEquals(15_000L, res.document.lines[0].endMs)
        assertEquals(12_500L, res.document.lines[1].startMs)
    }

    @Test
    fun `parses official word-synced example and BobbyESP elrc sample`() {
        val yaml =
            """
            version: "1.0"
            metadata:
              title: Ejemplo
              artist: Artista de prueba
              album: Álbum de prueba
              duration_ms: 18000
              language: es
              instrumental: false
            lines:
              - text: Esta línea va palabra a palabra
                start_ms: 1200
                end_ms: 4300
                words:
                  - { text: "Esta ", start_ms: 1200, end_ms: 1650 }
                  - { text: "línea ", start_ms: 1650, end_ms: 2200 }
                  - { text: "va ", start_ms: 2200, end_ms: 2500 }
                  - { text: "palabra ", start_ms: 2500, end_ms: 3300 }
                  - { text: "a ", start_ms: 3300, end_ms: 3500 }
                  - { text: "palabra", start_ms: 3500, end_ms: 4300 }
              - text: Y esta solo tiene la frase sincronizada
                start_ms: 5000
                end_ms: 8200
              - text: Otra frase sin palabras
                start_ms: 9100
            """
                .trimIndent()

        val res = Lyricsfile.parse(yaml) as LyricsfileParseResult.Success
        assertEquals(LyricsType.WordSynced, res.document.type)
        assertEquals(3, res.document.lines.size)
        assertEquals(6, res.document.lines[0].segments.size)
        assertEquals("Esta ", res.document.lines[0].segments[0].text)

        val lrc =
            Lrc.write(
                res.document,
                LrcExportOptions(
                    includeMetadata = true,
                    precision = TimestampPrecision.Centiseconds,
                    includeWordEndTimes = true,
                    includeGapMarkers = true,
                    enhanced = true,
                ),
            )
        assertTrue(lrc.contains("[ti:Ejemplo]"))
        assertTrue(lrc.contains("[00:01.20]<00:01.20>Esta <00:01.65>línea "))
        assertTrue(lrc.contains("[00:04.30]"))
        assertTrue(lrc.contains("[00:05.00]Y esta solo tiene la frase sincronizada"))
        assertTrue(lrc.contains("[00:08.20]"))
        assertTrue(lrc.contains("[00:09.10]Otra frase sin palabras"))

        val playback = SongLyrics.parse(yaml) as SongLyrics.Synced
        assertTrue(playback.isWordByWord)
        assertEquals(3, playback.lines.size)
    }

    @Test
    fun `round-trips write and parse losslessly`() {
        val doc =
            LyricsDocument(
                metadata =
                    LyricsMetadata(
                        title = "Song: \"One\"",
                        artist = "Artist",
                        album = "Album",
                        durationMs = 123_456L,
                        language = "en",
                    ),
                lines =
                    listOf(
                        LyricLineEntry(
                            id = 1,
                            text = "Beautiful day",
                            startMs = 1_000,
                            endMs = 3_200,
                            segments =
                                listOf(
                                    LyricSegment(2, "Beau", 1_000, 1_400),
                                    LyricSegment(3, "ti", 1_400, 1_800),
                                    LyricSegment(4, "ful ", 1_800, 2_400),
                                    LyricSegment(5, "day", 2_400, 3_200),
                                ),
                        )
                    ),
                plainText = "Beautiful day",
                type = LyricsType.WordSynced,
            )

        val yaml = Lyricsfile.write(doc)
        val reparsed = (Lyricsfile.parse(yaml) as LyricsfileParseResult.Success).document
        assertEquals(doc.metadata, reparsed.metadata)
        assertEquals(doc.type, reparsed.type)
        assertEquals(1, reparsed.lines.size)
        assertEquals(
            doc.lines[0].segments.map { Triple(it.text, it.startMs, it.endMs) },
            reparsed.lines[0].segments.map { Triple(it.text, it.startMs, it.endMs) },
        )
    }

    @Test
    fun `separates structural errors from semantic timing warnings`() {
        val semanticWarn =
            """
            version: '1.1'
            metadata:
              title: Test
              artist: Artist
              offset_ms: 200
            lines:
              - text: "Hello world"
                start_ms: 1000
                end_ms: 500
                words:
                  - { text: "Different", start_ms: 1000 }
            """
                .trimIndent()

        val ok = Lyricsfile.parse(semanticWarn) as LyricsfileParseResult.Success
        assertTrue(ok.warnings.any { it is LyricsfileWarning.UnexpectedVersion })
        assertTrue(ok.warnings.any { it is LyricsfileWarning.UnsupportedOffsetMs })
        assertTrue(ok.warnings.any { it is LyricsfileWarning.EndBeforeStart })
        assertTrue(ok.warnings.any { it is LyricsfileWarning.WordsTextMismatch })

        val badVersion = "version: '2.0'\nmetadata:\n  title: X\n  artist: Y\nplain: hi"
        val fail = Lyricsfile.parse(badVersion) as LyricsfileParseResult.Failure
        assertNotNull(fail.error.message)
        assertFalse(Lyricsfile.looksLikeLyricsfile("[00:10.00] Normal LRC"))
    }
}

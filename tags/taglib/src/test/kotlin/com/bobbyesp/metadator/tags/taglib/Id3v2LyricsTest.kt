/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.tags.taglib

import com.bobbyesp.metadator.tags.api.model.TagMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Id3v2LyricsTest {

    private val tags =
        TagMap.of(
            "TITLE" to listOf("Halo"),
            "LYRICS" to listOf("Remember those walls I built"),
            "REPLAYGAIN_TRACK_GAIN" to listOf("-7.2 dB"),
        )

    @Test
    fun `new lyrics go under the key that writes no description, every other key as it was`() {
        val result = undescribedLyrics(tags, current = listOf("Older lyrics"))

        assertEquals(
            mapOf(
                "TITLE" to listOf("Halo"),
                "LYRICS:" to listOf("Remember those walls I built"),
                "REPLAYGAIN_TRACK_GAIN" to listOf("-7.2 dB"),
            ),
            result,
        )
    }

    @Test
    fun `lyrics added to a file that had none are renamed too`() {
        val result = undescribedLyrics(tags, current = emptyList())

        assertEquals(listOf("Remember those walls I built"), result?.get("LYRICS:"))
        assertFalse(result.orEmpty().containsKey("LYRICS"))
    }

    @Test
    fun `lyrics a frame already holds are left alone, so TagLib keeps that frame`() {
        assertNull(undescribedLyrics(tags, current = listOf("Remember those walls I built")))
        assertNull(
            undescribedLyrics(
                tags,
                current = listOf("Erinnerst du dich", "Remember those walls I built"),
            )
        )
    }

    @Test
    fun `several values or none are left alone`() {
        assertNull(
            undescribedLyrics(tags.with("LYRICS", listOf("One", "Two")), current = emptyList())
        )
        assertNull(undescribedLyrics(tags.without("LYRICS"), current = listOf("Old")))
    }

    @Test
    fun `only formats TagLib writes as ID3v2 get the renamed key`() {
        listOf(
                "/storage/emulated/0/Music/song.mp3",
                "/storage/emulated/0/Music/Song.MP3",
                "/storage/emulated/0/Music/take.wav",
                "/storage/emulated/0/Music/take.aiff",
                "/storage/emulated/0/Music/track.dsf",
            )
            .forEach { assertTrue(it, keepsTagsInId3v2(it)) }
        listOf(
                "/storage/emulated/0/Music/song.flac",
                "/storage/emulated/0/Music/song.m4a",
                "/storage/emulated/0/Music/song.opus",
                "/storage/emulated/0/Music/song.ogg",
                "/storage/emulated/0/Music/album.mp3/song",
                "/storage/emulated/0/Music/song",
                null,
            )
            .forEach { assertFalse(it.toString(), keepsTagsInId3v2(it)) }
    }
}

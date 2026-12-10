/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.data

import com.bobbyesp.metadator.core.domain.lyrics.LyricsDraft
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FileLyricsDraftsTest {
    private val dir: File = Files.createTempDirectory("drafts").toFile()

    @After fun cleanUp() = dir.deleteRecursively().let {}

    private fun TestScope.drafts() =
        FileLyricsDrafts(dir, this, StandardTestDispatcher(testScheduler))

    @Test
    fun `a session is read back in order, and lyrics one song at a time`() = runTest {
        val written = drafts()
        written.answer("s1", "content://media/1", "found_synced", "[00:01.00]Héllo\nworld")
        written.answer("s1", "content://media/2", "not_found", null)
        written.choose("s1", null, chosen = false)
        written.choose("s1", "content://media/1", chosen = true)
        written.answer("s1", "content://media/3", "found_plain", "日本語の歌詞")

        // Simulate a fresh process with no in-memory state, reading strictly from disk.
        val read = drafts()
        val records = read.read("s1")

        assertEquals(
            listOf(
                LyricsDraft.Answer("content://media/1", "found_synced", hasLyrics = true),
                LyricsDraft.Answer("content://media/2", "not_found", hasLyrics = false),
                LyricsDraft.Choice(null, chosen = false),
                LyricsDraft.Choice("content://media/1", chosen = true),
                LyricsDraft.Answer("content://media/3", "found_plain", hasLyrics = true),
            ),
            records,
        )
        assertEquals("[00:01.00]Héllo\nworld", read.lyrics("s1", "content://media/1"))
        assertEquals("日本語の歌詞", read.lyrics("s1", "content://media/3"))
        assertNull(read.lyrics("s1", "content://media/2"))
        assertEquals(emptyList<LyricsDraft>(), read.read("other"))
    }

    @Test
    fun `a line cut short is skipped, and lyrics past the end of their file are not trusted`() =
        runTest {
            val drafts = drafts()
            drafts.answer("s", "content://media/1", "found_plain", "words")
            File(dir, "s.log").appendText("A\tcontent://media/2\tfound_pl")
            File(dir, "s.log").appendText("\nA\tcontent://media/3\tfound_plain\t999\t5\n")

            val records = drafts().read("s")

            assertEquals(
                listOf(
                    LyricsDraft.Answer("content://media/1", "found_plain", hasLyrics = true),
                    LyricsDraft.Answer("content://media/3", "found_plain", hasLyrics = false),
                ),
                records,
            )
        }

    @Test
    fun `a discarded session leaves nothing behind, and a session never names a path`() = runTest {
        val drafts = drafts()
        drafts.answer("../../escape", "content://media/1", "found_plain", "words")
        assertTrue(File(dir, "escape.log").exists())

        drafts.discard("../../escape")
        advanceUntilIdle()

        assertFalse(File(dir, "escape.log").exists())
        assertFalse(File(dir, "escape.txt").exists())
        assertEquals(emptyList<LyricsDraft>(), drafts.read("../../escape"))
    }

    @Test
    fun `sessions too old to be returned to are deleted`() = runTest {
        dir.mkdirs()
        val old = File(dir, "old.log").apply { writeText("") }
        old.setLastModified(System.currentTimeMillis() - 4 * 24 * 3_600_000L)
        val recent = File(dir, "recent.log").apply { writeText("") }

        drafts()
        advanceUntilIdle()

        assertFalse(old.exists())
        assertTrue(recent.exists())
    }
}

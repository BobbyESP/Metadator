/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics.batch

import com.bobbyesp.metadator.core.domain.FakeBackupStore
import com.bobbyesp.metadator.core.domain.FakeFileInfo
import com.bobbyesp.metadator.core.domain.FakeIndexer
import com.bobbyesp.metadator.core.domain.FakeLibrary
import com.bobbyesp.metadator.core.domain.FakeLyricsProvider
import com.bobbyesp.metadator.core.domain.FakeTagFiles
import com.bobbyesp.metadator.core.domain.FakeWriteAccess
import com.bobbyesp.metadator.core.domain.batch.BatchItem
import com.bobbyesp.metadator.core.domain.batch.BatchRunner
import com.bobbyesp.metadator.core.domain.lyrics.FindLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.LyricsDraft
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.lyrics.api.Lyrics
import com.bobbyesp.metadator.lyrics.api.LyricsQuery
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BatchLyricsTest {
    private val synced = Lyrics(plain = "words", synced = "[00:01.00]words")
    private val plain = Lyrics(plain = "words", synced = null)

    private fun target(
        number: Int,
        existing: ExistingLyrics = ExistingLyrics.None,
        query: LyricsQuery? = LyricsQuery("Song $number", "Artist"),
    ) =
        LyricsTarget(
            item = BatchItem(ContentRef("content://media/$number"), "song$number.mp3"),
            title = "Song $number",
            artist = "Artist",
            query = query,
            existing = existing,
        )

    private fun search(
        provider: FakeLyricsProvider,
        plan: LyricsSearchProgress,
        concurrency: Int = 2,
    ) = FindBatchLyricsUseCase(FindLyricsUseCase(provider), concurrency)(plan)

    @Test
    fun `songs with lyrics are kept as the scope says, and ones that cannot be looked up always`() {
        val plan =
            LyricsSearchProgress.plan(
                listOf(target(1), target(2, ExistingLyrics.Plain), target(3, query = null)),
                scope = LyricsScope.WithoutLyrics,
            )

        assertEquals(
            listOf(
                LyricsStatus.Waiting,
                LyricsStatus.Done(LyricsOutcome.HasLyrics),
                LyricsStatus.Done(LyricsOutcome.MissingInfo),
            ),
            plan.entries.map { it.status },
        )
        assertEquals(1, plan.toSearch)

        val replacing =
            LyricsSearchProgress.plan(
                listOf(target(2, ExistingLyrics.Plain)),
                scope = LyricsScope.All,
            )
        assertEquals(LyricsStatus.Waiting, replacing.entries.single().status)

        val upgrading =
            LyricsSearchProgress.plan(
                listOf(
                    target(1),
                    target(2, ExistingLyrics.Plain),
                    target(3, ExistingLyrics.Synced),
                ),
                scope = LyricsScope.WithoutSynced,
            )
        assertEquals(
            listOf(
                LyricsStatus.Waiting,
                LyricsStatus.Waiting,
                LyricsStatus.Done(LyricsOutcome.HasLyrics),
            ),
            upgrading.entries.map { it.status },
        )
    }

    @Test
    fun `lyrics found that a song already has are the same, not new lyrics to write`() = runTest {
        val provider = FakeLyricsProvider { LyricsResult.Found(synced) }
        val same =
            target(1, ExistingLyrics.Synced)
                .copy(existingDigest = lyricsDigest("\r\n[00:01.00]words  \r\n\n"))
        val other =
            target(2, ExistingLyrics.Synced).copy(existingDigest = lyricsDigest("[00:01.00]other"))
        val plan = LyricsSearchProgress.plan(listOf(same, other), scope = LyricsScope.All)

        val events = search(provider, plan).toList()
        val progress = events.fold(plan, LyricsSearchProgress::apply)

        assertEquals(
            listOf(LyricsOutcome.Unchanged, LyricsOutcome.FoundSynced),
            progress.entries.map { it.outcome },
        )
        assertEquals(1, progress.foundCount)
        assertTrue(LyricsOutcome.Unchanged.wasSearched)
        val texts =
            events.filterIsInstance<LyricsSearchEvent.Finished>().associate {
                it.index to it.lyrics
            }
        assertNull(texts[0])
        assertEquals("[00:01.00]words", texts[1])
    }

    @Test
    fun `a digest ignores line endings and the spaces around lines, not the words`() {
        assertEquals(lyricsDigest("a\nb"), lyricsDigest("\n  a \r\nb\n\n"))
        assertTrue(lyricsDigest("a\nb") != lyricsDigest("a\nc"))
        assertTrue(lyricsDigest("a\nb") != lyricsDigest("ab"))
    }

    @Test
    fun `a search is replayed from its drafts, with the user's choices in order`() {
        val plan =
            LyricsSearchProgress.plan((1..4).map { target(it) }, scope = LyricsScope.WithoutLyrics)
        val uri = { n: Int -> "content://media/$n" }
        val drafts =
            listOf(
                LyricsDraft.Answer(uri(1), "found_synced", hasLyrics = true),
                LyricsDraft.Answer(uri(2), "not_found", hasLyrics = false),
                LyricsDraft.Answer(uri(3), "found_plain", hasLyrics = true),
                // Lyrics whose text was lost are asked for again.
                LyricsDraft.Answer(uri(4), "found_plain", hasLyrics = false),
                LyricsDraft.Answer("content://media/gone", "found_plain", hasLyrics = true),
                LyricsDraft.Choice(null, chosen = false),
                LyricsDraft.Choice(uri(3), chosen = true),
                LyricsDraft.Choice(uri(2), chosen = true),
            )

        val (progress, chosen) = plan.replay(drafts)

        assertEquals(
            listOf(
                LyricsOutcome.FoundSynced,
                LyricsOutcome.NotFound,
                LyricsOutcome.FoundPlain,
                null,
            ),
            progress.entries.map { it.outcome },
        )
        assertEquals(setOf(2), chosen)
        assertEquals(LyricsStatus.Waiting, progress.entries[3].status)
    }

    @Test
    fun `every outcome keeps its name across versions`() {
        val outcomes =
            listOf(
                LyricsOutcome.FoundSynced,
                LyricsOutcome.FoundPlain,
                LyricsOutcome.Unchanged,
                LyricsOutcome.Instrumental,
                LyricsOutcome.KeptSynced,
                LyricsOutcome.NotFound,
                LyricsOutcome.Offline,
                LyricsOutcome.Failed(""),
                LyricsOutcome.HasLyrics,
                LyricsOutcome.MissingInfo,
                LyricsOutcome.NotSearched,
            )
        outcomes.forEach {
            assertEquals(it, LyricsOutcome.fromCode(LyricsOutcome.code(it)))
        }
        assertNull(LyricsOutcome.fromCode("from_the_future"))
    }

    @Test
    fun `plain lyrics found for a song with synced ones are kept out unless replacing is asked`() =
        runTest {
            val provider = FakeLyricsProvider { query ->
                if (query.title == "Song 3") LyricsResult.Found(synced)
                else LyricsResult.Found(plain)
            }
            val plan =
                LyricsSearchProgress.plan(
                    listOf(
                        target(1, ExistingLyrics.Synced),
                        target(2, ExistingLyrics.Plain),
                        target(3, ExistingLyrics.Synced),
                        target(4),
                    ),
                    scope = LyricsScope.All,
                )
            val find = FindBatchLyricsUseCase(FindLyricsUseCase(provider), 2)

            val kept = find(plan).toList().fold(plan, LyricsSearchProgress::apply)
            val replacing =
                find(plan, replaceSynced = true).toList().fold(plan, LyricsSearchProgress::apply)

            assertEquals(
                listOf(
                    LyricsOutcome.KeptSynced,
                    LyricsOutcome.FoundPlain,
                    LyricsOutcome.FoundSynced,
                    LyricsOutcome.FoundPlain,
                ),
                kept.entries.map { it.outcome },
            )
            assertEquals(3, kept.foundCount)
            assertNull(kept.entries[0].found)
            assertTrue(kept.isComplete)
            assertEquals(1f, kept.fraction, 0f)
            assertEquals(4, replacing.foundCount)
            assertEquals(LyricsOutcome.FoundPlain, replacing.entries[0].outcome)
        }

    @Test
    fun `every outcome is reported, synced lyrics before plain`() = runTest {
        val provider = FakeLyricsProvider { query ->
            when (query.title) {
                "Song 1" -> LyricsResult.Found(synced)
                "Song 2" -> LyricsResult.Found(plain)
                "Song 3" -> LyricsResult.NotFound
                "Song 4" -> LyricsResult.Found(Lyrics(null, null, instrumental = true))
                else -> LyricsResult.Failed("boom")
            }
        }
        val plan =
            LyricsSearchProgress.plan((1..5).map { target(it) }, scope = LyricsScope.WithoutLyrics)

        val progress = search(provider, plan).toList().fold(plan, LyricsSearchProgress::apply)

        assertTrue(progress.isComplete)
        assertEquals(
            listOf(
                LyricsOutcome.FoundSynced,
                LyricsOutcome.FoundPlain,
                LyricsOutcome.NotFound,
                LyricsOutcome.Instrumental,
                LyricsOutcome.Failed("boom"),
            ),
            progress.entries.map { it.outcome },
        )
        assertEquals(2, progress.foundCount)
        assertEquals(1f, progress.fraction, 0f)
    }

    @Test
    fun `only the title, artist, album and duration are sent, and only for waiting songs`() =
        runTest {
            val query = LyricsQuery("Song 1", "Artist", "Album", 1000)
            val provider = FakeLyricsProvider { LyricsResult.NotFound }
            val plan =
                LyricsSearchProgress.plan(
                    listOf(target(1, query = query), target(2, ExistingLyrics.Plain)),
                    scope = LyricsScope.WithoutLyrics,
                )

            search(provider, plan).toList()

            assertEquals(listOf(query), provider.queries)
        }

    @Test
    fun `the provider is asked about a few songs at a time`() = runTest {
        val provider = FakeLyricsProvider(latencyMs = 100) { LyricsResult.NotFound }
        val plan =
            LyricsSearchProgress.plan((1..6).map { target(it) }, scope = LyricsScope.WithoutLyrics)

        search(provider, plan, concurrency = 2).toList()

        assertEquals(2, provider.maxInFlight)
        assertEquals(6, provider.queries.size)
        // Six queries at concurrency 2 take three 100 ms rounds.
        assertEquals(300, currentTime)
    }

    @Test
    fun `a search is sequential when asked for one at a time`() = runTest {
        val provider = FakeLyricsProvider(latencyMs = 100) { LyricsResult.NotFound }
        val plan =
            LyricsSearchProgress.plan((1..3).map { target(it) }, scope = LyricsScope.WithoutLyrics)

        search(provider, plan, concurrency = 1).toList()

        assertEquals(1, provider.maxInFlight)
    }

    @Test
    fun `once offline, the rest is not asked`() = runTest {
        val provider = FakeLyricsProvider { LyricsResult.Offline }
        val plan =
            LyricsSearchProgress.plan((1..5).map { target(it) }, scope = LyricsScope.WithoutLyrics)

        val progress =
            search(provider, plan, concurrency = 1).toList().fold(plan, LyricsSearchProgress::apply)

        assertEquals(1, provider.queries.size)
        assertTrue(progress.entries.all { it.outcome == LyricsOutcome.Offline })
    }

    @Test
    fun `a provider that throws is a failure, not a crash`() = runTest {
        val provider = FakeLyricsProvider { error("unexpected") }
        val plan = LyricsSearchProgress.plan(listOf(target(1)), scope = LyricsScope.WithoutLyrics)

        val progress = search(provider, plan).toList().fold(plan, LyricsSearchProgress::apply)

        assertEquals(LyricsOutcome.Failed("unexpected"), progress.entries.single().outcome)
    }

    @Test
    fun `stopping a search asks for no more and gives up on the rest`() = runTest {
        val provider = FakeLyricsProvider(latencyMs = 100) { LyricsResult.Found(synced) }
        var progress =
            LyricsSearchProgress.plan((1..4).map { target(it) }, scope = LyricsScope.WithoutLyrics)
        val initial = progress

        val job = launch {
            search(provider, initial, concurrency = 1).collect { progress = progress.apply(it) }
        }
        advanceTimeBy(150)
        job.cancel()
        advanceUntilIdle()
        progress = progress.stopped()

        assertEquals(2, provider.queries.size)
        assertEquals(
            listOf(
                LyricsOutcome.FoundSynced,
                LyricsOutcome.NotSearched,
                LyricsOutcome.NotSearched,
                LyricsOutcome.NotSearched,
            ),
            progress.entries.map { it.outcome },
        )
    }

    @Test
    fun `targets are read the way the editor reads a song to look its lyrics up`() = runTest {
        val full = ContentRef("content://media/1")
        val noArtist = ContentRef("content://media/2")
        val unreadable = ContentRef("content://media/3")
        val synced = ContentRef("content://media/4")
        val files =
            FakeTagFiles(
                mapOf(
                    full to
                        TagSnapshot(
                            TagMap.of(
                                "TITLE" to listOf("Halo"),
                                "ARTIST" to listOf("Beyoncé", "Someone"),
                                "ALBUM" to listOf("I Am"),
                                "LYRICS" to listOf("Remember those walls"),
                            ),
                            emptyList(),
                        ),
                    noArtist to TagSnapshot(TagMap.of("TITLE" to listOf("Intro")), emptyList()),
                    synced to
                        TagSnapshot(
                            TagMap.of(
                                "TITLE" to listOf("Sync"),
                                "ARTIST" to listOf("Someone"),
                                "LYRICS" to listOf("[00:01.00]Remember\n[00:03.00]those walls"),
                            ),
                            emptyList(),
                        ),
                )
            )
        val load =
            LoadLyricsTargetsUseCase(FakeFileInfo(mapOf(full to "halo.flac")), files, FakeLibrary())

        val targets = load(listOf(full, noArtist, unreadable, synced))

        assertEquals(listOf(full, noArtist, synced), targets.map { it.item.ref })
        assertEquals("halo.flac", targets[0].item.displayName)
        assertEquals(LyricsQuery("Halo", "Beyoncé", "I Am", 1000), targets[0].query)
        assertEquals(ExistingLyrics.Plain, targets[0].existing)
        assertNull(targets[1].query)
        assertFalse(targets[1].hasLyrics)
        assertEquals(ExistingLyrics.Synced, targets[2].existing)
        assertEquals(lyricsDigest("Remember those walls"), targets[0].existingDigest)
        assertNull(targets[1].existingDigest)
    }

    @Test
    fun `lyrics are written alone, backed up, and every file can be undone`() = runTest {
        val refs = (1..3).map { ContentRef("content://media/$it") }
        val original = { number: Int ->
            TagSnapshot(
                TagMap.of(
                    "TITLE" to listOf("Song $number"),
                    "REPLAYGAIN_TRACK_GAIN" to listOf("-6 dB"),
                ),
                emptyList(),
            )
        }
        val files = FakeTagFiles(refs.withIndex().associate { (i, ref) -> ref to original(i + 1) })
        val backups = FakeBackupStore()
        val indexer = FakeIndexer()
        val runner =
            BatchRunner(
                this,
                SaveTagChangesUseCase(files, files, backups, indexer, FakeWriteAccess()),
                backups,
            )
        val entries =
            listOf(
                LyricsEntry(target(1), LyricsStatus.Done(LyricsOutcome.FoundSynced)),
                LyricsEntry(target(2), LyricsStatus.Done(LyricsOutcome.NotFound)),
                LyricsEntry(target(3), LyricsStatus.Done(LyricsOutcome.FoundPlain)),
            )

        val texts = mapOf(refs[0].uri to "[00:01.00]words", refs[2].uri to "words")
        runner.startWritingLyrics(entries, lyricsOf = { texts[it.target.item.ref.uri] })
        advanceUntilIdle()

        val progress = runner.progress.value!!
        assertFalse(progress.isRunning)
        assertEquals(2, progress.saved.size)
        assertEquals(listOf(refs[0], refs[2]), files.writes)
        assertEquals(listOf("[00:01.00]words"), files.files.getValue(refs[0]).tags["LYRICS"])
        assertEquals(listOf("words"), files.files.getValue(refs[2]).tags["LYRICS"])
        assertEquals(original(2), files.files.getValue(refs[1]))
        assertEquals(listOf("-6 dB"), files.files.getValue(refs[0]).tags["REPLAYGAIN_TRACK_GAIN"])
        assertEquals(listOf("Song 1"), files.files.getValue(refs[0]).tags["TITLE"])

        val restore = RestoreBackupUseCase(backups, files, files, indexer, FakeWriteAccess())
        progress.backups.forEach { assertTrue(restore(it) is RestoreOutcome.Restored) }
        assertEquals(original(1), files.files.getValue(refs[0]))
        assertEquals(original(3), files.files.getValue(refs[2]))
    }
}

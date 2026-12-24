/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.lyrics

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.bobbyesp.metadator.analytics.api.NoAnalytics
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.domain.analytics.BatchReporter
import com.bobbyesp.metadator.core.domain.analytics.SaveRecorder
import com.bobbyesp.metadator.core.domain.analytics.UsageStore
import com.bobbyesp.metadator.core.domain.batch.BatchItem
import com.bobbyesp.metadator.core.domain.batch.BatchRunner
import com.bobbyesp.metadator.core.domain.lyrics.FindLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.LyricsDraft
import com.bobbyesp.metadator.core.domain.lyrics.LyricsDrafts
import com.bobbyesp.metadator.core.domain.lyrics.batch.FindBatchLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.batch.LoadLyricsTargetsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsScope
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.feature.batch.R
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.AudioFileInfo
import com.bobbyesp.metadator.library.api.AudioFolder
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.library.api.FileDescription
import com.bobbyesp.metadator.library.api.MediaIndexer
import com.bobbyesp.metadator.library.api.WriteAccess
import com.bobbyesp.metadator.lyrics.api.Lyrics
import com.bobbyesp.metadator.lyrics.api.LyricsProvider
import com.bobbyesp.metadator.lyrics.api.LyricsQuery
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import com.bobbyesp.metadator.tags.api.TagReadResult
import com.bobbyesp.metadator.tags.api.TagReader
import com.bobbyesp.metadator.tags.api.TagWriteResult
import com.bobbyesp.metadator.tags.api.TagWriter
import com.bobbyesp.metadator.tags.api.backup.BackupId
import com.bobbyesp.metadator.tags.api.backup.BackupSummary
import com.bobbyesp.metadator.tags.api.backup.BatchId
import com.bobbyesp.metadator.tags.api.backup.TagBackup
import com.bobbyesp.metadator.tags.api.backup.TagBackupStore
import com.bobbyesp.metadator.tags.api.model.AudioProperties
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.TagChanges
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsBatchViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val dispatchers = AppDispatchers(io = testDispatcher, default = testDispatcher)
    private val ref = ContentRef("content://media/42")

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `lyricsOf and save wait for queued journal writes before reading drafts`() =
        runTest(testDispatcher) {
            val gate = CompletableDeferred<Unit>()
            val h = TestHarness(this, answerGate = gate)
            val vm = h.createViewModel()
            advanceUntilIdle()
            assertEquals(LyricsStage.Setup, vm.state.value.stage)

            vm.onIntent(LyricsBatchIntent.Start)
            testScheduler.runCurrent()
            // Search finished and entered Review while the journal answer write is still suspended.
            assertEquals(LyricsStage.Review, vm.state.value.stage)

            val preview = async { vm.lyricsOf(0) }
            testScheduler.runCurrent()
            assertFalse(preview.isCompleted)

            vm.onIntent(LyricsBatchIntent.Save)
            testScheduler.runCurrent()
            assertEquals(LyricsStage.Review, vm.state.value.stage)

            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals("[00:01.00]Synced line", preview.await())
            assertEquals(LyricsStage.Done, vm.state.value.stage)
            assertEquals(
                listOf("[00:01.00]Synced line"),
                h.tagFiles.files.getValue(ref).tags["LYRICS"],
            )
        }

    @Test
    fun `save reports an error message when write access throws`() =
        runTest(testDispatcher) {
            val h = TestHarness(this)
            h.writeAccess.throwOnRequest = IllegalArgumentException("Invalid URI")
            val vm = h.createViewModel()
            advanceUntilIdle()

            vm.onIntent(LyricsBatchIntent.Start)
            advanceUntilIdle()

            vm.messages.test {
                vm.onIntent(LyricsBatchIntent.Save)
                advanceUntilIdle()
                val msg = awaitItem()
                assertTrue(msg.long)
            }
            assertEquals(LyricsStage.Review, vm.state.value.stage)
            assertFalse(vm.state.value.preparingSave)
        }

    @Test
    fun `save ignores request while another batch is still running`() =
        runTest(testDispatcher) {
            val h = TestHarness(this)
            val vm = h.createViewModel()
            advanceUntilIdle()

            vm.onIntent(LyricsBatchIntent.Start)
            advanceUntilIdle()

            val blocker = CompletableDeferred<Unit>()
            h.runner.start(
                items = listOf(BatchItem(ref, "song.flac")),
                prepare = { _, _ -> blocker.await() },
            ) { _, _ ->
                TagChanges()
            }
            testScheduler.runCurrent()
            assertTrue(h.runner.isRunning)
            assertTrue(vm.state.value.otherBatchRunning)
            assertFalse(vm.state.value.canSave)

            vm.onIntent(LyricsBatchIntent.Save)
            testScheduler.runCurrent()
            assertEquals(LyricsStage.Review, vm.state.value.stage)

            blocker.complete(Unit)
            advanceUntilIdle()
            assertFalse(vm.state.value.otherBatchRunning)
            assertTrue(vm.state.value.canSave)
        }

    @Test
    fun `undoAll closes cleanly and reports progress when restore throws`() =
        runTest(testDispatcher) {
            val h = TestHarness(this)
            val vm = h.createViewModel()
            advanceUntilIdle()

            vm.onIntent(LyricsBatchIntent.Start)
            advanceUntilIdle()
            vm.onIntent(LyricsBatchIntent.Save)
            advanceUntilIdle()
            assertEquals(LyricsStage.Done, vm.state.value.stage)

            h.backups.throwOnLoad = IllegalStateException("DB failure")
            vm.effects.test {
                vm.onIntent(LyricsBatchIntent.UndoAll)
                advanceUntilIdle()
                assertEquals(LyricsBatchEffect.Close, awaitItem())
            }
            assertEquals(null, h.runner.progress.value)
        }

    @Test
    fun `toggleChosen ignores out of bounds index`() =
        runTest(testDispatcher) {
            val h = TestHarness(this)
            val vm = h.createViewModel()
            advanceUntilIdle()

            vm.onIntent(LyricsBatchIntent.Start)
            advanceUntilIdle()
            assertEquals(setOf(0), vm.state.value.chosen)

            vm.onIntent(LyricsBatchIntent.ToggleChosen(99))
            advanceUntilIdle()
            assertEquals(setOf(0), vm.state.value.chosen)
        }

    @Test
    fun `duplicate refs are deduplicated before loading and searching`() =
        runTest(testDispatcher) {
            var queries = 0
            val h =
                TestHarness(
                    this,
                    find = {
                        queries++
                        LyricsResult.Found(Lyrics(plain = "Plain", synced = "[00:01.00]Synced"))
                    },
                )
            val vm = h.createViewModel(refs = listOf(ref.uri, ref.uri, ref.uri))
            advanceUntilIdle()

            assertEquals(1, vm.state.value.total)
            assertEquals(1, vm.state.value.targets.size)

            vm.onIntent(LyricsBatchIntent.Start)
            advanceUntilIdle()

            assertEquals(1, queries)
            assertEquals(setOf(0), vm.state.value.chosen)
        }

    @Test
    fun `toggleChosen ignores non writable entries and setup intents are ignored outside setup`() =
        runTest(testDispatcher) {
            val missingRef = ContentRef("content://media/43")
            val h =
                TestHarness(
                    this,
                    extraFiles =
                        mapOf(
                            missingRef to
                                TagSnapshot(
                                    TagMap.of(
                                        "TITLE" to listOf("Missing"),
                                        "ARTIST" to listOf("Artist"),
                                    ),
                                    emptyList(),
                                )
                        ),
                    find = { query ->
                        if (query.title == "Missing") LyricsResult.NotFound
                        else LyricsResult.Found(Lyrics(plain = "Plain", synced = "[00:01.00]Ok"))
                    },
                )
            val savedState = SavedStateHandle()
            val vm =
                h.createViewModel(
                    refs = listOf(ref.uri, missingRef.uri),
                    savedState = savedState,
                )
            advanceUntilIdle()

            vm.onIntent(LyricsBatchIntent.Start)
            advanceUntilIdle()
            assertEquals(LyricsStage.Review, vm.state.value.stage)
            assertEquals(setOf(0), vm.state.value.chosen)

            vm.onIntent(LyricsBatchIntent.ToggleChosen(1))
            vm.onIntent(LyricsBatchIntent.SetScope(LyricsScope.All))
            vm.onIntent(LyricsBatchIntent.SetReplaceSynced(true))
            advanceUntilIdle()

            assertEquals(setOf(0), vm.state.value.chosen)
            assertEquals(LyricsScope.WithoutLyrics, vm.state.value.scope)
            assertFalse(vm.state.value.replaceSynced)
            assertEquals(null, savedState.get<String>("lyrics_scope"))
            assertEquals(null, savedState.get<Boolean>("lyrics_replace_synced"))
        }

    @Test
    fun `foreign running batch cannot be cancelled or cleared by this screen`() =
        runTest(testDispatcher) {
            val h = TestHarness(this)
            val vm = h.createViewModel()
            advanceUntilIdle()

            val blocker = CompletableDeferred<Unit>()
            h.runner.start(
                items = listOf(BatchItem(ref, "song.flac")),
                prepare = { _, _ -> blocker.await() },
            ) { _, _ ->
                TagChanges()
            }
            testScheduler.runCurrent()
            assertTrue(vm.state.value.otherBatchRunning)

            vm.onIntent(LyricsBatchIntent.CancelSave)
            testScheduler.runCurrent()
            assertTrue(h.runner.isRunning)

            vm.effects.test {
                vm.onIntent(LyricsBatchIntent.Dismiss)
                advanceUntilIdle()
                assertEquals(LyricsBatchEffect.Close, awaitItem())
            }
            // Dismissing must not clear progress owned by another batch.
            assertNotNull(h.runner.progress.value)

            blocker.complete(Unit)
            advanceUntilIdle()
            assertFalse(h.runner.progress.value?.wasCancelled == true)
        }

    @Test
    fun `save locks selection and dismiss while waiting for write access`() =
        runTest(testDispatcher) {
            val accessGate = CompletableDeferred<AccessResult>()
            val h = TestHarness(this)
            h.writeAccess.canWriteResult = false
            h.writeAccess.requestGate = accessGate
            val vm = h.createViewModel()
            advanceUntilIdle()

            vm.onIntent(LyricsBatchIntent.Start)
            advanceUntilIdle()
            assertEquals(setOf(0), vm.state.value.chosen)

            vm.onIntent(LyricsBatchIntent.Save)
            testScheduler.runCurrent()
            assertTrue(vm.state.value.preparingSave)
            assertFalse(vm.state.value.canSave)

            vm.effects.test {
                vm.onIntent(LyricsBatchIntent.ToggleChosen(0))
                vm.onIntent(LyricsBatchIntent.SetAllChosen(false))
                vm.onIntent(LyricsBatchIntent.Dismiss)
                testScheduler.runCurrent()
                expectNoEvents()
            }
            assertEquals(setOf(0), vm.state.value.chosen)

            vm.messages.test {
                accessGate.complete(AccessResult.Denied)
                advanceUntilIdle()
                assertTrue(awaitItem().long)
            }
            assertFalse(vm.state.value.preparingSave)
            assertEquals(LyricsStage.Review, vm.state.value.stage)
        }

    @Test
    fun `undoAll restores every song of a batch larger than the history`() =
        runTest(testDispatcher) {
            val originals =
                (1..250).associate {
                    ContentRef("content://media/$it") to
                        TagSnapshot(
                            TagMap.of("TITLE" to listOf("Song $it"), "ARTIST" to listOf("Artist")),
                            emptyList(),
                        )
                }
            val h = TestHarness(this, extraFiles = originals)
            val vm = h.createViewModel(refs = originals.keys.map { it.uri })
            advanceUntilIdle()
            vm.onIntent(LyricsBatchIntent.Start)
            advanceUntilIdle()
            vm.onIntent(LyricsBatchIntent.Save)
            advanceUntilIdle()
            assertEquals(250, vm.state.value.saving?.saved?.size)

            vm.messages.test {
                vm.onIntent(LyricsBatchIntent.UndoAll)
                advanceUntilIdle()
                assertEquals("plural:${R.plurals.batch_undone}:250", awaitItem().text)
            }

            assertEquals(originals, h.tagFiles.files.filterKeys { it in originals })
        }

    @Test
    fun `undoAll says how many songs were not restored when their backups did not fit`() =
        runTest(testDispatcher) {
            val originals =
                (1..250).associate {
                    ContentRef("content://media/$it") to
                        TagSnapshot(
                            TagMap.of("TITLE" to listOf("Song $it"), "ARTIST" to listOf("Artist")),
                            emptyList(),
                        )
                }
            val h = TestHarness(this, extraFiles = originals)
            h.backups.keptPerBatch = 150
            val vm = h.createViewModel(refs = originals.keys.map { it.uri })
            advanceUntilIdle()
            vm.onIntent(LyricsBatchIntent.Start)
            advanceUntilIdle()
            vm.onIntent(LyricsBatchIntent.Save)
            advanceUntilIdle()

            vm.messages.test {
                vm.onIntent(LyricsBatchIntent.UndoAll)
                advanceUntilIdle()
                assertEquals(
                    "plural:${R.plurals.batch_undone}:150 · " +
                        "plural:${R.plurals.batch_not_undone}:100",
                    awaitItem().text,
                )
            }
        }

    @Test
    fun `undoAll ignores calls before Done and deduplicates concurrent undo clicks`() =
        runTest(testDispatcher) {
            val h = TestHarness(this)
            val vm = h.createViewModel()
            advanceUntilIdle()

            vm.onIntent(LyricsBatchIntent.Start)
            advanceUntilIdle()

            // Before Done, UndoAll is ignored.
            vm.onIntent(LyricsBatchIntent.UndoAll)
            advanceUntilIdle()
            assertFalse(vm.state.value.undoing)
            assertEquals(0, h.backups.loadCount)

            vm.onIntent(LyricsBatchIntent.Save)
            advanceUntilIdle()
            assertEquals(LyricsStage.Done, vm.state.value.stage)

            val loadGate = CompletableDeferred<Unit>()
            h.backups.loadGate = loadGate

            vm.effects.test {
                vm.onIntent(LyricsBatchIntent.UndoAll)
                testScheduler.runCurrent()
                assertTrue(vm.state.value.undoing)
                assertEquals(1, h.backups.loadCount)

                vm.onIntent(LyricsBatchIntent.UndoAll)
                vm.onIntent(LyricsBatchIntent.Dismiss)
                testScheduler.runCurrent()
                expectNoEvents()
                assertEquals(1, h.backups.loadCount)

                loadGate.complete(Unit)
                advanceUntilIdle()
                assertEquals(LyricsBatchEffect.Close, awaitItem())
            }
            assertFalse(vm.state.value.undoing)
            // RestoreBackupUseCase loads the backup once to resolve its ref and once to restore it.
            assertEquals(2, h.backups.loadCount)
            assertEquals(1, h.backups.deleteCount)
            assertEquals(null, h.runner.progress.value)
        }

    @Test
    fun `recreating after completed save discards stale drafts rotates session and opens in Setup`() =
        runTest(testDispatcher) {
            val h = TestHarness(this)
            val oldSession = "completed-session"
            val savedState =
                SavedStateHandle(
                    mapOf("lyrics_stage" to LyricsStage.Done.name, "lyrics_session" to oldSession)
                )
            val vm = h.createViewModel(savedState = savedState)
            advanceUntilIdle()

            assertEquals(LyricsStage.Setup, vm.state.value.stage)
            assertEquals(LyricsStage.Setup.name, savedState["lyrics_stage"])
            assertTrue(oldSession in h.drafts.discardedSessions)
            assertEquals(0, h.drafts.readCalls)
            val rotatedSession = savedState.get<String>("lyrics_session")
            assertNotNull(rotatedSession)
            assertNotEquals(oldSession, rotatedSession)
        }

    @Test
    fun `recreating when no targets are readable returns to Setup without reading drafts`() =
        runTest(testDispatcher) {
            val h = TestHarness(this)
            h.tagFiles.files.clear()
            val savedState =
                SavedStateHandle(
                    mapOf("lyrics_stage" to LyricsStage.Review.name, "lyrics_session" to "s1")
                )
            val vm = h.createViewModel(savedState = savedState)
            advanceUntilIdle()

            assertEquals(LyricsStage.Setup, vm.state.value.stage)
            assertTrue(vm.state.value.targets.isEmpty())
            assertEquals(0, h.drafts.readCalls)
        }

    @Test
    fun `load throttles read progress updates every eight tracks and on completion`() =
        runTest(testDispatcher) {
            val refs = (1..10).map { ContentRef("content://media/$it") }
            val extra = refs.associateWith {
                TagSnapshot(
                    TagMap.of("TITLE" to listOf("Song"), "ARTIST" to listOf("Artist")),
                    emptyList(),
                )
            }
            val h = TestHarness(this, extraFiles = extra)
            val vm = h.createViewModel(refs = refs.map { it.uri })
            val reads = mutableListOf<Int>()
            val collector =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    vm.state.map { it.read }.distinctUntilChanged().collect { reads += it }
                }

            advanceUntilIdle()
            collector.cancel()

            assertEquals(10, vm.state.value.targets.size)
            assertEquals(listOf(0, 8, 10), reads)
        }

    private inner class TestHarness(
        scope: kotlinx.coroutines.CoroutineScope,
        answerGate: CompletableDeferred<Unit>? = null,
        extraFiles: Map<ContentRef, TagSnapshot> = emptyMap(),
        private val find: suspend (LyricsQuery) -> LyricsResult = {
            LyricsResult.Found(Lyrics(plain = "Plain", synced = "[00:01.00]Synced line"))
        },
    ) {
        val settings = FakeSettingsRepository(UserSettings())
        val tagFiles =
            FakeTagFiles(
                mapOf(
                    ref to
                        TagSnapshot(
                            TagMap.of("TITLE" to listOf("Song"), "ARTIST" to listOf("Artist")),
                            emptyList(),
                        )
                ) + extraFiles
            )
        val backups = FakeBackupStore()
        val writeAccess = FakeWriteAccess()
        val drafts = FakeLyricsDrafts(answerGate)
        private val indexer =
            object : MediaIndexer {
                override suspend fun rescan(refs: List<ContentRef>) = Unit
            }
        private val saveChanges =
            SaveTagChangesUseCase(tagFiles, tagFiles, backups, indexer, writeAccess)
        val runner = BatchRunner(scope, saveChanges, backups)

        private val library =
            object : AudioLibrary {
                override fun observeTracks(): Flow<List<Track>> = emptyFlow()

                override fun observeFolders(): Flow<List<AudioFolder>> = emptyFlow()

                override suspend fun track(id: TrackId): Track? = null

                override suspend fun findByRef(ref: ContentRef): Track? = null

                override suspend fun refresh() = Unit
            }
        private val fileInfo =
            object : AudioFileInfo {
                override suspend fun describe(ref: ContentRef) =
                    FileDescription("song.flac", null, null, null, null)
            }
        private val provider =
            object : LyricsProvider {
                override val displayName = "LRCLIB"

                override suspend fun find(query: LyricsQuery): LyricsResult =
                    this@TestHarness.find(query)
            }
        private val strings =
            object : StringProvider {
                override fun get(id: Int, vararg args: Any) = "str:$id"

                override fun plural(id: Int, quantity: Int, vararg args: Any) =
                    "plural:$id:$quantity"
            }
        private val usageStore =
            object : UsageStore {
                override suspend fun countSave(known: Int) = known + 1

                override suspend fun profiledAt() = 0L

                override suspend fun setProfiledAt(epochMillis: Long) = Unit
            }
        private val reporter =
            BatchReporter(NoAnalytics, SaveRecorder(NoAnalytics, usageStore, settings, scope))

        fun createViewModel(
            refs: List<String> = listOf(ref.uri),
            savedState: SavedStateHandle = SavedStateHandle(),
        ) =
            LyricsBatchViewModel(
                refs = refs,
                source = Source.Library,
                loadTargets = LoadLyricsTargetsUseCase(fileInfo, tagFiles, library),
                findLyrics =
                    FindBatchLyricsUseCase(
                        FindLyricsUseCase(provider),
                        settingsRepository = settings,
                    ),
                runner = runner,
                restore = RestoreBackupUseCase(backups, tagFiles, tagFiles, indexer, writeAccess),
                writeAccess = writeAccess,
                strings = strings,
                reporter = reporter,
                settings = settings,
                dispatchers = dispatchers,
                drafts = drafts,
                savedState = savedState,
            )
    }
}

private class FakeLyricsDrafts(private val answerGate: CompletableDeferred<Unit>?) : LyricsDrafts {
    private val stored = mutableMapOf<Pair<String, String>, String>()
    val discardedSessions = mutableListOf<String>()
    var readCalls = 0

    override suspend fun answer(session: String, uri: String, outcome: String, lyrics: String?) {
        answerGate?.await()
        lyrics?.let { stored[session to uri] = it }
    }

    override suspend fun choose(session: String, uri: String?, chosen: Boolean) = Unit

    override suspend fun read(session: String): List<LyricsDraft> {
        readCalls++
        return emptyList()
    }

    override suspend fun lyrics(session: String, uri: String): String? = stored[session to uri]

    override fun discard(session: String) {
        discardedSessions += session
        stored.keys.removeAll { (key, _) -> key == session }
    }
}

private class FakeWriteAccess : WriteAccess {
    var throwOnRequest: Throwable? = null
    var canWriteResult: Boolean? = null
    var requestGate: CompletableDeferred<AccessResult>? = null

    override suspend fun canWrite(refs: List<ContentRef>): Boolean =
        canWriteResult ?: (throwOnRequest == null)

    override suspend fun request(refs: List<ContentRef>): AccessResult {
        throwOnRequest?.let { throw it }
        requestGate?.let {
            return it.await()
        }
        return AccessResult.Granted
    }
}

private class FakeSettingsRepository(initial: UserSettings) : SettingsRepository {
    private val flow = MutableStateFlow(initial)
    override val settings: Flow<UserSettings> = flow

    override suspend fun update(transform: (UserSettings) -> UserSettings) {
        flow.value = transform(flow.value)
    }
}

private class FakeTagFiles(initial: Map<ContentRef, TagSnapshot>) : TagReader, TagWriter {
    val files = initial.toMutableMap()

    override suspend fun read(ref: ContentRef, includePictures: Boolean): TagReadResult =
        files[ref]?.let { TagReadResult.Success(it) } ?: TagReadResult.NotFound

    override suspend fun readAudioProperties(ref: ContentRef) =
        AudioProperties(180_000, 320, 44100, 2)

    override suspend fun write(
        ref: ContentRef,
        tags: TagMap,
        pictures: List<EmbeddedPicture>?,
    ): TagWriteResult {
        val current = files[ref] ?: return TagWriteResult.NotFound
        files[ref] = TagSnapshot(tags, pictures ?: current.pictures)
        return TagWriteResult.Written
    }
}

private class FakeBackupStore : TagBackupStore {
    private var nextId = 1L
    private val items = linkedMapOf<BackupId, TagBackup>()
    private val held = linkedMapOf<BackupId, BatchId>()

    /** How many backups of a batch fit, dropping the oldest. */
    var keptPerBatch = Int.MAX_VALUE
    var throwOnLoad: Throwable? = null
    var loadGate: CompletableDeferred<Unit>? = null
    var loadCount = 0
    var deleteCount = 0

    override suspend fun save(
        ref: ContentRef,
        snapshot: TagSnapshot,
        createdAtMillis: Long,
        batch: BatchId?,
    ): BackupId {
        val id = BackupId(nextId++)
        items[id] = TagBackup(id, ref, snapshot, createdAtMillis)
        if (batch != null) {
            held[id] = batch
            if (held.size > keptPerBatch) delete(held.keys.first())
        }
        prune()
        return id
    }

    override suspend fun kept(batch: BatchId) = held.filterValues { it == batch }.keys.toSet()

    override suspend fun release(batch: BatchId) {
        held.values.removeAll { it == batch }
        prune()
    }

    private fun prune() {
        items.keys.filter { it !in held }.dropLast(MAX_BACKUPS).forEach(items::remove)
    }

    override suspend fun load(id: BackupId): TagBackup? {
        loadCount++
        loadGate?.await()
        throwOnLoad?.let { throw it }
        return items[id]
    }

    override suspend fun delete(id: BackupId) {
        deleteCount++
        items.remove(id)
        held.remove(id)
    }

    override suspend fun history(ref: ContentRef): List<BackupSummary> = emptyList()

    override suspend fun clear() = items.clear()

    private companion object {
        const val MAX_BACKUPS = 100
    }
}

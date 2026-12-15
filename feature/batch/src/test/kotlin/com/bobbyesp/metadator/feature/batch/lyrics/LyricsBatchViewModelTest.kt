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
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.UserSettings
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
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

            vm.onIntent(LyricsBatchIntent.Save)
            testScheduler.runCurrent()
            assertEquals(LyricsStage.Review, vm.state.value.stage)

            blocker.complete(Unit)
            advanceUntilIdle()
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

    private inner class TestHarness(
        scope: kotlinx.coroutines.CoroutineScope,
        answerGate: CompletableDeferred<Unit>? = null,
    ) {
        val settings = FakeSettingsRepository(UserSettings())
        val tagFiles =
            FakeTagFiles(
                ref,
                TagSnapshot(
                    TagMap.of("TITLE" to listOf("Song"), "ARTIST" to listOf("Artist")),
                    emptyList(),
                ),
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
        val runner = BatchRunner(scope, saveChanges)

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
                    LyricsResult.Found(Lyrics(plain = "Plain", synced = "[00:01.00]Synced line"))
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

        fun createViewModel(savedState: SavedStateHandle = SavedStateHandle()) =
            LyricsBatchViewModel(
                refs = listOf(ref.uri),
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

    override suspend fun answer(session: String, uri: String, outcome: String, lyrics: String?) {
        answerGate?.await()
        lyrics?.let { stored[session to uri] = it }
    }

    override suspend fun choose(session: String, uri: String?, chosen: Boolean) = Unit

    override suspend fun read(session: String): List<LyricsDraft> = emptyList()

    override suspend fun lyrics(session: String, uri: String): String? = stored[session to uri]

    override fun discard(session: String) {
        stored.keys.removeAll { (key, _) -> key == session }
    }
}

private class FakeWriteAccess : WriteAccess {
    var throwOnRequest: Throwable? = null

    override suspend fun canWrite(refs: List<ContentRef>): Boolean = throwOnRequest == null

    override suspend fun request(refs: List<ContentRef>): AccessResult {
        throwOnRequest?.let { throw it }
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

private class FakeTagFiles(ref: ContentRef, snapshot: TagSnapshot) : TagReader, TagWriter {
    val files = mutableMapOf(ref to snapshot)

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
    private val items = mutableMapOf<BackupId, TagBackup>()
    var throwOnLoad: Throwable? = null

    override suspend fun save(
        ref: ContentRef,
        snapshot: TagSnapshot,
        createdAtMillis: Long,
    ): BackupId {
        val id = BackupId(nextId++)
        items[id] = TagBackup(id, ref, snapshot, createdAtMillis)
        return id
    }

    override suspend fun load(id: BackupId): TagBackup? {
        throwOnLoad?.let { throw it }
        return items[id]
    }

    override suspend fun delete(id: BackupId) {
        items.remove(id)
    }

    override suspend fun history(ref: ContentRef): List<BackupSummary> = emptyList()

    override suspend fun clear() = items.clear()
}

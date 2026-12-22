/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.BatchResult
import com.bobbyesp.metadator.analytics.api.SaveKind
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.analytics.api.UserProperty
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.domain.analytics.BatchReporter
import com.bobbyesp.metadator.core.domain.analytics.SaveRecorder
import com.bobbyesp.metadator.core.domain.analytics.UsageStore
import com.bobbyesp.metadator.core.domain.batch.BatchItem
import com.bobbyesp.metadator.core.domain.batch.BatchRunner
import com.bobbyesp.metadator.core.domain.batch.NumberingOrder
import com.bobbyesp.metadator.core.domain.batch.TrackNumbering
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.core.model.WriteMode
import com.bobbyesp.metadator.feature.batch.edit.CoverReader
import com.bobbyesp.metadator.feature.batch.state.BatchEffect
import com.bobbyesp.metadator.feature.batch.state.BatchIntent
import com.bobbyesp.metadator.feature.batch.state.BatchPendingState
import com.bobbyesp.metadator.feature.batch.state.BatchTools
import com.bobbyesp.metadator.feature.batch.state.ReviewFilter
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.AudioFileInfo
import com.bobbyesp.metadator.library.api.AudioFolder
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.library.api.FileDescription
import com.bobbyesp.metadator.library.api.MediaIndexer
import com.bobbyesp.metadator.library.api.WriteAccess
import com.bobbyesp.metadator.tags.api.TagReadResult
import com.bobbyesp.metadator.tags.api.TagReader
import com.bobbyesp.metadator.tags.api.TagWriteResult
import com.bobbyesp.metadator.tags.api.TagWriter
import com.bobbyesp.metadator.tags.api.backup.BackupId
import com.bobbyesp.metadator.tags.api.backup.BackupSummary
import com.bobbyesp.metadator.tags.api.backup.BatchId
import com.bobbyesp.metadator.tags.api.backup.TagBackup
import com.bobbyesp.metadator.tags.api.backup.TagBackupStore
import com.bobbyesp.metadator.tags.api.model.ArtworkChange
import com.bobbyesp.metadator.tags.api.model.AudioProperties
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.TagChanges
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BatchViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val dispatchers = AppDispatchers(io = testDispatcher, default = testDispatcher)
    private val refA = ContentRef("content://media/10")
    private val refB = ContentRef("content://media/2")
    private val refC = ContentRef("content://media/1")

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `restoring cover during load does not cancel retarget and keeps targets populated`() =
        runTest(testDispatcher) {
            val coverBytes = byteArrayOf(1, 2, 3, 4)
            val savedState = SavedStateHandle()
            val restoreGate = CompletableDeferred<Unit>()
            val h = TestHarness(this)
            val pending = BatchPendingState(listOf(refA.uri, refB.uri), savedState, h.covers)
            pending.keepCover(coverBytes, "image/png")

            h.covers.keptGate = restoreGate
            val vm = h.createViewModel(savedState = savedState)
            testScheduler.runCurrent()
            // Cover restore is still suspended, so canApply is blocked while loadingCover is true.
            assertTrue(vm.state.value.loadingCover)
            assertFalse(vm.state.value.canApply)

            restoreGate.complete(Unit)
            advanceUntilIdle()

            val state = vm.state.value
            assertFalse(state.loading)
            assertFalse(state.loadingCover)
            assertEquals(listOf(refA.uri, refB.uri), state.targets.map { it.key })
            val cover = state.cover as ArtworkChange.Replace
            assertArrayEquals(coverBytes, cover.picture.data)
            assertEquals("image/png", cover.picture.mimeType)
            assertEquals(2, state.summary?.changedSongs)
            assertTrue(state.canApply)
        }

    @Test
    fun `rapid edits after numbering order change do not cancel retarget or write stale order`() =
        runTest(testDispatcher) {
            val h = TestHarness(this, refs = listOf(refA, refB, refC))
            val vm = h.createViewModel()
            advanceUntilIdle()

            // Switch numbering to FileName (1.mp3, 2.mp3, 10.mp3), then immediately edit a field
            // before retarget settles.
            vm.onIntent(
                BatchIntent.SetTools(
                    BatchTools(
                        numbering = TrackNumbering(startAt = 1, order = NumberingOrder.FileName)
                    )
                )
            )
            vm.onIntent(BatchIntent.SetField("ALBUM", listOf("Live")))
            vm.onIntent(BatchIntent.Apply)
            advanceUntilIdle()

            assertEquals(
                listOf(refC.uri, refB.uri, refA.uri),
                vm.state.value.targets.map { it.key },
            )
            assertEquals(listOf("1/3"), h.tagFiles.files.getValue(refC).tags["TRACKNUMBER"])
            assertEquals(listOf("2/3"), h.tagFiles.files.getValue(refB).tags["TRACKNUMBER"])
            assertEquals(listOf("3/3"), h.tagFiles.files.getValue(refA).tags["TRACKNUMBER"])
            assertEquals(listOf("Live"), h.tagFiles.files.getValue(refA).tags["ALBUM"])
        }

    @Test
    fun `foreign batch in shared runner does not hijack progress and disables canApply until done`() =
        runTest(testDispatcher) {
            val foreignWriteGate = CompletableDeferred<Unit>()
            val h = TestHarness(this)
            val foreignRef = ContentRef("content://media/999")
            h.tagFiles.files[foreignRef] =
                TagSnapshot(TagMap.of("TITLE" to listOf("Foreign")), emptyList())
            h.tagFiles.writeGates[foreignRef] = foreignWriteGate

            assertTrue(
                h.runner.start(listOf(BatchItem(foreignRef, "foreign.mp3"))) { _, _, _ ->
                    TagChanges(fields = mapOf("ALBUM" to listOf("Other")))
                }
            )
            testScheduler.runCurrent()
            assertTrue(h.runner.isRunning)

            val savedState = SavedStateHandle()
            val vm = h.createViewModel(savedState = savedState)
            advanceUntilIdle()

            vm.onIntent(BatchIntent.SetField("ALBUM", listOf("My Album")))
            advanceUntilIdle()

            // Foreign progress must not appear on this screen, and Apply/Cancel must not affect it.
            assertNull(vm.state.value.progress)
            assertTrue(vm.state.value.otherBatchRunning)
            assertFalse(vm.state.value.canApply)

            vm.onIntent(BatchIntent.Apply)
            vm.onIntent(BatchIntent.Cancel)
            advanceUntilIdle()

            assertTrue(h.runner.isRunning)
            assertFalse(h.runner.progress.value?.wasCancelled == true)
            assertEquals(mapOf("ALBUM" to listOf("My Album")), vm.state.value.edits)
            assertTrue(savedState.get<String>("batch_edits") != null)

            foreignWriteGate.complete(Unit)
            advanceUntilIdle()

            assertFalse(vm.state.value.otherBatchRunning)
            assertTrue(vm.state.value.canApply)
        }

    @Test
    fun `apply locks edits while requesting write access and reports AccessDenied when refused`() =
        runTest(testDispatcher) {
            val accessGate = CompletableDeferred<AccessResult>()
            val h = TestHarness(this)
            h.writeAccess.canWriteResult = false
            h.writeAccess.requestGate = accessGate

            val vm = h.createViewModel()
            advanceUntilIdle()
            vm.onIntent(BatchIntent.SetField("ALBUM", listOf("Original")))
            advanceUntilIdle()

            vm.messages.test {
                vm.onIntent(BatchIntent.Apply)
                testScheduler.runCurrent()

                assertTrue(vm.state.value.applying)
                assertTrue(vm.state.value.isLocked)
                assertFalse(vm.state.value.canApply)

                // Edits and Dismiss are ignored while applying.
                vm.onIntent(BatchIntent.SetField("ALBUM", listOf("Ignored")))
                vm.onIntent(BatchIntent.Dismiss)
                assertEquals(mapOf("ALBUM" to listOf("Original")), vm.state.value.edits)

                accessGate.complete(AccessResult.Denied)
                advanceUntilIdle()

                assertFalse(vm.state.value.applying)
                assertNull(vm.state.value.progress)
                assertEquals("str:${R.string.batch_access_denied}", awaitItem().text)
                val finished = h.analytics.events.filterIsInstance<AnalyticsEvent.BatchFinish>()
                assertEquals(listOf(BatchResult.AccessDenied), finished.map { it.result })
            }
        }

    @Test
    fun `apply reports AccessDenied and clears applying when writeAccess throws`() =
        runTest(testDispatcher) {
            val h = TestHarness(this)
            h.writeAccess.canWriteResult = false
            h.writeAccess.throwOnRequest = IllegalStateException("MediaStore binder failed")

            val vm = h.createViewModel()
            advanceUntilIdle()
            vm.onIntent(BatchIntent.SetField("ALBUM", listOf("Live")))
            advanceUntilIdle()

            vm.messages.test {
                vm.onIntent(BatchIntent.Apply)
                advanceUntilIdle()

                assertFalse(vm.state.value.applying)
                assertNull(vm.state.value.progress)
                assertEquals("str:${R.string.batch_access_denied}", awaitItem().text)
                val finished = h.analytics.events.filterIsInstance<AnalyticsEvent.BatchFinish>()
                assertEquals(listOf(BatchResult.AccessDenied), finished.map { it.result })
            }
        }

    @Test
    fun `canApply stays false after batch finishes so a second Apply is ignored`() =
        runTest(testDispatcher) {
            val h = TestHarness(this)
            val vm = h.createViewModel()
            advanceUntilIdle()

            vm.onIntent(BatchIntent.SetField("ALBUM", listOf("Finished")))
            advanceUntilIdle()
            vm.onIntent(BatchIntent.Apply)
            advanceUntilIdle()

            assertFalse(vm.state.value.progress?.isRunning == true)
            assertFalse(vm.state.value.canApply)
            val writesAfterFirst = h.tagFiles.writeCount

            vm.onIntent(BatchIntent.Apply)
            advanceUntilIdle()

            assertEquals(writesAfterFirst, h.tagFiles.writeCount)
        }

    @Test
    fun `undoAll blocks concurrent undo and Dismiss, restores all backups, and closes`() =
        runTest(testDispatcher) {
            val h = TestHarness(this)
            val vm = h.createViewModel()
            advanceUntilIdle()

            vm.onIntent(BatchIntent.SetField("ALBUM", listOf("Changed")))
            advanceUntilIdle()
            vm.onIntent(BatchIntent.Apply)
            advanceUntilIdle()
            assertEquals(listOf("Changed"), h.tagFiles.files.getValue(refA).tags["ALBUM"])

            val undoGate = CompletableDeferred<Unit>()
            h.tagFiles.writeGates[refA] = undoGate

            vm.effects.test {
                vm.onIntent(BatchIntent.UndoAll)
                testScheduler.runCurrent()

                assertTrue(vm.state.value.undoing)
                // Duplicate UndoAll and Dismiss are ignored while undoing is in progress.
                vm.onIntent(BatchIntent.UndoAll)
                vm.onIntent(BatchIntent.Dismiss)
                testScheduler.runCurrent()
                expectNoEvents()

                undoGate.complete(Unit)
                advanceUntilIdle()

                assertEquals(BatchEffect.Close, awaitItem())
                assertFalse(vm.state.value.undoing)
                assertNull(h.runner.progress.value)
                assertEquals(listOf("Old A"), h.tagFiles.files.getValue(refA).tags["ALBUM"])
                assertEquals(listOf("Old B"), h.tagFiles.files.getValue(refB).tags["ALBUM"])
                val undoEvents = h.analytics.events.filterIsInstance<AnalyticsEvent.BatchUndo>()
                assertEquals(1, undoEvents.size)
                assertEquals(
                    AnalyticsEvent.BatchUndo(SaveKind.BatchTags, songs = 2, restored = 2),
                    undoEvents.single(),
                )
            }
        }

    @Test
    fun `undoAll restores every song of a batch larger than the history`() =
        runTest(testDispatcher) {
            val refs = (1..250).map { ContentRef("content://media/$it") }
            val h = TestHarness(this, refs = refs)
            val originals = refs.associateWith {
                TagSnapshot(TagMap.of("ALBUM" to listOf("Old ${it.uri}")), emptyList())
            }
            h.tagFiles.files += originals
            val vm = h.createViewModel()
            advanceUntilIdle()
            vm.onIntent(BatchIntent.SetField("ALBUM", listOf("Changed")))
            advanceUntilIdle()
            vm.onIntent(BatchIntent.Apply)
            advanceUntilIdle()

            vm.messages.test {
                vm.onIntent(BatchIntent.UndoAll)
                advanceUntilIdle()
                assertEquals("plural:${R.plurals.batch_undone}:250", awaitItem().text)
            }

            assertEquals(originals, refs.associateWith { h.tagFiles.files.getValue(it) })
        }

    @Test
    fun `undoAll says how many songs were not restored when their backups did not fit`() =
        runTest(testDispatcher) {
            val refs = (1..250).map { ContentRef("content://media/$it") }
            val h = TestHarness(this, refs = refs)
            h.tagFiles.files += refs.associateWith {
                TagSnapshot(TagMap.of("ALBUM" to listOf("Old")), emptyList())
            }
            h.backups.keptPerBatch = 150
            val vm = h.createViewModel()
            advanceUntilIdle()
            vm.onIntent(BatchIntent.SetField("ALBUM", listOf("Changed")))
            advanceUntilIdle()
            vm.onIntent(BatchIntent.Apply)
            advanceUntilIdle()

            val progress = vm.state.value.progress!!
            assertEquals(150, progress.backups.size)
            assertEquals(100, progress.droppedBackups.size)
            vm.messages.test {
                vm.onIntent(BatchIntent.UndoAll)
                advanceUntilIdle()
                assertEquals(
                    "plural:${R.plurals.batch_undone}:150 · " +
                        "plural:${R.plurals.batch_not_undone}:100",
                    awaitItem().text,
                )
            }
        }

    @Test
    fun `undoAll reports partial restore count and closes when a backup load fails`() =
        runTest(testDispatcher) {
            val h = TestHarness(this)
            val vm = h.createViewModel()
            advanceUntilIdle()

            vm.onIntent(BatchIntent.SetField("ALBUM", listOf("Changed")))
            advanceUntilIdle()
            vm.onIntent(BatchIntent.Apply)
            advanceUntilIdle()

            val secondBackup = vm.state.value.progress!!.backups[1]
            h.backups.throwOnId = secondBackup

            vm.effects.test {
                vm.onIntent(BatchIntent.UndoAll)
                advanceUntilIdle()

                assertEquals(BatchEffect.Close, awaitItem())
                assertFalse(vm.state.value.undoing)
                val undoEvent =
                    h.analytics.events.filterIsInstance<AnalyticsEvent.BatchUndo>().single()
                assertEquals(
                    AnalyticsEvent.BatchUndo(SaveKind.BatchTags, songs = 2, restored = 1),
                    undoEvent,
                )
            }
        }

    @Test
    fun `removing cover cancels in-flight SetCoverFromUri and clears loadingCover`() =
        runTest(testDispatcher) {
            val readGate = CompletableDeferred<Pair<ByteArray, String>?>()
            val h = TestHarness(this)
            h.covers.readGates["content://cover/slow"] = readGate

            val vm = h.createViewModel()
            advanceUntilIdle()

            vm.onIntent(BatchIntent.SetCoverFromUri("content://cover/slow"))
            testScheduler.runCurrent()
            assertTrue(vm.state.value.loadingCover)
            assertFalse(vm.state.value.canApply)

            vm.onIntent(BatchIntent.RemoveCovers)
            assertFalse(vm.state.value.loadingCover)
            assertEquals(ArtworkChange.Remove, vm.state.value.cover)

            // Completing the cancelled read must not overwrite RemoveCovers.
            readGate.complete(byteArrayOf(9, 8, 7) to "image/jpeg")
            advanceUntilIdle()

            assertEquals(ArtworkChange.Remove, vm.state.value.cover)
            assertFalse(vm.state.value.loadingCover)
        }

    @Test
    fun `replacing an in-flight cover load keeps loadingCover true until the newer load finishes`() =
        runTest(testDispatcher) {
            val gateA = CompletableDeferred<Pair<ByteArray, String>?>()
            val gateB = CompletableDeferred<Pair<ByteArray, String>?>()
            val h = TestHarness(this)
            h.covers.readGates["content://cover/a"] = gateA
            h.covers.readGates["content://cover/b"] = gateB

            val vm = h.createViewModel()
            advanceUntilIdle()

            vm.onIntent(BatchIntent.SetCoverFromUri("content://cover/a"))
            testScheduler.runCurrent()
            vm.onIntent(BatchIntent.SetCoverFromUri("content://cover/b"))
            testScheduler.runCurrent()

            gateA.complete(byteArrayOf(1) to "image/jpeg")
            testScheduler.runCurrent()
            // Cover A was superseded, so loadingCover must stay true while Cover B is still
            // reading.
            assertTrue(vm.state.value.loadingCover)

            gateB.complete(byteArrayOf(2, 3) to "image/png")
            advanceUntilIdle()

            assertFalse(vm.state.value.loadingCover)
            val cover = vm.state.value.cover as ArtworkChange.Replace
            assertArrayEquals(byteArrayOf(2, 3), cover.picture.data)
            assertEquals("image/png", cover.picture.mimeType)
        }

    @Test
    fun `switching review filter during summary calculation yields rows for the latest filter`() =
        runTest(testDispatcher) {
            val h = TestHarness(this)
            val vm = h.createViewModel()
            advanceUntilIdle()

            // Set ALBUM to "Old A" so only refB changes and refA stays unchanged.
            vm.onIntent(BatchIntent.SetField("ALBUM", listOf("Old A")))
            vm.onIntent(BatchIntent.SetReviewFilter(ReviewFilter.Changing))
            vm.onIntent(BatchIntent.SetReviewFilter(ReviewFilter.Unchanged))
            advanceUntilIdle()

            assertEquals(ReviewFilter.Unchanged, vm.state.value.reviewFilter)
            assertEquals(listOf(refA.uri), vm.state.value.reviewRows.map { it.file.key })

            vm.onIntent(BatchIntent.SetReviewFilter(ReviewFilter.Changing))
            advanceUntilIdle()
            assertEquals(listOf(refB.uri), vm.state.value.reviewRows.map { it.file.key })
        }

    @Test
    fun `ResetAll clears excluded songs in SavedStateHandle`() =
        runTest(testDispatcher) {
            val savedState = SavedStateHandle()
            val h = TestHarness(this)
            val vm = h.createViewModel(savedState = savedState)
            advanceUntilIdle()

            vm.onIntent(BatchIntent.SetExcluded(refA.uri, excluded = true))
            advanceUntilIdle()
            assertEquals(setOf(refA.uri), vm.state.value.excluded)

            vm.onIntent(BatchIntent.ResetAll)
            advanceUntilIdle()
            assertTrue(vm.state.value.excluded.isEmpty())

            // Recreating after process death must not restore the cleared exclusion.
            val recreated = h.createViewModel(savedState = savedState)
            advanceUntilIdle()
            assertTrue(recreated.state.value.excluded.isEmpty())
        }

    @Test
    fun `load prunes ghost exclusions for unreadable files and skips observeTracks when guide already seen`() =
        runTest(testDispatcher) {
            val missingRef = ContentRef("content://media/missing")
            val savedState = SavedStateHandle()
            val h =
                TestHarness(
                    this,
                    refs = listOf(refA, missingRef),
                    settings = UserSettings(hasSeenBatchWriteModeGuide = true),
                )
            h.tagFiles.files.remove(missingRef)
            val pending = BatchPendingState(listOf(refA.uri, missingRef.uri), savedState, h.covers)
            pending.saveExcluded(setOf(missingRef.uri))

            val vm = h.createViewModel(savedState = savedState)
            advanceUntilIdle()

            assertEquals(0, h.observeTracksCalls)
            assertTrue(vm.state.value.excluded.isEmpty())
            assertNull(savedState.get<IntArray>("batch_excluded"))
            assertEquals(1, vm.state.value.unreadable.size)
        }

    @Test
    fun `load reads observeTracks when write mode guide has not been seen and ConfirmWriteModeGuide persists it`() =
        runTest(testDispatcher) {
            val h =
                TestHarness(
                    this,
                    settings = UserSettings(hasSeenBatchWriteModeGuide = false),
                )
            val vm = h.createViewModel()
            advanceUntilIdle()

            assertEquals(1, h.observeTracksCalls)
            assertTrue(vm.state.value.showWriteModeGuide)

            vm.onIntent(BatchIntent.ConfirmWriteModeGuide(WriteMode.Fast, cacheLimitMb = 256))
            advanceUntilIdle()

            assertFalse(vm.state.value.showWriteModeGuide)
            assertEquals(WriteMode.Fast, vm.state.value.writeMode)
            assertEquals(256, vm.state.value.writeCacheLimitMb)
        }

    private inner class TestHarness(
        scope: TestScope,
        private val refs: List<ContentRef> = listOf(refA, refB),
        settings: UserSettings = UserSettings(hasSeenBatchWriteModeGuide = true),
    ) {
        var observeTracksCalls = 0
        val settingsRepo = FakeBatchSettingsRepository(settings)
        val writeAccess = FakeBatchWriteAccess()
        val backups = FakeBatchBackupStore()
        val covers = FakeCoverReader()
        val analytics = RecordingBatchAnalytics()

        val tagFiles =
            FakeBatchTagFiles(
                mutableMapOf(
                    refA to
                        TagSnapshot(
                            TagMap.of("TITLE" to listOf("Song A"), "ALBUM" to listOf("Old A")),
                            emptyList(),
                        ),
                    refB to
                        TagSnapshot(
                            TagMap.of("TITLE" to listOf("Song B"), "ALBUM" to listOf("Old B")),
                            emptyList(),
                        ),
                    refC to
                        TagSnapshot(
                            TagMap.of("TITLE" to listOf("Song C"), "ALBUM" to listOf("Old C")),
                            emptyList(),
                        ),
                )
            )

        private val fileNames =
            mapOf(
                refA to "10.mp3",
                refB to "2.mp3",
                refC to "1.mp3",
            )

        private val library =
            object : AudioLibrary {
                override fun observeTracks(): Flow<List<Track>> = flow {
                    observeTracksCalls++
                    emit(emptyList())
                }

                override fun observeFolders(): Flow<List<AudioFolder>> = flow { emit(emptyList()) }

                override suspend fun track(id: TrackId): Track? = null

                override suspend fun findByRef(ref: ContentRef): Track? = null

                override suspend fun refresh() = Unit
            }

        private val fileInfo =
            object : AudioFileInfo {
                override suspend fun describe(ref: ContentRef): FileDescription =
                    FileDescription(
                        displayName = fileNames[ref] ?: "${ref.uri.substringAfterLast('/')}.mp3",
                        mimeType = "audio/mpeg",
                        sizeBytes = 1024L,
                        lastModifiedMillis = null,
                        location = null,
                    )
            }

        private val indexer =
            object : MediaIndexer {
                override suspend fun rescan(refs: List<ContentRef>) = Unit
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

        private val saveUseCase =
            SaveTagChangesUseCase(tagFiles, tagFiles, backups, indexer, writeAccess)
        val runner = BatchRunner(scope, saveUseCase, backups)
        private val restoreUseCase =
            RestoreBackupUseCase(backups, tagFiles, tagFiles, indexer, writeAccess)
        private val reporter =
            BatchReporter(
                analytics,
                SaveRecorder(analytics, usageStore, settingsRepo, scope.backgroundScope),
            )

        fun createViewModel(savedState: SavedStateHandle = SavedStateHandle()) =
            BatchViewModel(
                refs = refs.map { it.uri },
                source = Source.Library,
                reader = tagFiles,
                library = library,
                fileInfo = fileInfo,
                runner = runner,
                restore = restoreUseCase,
                writeAccess = writeAccess,
                settings = settingsRepo,
                images = covers,
                strings = strings,
                reporter = reporter,
                dispatchers = dispatchers,
                savedState = savedState,
            )
    }
}

private class FakeCoverReader : CoverReader {
    val kept = mutableMapOf<String, ByteArray>()
    val readGates = mutableMapOf<String, CompletableDeferred<Pair<ByteArray, String>?>>()
    var keptGate: CompletableDeferred<Unit>? = null

    override suspend fun read(uri: String): Pair<ByteArray, String>? = readGates[uri]?.await()

    override suspend fun keep(session: String, bytes: ByteArray) {
        kept[session] = bytes
    }

    override suspend fun kept(session: String): ByteArray? {
        keptGate?.await()
        return kept[session]
    }

    override fun forget(session: String) {
        kept.remove(session)
    }
}

private class FakeBatchWriteAccess : WriteAccess {
    var canWriteResult = true
    var requestGate: CompletableDeferred<AccessResult>? = null
    var throwOnRequest: Throwable? = null

    override suspend fun canWrite(refs: List<ContentRef>): Boolean = canWriteResult

    override suspend fun request(refs: List<ContentRef>): AccessResult {
        throwOnRequest?.let { throw it }
        return requestGate?.await() ?: AccessResult.Granted
    }
}

private class FakeBatchSettingsRepository(initial: UserSettings) : SettingsRepository {
    private val flow = MutableStateFlow(initial)
    override val settings: Flow<UserSettings> = flow

    override suspend fun update(transform: (UserSettings) -> UserSettings) {
        flow.value = transform(flow.value)
    }
}

private class FakeBatchTagFiles(val files: MutableMap<ContentRef, TagSnapshot>) :
    TagReader, TagWriter {
    val writeGates = mutableMapOf<ContentRef, CompletableDeferred<Unit>>()
    var writeCount = 0

    override suspend fun read(ref: ContentRef, includePictures: Boolean): TagReadResult =
        files[ref]?.let { TagReadResult.Success(it) } ?: TagReadResult.NotFound

    override suspend fun readAudioProperties(ref: ContentRef) =
        AudioProperties(180_000, 320, 44100, 2)

    override suspend fun write(
        ref: ContentRef,
        tags: TagMap,
        pictures: List<EmbeddedPicture>?,
    ): TagWriteResult {
        writeGates.remove(ref)?.await()
        val current = files[ref] ?: return TagWriteResult.NotFound
        files[ref] = TagSnapshot(tags, pictures ?: current.pictures)
        writeCount++
        return TagWriteResult.Written
    }
}

private class FakeBatchBackupStore : TagBackupStore {
    private var nextId = 1L
    private val items = linkedMapOf<BackupId, TagBackup>()
    private val held = linkedMapOf<BackupId, BatchId>()

    /** How many backups of a batch fit, dropping the oldest. */
    var keptPerBatch = Int.MAX_VALUE
    var throwOnId: BackupId? = null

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
        if (id == throwOnId) throw IllegalStateException("Corrupted backup")
        return items[id]
    }

    override suspend fun delete(id: BackupId) {
        items.remove(id)
        held.remove(id)
    }

    override suspend fun history(ref: ContentRef): List<BackupSummary> = emptyList()

    override suspend fun clear() = items.clear()

    private companion object {
        const val MAX_BACKUPS = 100
    }
}

private class RecordingBatchAnalytics : Analytics {
    override val isAvailable = true
    val events = mutableListOf<AnalyticsEvent>()

    override fun setEnabled(enabled: Boolean) = Unit

    override fun log(event: AnalyticsEvent) {
        events += event
    }

    override fun set(property: UserProperty) = Unit
}

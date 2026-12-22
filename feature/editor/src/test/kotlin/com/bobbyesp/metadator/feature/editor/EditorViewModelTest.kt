/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor

import androidx.lifecycle.SavedStateHandle
import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.LyricsSearchResult
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.analytics.api.UserProperty
import com.bobbyesp.metadator.core.domain.analytics.EditReporter
import com.bobbyesp.metadator.core.domain.analytics.SaveRecorder
import com.bobbyesp.metadator.core.domain.analytics.UsageStore
import com.bobbyesp.metadator.core.domain.editor.LoadTrackUseCase
import com.bobbyesp.metadator.core.domain.lyrics.FindLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.LyricsEditorBridge
import com.bobbyesp.metadator.core.domain.save.LoadEditHistoryUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.AudioFileInfo
import com.bobbyesp.metadator.library.api.AudioFolder
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.library.api.FileDescription
import com.bobbyesp.metadator.library.api.MediaIndexer
import com.bobbyesp.metadator.library.api.WriteAccess
import com.bobbyesp.metadator.lookup.api.ArtworkDownloader
import com.bobbyesp.metadator.lookup.api.DownloadedImage
import com.bobbyesp.metadator.lyrics.api.Lyrics
import com.bobbyesp.metadator.lyrics.api.LyricsProvider
import com.bobbyesp.metadator.lyrics.api.LyricsQuery
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController
import com.bobbyesp.metadator.player.api.RepeatMode
import com.bobbyesp.metadator.tags.api.TagReadResult
import com.bobbyesp.metadator.tags.api.TagReader
import com.bobbyesp.metadator.tags.api.TagWriteResult
import com.bobbyesp.metadator.tags.api.TagWriter
import com.bobbyesp.metadator.tags.api.backup.BackupId
import com.bobbyesp.metadator.tags.api.backup.BackupSummary
import com.bobbyesp.metadator.tags.api.backup.BatchId
import com.bobbyesp.metadator.tags.api.backup.PictureSummary
import com.bobbyesp.metadator.tags.api.backup.TagBackup
import com.bobbyesp.metadator.tags.api.backup.TagBackupStore
import com.bobbyesp.metadator.tags.api.model.AudioProperties
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.PictureType
import com.bobbyesp.metadator.tags.api.model.TagField
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
class EditorViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `lyrics delivered via bridge while load is still running are not lost`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val readGate = CompletableDeferred<Unit>()
            h.beforeRead = { readGate.await() }

            val vm = h.createViewModel()
            testScheduler.runCurrent()
            assertEquals(EditorStatus.Loading, vm.state.value.status)

            h.bridge.deliverToEditor(TestRef, "[00:01.00]Edited")
            testScheduler.runCurrent()

            readGate.complete(Unit)
            advanceUntilIdle()

            assertEquals(EditorStatus.Ready, vm.state.value.status)
            assertEquals(
                "[00:01.00]Edited",
                vm.state.value.draft?.tags?.first(TagField.Lyrics.key),
            )
        }

    @Test
    fun `duplicate findLyrics intents while searching trigger only one request`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val gate = CompletableDeferred<LyricsResult>()
            var calls = 0
            h.onFindLyrics = {
                calls++
                gate.await()
            }

            val vm = h.createViewModel()
            advanceUntilIdle()

            vm.onIntent(EditorIntent.FindLyrics)
            vm.onIntent(EditorIntent.FindLyrics)
            assertTrue(vm.state.value.findingLyrics)

            gate.complete(LyricsResult.Found(Lyrics(plain = "Hello", synced = null)))
            advanceUntilIdle()

            assertEquals(1, calls)
            assertFalse(vm.state.value.findingLyrics)
            assertEquals(
                1,
                h.analytics.events.filterIsInstance<AnalyticsEvent.LyricsSearch>().size,
            )
        }

    @Test
    fun `unexpected error in findLyrics clears spinner, logs failed analytics, and shows message`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            h.onFindLyrics = { error("boom") }

            val vm = h.createViewModel()
            val messages = mutableListOf<UiMessage>()
            val collector =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    vm.messages.collect(messages::add)
                }
            advanceUntilIdle()

            vm.onIntent(EditorIntent.FindLyrics)
            advanceUntilIdle()

            assertFalse(vm.state.value.findingLyrics)
            assertEquals(
                listOf(LyricsSearchResult.Failed),
                h.analytics.events.filterIsInstance<AnalyticsEvent.LyricsSearch>().map {
                    it.result
                },
            )
            assertEquals(listOf("${R.string.lyrics_failed}"), messages.map { it.text })
            collector.cancel()
        }

    @Test
    fun `newer cover selection cancels slower lookup download and keeps loading state accurate`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val slowDownload = CompletableDeferred<DownloadedImage?>()
            val fastLocal = CompletableDeferred<PickedImage?>()
            h.onDownloadCover = { slowDownload.await() }
            h.onReadImage = { fastLocal.await() }

            val vm = h.createViewModel()
            advanceUntilIdle()

            vm.onIntent(EditorIntent.ApplyLookup(emptyMap(), coverUrl = "https://slow"))
            testScheduler.runCurrent()
            assertTrue(vm.state.value.loadingCover)

            vm.onIntent(EditorIntent.SetCoverFromUri("content://fast"))
            testScheduler.runCurrent()
            assertTrue(vm.state.value.loadingCover)

            fastLocal.complete(PickedImage(byteArrayOf(9, 8, 7), "image/png"))
            slowDownload.complete(DownloadedImage(byteArrayOf(1, 2, 3), "image/jpeg"))
            advanceUntilIdle()

            assertFalse(vm.state.value.loadingCover)
            assertArrayEquals(byteArrayOf(9, 8, 7), vm.state.value.draft?.cover?.data)
        }

    @Test
    fun `removing cover cancels in-flight lookup download`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val slowDownload = CompletableDeferred<DownloadedImage?>()
            h.onDownloadCover = { slowDownload.await() }

            val vm = h.createViewModel()
            advanceUntilIdle()

            vm.onIntent(EditorIntent.ApplyLookup(emptyMap(), coverUrl = "https://slow"))
            testScheduler.runCurrent()
            assertTrue(vm.state.value.loadingCover)

            vm.onIntent(EditorIntent.RemoveCover)
            assertFalse(vm.state.value.loadingCover)

            slowDownload.complete(DownloadedImage(byteArrayOf(1, 2, 3), "image/jpeg"))
            advanceUntilIdle()

            assertNull(vm.state.value.draft?.cover)
            assertFalse(vm.state.value.loadingCover)
        }

    @Test
    fun `cover-only lookup shows only coverUnreadable when download fails`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            h.onDownloadCover = { null }

            val vm = h.createViewModel()
            val messages = mutableListOf<UiMessage>()
            val collector =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    vm.messages.collect(messages::add)
                }
            advanceUntilIdle()

            vm.onIntent(EditorIntent.ApplyLookup(emptyMap(), coverUrl = "https://broken"))
            advanceUntilIdle()

            assertEquals(listOf("${CoreUiR.string.cover_unreadable}"), messages.map { it.text })
            collector.cancel()
        }

    @Test
    fun `cover-only lookup shows lookupApplied after download succeeds`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val download = CompletableDeferred<DownloadedImage?>()
            h.onDownloadCover = { download.await() }

            val vm = h.createViewModel()
            val messages = mutableListOf<UiMessage>()
            val collector =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    vm.messages.collect(messages::add)
                }
            advanceUntilIdle()

            vm.onIntent(EditorIntent.ApplyLookup(emptyMap(), coverUrl = "https://ok"))
            testScheduler.runCurrent()
            assertTrue(messages.isEmpty())

            download.complete(DownloadedImage(byteArrayOf(4, 5, 6), "image/jpeg"))
            advanceUntilIdle()

            assertEquals(listOf("${R.string.lookup_applied}"), messages.map { it.text })
            assertArrayEquals(byteArrayOf(4, 5, 6), vm.state.value.draft?.cover?.data)
            collector.cancel()
        }

    @Test
    fun `save confirms success even when post-write reload throws`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val vm = h.createViewModel()
            val messages = mutableListOf<UiMessage>()
            val savedFiles = mutableListOf<ContentRef>()
            val msgCollector =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    vm.messages.collect(messages::add)
                }
            val bridgeCollector =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    h.bridge.savedFiles.collect(savedFiles::add)
                }
            advanceUntilIdle()

            vm.onIntent(EditorIntent.SetField(TagField.Title.key, listOf("New Title")))
            // Initial load read once; SaveTagChangesUseCase reads twice (before + verify); the
            // fourth read is reloadAfterWrite.
            var readCount = 0
            h.beforeRead = {
                readCount++
                if (readCount == 3) error("transient MediaStore failure")
            }

            vm.onIntent(EditorIntent.Save)
            advanceUntilIdle()

            assertFalse(vm.state.value.saving)
            assertFalse(vm.state.value.isDirty)
            assertEquals("New Title", vm.state.value.draft?.tags?.first(TagField.Title.key))
            assertEquals(1, h.settings.settings.value.successfulSaves)
            assertEquals(listOf(TestRef), savedFiles)
            assertEquals(listOf("${R.string.saved}"), messages.map { it.text })

            msgCollector.cancel()
            bridgeCollector.cancel()
        }

    @Test
    fun `lyrics consumed from bridge during load survive process death`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val savedState = SavedStateHandle()
            h.bridge.deliverToEditor(TestRef, "[00:02.00]From bridge")

            val first = h.createViewModel(savedState)
            advanceUntilIdle()
            assertEquals(
                "[00:02.00]From bridge",
                first.state.value.draft?.tags?.first(TagField.Lyrics.key),
            )

            // Recreate ViewModel with the same SavedStateHandle after bridge was already consumed.
            val recreated = h.createViewModel(savedState)
            advanceUntilIdle()
            assertEquals(
                "[00:02.00]From bridge",
                recreated.state.value.draft?.tags?.first(TagField.Lyrics.key),
            )
        }

    @Test
    fun `duplicate save intents in same frame write only once and cancel pending cover load`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val coverGate = CompletableDeferred<DownloadedImage?>()
            val writeGate = CompletableDeferred<Unit>()
            h.onDownloadCover = { coverGate.await() }

            val vm = h.createViewModel()
            advanceUntilIdle()

            vm.onIntent(EditorIntent.ApplyLookup(emptyMap(), coverUrl = "https://slow"))
            testScheduler.runCurrent()
            assertTrue(vm.state.value.loadingCover)

            vm.onIntent(EditorIntent.SetField(TagField.Title.key, listOf("Saved Once")))
            h.beforeWrite = { writeGate.await() }

            vm.onIntent(EditorIntent.Save)
            vm.onIntent(EditorIntent.Save)
            assertTrue(vm.state.value.saving)
            assertFalse(vm.state.value.loadingCover)

            coverGate.complete(DownloadedImage(byteArrayOf(1, 2, 3), "image/jpeg"))
            writeGate.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, h.writes)
            assertFalse(vm.state.value.saving)
            assertNull(vm.state.value.draft?.cover)
        }

    @Test
    fun `duplicate undo invocations run only once and clear saving on error`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val vm = h.createViewModel()
            val messages = mutableListOf<UiMessage>()
            val collector =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    vm.messages.collect(messages::add)
                }
            advanceUntilIdle()

            vm.onIntent(EditorIntent.SetField(TagField.Title.key, listOf("Updated")))
            vm.onIntent(EditorIntent.Save)
            advanceUntilIdle()
            val undoAction = messages.last().onAction!!

            val writeGate = CompletableDeferred<Unit>()
            h.beforeWrite = { writeGate.await() }
            val writesBefore = h.writes

            undoAction()
            undoAction()
            assertTrue(vm.state.value.saving)

            writeGate.complete(Unit)
            advanceUntilIdle()

            assertEquals(writesBefore + 1, h.writes)
            assertFalse(vm.state.value.saving)
            assertEquals("Song", vm.state.value.draft?.tags?.first(TagField.Title.key))
            collector.cancel()
        }

    @Test
    fun `text-only save does not re-inspect unchanged cover artwork`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            h.setInitialCover(
                EmbeddedPicture(byteArrayOf(1, 2, 3), "image/jpeg", type = PictureType.FrontCover)
            )
            val vm = h.createViewModel()
            advanceUntilIdle()
            assertEquals(1, h.inspects)

            vm.onIntent(EditorIntent.SetField(TagField.Title.key, listOf("Renamed")))
            vm.onIntent(EditorIntent.Save)
            advanceUntilIdle()

            assertEquals(1, h.inspects)
            assertFalse(vm.state.value.isDirty)
        }

    @Test
    fun `unexpected error during undo shows undo failed snackbar`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val vm = h.createViewModel()
            val messages = mutableListOf<UiMessage>()
            val collector =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    vm.messages.collect(messages::add)
                }
            advanceUntilIdle()

            vm.onIntent(EditorIntent.SetField(TagField.Title.key, listOf("Updated")))
            vm.onIntent(EditorIntent.Save)
            advanceUntilIdle()

            val savedSnackbar = messages.last()
            assertEquals("${R.string.saved}", savedSnackbar.text)
            h.throwOnBackupLoad = true

            savedSnackbar.onAction?.invoke()
            advanceUntilIdle()

            assertFalse(vm.state.value.saving)
            assertEquals("${R.string.undo_failed}", messages.last().text)
            collector.cancel()
        }

    @Test
    fun `undo offered by a save works as soon as it is shown`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val vm = h.createViewModel()
            val messages = mutableListOf<UiMessage>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.messages.collect {
                    messages += it
                }
            }
            advanceUntilIdle()
            val reload = CompletableDeferred<Unit>()
            var reads = 0
            // The third read is the one that reloads the file once it has been written and
            // verified.
            h.beforeRead = { if (++reads == 3) reload.await() }

            vm.onIntent(EditorIntent.SetField(TagField.Title.key, listOf("New")))
            vm.onIntent(EditorIntent.Save)
            advanceUntilIdle()
            val offeredEarly = messages.toList()
            offeredEarly.forEach { it.onAction?.invoke() }
            reload.complete(Unit)
            advanceUntilIdle()
            if (offeredEarly.isEmpty()) messages.single().onAction!!()
            advanceUntilIdle()

            assertEquals("Song", vm.state.value.draft?.tags?.first(TagField.Title.key))
        }

    @Test
    fun `saving waits for a restore that outlives the history sheet`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val vm = h.createViewModel()
            advanceUntilIdle()
            vm.onIntent(EditorIntent.SetField(TagField.Title.key, listOf("First")))
            vm.onIntent(EditorIntent.Save)
            advanceUntilIdle()
            vm.onIntent(EditorIntent.OpenHistory)
            advanceUntilIdle()
            val restore = CompletableDeferred<Unit>()
            h.beforeWrite = { restore.await() }
            val writesBefore = h.writes

            vm.onIntent(EditorIntent.RestoreVersion(BackupId(1)))
            testScheduler.runCurrent()
            vm.onIntent(EditorIntent.CloseHistory)
            vm.onIntent(EditorIntent.SetField(TagField.Artist.key, listOf("Other")))
            vm.onIntent(EditorIntent.Save)
            testScheduler.runCurrent()
            restore.complete(Unit)
            advanceUntilIdle()

            assertEquals(writesBefore + 1, h.writes)
        }

    @Test
    fun `text typed while saving is kept as an unsaved change`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val savedState = SavedStateHandle()
            val vm = h.createViewModel(savedState)
            advanceUntilIdle()
            val write = CompletableDeferred<Unit>()
            h.beforeWrite = { write.await() }

            vm.onIntent(EditorIntent.SetField(TagField.Title.key, listOf("New")))
            vm.onIntent(EditorIntent.Save)
            testScheduler.runCurrent()
            vm.onIntent(EditorIntent.SetField(TagField.Artist.key, listOf("Typed meanwhile")))
            write.complete(Unit)
            advanceUntilIdle()

            val draft = vm.state.value.draft!!
            assertEquals("Typed meanwhile", draft.tags.first(TagField.Artist.key))
            assertEquals(setOf(TagField.Artist.key), draft.changedKeys)
            val recreated = h.createViewModel(savedState)
            advanceUntilIdle()
            assertEquals(
                "Typed meanwhile",
                recreated.state.value.draft?.tags?.first(TagField.Artist.key),
            )
        }

    @Test
    fun `a cover picked while saving is kept as an unsaved change`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val write = CompletableDeferred<Unit>()
            val picked = CompletableDeferred<PickedImage?>()
            h.onReadImage = { picked.await() }
            val vm = h.createViewModel()
            advanceUntilIdle()
            h.beforeWrite = { write.await() }

            vm.onIntent(EditorIntent.SetField(TagField.Title.key, listOf("New")))
            vm.onIntent(EditorIntent.Save)
            testScheduler.runCurrent()
            vm.onIntent(EditorIntent.SetCoverFromUri("content://picked"))
            testScheduler.runCurrent()
            write.complete(Unit)
            advanceUntilIdle()
            picked.complete(PickedImage(byteArrayOf(7), "image/png"))
            advanceUntilIdle()

            assertArrayEquals(byteArrayOf(7), vm.state.value.draft?.cover?.data)
            assertTrue(vm.state.value.draft!!.isCoverChanged)
        }

    @Test
    fun `lyrics delivered while the cover is inspected are not lost`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            h.setInitialCover(
                EmbeddedPicture(byteArrayOf(1), "image/jpeg", type = PictureType.FrontCover)
            )
            val inspection = CompletableDeferred<Unit>()
            h.beforeInspect = { inspection.await() }
            val vm = h.createViewModel()
            testScheduler.runCurrent()

            h.bridge.deliverToEditor(TestRef, "[00:01.00]Late")
            testScheduler.runCurrent()
            inspection.complete(Unit)
            advanceUntilIdle()

            assertEquals(
                "[00:01.00]Late",
                vm.state.value.draft?.tags?.first(TagField.Lyrics.key),
            )
        }

    private class TestHarness(private val scope: CoroutineScope) {
        val bridge = LyricsEditorBridge()
        val settings = FakeSettingsRepository()
        val analytics = RecordingAnalytics()
        var beforeRead: (suspend () -> Unit)? = null
        var beforeWrite: (suspend () -> Unit)? = null
        var beforeInspect: (suspend () -> Unit)? = null
        var onFindLyrics: suspend (LyricsQuery) -> LyricsResult = { LyricsResult.NotFound }
        var onDownloadCover: suspend (String) -> DownloadedImage? = { null }
        var onReadImage: suspend (String) -> PickedImage? = { null }
        var throwOnBackupLoad = false
        var writes = 0
            private set

        var inspects = 0
            private set

        private var snapshot =
            TagSnapshot(
                TagMap.of(
                    TagField.Title.key to listOf("Song"),
                    TagField.Artist.key to listOf("Artist"),
                ),
                emptyList(),
            )

        fun setInitialCover(picture: EmbeddedPicture) {
            snapshot = snapshot.copy(pictures = listOf(picture))
        }

        private val reader =
            object : TagReader {
                override suspend fun read(
                    ref: ContentRef,
                    includePictures: Boolean,
                ): TagReadResult {
                    beforeRead?.invoke()
                    return TagReadResult.Success(snapshot)
                }

                override suspend fun readAudioProperties(ref: ContentRef): AudioProperties =
                    AudioProperties(
                        180_000L,
                        bitrateKbps = 320,
                        sampleRateHz = 44_100,
                        channels = 2,
                    )
            }

        private val writer =
            object : TagWriter {
                override suspend fun write(
                    ref: ContentRef,
                    tags: TagMap,
                    pictures: List<EmbeddedPicture>?,
                ): TagWriteResult {
                    beforeWrite?.invoke()
                    writes++
                    snapshot = TagSnapshot(tags, pictures ?: snapshot.pictures)
                    return TagWriteResult.Written
                }
            }

        private val backups =
            object : TagBackupStore {
                private val stored = LinkedHashMap<Long, TagBackup>()
                private var nextId = 1L

                override suspend fun save(
                    ref: ContentRef,
                    snapshot: TagSnapshot,
                    createdAtMillis: Long,
                    batch: BatchId?,
                ): BackupId {
                    val id = BackupId(nextId++)
                    stored[id.value] = TagBackup(id, ref, snapshot, createdAtMillis)
                    return id
                }

                override suspend fun kept(batch: BatchId) = emptySet<BackupId>()

                override suspend fun release(batch: BatchId) = Unit

                override suspend fun load(id: BackupId): TagBackup? {
                    if (throwOnBackupLoad) error("db error")
                    return stored[id.value]
                }

                override suspend fun history(ref: ContentRef): List<BackupSummary> =
                    stored.values
                        .filter { it.ref == ref }
                        .map {
                            BackupSummary(
                                id = it.id,
                                ref = it.ref,
                                tags = it.snapshot.tags,
                                pictures = it.snapshot.pictures.map(PictureSummary::of),
                                coverPreview = null,
                                createdAtMillis = it.createdAtMillis,
                            )
                        }

                override suspend fun delete(id: BackupId) {
                    stored.remove(id.value)
                }

                override suspend fun clear() {
                    stored.clear()
                }
            }

        private val writeAccess =
            object : WriteAccess {
                override suspend fun canWrite(refs: List<ContentRef>) = true

                override suspend fun request(refs: List<ContentRef>) = AccessResult.Granted
            }

        private val indexer =
            object : MediaIndexer {
                override suspend fun rescan(refs: List<ContentRef>) = Unit
            }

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

        private val lyricsProvider =
            object : LyricsProvider {
                override val displayName = "Fake"

                override suspend fun find(query: LyricsQuery): LyricsResult = onFindLyrics(query)
            }

        private val artworkDownloader =
            object : ArtworkDownloader {
                override suspend fun download(url: String): DownloadedImage? = onDownloadCover(url)
            }

        private val images =
            object : ImageSource {
                override suspend fun read(uri: String): PickedImage? = onReadImage(uri)

                override suspend fun inspect(bytes: ByteArray): ImageInfo {
                    inspects++
                    beforeInspect?.invoke()
                    return ImageInfo(
                        width = 800,
                        height = 800,
                        sizeBytes = bytes.size,
                        dominantColor = 1,
                    )
                }
            }

        private val player =
            object : PlayerController {
                override val state: StateFlow<PlaybackState> =
                    MutableStateFlow(PlaybackState()).asStateFlow()

                override fun play(tracks: List<Track>, startIndex: Int, shuffle: Boolean) = Unit

                override fun togglePlayPause() = Unit

                override fun seekTo(positionMs: Long) = Unit

                override fun skipToNext() = Unit

                override fun skipToPrevious() = Unit

                override fun skipToQueueItem(index: Int) = Unit

                override fun setShuffle(enabled: Boolean) = Unit

                override fun setRepeatMode(mode: RepeatMode) = Unit

                override fun stop() = Unit
            }

        private val usageStore =
            object : UsageStore {
                var count = 0

                override suspend fun countSave(known: Int): Int {
                    count = maxOf(count, known) + 1
                    return count
                }

                override suspend fun profiledAt() = 0L

                override suspend fun setProfiledAt(epochMillis: Long) = Unit
            }

        fun createViewModel(savedState: SavedStateHandle = SavedStateHandle()): EditorViewModel =
            EditorViewModel(
                ref = TestRef,
                source = Source.Library,
                loadTrack = LoadTrackUseCase(library, fileInfo, reader),
                saveChanges = SaveTagChangesUseCase(reader, writer, backups, indexer, writeAccess),
                restoreBackup = RestoreBackupUseCase(backups, reader, writer, indexer, writeAccess),
                loadEditHistory = LoadEditHistoryUseCase(backups),
                writeAccess = writeAccess,
                fileInfo = fileInfo,
                findLyricsUseCase = FindLyricsUseCase(lyricsProvider),
                lyricsBridge = bridge,
                artworkDownloader = artworkDownloader,
                images = images,
                settingsRepository = settings,
                player = player,
                strings = FakeStrings(),
                analytics = analytics,
                reporter =
                    EditReporter(
                        analytics,
                        SaveRecorder(analytics, usageStore, settings, scope),
                    ),
                savedState = savedState,
            )
    }

    private class FakeSettingsRepository : SettingsRepository {
        private val state = MutableStateFlow(UserSettings())
        override val settings: StateFlow<UserSettings> = state.asStateFlow()

        override suspend fun update(transform: (UserSettings) -> UserSettings) {
            state.value = transform(state.value)
        }
    }

    private class RecordingAnalytics : Analytics {
        override val isAvailable = true
        val events = mutableListOf<AnalyticsEvent>()

        override fun setEnabled(enabled: Boolean) = Unit

        override fun log(event: AnalyticsEvent) {
            events += event
        }

        override fun set(property: UserProperty) = Unit
    }
}

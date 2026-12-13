/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.bobbyesp.metadator.analytics.api.NoAnalytics
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.domain.analytics.SaveRecorder
import com.bobbyesp.metadator.core.domain.analytics.UsageStore
import com.bobbyesp.metadator.core.domain.editor.LoadTrackUseCase
import com.bobbyesp.metadator.core.domain.lyrics.FindLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.LyricsEditorBridge
import com.bobbyesp.metadator.core.domain.lyrics.LyricsTextFiles
import com.bobbyesp.metadator.core.domain.lyrics.PublishLyricsUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.PreferredLyricsFormat
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.core.ui.artwork.ArtworkAccentSource
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.AudioFileInfo
import com.bobbyesp.metadator.library.api.AudioFolder
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.library.api.FileDescription
import com.bobbyesp.metadator.library.api.MediaIndexer
import com.bobbyesp.metadator.library.api.WriteAccess
import com.bobbyesp.metadator.lyrics.api.Lyrics
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import com.bobbyesp.metadator.lyrics.api.LyricsProvider
import com.bobbyesp.metadator.lyrics.api.LyricsPublisher
import com.bobbyesp.metadator.lyrics.api.LyricsQuery
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import com.bobbyesp.metadator.lyrics.api.LyricsType
import com.bobbyesp.metadator.lyrics.api.PublishLyricsRequest
import com.bobbyesp.metadator.lyrics.api.PublishLyricsResult
import com.bobbyesp.metadator.lyrics.api.PublishProgress
import com.bobbyesp.metadator.player.api.AudioPreviewPlayer
import com.bobbyesp.metadator.player.api.AudioPreviewPlayerFactory
import com.bobbyesp.metadator.player.api.PreviewPlaybackState
import com.bobbyesp.metadator.tags.api.AudioProperties
import com.bobbyesp.metadator.tags.api.BackupId
import com.bobbyesp.metadator.tags.api.BackupSummary
import com.bobbyesp.metadator.tags.api.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.TagBackup
import com.bobbyesp.metadator.tags.api.TagBackupStore
import com.bobbyesp.metadator.tags.api.TagMap
import com.bobbyesp.metadator.tags.api.TagReadResult
import com.bobbyesp.metadator.tags.api.TagReader
import com.bobbyesp.metadator.tags.api.TagSnapshot
import com.bobbyesp.metadator.tags.api.TagWriteResult
import com.bobbyesp.metadator.tags.api.TagWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsEditorViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val dispatchers = AppDispatchers(io = testDispatcher, default = testDispatcher)
    private val ref = ContentRef("content://media/10")

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `edit, tap-and-hold word sync, undo-redo, and standalone save work end to end`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val vm = h.createViewModel(returnToEditor = false)
            advanceUntilIdle()

            assertEquals(LyricsEditorStatus.Ready, vm.state.value.status)
            assertEquals("Title", vm.state.value.title)

            vm.onIntent(LyricsEditorIntent.SetEditInputMode(EditInputMode.Bulk))
            vm.onIntent(LyricsEditorIntent.UpdateBulkText("Beautiful day"))
            vm.onIntent(LyricsEditorIntent.SetEditInputMode(EditInputMode.Lines))
            vm.onIntent(LyricsEditorIntent.ConvertType(LyricsType.WordSynced))
            vm.onIntent(LyricsEditorIntent.SplitSegment(0, 0, 4))
            assertEquals(3, vm.state.value.document.lines[0].segments.size)

            vm.onIntent(LyricsEditorIntent.SetTapOffsetMs(50))
            h.previewPlayer.currentMs = 1_050L
            vm.onIntent(LyricsEditorIntent.SyncTouchDown)
            h.previewPlayer.currentMs = 1_450L
            vm.onIntent(LyricsEditorIntent.SyncTouchUp(heldMs = 400L))
            advanceUntilIdle()

            val firstSeg = vm.state.value.document.lines[0].segments[0]
            assertEquals(1_000L, firstSeg.startMs)
            assertEquals(1_400L, firstSeg.endMs)
            assertEquals(1, vm.state.value.activeSegmentIndex)

            vm.onIntent(LyricsEditorIntent.Undo)
            assertNull(vm.state.value.document.lines[0].segments[0].endMs)
            vm.onIntent(LyricsEditorIntent.Redo)
            assertEquals(1_400L, vm.state.value.document.lines[0].segments[0].endMs)

            val savedNotify = async { h.bridge.savedFiles.first() }
            testScheduler.runCurrent()
            vm.onIntent(LyricsEditorIntent.SetOutputFormat(LyricsFormat.EnhancedLrc))
            vm.onIntent(LyricsEditorIntent.SaveOrApply)
            advanceUntilIdle()

            assertEquals(ref, savedNotify.await())
            assertFalse(vm.state.value.isDirty)
            assertTrue(
                h.tagFiles.files.getValue(ref).tags["LYRICS"].single().contains("<00:01.00>Beau")
            )
        }

    @Test
    fun `opened from Tag Editor consumes handoff and delivers result without disk write`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            h.bridge.openFromEditor(
                ref,
                "[00:01.00]Draft line",
                LyricsMetadata("Draft Title", "Draft Artist", "Draft Album", 180_000L),
            )
            val vm = h.createViewModel(returnToEditor = true)
            advanceUntilIdle()

            assertEquals("Draft Title", vm.state.value.title)
            assertEquals("Draft line", vm.state.value.document.lines.single().text)

            vm.onIntent(LyricsEditorIntent.UpdateLineText(0, "Updated draft"))
            vm.onIntent(LyricsEditorIntent.SetOutputFormat(LyricsFormat.StandardLrc))

            val resultJob = async { h.bridge.editorResults.first() }
            testScheduler.runCurrent()
            vm.effects.test {
                vm.onIntent(LyricsEditorIntent.SaveOrApply)
                advanceUntilIdle()
                assertEquals(LyricsEditorEffect.Close, awaitItem())
            }
            assertEquals("[00:01.00]Updated draft", resultJob.await().formattedLyrics)
            assertEquals(0, h.tagFiles.writes)
        }

    @Test
    fun `online lookup, sidecar import-export, publish to LRCLIB, and process death restore`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val savedState = SavedStateHandle()
            val vm = h.createViewModel(returnToEditor = false, savedState = savedState)
            advanceUntilIdle()

            vm.onIntent(LyricsEditorIntent.FindOnline)
            advanceUntilIdle()
            assertEquals(LyricsType.WordSynced, vm.state.value.document.type)
            assertTrue(vm.state.value.isDirty)

            val recreated = h.createViewModel(returnToEditor = false, savedState = savedState)
            advanceUntilIdle()
            assertEquals(LyricsType.WordSynced, recreated.state.value.document.type)
            assertTrue(recreated.state.value.isDirty)

            recreated.onIntent(LyricsEditorIntent.ExportToUri("content://export/out.lrc"))
            recreated.onIntent(LyricsEditorIntent.OpenPublishSheet)
            recreated.onIntent(LyricsEditorIntent.PublishToLrcLib)
            advanceUntilIdle()

            assertNotNull(h.textFiles.written["content://export/out.lrc"])
            assertEquals(1, h.publishedRequests.size)
            assertTrue(h.publishedRequests.single().lyricsfileYaml!!.contains("words:"))
            assertFalse(recreated.state.value.publish.open)
        }

    private inner class TestHarness(scope: kotlinx.coroutines.CoroutineScope) {
        val bridge = LyricsEditorBridge()
        val settings =
            FakeSettingsRepository(
                UserSettings(preferredLyricsFormat = PreferredLyricsFormat.EnhancedLrc)
            )
        val previewPlayer = FakeAudioPreviewPlayer()
        val tagFiles =
            FakeTagFiles(
                ref,
                TagSnapshot(
                    TagMap.of(
                        "TITLE" to listOf("Title"),
                        "ARTIST" to listOf("Artist"),
                        "ALBUM" to listOf("Album"),
                    ),
                    emptyList(),
                ),
            )
        val backups = FakeBackupStore()
        val textFiles = FakeLyricsTextFiles()
        val publishedRequests = mutableListOf<PublishLyricsRequest>()

        private val publisher =
            object : LyricsPublisher {
                override val displayName = "LRCLIB"

                override suspend fun publish(
                    request: PublishLyricsRequest,
                    onProgress: (PublishProgress) -> Unit,
                ): PublishLyricsResult {
                    onProgress(PublishProgress.RequestingChallenge)
                    onProgress(PublishProgress.SolvingChallenge)
                    onProgress(PublishProgress.Uploading)
                    publishedRequests += request
                    return PublishLyricsResult.Published
                }
            }

        private val provider =
            object : LyricsProvider {
                override val displayName = "LRCLIB"

                override suspend fun find(query: LyricsQuery): LyricsResult =
                    LyricsResult.Found(
                        Lyrics(
                            plain = "Online word",
                            synced = "[00:01.00]Online word",
                            lyricsfile =
                                """
                                version: '1.0'
                                metadata:
                                  title: Title
                                  artist: Artist
                                  album: Album
                                  duration_ms: 180000
                                lines:
                                  - text: 'Online word'
                                    start_ms: 1000
                                    end_ms: 2000
                                    words:
                                      - text: 'Online '
                                        start_ms: 1000
                                        end_ms: 1400
                                      - text: 'word'
                                        start_ms: 1400
                                        end_ms: 2000
                                """
                                    .trimIndent(),
                            hasWordSync = true,
                        )
                    )
            }

        private val indexer =
            object : MediaIndexer {
                override suspend fun rescan(refs: List<ContentRef>) = Unit
            }
        private val writeAccess =
            object : WriteAccess {
                override suspend fun canWrite(refs: List<ContentRef>) = true

                override suspend fun request(refs: List<ContentRef>) = AccessResult.Granted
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
        private val strings =
            object : StringProvider {
                override fun get(id: Int, vararg args: Any): String =
                    if (args.isEmpty()) "str:$id" else "str:$id:${args.joinToString()}"

                override fun plural(id: Int, quantity: Int, vararg args: Any): String =
                    "plural:$id:$quantity"
            }
        private val accents =
            object : ArtworkAccentSource {
                override suspend fun fromBytes(bytes: ByteArray): Int? = null

                override suspend fun fromUri(uri: String): Int? = null
            }
        private val saveRecorder = SaveRecorder(NoAnalytics, usageStore, settings, scope)
        private val playerFactory =
            object : AudioPreviewPlayerFactory {
                override fun create(): AudioPreviewPlayer = previewPlayer
            }

        fun createViewModel(
            returnToEditor: Boolean,
            savedState: SavedStateHandle = SavedStateHandle(),
        ): LyricsEditorViewModel =
            LyricsEditorViewModel(
                ref = ref,
                source = Source.Library,
                returnToEditor = returnToEditor,
                loadTrack = LoadTrackUseCase(library, fileInfo, tagFiles),
                saveChanges =
                    SaveTagChangesUseCase(tagFiles, tagFiles, backups, indexer, writeAccess),
                restoreBackup =
                    RestoreBackupUseCase(backups, tagFiles, tagFiles, indexer, writeAccess),
                writeAccess = writeAccess,
                findLyricsUseCase = FindLyricsUseCase(provider),
                publishLyricsUseCase = PublishLyricsUseCase(publisher),
                lyricsTextFiles = textFiles,
                bridge = bridge,
                settingsRepository = settings,
                previewPlayerFactory = playerFactory,
                accents = accents,
                strings = strings,
                analytics = NoAnalytics,
                saveRecorder = saveRecorder,
                dispatchers = dispatchers,
                savedState = savedState,
            )
    }
}

private class FakeAudioPreviewPlayer : AudioPreviewPlayer {
    var currentMs = 0L
    private val _state =
        MutableStateFlow(PreviewPlaybackState(isLoaded = true, durationMs = 180_000L))
    override val state: StateFlow<PreviewPlaybackState> = _state.asStateFlow()

    override fun load(ref: ContentRef) = Unit

    override fun play() {
        _state.value = _state.value.copy(isPlaying = true)
    }

    override fun pause() {
        _state.value = _state.value.copy(isPlaying = false)
    }

    override fun togglePlayPause() {
        if (_state.value.isPlaying) pause() else play()
    }

    override fun seekTo(positionMs: Long) {
        currentMs = positionMs
        _state.value = _state.value.copy(positionMs = positionMs)
    }

    override fun seekBy(deltaMs: Long) = seekTo((currentMs + deltaMs).coerceAtLeast(0L))

    override fun setSpeed(speed: Float) {
        _state.value = _state.value.copy(speed = speed)
    }

    override fun setLoopRange(range: LongRange?) {
        _state.value = _state.value.copy(loopRange = range)
    }

    override fun exactPositionMs(): Long = currentMs

    override fun release() = Unit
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
    var writes = 0

    override suspend fun read(ref: ContentRef, includePictures: Boolean): TagReadResult {
        val snap = files[ref] ?: return TagReadResult.NotFound
        return TagReadResult.Success(snap)
    }

    override suspend fun readAudioProperties(ref: ContentRef) =
        AudioProperties(180_000, 320, 44100, 2)

    override suspend fun write(
        ref: ContentRef,
        tags: TagMap,
        pictures: List<EmbeddedPicture>?,
    ): TagWriteResult {
        writes++
        val current = files[ref] ?: return TagWriteResult.NotFound
        files[ref] = TagSnapshot(tags, pictures ?: current.pictures)
        return TagWriteResult.Written
    }
}

private class FakeBackupStore : TagBackupStore {
    private var nextId = 1L
    private val items = mutableMapOf<BackupId, TagBackup>()

    override suspend fun save(
        ref: ContentRef,
        snapshot: TagSnapshot,
        createdAtMillis: Long,
    ): BackupId {
        val id = BackupId(nextId++)
        items[id] = TagBackup(id, ref, snapshot, createdAtMillis)
        return id
    }

    override suspend fun load(id: BackupId): TagBackup? = items[id]

    override suspend fun delete(id: BackupId) {
        items.remove(id)
    }

    override suspend fun history(ref: ContentRef): List<BackupSummary> = emptyList()

    override suspend fun clear() = items.clear()
}

private class FakeLyricsTextFiles : LyricsTextFiles {
    val files = mutableMapOf<String, String>()
    val written = mutableMapOf<String, String>()

    override suspend fun read(uri: String): String? = files[uri]

    override suspend fun write(uri: String, content: String): Boolean {
        written[uri] = content
        return true
    }
}

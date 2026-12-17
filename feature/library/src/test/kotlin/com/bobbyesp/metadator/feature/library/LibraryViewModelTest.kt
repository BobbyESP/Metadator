/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library

import androidx.lifecycle.SavedStateHandle
import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.NoCrashContext
import com.bobbyesp.metadator.analytics.api.UserProperty
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.domain.analytics.LibraryProfiler
import com.bobbyesp.metadator.core.domain.analytics.UsageStore
import com.bobbyesp.metadator.core.domain.library.ObserveAllFoldersHiddenUseCase
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.TrackSort
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.library.api.AudioFolder
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController
import com.bobbyesp.metadator.player.api.RepeatMode
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val dispatchers = AppDispatchers(io = testDispatcher, default = testDispatcher)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `refresh restarts library observation after an initial load failure`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val song = track(1, "Alpha", "song.mp3")
            var attempts = 0
            h.tracksFlowFactory = {
                attempts++
                if (attempts == 1) {
                    flow { error("transient resolver failure") }
                } else {
                    flow { emit(listOf(song)) }
                }
            }

            val vm = h.createViewModel()
            val messages = mutableListOf<UiMessage>()
            val collector =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    vm.messages.collect(messages::add)
                }

            vm.onIntent(LibraryIntent.Start)
            advanceUntilIdle()

            assertFalse(vm.state.value.loading)
            assertEquals(0, vm.state.value.totalTracks)
            assertEquals(listOf("${R.string.library_load_failed}"), messages.map { it.text })

            vm.onIntent(LibraryIntent.Refresh)
            advanceUntilIdle()

            assertEquals(2, attempts)
            assertFalse(vm.state.value.refreshing)
            assertEquals(listOf(song), vm.state.value.tracks)
            collector.cancel()
        }

    @Test
    fun `allFoldersHidden updates keep LibraryView identity and empty library waits to avoid flicker`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            h.settings.update { it.copy(excludedFolders = setOf("Music/Hidden")) }

            val vm = h.createViewModel()
            vm.onIntent(LibraryIntent.Start)
            testScheduler.runCurrent()

            // Empty tracks arrive before folders; loading stays true until folders are known.
            h.tracks.emit(emptyList())
            advanceUntilIdle()
            assertTrue(vm.state.value.loading)

            h.folders.emit(
                listOf(AudioFolder("Music/Hidden", trackCount = 2, editableTrackCount = 2))
            )
            advanceUntilIdle()
            assertFalse(vm.state.value.loading)
            assertTrue(vm.state.value.allFoldersHidden)

            // Once songs are loaded, a folder visibility change does not replace LibraryView.
            val song = track(1, "Song", "song.mp3")
            h.tracks.emit(listOf(song))
            advanceUntilIdle()
            val viewBefore = vm.state.value.view

            h.folders.emit(
                listOf(AudioFolder("Music/Visible", trackCount = 1, editableTrackCount = 1))
            )
            advanceUntilIdle()

            assertFalse(vm.state.value.allFoldersHidden)
            assertSame(viewBefore, vm.state.value.view)
        }

    @Test
    fun `stale format filters are pruned when a format disappears or only one format remains`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val mp3 = track(1, "Alpha", "a.mp3")
            val flac = track(2, "Beta", "b.flac")
            val ogg = track(3, "Gamma", "c.ogg")

            val vm = h.createViewModel()
            vm.onIntent(LibraryIntent.Start)
            h.tracks.emit(listOf(mp3, flac, ogg))
            h.folders.emit(emptyList())
            advanceUntilIdle()

            vm.onIntent(LibraryIntent.ToggleFormat("flac"))
            vm.onIntent(LibraryIntent.ToggleFormat("ogg"))
            advanceUntilIdle()
            assertEquals(setOf("flac", "ogg"), vm.state.value.filter.formats)

            // FLAC vanishes while MP3 and OGG remain: only "flac" is pruned.
            h.tracks.emit(listOf(mp3, ogg))
            advanceUntilIdle()
            assertEquals(setOf("ogg"), vm.state.value.filter.formats)
            assertEquals(listOf(ogg), vm.state.value.tracks)

            // OGG also vanishes so only MP3 remains (chips hidden): remaining format filter clears.
            h.tracks.emit(listOf(mp3))
            advanceUntilIdle()
            assertTrue(vm.state.value.filter.formats.isEmpty())
            assertEquals(listOf(mp3), vm.state.value.tracks)
        }

    @Test
    fun `play matches track by id even after metadata update and falls back to single track when absent`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val first = track(1, "First", "first.mp3")
            val second = track(2, "Second", "second.flac", year = null)
            val secondCompleted = second.copy(year = 2024)
            val third = track(3, "Third", "third.mp3")

            val vm = h.createViewModel()
            vm.onIntent(LibraryIntent.Start)
            h.tracks.emit(listOf(first, secondCompleted))
            h.folders.emit(emptyList())
            advanceUntilIdle()

            // Stale Track instance from before tag completion still starts at index 1, not 0.
            vm.onIntent(LibraryIntent.Play(second))
            assertEquals(1, h.player.playCalls.last().startIndex)
            assertEquals(listOf(first, secondCompleted), h.player.playCalls.last().tracks)

            // Track absent from current filtered queue plays as a single-item queue instead of
            // index 0.
            vm.onIntent(LibraryIntent.Play(third))
            assertEquals(0, h.player.playCalls.last().startIndex)
            assertEquals(listOf(third), h.player.playCalls.last().tracks)
        }

    @Test
    fun `playAll and playSelection ignore empty queues`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val vm = h.createViewModel()
            vm.onIntent(LibraryIntent.Start)
            h.tracks.emit(emptyList())
            h.folders.emit(emptyList())
            advanceUntilIdle()

            vm.onIntent(LibraryIntent.PlayAll(shuffle = false))
            vm.onIntent(LibraryIntent.PlaySelection)

            assertTrue(h.player.playCalls.isEmpty())
            assertTrue(
                h.analytics.events.filterIsInstance<AnalyticsEvent.PlaybackStart>().isEmpty()
            )
        }

    @Test
    fun `overlapping refresh calls run once and errors clear refreshing and show a message`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val gate = CompletableDeferred<Unit>()
            var refreshCalls = 0
            h.onRefresh = {
                refreshCalls++
                gate.await()
            }

            val vm = h.createViewModel()
            val messages = mutableListOf<UiMessage>()
            val collector =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    vm.messages.collect(messages::add)
                }

            vm.onIntent(LibraryIntent.Refresh)
            vm.onIntent(LibraryIntent.Refresh)
            assertTrue(vm.state.value.refreshing)

            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, refreshCalls)
            assertFalse(vm.state.value.refreshing)
            assertTrue(messages.isEmpty())

            h.onRefresh = { error("scan failed") }
            vm.onIntent(LibraryIntent.Refresh)
            advanceUntilIdle()

            assertFalse(vm.state.value.refreshing)
            assertEquals(listOf("${R.string.library_load_failed}"), messages.map { it.text })
            collector.cancel()
        }

    @Test
    fun `playback position ticks do not emit redundant LibraryState updates`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val song = track(1, "Song", "song.mp3")
            val vm = h.createViewModel()
            vm.onIntent(LibraryIntent.Start)
            h.tracks.emit(listOf(song))
            h.folders.emit(emptyList())
            advanceUntilIdle()

            h.player.playback.value =
                PlaybackState(
                    queue = listOf(song),
                    currentIndex = 0,
                    isPlaying = true,
                    positionMs = 0,
                )
            advanceUntilIdle()

            val states = mutableListOf<LibraryState>()
            val collector =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    vm.state.collect(states::add)
                }
            val initialCount = states.size

            h.player.playback.value = h.player.playback.value.copy(positionMs = 500)
            h.player.playback.value = h.player.playback.value.copy(positionMs = 1_000)
            advanceUntilIdle()

            assertEquals(initialCount, states.size)
            collector.cancel()
        }

    @Test
    fun `redundant search, sort, and tab intents are ignored`() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            val song = track(1, "Alpha", "a.mp3")
            val vm = h.createViewModel()
            vm.onIntent(LibraryIntent.Start)
            h.tracks.emit(listOf(song))
            h.folders.emit(emptyList())
            advanceUntilIdle()

            // Re-selecting the current tab keeps active selection intact.
            vm.onIntent(LibraryIntent.ToggleSelection(song.id))
            vm.onIntent(LibraryIntent.SelectTab(LibraryTab.Songs))
            assertEquals(setOf(song.id), vm.state.value.selection)

            // Re-selecting current sort logs no analytics.
            vm.onIntent(LibraryIntent.Sort(TrackSort.Title))
            assertTrue(h.analytics.events.filterIsInstance<AnalyticsEvent.LibrarySort>().isEmpty())

            // Identical search query does not re-trigger search analytics.
            vm.onIntent(LibraryIntent.Search("alpha"))
            advanceTimeBy(2_100.milliseconds)
            advanceUntilIdle()
            assertEquals(
                1,
                h.analytics.events.filterIsInstance<AnalyticsEvent.LibrarySearch>().size,
            )

            vm.onIntent(LibraryIntent.Search("alpha"))
            advanceTimeBy(2_100.milliseconds)
            advanceUntilIdle()
            assertEquals(
                1,
                h.analytics.events.filterIsInstance<AnalyticsEvent.LibrarySearch>().size,
            )
        }

    @Test
    fun lateFoldersEmissionAfterTrackErrorDoesNotReenableLoading() =
        runTest(testDispatcher) {
            val h = TestHarness(backgroundScope)
            h.tracksFlowFactory = { flow { throw IllegalStateException("MediaStore failed") } }
            val vm = h.createViewModel()

            vm.onIntent(LibraryIntent.Start)
            advanceUntilIdle()
            assertFalse(vm.state.value.loading)

            // Folders arriving after the track observer already failed must not turn loading back
            // on.
            h.folders.emit(emptyList())
            advanceUntilIdle()
            assertFalse(vm.state.value.loading)
        }

    private fun track(
        id: Long,
        title: String,
        displayName: String,
        year: Int? = 2020,
    ) =
        Track(
            id = TrackId(id),
            ref = ContentRef("content://media/$id"),
            title = title,
            artist = "Artist",
            album = "Album",
            albumArtist = "Artist",
            albumId = 1L,
            durationMs = 180_000L,
            trackNumber = 1,
            discNumber = 1,
            year = year,
            genre = "Rock",
            mimeType = "audio/mpeg",
            sizeBytes = 1024L,
            displayName = displayName,
            folder = "Music",
            dateAddedEpochSeconds = 1_000L,
            dateModifiedEpochSeconds = 1_000L,
            artworkRef = null,
        )

    private inner class TestHarness(private val scope: CoroutineScope) {
        val tracks = MutableSharedFlow<List<Track>>(replay = 1)
        val folders = MutableSharedFlow<List<AudioFolder>>(replay = 1)
        val settings = FakeSettingsRepository()
        val player = FakePlayerController()
        val analytics = RecordingAnalytics()
        var tracksFlowFactory: (() -> Flow<List<Track>>)? = null
        var onRefresh: suspend () -> Unit = {}

        private val library =
            object : AudioLibrary {
                override fun observeTracks(): Flow<List<Track>> =
                    tracksFlowFactory?.invoke() ?: tracks

                override fun observeFolders(): Flow<List<AudioFolder>> = folders

                override suspend fun track(id: TrackId): Track? = null

                override suspend fun findByRef(ref: ContentRef): Track? = null

                override suspend fun refresh() = onRefresh()
            }

        private val usageStore =
            object : UsageStore {
                override suspend fun countSave(known: Int) = known + 1

                override suspend fun profiledAt() = 0L

                override suspend fun setProfiledAt(epochMillis: Long) = Unit
            }

        private val strings =
            object : StringProvider {
                override fun get(id: Int, vararg args: Any) = "$id"

                override fun plural(id: Int, quantity: Int, vararg args: Any) = "$id#$quantity"
            }

        fun createViewModel(savedState: SavedStateHandle = SavedStateHandle()) =
            LibraryViewModel(
                library = library,
                allFoldersHidden = ObserveAllFoldersHiddenUseCase(library, settings),
                settings = settings,
                player = player,
                strings = strings,
                analytics = analytics,
                profiler = LibraryProfiler(analytics, usageStore, settings, scope),
                crashContext = NoCrashContext,
                dispatchers = dispatchers,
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

    private data class PlayCall(val tracks: List<Track>, val startIndex: Int, val shuffle: Boolean)

    private class FakePlayerController : PlayerController {
        val playback = MutableStateFlow(PlaybackState())
        override val state: StateFlow<PlaybackState> = playback.asStateFlow()
        val playCalls = mutableListOf<PlayCall>()

        override fun play(tracks: List<Track>, startIndex: Int, shuffle: Boolean) {
            playCalls += PlayCall(tracks, startIndex, shuffle)
        }

        override fun togglePlayPause() = Unit

        override fun seekTo(positionMs: Long) = Unit

        override fun skipToNext() = Unit

        override fun skipToPrevious() = Unit

        override fun skipToQueueItem(index: Int) = Unit

        override fun setShuffle(enabled: Boolean) = Unit

        override fun setRepeatMode(mode: RepeatMode) = Unit

        override fun stop() = Unit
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

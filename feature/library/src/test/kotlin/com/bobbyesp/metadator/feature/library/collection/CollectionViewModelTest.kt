/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library.collection

import androidx.lifecycle.SavedStateHandle
import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.LibraryFilterKind
import com.bobbyesp.metadator.analytics.api.LibrarySortKind
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.analytics.api.UserProperty
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.domain.library.albums
import com.bobbyesp.metadator.core.domain.library.artists
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.CollectionType
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.TrackSort
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.feature.library.R
import com.bobbyesp.metadator.library.api.AudioFolder
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController
import com.bobbyesp.metadator.player.api.RepeatMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CollectionViewModelTest {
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
    fun `loads matching collection and reports missing when removed`() =
        runTest(testDispatcher) {
            val h = TestHarness()
            val song1 = track(1, "Come Together", album = "Abbey Road", trackNumber = 1)
            val song2 = track(2, "Something", album = "Abbey Road", trackNumber = 2)
            val other = track(3, "Help!", album = "Help!", trackNumber = 1)
            val abbeyKey = listOf(song1, song2).albums().single().key

            val vm = h.createViewModel(CollectionType.Album, abbeyKey)
            assertEquals(CollectionPage.Loading, vm.state.value.page)

            h.tracks.emit(listOf(song2, other, song1))
            advanceUntilIdle()

            val ready = vm.state.value.page as CollectionPage.Ready
            assertEquals("Abbey Road", ready.collection.title)
            assertEquals(listOf(song1, song2), vm.state.value.visibleTracks)

            h.tracks.emit(listOf(other))
            advanceUntilIdle()
            assertEquals(CollectionPage.Missing, vm.state.value.page)
            assertNull(vm.state.value.view)
        }

    @Test
    fun `unrelated track updates and playback position ticks do not emit redundant states`() =
        runTest(testDispatcher) {
            val h = TestHarness()
            val song = track(1, "Come Together", album = "Abbey Road", trackNumber = 1)
            val other = track(2, "Help!", album = "Help!", trackNumber = 1)
            val abbeyKey = listOf(song).albums().single().key

            val vm = h.createViewModel(CollectionType.Album, abbeyKey)
            h.tracks.emit(listOf(song, other))
            h.player.playback.value =
                PlaybackState(queue = listOf(song), currentIndex = 0, isPlaying = true)
            advanceUntilIdle()

            val states = mutableListOf<CollectionState>()
            val collector =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    vm.state.collect(states::add)
                }
            val baseline = states.size

            h.tracks.emit(listOf(song, other.copy(title = "Help! (Remastered)")))
            h.player.playback.value = h.player.playback.value.copy(positionMs = 1_500)
            advanceUntilIdle()

            assertEquals(baseline, states.size)
            collector.cancel()
        }

    @Test
    fun `upstream error transitions out of loading and reports failure`() =
        runTest(testDispatcher) {
            val h = TestHarness()
            h.tracksFlowFactory = { flow { error("media query failed") } }

            val vm = h.createViewModel(CollectionType.Album, "missing")
            val messages = mutableListOf<UiMessage>()
            val collector =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    vm.messages.collect(messages::add)
                }

            advanceUntilIdle()

            assertEquals(CollectionPage.Missing, vm.state.value.page)
            assertEquals(listOf("${R.string.library_load_failed}"), messages.map { it.text })
            collector.cancel()
        }

    @Test
    fun `play intents enqueue tracks, log source analytics, and ignore empty queues`() =
        runTest(testDispatcher) {
            val h = TestHarness()
            val song1 = track(1, "One", album = "Album", trackNumber = 1)
            val song2 = track(2, "Two", album = "Album", trackNumber = 2)
            val artistKey = listOf(song1, song2).artists().single().key
            val vm = h.createViewModel(CollectionType.Artist, artistKey)

            vm.onIntent(CollectionIntent.PlayAll(shuffle = false))
            assertTrue(h.player.playCalls.isEmpty())
            assertTrue(h.analytics.events.isEmpty())

            h.tracks.emit(listOf(song1, song2))
            advanceUntilIdle()

            vm.onIntent(CollectionIntent.PlayAll(shuffle = true))
            vm.onIntent(CollectionIntent.PlayTrack(song2))

            assertEquals(
                listOf(
                    PlayCall(listOf(song1, song2), startIndex = 0, shuffle = true),
                    PlayCall(listOf(song1, song2), startIndex = 1, shuffle = false),
                ),
                h.player.playCalls,
            )
            assertEquals(
                listOf(
                    AnalyticsEvent.PlaybackStart(Source.Artist, 2, true),
                    AnalyticsEvent.PlaybackStart(Source.Artist, 2, false),
                ),
                h.analytics.events,
            )
        }

    @Test
    fun `selection supports toggle, select all, play selection, and prunes disappeared tracks`() =
        runTest(testDispatcher) {
            val h = TestHarness()
            val song1 = track(1, "One", album = "Abbey Road", trackNumber = 1)
            val song2 = track(2, "Two", album = "Abbey Road", trackNumber = null)
            val abbeyKey = listOf(song1, song2).albums().single().key
            val vm = h.createViewModel(CollectionType.Album, abbeyKey)

            h.tracks.emit(listOf(song1, song2))
            advanceUntilIdle()

            vm.onIntent(CollectionIntent.ToggleSelection(song1.id))
            assertEquals(setOf(song1.id), vm.state.value.selection)
            assertTrue(vm.state.value.selecting)

            vm.onIntent(CollectionIntent.SelectAll)
            assertEquals(setOf(song1.id, song2.id), vm.state.value.selection)

            // Filtering to needs-attention prunes song1 (which has all essential tags) from
            // selection.
            vm.onIntent(CollectionIntent.ToggleNeedsAttention)
            advanceUntilIdle()
            assertEquals(listOf(song2), vm.state.value.visibleTracks)
            assertEquals(setOf(song2.id), vm.state.value.selection)

            vm.onIntent(CollectionIntent.PlaySelection)
            assertEquals(
                PlayCall(listOf(song2), startIndex = 0, shuffle = false),
                h.player.playCalls.single(),
            )
            assertEquals(
                listOf(
                    AnalyticsEvent.LibraryFilter(LibraryFilterKind.NeedsAttention),
                    AnalyticsEvent.PlaybackStart(Source.Selection, 1, false),
                ),
                h.analytics.events,
            )
            assertFalse(vm.state.value.selecting)
        }

    @Test
    fun `sort and filter persist across SavedStateHandle restore and album ignores sort`() =
        runTest(testDispatcher) {
            val h = TestHarness()
            val song1 = track(1, "Zebra", album = "A", trackNumber = 1)
            val song2 = track(2, "Alpha", album = "B", trackNumber = 2)
            val artistKey = listOf(song1, song2).artists().single().key
            val savedState = SavedStateHandle()

            val vm = h.createViewModel(CollectionType.Artist, artistKey, savedState)
            h.tracks.emit(listOf(song1, song2))
            advanceUntilIdle()

            vm.onIntent(CollectionIntent.Sort(TrackSort.Title))
            vm.onIntent(CollectionIntent.ToggleSortDirection)
            advanceUntilIdle()
            assertEquals(listOf(song1, song2), vm.state.value.visibleTracks)

            vm.onIntent(CollectionIntent.ToggleNeedsAttention)
            advanceUntilIdle()
            assertEquals(
                listOf(
                    AnalyticsEvent.LibrarySort(LibrarySortKind.Title),
                    AnalyticsEvent.LibraryFilter(LibraryFilterKind.NeedsAttention),
                ),
                h.analytics.events,
            )

            // Recreate with the same SavedStateHandle to verify restoration.
            val restored = h.createViewModel(CollectionType.Artist, artistKey, savedState)
            advanceUntilIdle()
            assertEquals(TrackSort.Title, restored.state.value.sort.sort)
            assertFalse(restored.state.value.sort.ascending)
            assertTrue(restored.state.value.needsAttentionOnly)

            // Album ignores sort changes.
            val albumKey = listOf(song1).albums().single().key
            val albumVm = h.createViewModel(CollectionType.Album, albumKey)
            albumVm.onIntent(CollectionIntent.Sort(TrackSort.Title))
            assertEquals(TrackSort.Album, albumVm.state.value.sort.sort)
        }

    @Test
    fun `tracks playerActive and colorFromCover settings accurately`() =
        runTest(testDispatcher) {
            val h = TestHarness()
            val vm = h.createViewModel(CollectionType.Folder, "folder")
            assertNull(vm.state.value.colorFromCover)
            assertFalse(vm.state.value.playerActive)

            h.settings.update { it.copy(colorEditorFromArtwork = false, showFileNames = true) }
            val song = track(1, "One", album = "Album", trackNumber = 1)
            h.player.playback.value = PlaybackState(queue = listOf(song), currentIndex = 0)
            advanceUntilIdle()

            assertEquals(false, vm.state.value.colorFromCover)
            assertTrue(vm.state.value.showFileNames)
            assertTrue(vm.state.value.playerActive)
        }

    private fun track(id: Long, title: String, album: String, trackNumber: Int?) =
        Track(
            id = TrackId(id),
            ref = ContentRef("content://media/$id"),
            title = title,
            artist = "The Beatles",
            album = album,
            albumArtist = "The Beatles",
            albumId = 1L,
            durationMs = 180_000L,
            trackNumber = trackNumber,
            discNumber = 1,
            year = 1969,
            genre = "Rock",
            mimeType = "audio/mpeg",
            sizeBytes = 1024L,
            displayName = "$title.mp3",
            folder = "Music/Beatles/",
            dateAddedEpochSeconds = id,
            dateModifiedEpochSeconds = id,
            artworkRef = null,
        )

    private data class PlayCall(val tracks: List<Track>, val startIndex: Int, val shuffle: Boolean)

    private inner class TestHarness {
        val tracks = MutableSharedFlow<List<Track>>(replay = 1)
        val settings = FakeSettingsRepository()
        val player = FakePlayerController()
        val analytics = RecordingAnalytics()
        var tracksFlowFactory: (() -> Flow<List<Track>>)? = null

        private val library =
            object : AudioLibrary {
                override fun observeTracks(): Flow<List<Track>> =
                    tracksFlowFactory?.invoke() ?: tracks

                override fun observeFolders(): Flow<List<AudioFolder>> = emptyFlow()

                override suspend fun track(id: TrackId): Track? = null

                override suspend fun findByRef(ref: ContentRef): Track? = null

                override suspend fun refresh() = Unit
            }

        private val strings =
            object : StringProvider {
                override fun get(id: Int, vararg args: Any) = "$id"

                override fun plural(id: Int, quantity: Int, vararg args: Any) = "$id#$quantity"
            }

        fun createViewModel(
            type: CollectionType,
            key: String,
            savedState: SavedStateHandle = SavedStateHandle(),
        ) =
            CollectionViewModel(
                type = type,
                key = key,
                library = library,
                settings = settings,
                player = player,
                strings = strings,
                analytics = analytics,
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

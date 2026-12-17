/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.lookup

import androidx.lifecycle.SavedStateHandle
import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.LookupSearchResult
import com.bobbyesp.metadator.analytics.api.Provider
import com.bobbyesp.metadator.analytics.api.SearchKind
import com.bobbyesp.metadator.analytics.api.UserProperty
import com.bobbyesp.metadator.core.domain.editor.PositionStyle
import com.bobbyesp.metadator.core.domain.lookup.LookupService
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.lookup.api.LookupCandidate
import com.bobbyesp.metadator.lookup.api.LookupQuery
import com.bobbyesp.metadator.lookup.api.LookupResult
import com.bobbyesp.metadator.lookup.api.MetadataProvider
import com.bobbyesp.metadator.tags.api.model.TagMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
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
class LookupViewModelTest {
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
    fun `start persists query, searches automatically, and reports analytics`() =
        runTest(testDispatcher) {
            val candidate = candidate(providerId = UserSettings.PROVIDER_DEEZER, id = "1")
            val h =
                TestHarness(
                    providers =
                        listOf(FakeProvider("deezer") { LookupResult.Success(listOf(candidate)) })
                )
            val savedState = SavedStateHandle()
            val vm = h.createViewModel(savedState)

            vm.start("Bohemian Rhapsody", "Queen", "A Night at the Opera", 354_000L)
            advanceUntilIdle()

            val state = vm.state.value
            assertEquals("Bohemian Rhapsody", savedState["lookup_title"])
            assertEquals("Queen", savedState["lookup_artist"])
            assertEquals("A Night at the Opera", savedState["lookup_album"])
            val results = state.status as LookupStatus.Results
            assertEquals(1, results.candidates.size)

            val event = h.analytics.events.single() as AnalyticsEvent.LookupSearch
            assertEquals(SearchKind.Automatic, event.kind)
            assertEquals(LookupSearchResult.Found, event.result)
            assertEquals(1, event.results)
            assertEquals(0, event.failedProviders)
        }

    @Test
    fun `blank query stays idle without calling providers or logging analytics`() =
        runTest(testDispatcher) {
            var calls = 0
            val h =
                TestHarness(
                    providers =
                        listOf(
                            FakeProvider("deezer") {
                                calls++
                                LookupResult.Success(emptyList())
                            }
                        )
                )
            val vm = h.createViewModel()

            vm.start("   ", "", " ", durationMs = 120_000L)
            advanceUntilIdle()
            assertEquals(LookupStatus.Idle, vm.state.value.status)

            vm.search()
            advanceUntilIdle()
            assertEquals(LookupStatus.Idle, vm.state.value.status)
            assertEquals(0, calls)
            assertTrue(h.analytics.events.isEmpty())
        }

    @Test
    fun `ensureStarted preserves restored query after process death and skips re-search once results exist`() =
        runTest(testDispatcher) {
            val received = mutableListOf<LookupQuery>()
            val h =
                TestHarness(
                    providers =
                        listOf(
                            FakeProvider("deezer") { query ->
                                received += query
                                LookupResult.Success(listOf(candidate("deezer", "1")))
                            }
                        )
                )
            val savedState =
                SavedStateHandle(
                    mapOf(
                        "lookup_title" to "Custom Query",
                        "lookup_artist" to "Queen",
                        "lookup_album" to "",
                    )
                )
            val vm = h.createViewModel(savedState)

            vm.ensureStarted("Original Title", "Original Artist", "Album", durationMs = 200_000L)
            advanceUntilIdle()

            assertEquals(1, received.size)
            assertEquals("Custom Query", received.single().title)
            assertEquals("Queen", received.single().artist)
            assertEquals(200_000L, received.single().durationMs)
            assertTrue(vm.state.value.status is LookupStatus.Results)

            // Reopening once results are cached does not trigger another automatic lookup.
            vm.ensureStarted("Changed Title", "Changed Artist", "", durationMs = 200_000L)
            advanceUntilIdle()
            assertEquals(1, received.size)
        }

    @Test
    fun `onDismissed keeps cached results, clears comparison, cancels search, and resets transient errors`() =
        runTest(testDispatcher) {
            val gate = CompletableDeferred<LookupResult>()
            var attempt = 0
            val h =
                TestHarness(
                    providers =
                        listOf(
                            FakeProvider("deezer") {
                                when (attempt++) {
                                    0 -> gate.await()
                                    1 -> LookupResult.Offline
                                    else -> LookupResult.Success(listOf(candidate("deezer", "1")))
                                }
                            }
                        )
                )
            val vm = h.createViewModel()

            // Dismissing mid-search cancels the in-flight job and returns to Idle without logging.
            vm.start("Song", "Artist", "", 180_000L)
            testScheduler.runCurrent()
            assertEquals(LookupStatus.Searching, vm.state.value.status)

            vm.onDismissed()
            gate.complete(LookupResult.Success(listOf(candidate("deezer", "stale"))))
            advanceUntilIdle()
            assertEquals(LookupStatus.Idle, vm.state.value.status)
            assertTrue(h.analytics.events.isEmpty())

            // Reopening retries; an Offline error resets to Idle on dismiss so the next open
            // retries.
            vm.ensureStarted("Song", "Artist", "", 180_000L)
            advanceUntilIdle()
            assertEquals(LookupStatus.Offline, vm.state.value.status)

            vm.onDismissed()
            assertEquals(LookupStatus.Idle, vm.state.value.status)

            vm.ensureStarted("Song", "Artist", "", 180_000L)
            advanceUntilIdle()
            val results = vm.state.value.status as LookupStatus.Results
            vm.open(results.candidates.single(), TagMap.Empty, PositionStyle.Combined)
            assertTrue(vm.state.value.comparison != null)

            // Dismissing after results clears stale Comparison but keeps Results cached.
            vm.onDismissed()
            assertNull(vm.state.value.comparison)
            assertTrue(vm.state.value.status is LookupStatus.Results)
        }

    @Test
    fun `unexpected exception in lookup transitions to Failed instead of crashing`() =
        runTest(testDispatcher) {
            val throwingSettings =
                object : SettingsRepository {
                    override val settings: Flow<UserSettings> = flow {
                        throw IllegalStateException("DataStore failed")
                    }

                    override suspend fun update(transform: (UserSettings) -> UserSettings) = Unit
                }
            val h = TestHarness(settings = throwingSettings)
            val vm = h.createViewModel()

            vm.start("Song", "Artist", "", 180_000L)
            advanceUntilIdle()

            assertEquals(LookupStatus.Failed, vm.state.value.status)
            val event = h.analytics.events.single() as AnalyticsEvent.LookupSearch
            assertEquals(LookupSearchResult.Failed, event.result)
        }

    @Test
    fun `newer search cancels older search so stale results do not overwrite newer ones`() =
        runTest(testDispatcher) {
            val firstGate = CompletableDeferred<LookupResult>()
            var call = 0
            val h =
                TestHarness(
                    providers =
                        listOf(
                            FakeProvider("deezer") {
                                if (call++ == 0) firstGate.await()
                                else LookupResult.Success(listOf(candidate("deezer", "new")))
                            }
                        )
                )
            val vm = h.createViewModel()

            vm.start("Old", "Artist", "", null)
            testScheduler.runCurrent()

            vm.setQuery(title = "New")
            vm.search()
            advanceUntilIdle()

            firstGate.complete(LookupResult.Success(listOf(candidate("deezer", "old"))))
            advanceUntilIdle()

            val results = vm.state.value.status as LookupStatus.Results
            assertEquals(listOf("new"), results.candidates.map { it.id })
            val event = h.analytics.events.single() as AnalyticsEvent.LookupSearch
            assertEquals(SearchKind.Manual, event.kind)
        }

    @Test
    fun `open requires Results and guards unknown keys and missing or blank artworkUrl`() =
        runTest(testDispatcher) {
            val noCover = candidate("deezer", "1", artworkUrl = "   ")
            val h =
                TestHarness(
                    providers =
                        listOf(FakeProvider("deezer") { LookupResult.Success(listOf(noCover)) })
                )
            val vm = h.createViewModel()

            // Ignored before Results exist.
            vm.open(noCover, TagMap.Empty, PositionStyle.Combined)
            assertNull(vm.state.value.comparison)

            vm.start("Bohemian Rhapsody", "Queen", "", null)
            advanceUntilIdle()

            val current = TagMap.of("TITLE" to listOf("Bohemian Rhapsody"))
            vm.open(noCover, current, PositionStyle.Combined)
            val comparison = vm.state.value.comparison!!
            assertFalse(comparison.hasCover)
            assertFalse(comparison.includeCover)
            assertEquals(setOf("ARTIST"), comparison.checked)

            // Unknown keys and toggling a missing cover are ignored.
            vm.toggle("NON_EXISTENT")
            vm.checkOnly(setOf("ARTIST", "NON_EXISTENT"))
            vm.toggleCover()
            val updated = vm.state.value.comparison!!
            assertEquals(setOf("ARTIST"), updated.checked)
            assertFalse(updated.includeCover)

            // Unchecking the last field disables apply.
            vm.toggle("ARTIST")
            assertFalse(vm.state.value.comparison!!.canApply)
            assertNull(vm.apply())
            assertTrue(vm.state.value.comparison != null)
        }

    @Test
    fun `apply atomically consumes comparison, logs rank and cover, and ignores double tap`() =
        runTest(testDispatcher) {
            val first =
                candidate(
                    providerId = UserSettings.PROVIDER_MUSICBRAINZ,
                    id = "mb-1",
                    title = "Different",
                    artworkUrl = null,
                )
            val second =
                candidate(
                    providerId = UserSettings.PROVIDER_DEEZER,
                    id = "dz-2",
                    title = "Bohemian Rhapsody",
                    artworkUrl = "https://example.com/cover.jpg",
                )
            val h =
                TestHarness(
                    providers =
                        listOf(
                            FakeProvider(UserSettings.PROVIDER_MUSICBRAINZ) {
                                LookupResult.Success(listOf(first))
                            },
                            FakeProvider(UserSettings.PROVIDER_DEEZER) {
                                LookupResult.Success(listOf(second))
                            },
                        )
                )
            val vm = h.createViewModel()
            vm.start("Different", "Queen", "", null)
            advanceUntilIdle()

            val results = vm.state.value.status as LookupStatus.Results
            val rankIndex = results.candidates.indexOfFirst { it.id == "dz-2" }
            assertTrue(rankIndex >= 0)

            vm.open(second, TagMap.of("ARTIST" to listOf("Queen")), PositionStyle.Combined)
            val applied = vm.apply()
            assertEquals(mapOf("TITLE" to listOf("Bohemian Rhapsody")), applied?.fields)
            assertEquals("https://example.com/cover.jpg", applied?.coverUrl)
            assertNull(vm.state.value.comparison)

            // Second rapid call returns null and does not emit duplicate analytics.
            assertNull(vm.apply())

            val applyEvent =
                h.analytics.events.filterIsInstance<AnalyticsEvent.LookupApply>().single()
            assertEquals(Provider.Deezer, applyEvent.provider)
            assertEquals(rankIndex + 1, applyEvent.position)
            assertEquals(1, applyEvent.fields)
            assertEquals(1, applyEvent.proposed)
            assertTrue(applyEvent.withCover)
        }

    private fun candidate(
        providerId: String,
        id: String,
        title: String = "Bohemian Rhapsody",
        artworkUrl: String? = "https://example.com/$id.jpg",
    ) =
        LookupCandidate(
            providerId = providerId,
            providerName = providerId,
            id = id,
            title = title,
            artists = listOf("Queen"),
            artworkUrl = artworkUrl,
        )

    private class TestHarness(
        providers: List<MetadataProvider> = emptyList(),
        settings: SettingsRepository = FakeSettingsRepository(UserSettings()),
    ) {
        val analytics = RecordingAnalytics()
        private val service = LookupService(providers, settings)

        fun createViewModel(savedState: SavedStateHandle = SavedStateHandle()) =
            LookupViewModel(service = service, analytics = analytics, savedState = savedState)
    }
}

private class FakeProvider(
    override val id: String,
    private val onSearch: suspend (LookupQuery) -> LookupResult,
) : MetadataProvider {
    override val displayName = id
    override val providesArtwork = true

    override suspend fun search(query: LookupQuery): LookupResult = onSearch(query)
}

private class FakeSettingsRepository(initial: UserSettings) : SettingsRepository {
    private val flow = MutableStateFlow(initial)
    override val settings: Flow<UserSettings> = flow

    override suspend fun update(transform: (UserSettings) -> UserSettings) {
        flow.value = transform(flow.value)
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

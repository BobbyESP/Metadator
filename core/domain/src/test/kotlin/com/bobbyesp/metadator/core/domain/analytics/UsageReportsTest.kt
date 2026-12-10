/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.analytics

import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.AudioFormat
import com.bobbyesp.metadator.analytics.api.Field
import com.bobbyesp.metadator.analytics.api.LibrarySize
import com.bobbyesp.metadator.analytics.api.Setting
import com.bobbyesp.metadator.analytics.api.SettingValue
import com.bobbyesp.metadator.analytics.api.ShareRange
import com.bobbyesp.metadator.core.domain.FakeSettings
import com.bobbyesp.metadator.core.model.ThemeMode
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.UserSettings
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UsageReportsTest {
    private val analytics = FakeAnalytics()
    private val settings = FakeSettings()
    private val player = FakePlayer()
    private val songs = listOf(track(1), track(2), track(3))

    private fun TestScope.track() {
        UsageTracker(analytics, settings, player, backgroundScope, testTimeSource).start()
        runCurrent()
    }

    @Test
    fun `collection follows the user's choice, and only when it changes`() = runTest {
        track()
        settings.update { it.copy(pureBlack = true) }
        runCurrent()
        settings.update { it.copy(shareUsageData = false) }
        runCurrent()

        assertEquals(listOf(true, false), analytics.enabled)
    }

    @Test
    fun `a build that reports nothing tracks nothing`() = runTest {
        val none = FakeAnalytics(isAvailable = false)
        UsageTracker(none, settings, player, backgroundScope, testTimeSource).start()
        runCurrent()

        assertTrue(none.enabled.isEmpty())
        assertEquals(0, player.state.subscriptionCount.value)
    }

    @Test
    fun `settings are reported as they change, not as they are found`() = runTest {
        settings.update { it.copy(themeMode = ThemeMode.Dark) }
        track()
        settings.update { it.copy(themeMode = ThemeMode.Light, successfulSaves = 5) }
        runCurrent()
        settings.update { it.copy(enabledProviders = setOf(UserSettings.PROVIDER_DEEZER)) }
        runCurrent()

        assertEquals(
            listOf<AnalyticsEvent>(
                AnalyticsEvent.SettingChange(Setting.Theme, SettingValue.Light),
                AnalyticsEvent.SettingChange(Setting.MusicBrainz, SettingValue.Off),
            ),
            analytics.events,
        )
    }

    @Test
    fun `what the user types or picks from the device is only told from the default`() = runTest {
        track()
        listOf("/", "/ ", "/ my separator").forEach { separator ->
            settings.update { it.copy(multiValueSeparator = separator) }
            runCurrent()
        }
        listOf("Music/Private", "Music/Other").forEach { folder ->
            settings.update { it.copy(excludedFolders = it.excludedFolders + folder) }
            runCurrent()
        }

        assertEquals(
            listOf<AnalyticsEvent>(
                AnalyticsEvent.SettingChange(Setting.Separator, SettingValue.Custom),
                AnalyticsEvent.SettingChange(Setting.ExcludedFolders, SettingValue.On),
            ),
            analytics.events,
        )
    }

    @Test
    fun `every setting is reported`() {
        assertEquals(Setting.entries.toSet(), UserSettings().reported().keys)
    }

    @Test
    fun `a stretch of listening adds up what played, not the pauses in it`() = runTest {
        track()
        player.play(songs)
        runCurrent()
        advanceTimeBy(60.seconds)
        player.seekTo(30_000)
        runCurrent()
        player.togglePlayPause()
        runCurrent()
        advanceTimeBy(60.seconds)
        player.togglePlayPause()
        runCurrent()
        player.skipToNext()
        runCurrent()
        advanceTimeBy(30.seconds)
        player.togglePlayPause()
        runCurrent()
        assertTrue(analytics.events.isEmpty())
        advanceTimeBy(3.minutes)

        assertEquals(
            listOf<AnalyticsEvent>(AnalyticsEvent.PlaybackSummary(2, 90.seconds)),
            analytics.events,
        )
    }

    @Test
    fun `an emptied queue ends the stretch at once, and the next one starts from zero`() = runTest {
        track()
        repeat(2) {
            player.play(songs)
            runCurrent()
            advanceTimeBy(10.seconds)
            player.stop()
            runCurrent()
        }

        assertEquals(
            List(2) { AnalyticsEvent.PlaybackSummary(1, 10.seconds) },
            analytics.events,
        )
    }

    @Test
    fun `the library is described in ranges`() {
        val profile =
            listOf(
                    track(1, "a.flac", genre = null),
                    track(2, "b.flac", genre = null),
                    track(3, "c.mp3", year = null),
                    track(4, "d.flac"),
                )
                .profile()

        assertEquals(
            AnalyticsEvent.LibraryProfile(
                size = LibrarySize.UpTo100,
                incomplete = ShareRange.UpTo25,
                lossless = ShareRange.UpTo75,
                mainFormat = AudioFormat.Flac,
                topMissingField = Field.Genre,
            ),
            profile,
        )
        assertEquals(
            Field.None,
            emptyList<Track>().profile().topMissingField,
        )
    }

    @Test
    fun `the library is described once it settles, and once per launch`() = runTest {
        val profiler =
            LibraryProfiler(analytics, FakeUsageStore(), FakeSettings(), this) {
                30.days.inWholeMilliseconds
            }
        profiler.onLibrary(songs.take(1))
        advanceTimeBy(10.seconds)
        profiler.onLibrary(emptyList())
        advanceUntilIdle()
        profiler.onLibrary(songs)
        advanceUntilIdle()

        val profile = analytics.all<AnalyticsEvent.LibraryProfile>().single()
        assertEquals(LibrarySize.Empty, profile.size)
        assertEquals(3, analytics.properties.size)
    }

    @Test
    fun `the event is weekly, the properties are not`() = runTest {
        val usage = FakeUsageStore()
        var now = 100.days.inWholeMilliseconds
        suspend fun launchApp() {
            LibraryProfiler(analytics, usage, FakeSettings(), this) { now }.onLibrary(songs)
            advanceUntilIdle()
        }
        launchApp()
        now += 6.days.inWholeMilliseconds
        launchApp()
        now += 1.days.inWholeMilliseconds
        launchApp()
        // Simulate the device clock moving backward.
        now = 1.days.inWholeMilliseconds
        launchApp()

        assertEquals(3, analytics.all<AnalyticsEvent.LibraryProfile>().size)
        assertEquals(12, analytics.properties.size)
    }

    @Test
    fun `a week without sharing does not hold back the next profile`() = runTest {
        val usage = FakeUsageStore()
        val settings = FakeSettings(UserSettings(shareUsageData = false))
        val now = 100.days.inWholeMilliseconds
        LibraryProfiler(analytics, usage, settings, this) { now }.onLibrary(songs)
        advanceUntilIdle()

        assertTrue(analytics.all<AnalyticsEvent.LibraryProfile>().isEmpty())
        assertEquals(0L, usage.profiled)

        settings.update { it.copy(shareUsageData = true) }
        LibraryProfiler(analytics, usage, settings, this) { now }.onLibrary(songs)
        advanceUntilIdle()

        assertEquals(1, analytics.all<AnalyticsEvent.LibraryProfile>().size)
    }
}

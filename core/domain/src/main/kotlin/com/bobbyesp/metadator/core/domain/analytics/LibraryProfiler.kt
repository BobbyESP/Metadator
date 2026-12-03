/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.analytics

import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent.LibraryProfile
import com.bobbyesp.metadator.analytics.api.AudioFormat
import com.bobbyesp.metadator.analytics.api.Field
import com.bobbyesp.metadator.analytics.api.LibrarySize
import com.bobbyesp.metadator.analytics.api.ShareRange
import com.bobbyesp.metadator.analytics.api.UserProperty
import com.bobbyesp.metadator.core.domain.library.needsFixing
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.Track
import java.io.IOException
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Describes the library, in ranges: once per launch as user properties, and at most once a week as
 * an event. It waits for the library to settle, since a song's missing tags are only known once its
 * file has been read.
 */
class LibraryProfiler(
    private val analytics: Analytics,
    private val usage: UsageStore,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var pending: Job? = null
    private var isDone = false

    /** The library is now [tracks], before any search or filter. */
    @Synchronized
    fun onLibrary(tracks: List<Track>) {
        if (isDone || !analytics.isAvailable) return
        pending?.cancel()
        pending = scope.launch {
            delay(SETTLE)
            if (finish()) report(tracks.profile())
        }
    }

    @Synchronized
    private fun finish(): Boolean {
        if (isDone) return false
        isDone = true
        pending = null
        return true
    }

    private suspend fun report(profile: LibraryProfile) {
        analytics.set(UserProperty.Size(profile.size))
        analytics.set(UserProperty.Incomplete(profile.incomplete))
        analytics.set(UserProperty.MainFormat(profile.mainFormat))
        try {
            // The SDK drops the event while the user says no; marking it as sent would then hold
            // back the next one for a week once they say yes.
            if (!settings.settings.first().shareUsageData) return
            val now = clock()
            // A clock set back must not stop the event for good.
            if (now - usage.profiledAt() in 0 until PERIOD.inWholeMilliseconds) return
            usage.setProfiledAt(now)
            analytics.log(profile)
        } catch (_: IOException) {
            // Reported on another launch.
        }
    }

    private companion object {
        val SETTLE = 15.seconds
        val PERIOD = 7.days
    }
}

internal fun List<Track>.profile(): LibraryProfile {
    val formats = groupingBy { AudioFormat.of(it.fileExtension) }.eachCount()
    val missing = flatMap { it.missingFields }.groupingBy { it }.eachCount()
    return LibraryProfile(
        size = LibrarySize.of(size),
        incomplete = ShareRange.of(count { it.needsFixing }, size),
        lossless = ShareRange.of(formats.filterKeys { it.isLossless }.values.sum(), size),
        mainFormat = formats.maxByOrNull { it.value }?.key ?: AudioFormat.Unknown,
        topMissingField = missing.maxByOrNull { it.value }?.let { Field.of(it.key) } ?: Field.None,
    )
}

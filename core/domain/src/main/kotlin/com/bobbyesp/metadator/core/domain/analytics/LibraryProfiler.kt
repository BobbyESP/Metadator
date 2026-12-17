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
 * Reports anonymized library size and health ranges once per launch as user properties and at most
 * once a week as an event. Waits for the library to settle because missing tags are only known
 * after file tags finish loading.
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

    /** Receives the full unfiltered [tracks] whenever the library emits an update. */
    @Synchronized
    fun onLibrary(tracks: List<Track>) {
        if (isDone || !analytics.isAvailable) return
        pending?.cancel()
        // Summarize immediately so the pending coroutine only retains the small profile object
        // across the settle delay instead of pinning an entire library list in memory.
        val profile = tracks.profile()
        pending = scope.launch {
            delay(SETTLE)
            if (finish()) report(profile)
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
            // Avoid blocking future reports permanently if the device clock moves backward.
            if (now - usage.profiledAt() in 0 until PERIOD.inWholeMilliseconds) return
            usage.setProfiledAt(now)
            analytics.log(profile)
        } catch (_: IOException) {
            // Ignore storage errors and try again on the next launch.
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

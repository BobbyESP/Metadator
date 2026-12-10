/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.analytics

import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.Setting
import com.bobbyesp.metadator.analytics.api.SettingValue
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.player.api.PlayerController
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Tracks app-wide usage events (settings and playback) while respecting the user's opt-in
 * preference.
 */
class UsageTracker(
    private val analytics: Analytics,
    private val settings: SettingsRepository,
    private val player: PlayerController,
    private val scope: CoroutineScope,
    private val time: TimeSource = TimeSource.Monotonic,
) {
    fun start() {
        if (!analytics.isAvailable) return
        scope.launch {
            settings.settings
                .map { it.shareUsageData }
                .distinctUntilChanged()
                .collect { analytics.setEnabled(it) }
        }
        scope.launch { reportSettings() }
        scope.launch { reportPlayback() }
    }

    private suspend fun reportSettings() {
        var reported: Map<Setting, SettingValue>? = null
        settings.settings
            .map { it.reported() }
            .collect { current ->
                val before = reported
                reported = current
                if (before == null) return@collect
                current.forEach { (setting, value) ->
                    if (before[setting] != value) {
                        analytics.log(AnalyticsEvent.SettingChange(setting, value))
                    }
                }
            }
    }

    /**
     * Summarizes each listening session once playback stays paused for [PAUSE_ENDS_LISTENING] or
     * the queue empties.
     */
    private suspend fun reportPlayback() {
        var played = Duration.ZERO
        var songs = 0
        var song: TrackId? = null
        var playingSince: TimeMark? = null
        player.state
            .map { it.isPlaying to it.current?.id }
            .distinctUntilChanged()
            .collectLatest { (isPlaying, current) ->
                playingSince?.let { played += it.elapsedNow() }
                playingSince = if (isPlaying) time.markNow() else null
                if (isPlaying && current != song) {
                    song = current
                    songs++
                }
                if (isPlaying || songs == 0) return@collectLatest
                if (current != null) delay(PAUSE_ENDS_LISTENING)
                analytics.log(AnalyticsEvent.PlaybackSummary(songs, played))
                played = Duration.ZERO
                songs = 0
                song = null
            }
    }

    private companion object {
        val PAUSE_ENDS_LISTENING = 2.minutes
    }
}

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.analytics

import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.SaveKind
import com.bobbyesp.metadator.analytics.api.SaveLevel
import com.bobbyesp.metadator.analytics.api.UserProperty
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What the reports need to remember between launches. It never leaves the device as it is. */
interface UsageStore {
    /**
     * Increments and returns the lifetime save count, flooring the prior value at [known] to
     * backfill saves made before this counter existed.
     */
    suspend fun countSave(known: Int): Int

    /** When the library was last described, in milliseconds since the epoch; 0 if never. */
    suspend fun profiledAt(): Long

    suspend fun setProfiledAt(epochMillis: Long)
}

/**
 * Reports what was saved, wherever it was. It counts in the application's scope, since a batch can
 * end when its screen is gone, and a count that fails must not look like a failed save.
 */
class SaveRecorder(
    private val analytics: Analytics,
    private val usage: UsageStore,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
) {
    /** [previousSaves] is `UserSettings.successfulSaves` from before this save, if it counts it. */
    fun record(kind: SaveKind, songs: Int, previousSaves: Int? = null) {
        if (!analytics.isAvailable) return
        analytics.log(AnalyticsEvent.SaveComplete(kind, songs))
        scope.launch {
            val total =
                try {
                    usage.countSave(previousSaves ?: settings.settings.first().successfulSaves)
                } catch (_: IOException) {
                    return@launch
                }
            if (total == 1) analytics.log(AnalyticsEvent.FirstSave(kind))
            analytics.set(UserProperty.Saves(SaveLevel.of(total)))
        }
    }
}

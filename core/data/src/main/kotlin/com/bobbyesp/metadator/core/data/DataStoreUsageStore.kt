/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import com.bobbyesp.metadator.core.domain.analytics.UsageStore
import kotlinx.coroutines.flow.first

/** Stores usage counters inside the shared settings DataStore passed to it. */
class DataStoreUsageStore(private val dataStore: DataStore<Preferences>) : UsageStore {

    override suspend fun countSave(known: Int): Int =
        dataStore
            .edit { it[TotalSaves] = maxOf(it[TotalSaves] ?: 0, known) + 1 }
            .let { it[TotalSaves] ?: 0 }

    override suspend fun profiledAt(): Long = dataStore.data.first()[ProfiledAt] ?: 0

    override suspend fun setProfiledAt(epochMillis: Long) {
        dataStore.edit { it[ProfiledAt] = epochMillis }
    }

    private companion object {
        val TotalSaves = intPreferencesKey("usage_total_saves")
        val ProfiledAt = longPreferencesKey("usage_profiled_at")
    }
}

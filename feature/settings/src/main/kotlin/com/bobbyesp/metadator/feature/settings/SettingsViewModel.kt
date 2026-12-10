/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.common.AppInfo
import com.bobbyesp.metadator.core.domain.library.FolderEntry
import com.bobbyesp.metadator.core.domain.library.folderEntries
import com.bobbyesp.metadator.core.domain.library.withFolderExcluded
import com.bobbyesp.metadator.core.domain.lookup.LookupService
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.tags.api.TagBackupStore
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProviderInfo(val id: String, val name: String)

class SettingsViewModel(
    private val repository: SettingsRepository,
    private val backups: TagBackupStore,
    library: AudioLibrary,
    dispatchers: AppDispatchers,
    lookup: LookupService,
    analytics: Analytics,
    val appInfo: AppInfo,
) : ViewModel() {
    val settings: StateFlow<UserSettings> =
        repository.settings.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            UserSettings(),
        )

    /** Device audio folders with their exclusion state, or null while loading. */
    val folders: StateFlow<List<FolderEntry>?> =
        combine(
                library.observeFolders().catch { emit(emptyList()) },
                repository.settings.map { it.excludedFolders }.distinctUntilChanged(),
                ::folderEntries,
            )
            .flowOn(dispatchers.default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Whether this build includes analytics that the user can opt out of. */
    val reportsUsage: Boolean = analytics.isAvailable

    val providers: List<ProviderInfo> =
        lookup.availableProviders.map { ProviderInfo(it.id, it.displayName) }

    fun update(transform: (UserSettings) -> UserSettings) {
        viewModelScope.launch { repository.update(transform) }
    }

    fun setFolderExcluded(path: String, excluded: Boolean) = update { settings ->
        settings.copy(
            excludedFolders = withFolderExcluded(settings.excludedFolders, path, excluded)
        )
    }

    fun toggleProvider(id: String) = update { settings ->
        settings.copy(
            enabledProviders =
                if (id in settings.enabledProviders) settings.enabledProviders - id
                else settings.enabledProviders + id
        )
    }

    fun clearHistory(onDone: () -> Unit) {
        viewModelScope.launch {
            backups.clear()
            onDone()
        }
    }
}

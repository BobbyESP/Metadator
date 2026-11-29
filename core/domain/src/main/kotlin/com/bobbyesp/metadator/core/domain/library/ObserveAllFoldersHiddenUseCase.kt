/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.library

import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.library.api.AudioFolder
import com.bobbyesp.metadator.library.api.AudioLibrary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Whether the device has songs and every one of them is in a folder the user left out, so the
 * library is empty by the user's choice and not because there is nothing to list. Tells an empty
 * library that needs music from one that needs a folder put back.
 */
class ObserveAllFoldersHiddenUseCase(
    private val library: AudioLibrary,
    private val settings: SettingsRepository,
) {
    operator fun invoke(): Flow<Boolean> =
        combine(
                library.observeFolders(),
                settings.settings.map { it.excludedFolders }.distinctUntilChanged(),
                ::allHidden,
            )
            .distinctUntilChanged()

    private fun allHidden(folders: List<AudioFolder>, excluded: Set<String>): Boolean =
        excluded.isNotEmpty() &&
            folders.isNotEmpty() &&
            folders.all { isFolderExcluded(it.path, excluded) }
}

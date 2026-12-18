/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ThemeMode
import com.bobbyesp.metadator.core.model.UserSettings
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Preferences in DataStore. The file name and the theme keys are the ones 1.x used, so an update
 * keeps the user's theme with no migration.
 */
class DataStoreSettingsRepository(private val dataStore: DataStore<Preferences>) :
    SettingsRepository {

    override val settings: Flow<UserSettings> =
        dataStore.data
            .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
            .map { it.toSettings() }
            .distinctUntilChanged()

    override suspend fun update(transform: (UserSettings) -> UserSettings) {
        dataStore.edit { preferences ->
            val updated = transform(preferences.toSettings())
            preferences[Keys.ThemeMode] =
                when (updated.themeMode) {
                    ThemeMode.FollowSystem -> "FOLLOW_SYSTEM"
                    ThemeMode.Dark -> "ON"
                    ThemeMode.Light -> "OFF"
                }
            preferences[Keys.DynamicColor] = updated.useDynamicColor
            preferences[Keys.SeedColor] = updated.seedColor
            preferences[Keys.PaletteStyle] = updated.paletteStyle.name
            preferences[Keys.PureBlack] = updated.pureBlack
            preferences[Keys.Blur] = updated.blur.name
            preferences[Keys.ColorEditorFromArtwork] = updated.colorEditorFromArtwork
            preferences[Keys.MultiValueMode] = updated.multiValueMode.name
            preferences[Keys.MultiValueSeparator] = updated.multiValueSeparator
            preferences[Keys.WarnSmallArtwork] = updated.warnSmallArtwork
            preferences[Keys.EnabledProviders] = updated.enabledProviders
            preferences[Keys.SuccessfulSaves] = updated.successfulSaves
            preferences[Keys.IncludeNonMusic] = updated.includeNonMusic
            preferences[Keys.IncludeSystemSounds] = updated.includeSystemSounds
            preferences[Keys.ExcludedFolders] = updated.excludedFolders
            preferences[Keys.ShowUnsupportedFormats] = updated.showUnsupportedFormats
            preferences[Keys.ShowFileNames] = updated.showFileNames
            preferences[Keys.ImmersiveLyricsInfo] = updated.immersiveLyricsInfo.name
            preferences[Keys.ShareUsageData] = updated.shareUsageData
            preferences[Keys.WriteMode] = updated.writeMode.name
            preferences[Keys.WriteCacheLimitMb] = updated.writeCacheLimitMb
            preferences[Keys.HasSeenBatchWriteModeGuide] = updated.hasSeenBatchWriteModeGuide
            preferences[Keys.PreferredLyricsFormat] = updated.preferredLyricsFormat.name
            preferences[Keys.LyricsTapOffsetMs] = updated.lyricsTapOffsetMs
            preferences[Keys.LrcIncludeHeaders] = updated.lrcIncludeHeaders
            preferences[Keys.LrcMillisecondPrecision] = updated.lrcMillisecondPrecision
            preferences[Keys.LrcIncludeWordEndTimes] = updated.lrcIncludeWordEndTimes
            preferences[Keys.LrcIncludeGapMarkers] = updated.lrcIncludeGapMarkers
        }
    }

    private fun Preferences.toSettings(): UserSettings {
        val defaults = UserSettings()
        return UserSettings(
            themeMode =
                when (this[Keys.ThemeMode]) {
                    "ON" -> ThemeMode.Dark
                    "OFF" -> ThemeMode.Light
                    else -> ThemeMode.FollowSystem
                },
            useDynamicColor = this[Keys.DynamicColor] ?: defaults.useDynamicColor,
            seedColor = this[Keys.SeedColor] ?: defaults.seedColor,
            paletteStyle = enumOrDefault(this[Keys.PaletteStyle], defaults.paletteStyle),
            pureBlack = this[Keys.PureBlack] ?: defaults.pureBlack,
            blur = enumOrDefault(this[Keys.Blur], defaults.blur),
            colorEditorFromArtwork =
                this[Keys.ColorEditorFromArtwork] ?: defaults.colorEditorFromArtwork,
            multiValueMode = enumOrDefault(this[Keys.MultiValueMode], defaults.multiValueMode),
            multiValueSeparator = this[Keys.MultiValueSeparator] ?: defaults.multiValueSeparator,
            warnSmallArtwork = this[Keys.WarnSmallArtwork] ?: defaults.warnSmallArtwork,
            enabledProviders = this[Keys.EnabledProviders] ?: defaults.enabledProviders,
            successfulSaves = this[Keys.SuccessfulSaves] ?: defaults.successfulSaves,
            includeNonMusic = this[Keys.IncludeNonMusic] ?: defaults.includeNonMusic,
            includeSystemSounds = this[Keys.IncludeSystemSounds] ?: defaults.includeSystemSounds,
            excludedFolders = this[Keys.ExcludedFolders] ?: defaults.excludedFolders,
            showUnsupportedFormats =
                this[Keys.ShowUnsupportedFormats] ?: defaults.showUnsupportedFormats,
            showFileNames = this[Keys.ShowFileNames] ?: defaults.showFileNames,
            immersiveLyricsInfo =
                enumOrDefault(this[Keys.ImmersiveLyricsInfo], defaults.immersiveLyricsInfo),
            shareUsageData = this[Keys.ShareUsageData] ?: defaults.shareUsageData,
            writeMode = enumOrDefault(this[Keys.WriteMode], defaults.writeMode),
            writeCacheLimitMb = this[Keys.WriteCacheLimitMb] ?: defaults.writeCacheLimitMb,
            hasSeenBatchWriteModeGuide =
                this[Keys.HasSeenBatchWriteModeGuide] ?: defaults.hasSeenBatchWriteModeGuide,
            preferredLyricsFormat =
                enumOrDefault(this[Keys.PreferredLyricsFormat], defaults.preferredLyricsFormat),
            lyricsTapOffsetMs =
                (this[Keys.LyricsTapOffsetMs] ?: defaults.lyricsTapOffsetMs).coerceIn(0, 300),
            lrcIncludeHeaders = this[Keys.LrcIncludeHeaders] ?: defaults.lrcIncludeHeaders,
            lrcMillisecondPrecision =
                this[Keys.LrcMillisecondPrecision] ?: defaults.lrcMillisecondPrecision,
            lrcIncludeWordEndTimes =
                this[Keys.LrcIncludeWordEndTimes] ?: defaults.lrcIncludeWordEndTimes,
            lrcIncludeGapMarkers = this[Keys.LrcIncludeGapMarkers] ?: defaults.lrcIncludeGapMarkers,
        )
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default

    private object Keys {
        // Legacy 1.x keys kept unchanged so upgrades preserve existing theme settings.
        val ThemeMode = stringPreferencesKey("dark_theme_value")
        val DynamicColor = booleanPreferencesKey("dynamic_coloring")
        val SeedColor = intPreferencesKey("theme_color")
        val PaletteStyle = stringPreferencesKey("palette_style")
        val PureBlack = booleanPreferencesKey("high_contrast")

        val ColorEditorFromArtwork = booleanPreferencesKey("color_editor_from_artwork")
        val MultiValueMode = stringPreferencesKey("multi_value_mode")
        val MultiValueSeparator = stringPreferencesKey("multi_value_separator")
        val WarnSmallArtwork = booleanPreferencesKey("warn_small_artwork")
        val EnabledProviders = stringSetPreferencesKey("enabled_providers")
        val SuccessfulSaves = intPreferencesKey("successful_saves")
        val Blur = stringPreferencesKey("blur_preference")
        val IncludeNonMusic = booleanPreferencesKey("include_non_music")
        val IncludeSystemSounds = booleanPreferencesKey("include_system_sounds")
        val ExcludedFolders = stringSetPreferencesKey("excluded_folders")
        val ShowUnsupportedFormats = booleanPreferencesKey("show_unsupported_formats")
        val ShowFileNames = booleanPreferencesKey("show_file_names")
        val ImmersiveLyricsInfo = stringPreferencesKey("immersive_lyrics_info")
        val ShareUsageData = booleanPreferencesKey("share_usage_data")
        val WriteMode = stringPreferencesKey("write_mode")
        val WriteCacheLimitMb = intPreferencesKey("write_cache_limit_mb")
        val HasSeenBatchWriteModeGuide = booleanPreferencesKey("has_seen_batch_write_mode_guide")
        val PreferredLyricsFormat = stringPreferencesKey("preferred_lyrics_format")
        val LyricsTapOffsetMs = intPreferencesKey("lyrics_tap_offset_ms")
        val LrcIncludeHeaders = booleanPreferencesKey("lrc_include_headers")
        val LrcMillisecondPrecision = booleanPreferencesKey("lrc_millisecond_precision")
        val LrcIncludeWordEndTimes = booleanPreferencesKey("lrc_include_word_end_times")
        val LrcIncludeGapMarkers = booleanPreferencesKey("lrc_include_gap_markers")
    }

    companion object {
        /** File name from 1.x, kept so existing settings carry over without migration. */
        const val FILE_NAME = "com.bobbyesp.metadator_preferences"
    }
}

/**
 * Creates the preferences DataStore. Call once per process because DataStore allows only one
 * instance per file.
 */
fun createSettingsDataStore(context: Context): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        produceFile = { context.preferencesDataStoreFile(DataStoreSettingsRepository.FILE_NAME) },
    )

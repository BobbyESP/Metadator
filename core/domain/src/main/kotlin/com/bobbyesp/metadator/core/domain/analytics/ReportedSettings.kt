/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.analytics

import com.bobbyesp.metadator.analytics.api.Setting
import com.bobbyesp.metadator.analytics.api.SettingValue
import com.bobbyesp.metadator.core.model.BlurPreference
import com.bobbyesp.metadator.core.model.ImmersiveLyricsInfo
import com.bobbyesp.metadator.core.model.MultiValueMode
import com.bobbyesp.metadator.core.model.PaletteStyle
import com.bobbyesp.metadator.core.model.PreferredLyricsFormat
import com.bobbyesp.metadator.core.model.ThemeMode
import com.bobbyesp.metadator.core.model.UserSettings

/**
 * The settings as they are reported. What the user types or picks from their device (the separator,
 * the folders) is only told apart from what it is by default.
 */
internal fun UserSettings.reported(): Map<Setting, SettingValue> {
    val defaults = UserSettings()
    return mapOf(
        Setting.Theme to
            when (themeMode) {
                ThemeMode.FollowSystem -> SettingValue.System
                ThemeMode.Light -> SettingValue.Light
                ThemeMode.Dark -> SettingValue.Dark
            },
        Setting.DynamicColor to onOff(useDynamicColor),
        Setting.SeedColor to defaultOrCustom(seedColor == defaults.seedColor),
        Setting.PaletteStyle to
            when (paletteStyle) {
                PaletteStyle.TonalSpot -> SettingValue.TonalSpot
                PaletteStyle.Neutral -> SettingValue.Neutral
                PaletteStyle.Vibrant -> SettingValue.Vibrant
                PaletteStyle.Expressive -> SettingValue.Expressive
                PaletteStyle.Rainbow -> SettingValue.Rainbow
                PaletteStyle.FruitSalad -> SettingValue.FruitSalad
                PaletteStyle.Monochrome -> SettingValue.Monochrome
                PaletteStyle.Fidelity -> SettingValue.Fidelity
                PaletteStyle.Content -> SettingValue.Content
            },
        Setting.PureBlack to onOff(pureBlack),
        Setting.Blur to
            when (blur) {
                BlurPreference.Automatic -> SettingValue.Automatic
                BlurPreference.Light -> SettingValue.Light
                BlurPreference.Off -> SettingValue.Off
            },
        Setting.ColorFromCover to onOff(colorEditorFromArtwork),
        Setting.MultiValues to
            when (multiValueMode) {
                MultiValueMode.Separate -> SettingValue.Separate
                MultiValueMode.Joined -> SettingValue.Joined
            },
        Setting.Separator to defaultOrCustom(multiValueSeparator == defaults.multiValueSeparator),
        Setting.WarnSmallCover to onOff(warnSmallArtwork),
        Setting.MusicBrainz to onOff(UserSettings.PROVIDER_MUSICBRAINZ in enabledProviders),
        Setting.Deezer to onOff(UserSettings.PROVIDER_DEEZER in enabledProviders),
        Setting.NonMusic to onOff(includeNonMusic),
        Setting.SystemSounds to onOff(includeSystemSounds),
        Setting.ExcludedFolders to onOff(excludedFolders.isNotEmpty()),
        Setting.UnsupportedFormats to onOff(showUnsupportedFormats),
        Setting.FileNames to onOff(showFileNames),
        Setting.ImmersiveLyrics to
            when (immersiveLyricsInfo) {
                ImmersiveLyricsInfo.Side -> SettingValue.Side
                ImmersiveLyricsInfo.Top -> SettingValue.Top
                ImmersiveLyricsInfo.Hidden -> SettingValue.Hidden
            },
        Setting.PreferredLyricsFormat to
            when (preferredLyricsFormat) {
                PreferredLyricsFormat.EnhancedLrc -> SettingValue.EnhancedLrc
                PreferredLyricsFormat.StandardLrc -> SettingValue.StandardLrc
                PreferredLyricsFormat.Ttml -> SettingValue.Ttml
                PreferredLyricsFormat.Lyricsfile -> SettingValue.Lyricsfile
            },
    )
}

private fun onOff(value: Boolean) = if (value) SettingValue.On else SettingValue.Off

private fun defaultOrCustom(isDefault: Boolean) =
    if (isDefault) SettingValue.Default else SettingValue.Custom

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.model

/** Every user preference, read as one value so a screen never sees half an update. */
data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.FollowSystem,
    val useDynamicColor: Boolean = true,
    val seedColor: Int = DEFAULT_SEED_COLOR,
    val paletteStyle: PaletteStyle = PaletteStyle.TonalSpot,
    val pureBlack: Boolean = false,
    val blur: BlurPreference = BlurPreference.Automatic,
    val colorEditorFromArtwork: Boolean = true,
    val multiValueMode: MultiValueMode = MultiValueMode.Separate,
    val multiValueSeparator: String = "; ",
    val warnSmallArtwork: Boolean = true,
    val enabledProviders: Set<String> = setOf(PROVIDER_MUSICBRAINZ, PROVIDER_DEEZER),
    val successfulSaves: Int = 0,
    /** Recordings, podcasts and other audio that is not music. */
    val includeNonMusic: Boolean = false,
    /** Ringtones, alarms and notification sounds, which are never listed unless asked for. */
    val includeSystemSounds: Boolean = false,
    /**
     * Folders left out of the library, each with its subfolders, as MediaStore spells them relative
     * to the storage volume with no slash at either end (`Music/Podcasts`). Paths are only a way to
     * tell folders apart: files are still opened by their `content://` URI.
     */
    val excludedFolders: Set<String> = emptySet(),
    /**
     * Files in a format the app cannot read tags from (MIDI, AMR…), which are left out by default.
     */
    val showUnsupportedFormats: Boolean = false,
    /** The file name, extension included, under each song, to tell apart songs with no tags. */
    val showFileNames: Boolean = false,
    /** Whether and where the song's cover, title and artist stay visible in fullscreen lyrics. */
    val immersiveLyricsInfo: ImmersiveLyricsInfo = ImmersiveLyricsInfo.Side,
    /** Whether how the app is used is reported, in the builds that can. */
    val shareUsageData: Boolean = true,
) {
    companion object {
        /** The brand's violet (`BrandColors.Violet`). */
        const val DEFAULT_SEED_COLOR: Int = 0xFF381080.toInt()

        /** The seed until 2.x, still offered for whoever prefers the old colors. */
        const val LEGACY_SEED_COLOR: Int = 0xFF415F76.toInt()

        const val PROVIDER_MUSICBRAINZ = "musicbrainz"
        const val PROVIDER_DEEZER = "deezer"
    }
}

enum class ThemeMode {
    FollowSystem,
    Light,
    Dark,
}

enum class PaletteStyle {
    TonalSpot,
    Neutral,
    Vibrant,
    Expressive,
    Rainbow,
    FruitSalad,
    Monochrome,
    Fidelity,
    Content,
}

/**
 * How fields that hold several values (artists, genres…) are written.
 *
 * Players disagree: most read every value, some only the first. [Separate] keeps the values apart,
 * as the formats intend; [Joined] writes one value with a separator, for players that would
 * otherwise show only the first artist.
 */
enum class MultiValueMode {
    Separate,
    Joined,
}

/**
 * How much of the app may blur: a choice of less than the device allows, never more. A phone in
 * battery saver or too hot stops blurring whatever is chosen.
 */
enum class BlurPreference {
    /** As much as the device can afford. */
    Automatic,

    /** Frosted surfaces only: no halos, and nothing goes out of focus. */
    Light,

    /** Nothing blurs; surfaces are solid. */
    Off,
}

/** Whether and where song info (artwork, title, artist) stays visible in fullscreen lyrics mode. */
enum class ImmersiveLyricsInfo {
    /** Artwork, title and artist stacked on the left beside the lyrics. */
    Side,

    /** Compact artwork, title and artist header above the lyrics. */
    Top,

    /** Lyrics only, with no song info shown. */
    Hidden,
}

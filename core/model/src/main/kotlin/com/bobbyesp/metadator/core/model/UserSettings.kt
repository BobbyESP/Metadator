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
     * Folders excluded from the library (including their subfolders), using MediaStore relative
     * paths without leading or trailing slashes (`Music/Podcasts`). Paths are only used to identify
     * folders because files are still opened by their `content://` URI.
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
    /** Whether tag writes make a temporary audio copy and verify the file afterward. */
    val writeMode: WriteMode = WriteMode.Safe,
    /** Maximum size in megabytes for the temporary safety cache used in [WriteMode.Safe]. */
    val writeCacheLimitMb: Int = DEFAULT_WRITE_CACHE_MB,
    /** Whether the user has seen the write-mode guide before their first batch edit. */
    val hasSeenBatchWriteModeGuide: Boolean = false,
    /** Preferred format when embedding fetched or edited lyrics into audio tags. */
    val preferredLyricsFormat: PreferredLyricsFormat = PreferredLyricsFormat.EnhancedLrc,
    /** Reaction-time compensation in milliseconds subtracted when tapping in the lyrics syncer. */
    val lyricsTapOffsetMs: Int = 0,
    /** Whether exported or embedded LRC files include `[ti:]`/`[ar:]` metadata header tags. */
    val lrcIncludeHeaders: Boolean = false,
    /** Whether LRC timestamps use milliseconds (`.xxx`) instead of centiseconds (`.xx`). */
    val lrcMillisecondPrecision: Boolean = false,
    /** Whether enhanced LRC emits explicit word end timestamps when available. */
    val lrcIncludeWordEndTimes: Boolean = true,
    /** Whether LRC emits empty `[end_ms]` lines to close lines before instrumental gaps. */
    val lrcIncludeGapMarkers: Boolean = true,
) {
    companion object {
        /** The brand's violet (`BrandColors.Violet`). */
        const val DEFAULT_SEED_COLOR: Int = 0xFF381080.toInt()

        /** The seed until 2.x, still offered for whoever prefers the old colors. */
        const val LEGACY_SEED_COLOR: Int = 0xFF415F76.toInt()

        const val DEFAULT_WRITE_CACHE_MB: Int = 256

        const val PROVIDER_MUSICBRAINZ = "musicbrainz"
        const val PROVIDER_DEEZER = "deezer"
    }
}

/**
 * How Metadator writes tag changes to audio files.
 *
 * [Safe] copies the audio file to temporary storage before modifying it, verifies the file's audio
 * properties afterward, and restores the original file if anything went wrong. [Fast] writes
 * directly in place with no temporary copy.
 */
enum class WriteMode {
    Safe,
    Fast,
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
 * How multi-value fields (artists, genres, etc.) are written.
 *
 * Some players read every value while others read only the first. [Separate] stores distinct values
 * as tag formats intend, whereas [Joined] writes a single separated string for players that
 * otherwise show only the first artist.
 */
enum class MultiValueMode {
    Separate,
    Joined,
}

/**
 * Maximum blur level the app may use, capping (never exceeding) what the device allows. Blur is
 * disabled regardless of this setting while battery saver is active or the device is overheating.
 */
enum class BlurPreference {
    /** As much as the device can afford. */
    Automatic,

    /** Frosted surfaces only, without halos or out-of-focus background dimming. */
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

/** Format used when saving or fetching lyrics into a track's tag. */
enum class PreferredLyricsFormat {
    /** Enhanced LRC (`[mm:ss.xx]<mm:ss.xx>word`), falling back to line-synced LRC. */
    EnhancedLrc,

    /** Line-synced LRC (`[mm:ss.xx] line`), stripping word-level timestamps. */
    StandardLrc,

    /** Apple Music / W3C TTML (`<p>` and `<span>` timings). */
    Ttml,

    /** Raw Lyricsfile 1.0 YAML document. */
    Lyricsfile,
}

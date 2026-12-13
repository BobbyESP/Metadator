/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.analytics.api

/**
 * A value as it is reported. [wire] is written out, not taken from the enum's name, so renaming an
 * entry does not split its history in two.
 */
sealed interface WireValue {
    val wire: String
}

enum class Screen(override val wire: String) : WireValue {
    Library("library"),
    Album("album"),
    Artist("artist"),
    Folder("folder"),
    Editor("editor"),
    ExternalEditor("external_editor"),
    LyricsEditor("lyrics_editor"),
    BatchEditor("batch_editor"),
    BatchLyrics("batch_lyrics"),
    Player("player"),
    Settings("settings"),
    AppearanceSettings("settings_appearance"),
    LibrarySettings("settings_library"),
    EditorSettings("settings_editor"),
    LookupSettings("settings_lookup"),
    About("about"),
}

/** Where the user was when they started something. */
enum class Source(override val wire: String) : WireValue {
    Library("library"),
    Selection("selection"),
    Album("album"),
    Artist("artist"),
    Folder("folder"),
    Player("player"),
    Editor("editor"),
    FilePicker("file_picker"),
    ExternalApp("external_app"),
    Other("other"),
}

enum class Feature(override val wire: String) : WireValue {
    Batch("used_batch"),
    Lookup("used_lookup"),
    Lyrics("used_lyrics"),
    Player("used_player"),
}

enum class SaveKind(override val wire: String) : WireValue {
    Editor("editor"),
    LyricsEditor("lyrics_editor"),
    BatchTags("batch_tags"),
    BatchLyrics("batch_lyrics"),
}

/** How a value that was saved got there. */
enum class ValueOrigin(override val wire: String) : WireValue {
    Manual("manual"),
    Lookup("lookup"),
    LyricsSearch("lyrics_search"),
    LyricsEditor("lyrics_editor"),
    Numbering("numbering"),
    FileName("file_name"),
    /** Computed from the song's own values by a batch tool (find and replace, case, copy). */
    Transform("transform"),
}

enum class BatchOperation(override val wire: String) : WireValue {
    Fields("fields"),
    Cover("cover"),
    Numbering("numbering"),
    FileNames("file_names"),
    Lyrics("lyrics"),
    FindReplace("find_replace"),
    ChangeCase("change_case"),
    CopyField("copy_field"),
    CleanUp("clean_up"),
    Disc("disc"),
}

enum class Provider(override val wire: String) : WireValue {
    MusicBrainz("musicbrainz"),
    Deezer("deezer"),
    Other("other"),
}

enum class SearchKind(override val wire: String) : WireValue {
    /** Made on opening the search, from the song's tags. */
    Automatic("automatic"),
    Manual("manual"),
}

enum class RestoreKind(override val wire: String) : WireValue {
    Undo("undo"),
    History("history"),
}

enum class LyricsKind(override val wire: String) : WireValue {
    WordSynced("word_synced"),
    LineSynced("line_synced"),
    Plain("plain"),
    None("none"),
    Unreadable("unreadable"),
}

enum class LyricsLayout(override val wire: String) : WireValue {
    /** The user asked for them, in place of the cover. */
    Stacked("stacked"),

    /** A wide window, where they are always beside the cover. */
    SideBySide("side_by_side"),
}

enum class LibraryFilterKind(override val wire: String) : WireValue {
    NeedsAttention("needs_attention"),
    Format("format"),
}

enum class LibrarySortKind(override val wire: String) : WireValue {
    Title("title"),
    Artist("artist"),
    Album("album"),
    FileName("file_name"),
    DateAdded("date_added"),
    DateModified("date_modified"),
    Duration("duration"),
}

enum class Setting(override val wire: String) : WireValue {
    Theme("theme"),
    DynamicColor("dynamic_color"),
    SeedColor("seed_color"),
    PaletteStyle("palette_style"),
    PureBlack("pure_black"),
    Blur("blur"),
    ColorFromCover("color_from_cover"),
    MultiValues("multi_values"),
    Separator("separator"),
    WarnSmallCover("warn_small_cover"),
    MusicBrainz("musicbrainz"),
    Deezer("deezer"),
    NonMusic("non_music"),
    SystemSounds("system_sounds"),
    ExcludedFolders("excluded_folders"),
    UnsupportedFormats("unsupported_formats"),
    FileNames("file_names"),
    ImmersiveLyrics("immersive_lyrics"),
    PreferredLyricsFormat("preferred_lyrics_format"),
}

enum class LyricsFormatWire(override val wire: String) : WireValue {
    Plain("plain"),
    StandardLrc("standard_lrc"),
    EnhancedLrc("enhanced_lrc"),
    Ttml("ttml"),
    Lyricsfile("lyricsfile"),
}

enum class SettingValue(override val wire: String) : WireValue {
    On("on"),
    Off("off"),
    Default("default"),
    Custom("custom"),
    System("system"),
    Light("light"),
    Dark("dark"),
    Automatic("automatic"),
    Separate("separate"),
    Joined("joined"),
    Side("side"),
    Top("top"),
    Hidden("hidden"),
    TonalSpot("tonal_spot"),
    Neutral("neutral"),
    Vibrant("vibrant"),
    Expressive("expressive"),
    Rainbow("rainbow"),
    FruitSalad("fruit_salad"),
    Monochrome("monochrome"),
    Fidelity("fidelity"),
    Content("content"),
    EnhancedLrc("enhanced_lrc"),
    StandardLrc("standard_lrc"),
    Ttml("ttml"),
    Lyricsfile("lyricsfile"),
}

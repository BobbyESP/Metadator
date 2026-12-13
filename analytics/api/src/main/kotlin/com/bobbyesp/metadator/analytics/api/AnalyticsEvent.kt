/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.analytics.api

import kotlin.time.Duration

/** A parameter of an event. Only this module can make one, from a [WireValue] or a number. */
sealed interface Param {
    val key: String

    @ConsistentCopyVisibility
    data class Text internal constructor(override val key: String, val value: String) : Param

    @ConsistentCopyVisibility
    data class Number internal constructor(override val key: String, val value: Long) : Param
}

/**
 * Everything the app reports. Each event carries its own context (source, outcome, ranges), since
 * reports are aggregated and events cannot be joined afterwards. A number that is also wanted as a
 * distribution is sent twice, exact and as a range.
 *
 * Names and values are historical; see `docs/analytics.md` before changing one.
 */
sealed class AnalyticsEvent(val name: String, val params: List<Param>) {

    /** The feature that reporting this event proves the user has used. */
    open val feature: Feature?
        get() = null

    data class ScreenView(val screen: Screen) :
        AnalyticsEvent("screen_view", listOf(text("screen_name", screen)))

    data class PermissionAnswered(val result: PermissionResult) :
        AnalyticsEvent("permission_result", listOf(text(OUTCOME, result)))

    /** The first time the user saved anything, in the editor or in a batch. */
    data class FirstSave(val kind: SaveKind) :
        AnalyticsEvent("first_save", listOf(text(KIND, kind)))

    /** Fired when tags are written for a song in the editor or all saved songs in a batch. */
    data class SaveComplete(val kind: SaveKind, val songs: Int) :
        AnalyticsEvent("save_complete", listOf(text(KIND, kind)) + songCount(songs))

    /** One per field written by a save; a batch reports each field once, not once per song. */
    data class FieldSave(val field: Field, val origin: ValueOrigin, val kind: SaveKind) :
        AnalyticsEvent(
            "field_save",
            listOf(text("field", field), text("origin", origin), text(KIND, kind)),
        )

    data class EditorOpen(
        val source: Source,
        val format: AudioFormat,
        val hasCover: Boolean,
        val hasLyrics: Boolean,
    ) :
        AnalyticsEvent(
            "editor_open",
            listOf(
                text(SOURCE, source),
                text(FORMAT, format),
                flag("has_cover", hasCover),
                flag("has_lyrics", hasLyrics),
            ),
        )

    data class EditorLoadFailed(
        val failure: LoadFailure,
        val source: Source,
        val format: AudioFormat,
    ) :
        AnalyticsEvent(
            "editor_load_failed",
            listOf(text(OUTCOME, failure), text(SOURCE, source), text(FORMAT, format)),
        )

    /**
     * @param sameAlbum whether the last song saved is in the same album
     * @param duration since the song was opened, or last saved
     */
    data class TagSave(
        val result: SaveResult,
        val source: Source,
        val format: AudioFormat,
        val fields: Int,
        val sameAlbum: Boolean,
        val duration: Duration,
    ) :
        AnalyticsEvent(
            "tag_save",
            listOf(
                text(OUTCOME, result),
                text(SOURCE, source),
                text(FORMAT, format),
                number(FIELD_COUNT, fields),
                flag("same_album", sameAlbum),
            ) + time(duration),
        )

    data class EditDiscard(
        val source: Source,
        val format: AudioFormat,
        val fields: Int,
        val duration: Duration,
    ) :
        AnalyticsEvent(
            "edit_discard",
            listOf(text(SOURCE, source), text(FORMAT, format), number(FIELD_COUNT, fields)) +
                time(duration),
        )

    data class TagRestore(val kind: RestoreKind, val result: RestoreResult) :
        AnalyticsEvent("tag_restore", listOf(text(KIND, kind), text(OUTCOME, result)))

    data class LookupSearch(
        val kind: SearchKind,
        val result: LookupSearchResult,
        val results: Int,
        val failedProviders: Int,
        val duration: Duration,
    ) :
        AnalyticsEvent(
            "lookup_search",
            listOf(
                text(KIND, kind),
                text(OUTCOME, result),
                number("result_count", results),
                number(FAILED_COUNT, failedProviders),
            ) + time(duration),
        )

    /**
     * @param position where the applied result was in the list, from 1
     * @param proposed how many of its fields differed from the song's
     */
    data class LookupApply(
        val provider: Provider,
        val position: Int,
        val fields: Int,
        val proposed: Int,
        val withCover: Boolean,
    ) :
        AnalyticsEvent(
            "lookup_apply",
            listOf(
                text("provider", provider),
                text("result_rank", ResultRank.of(position)),
                number(FIELD_COUNT, fields),
                number("proposed_count", proposed),
                flag("with_cover", withCover),
            ),
        ) {
        override val feature
            get() = Feature.Lookup
    }

    data class LyricsSearch(val result: LyricsSearchResult, val duration: Duration) :
        AnalyticsEvent("lyrics_search", listOf(text(OUTCOME, result)) + time(duration)) {
        override val feature
            get() = Feature.Lyrics
    }

    /** @param synced how many of the [found] lyrics are synced */
    data class LyricsBatchSearch(
        val result: BatchSearchResult,
        val source: Source,
        val songs: Int,
        val found: Int,
        val synced: Int,
        val failed: Int,
        val duration: Duration,
    ) :
        AnalyticsEvent(
            "lyrics_batch_search",
            listOf(
                text(OUTCOME, result),
                text(SOURCE, source),
                number(SUCCESS_COUNT, found),
                number("synced_count", synced),
                number(FAILED_COUNT, failed),
            ) + songCount(songs) + time(duration),
        ) {
        override val feature
            get() = Feature.Lyrics
    }

    /** The lyrics were shown in the player. Reported once each time they are opened. */
    data class LyricsView(val kind: LyricsKind, val layout: LyricsLayout) :
        AnalyticsEvent("lyrics_view", listOf(text(KIND, kind), text("layout", layout)))

    data class LyricsEditorSave(
        val result: SaveResult,
        val source: Source,
        val kind: LyricsKind,
        val lyricsFormat: LyricsFormatWire,
        val duration: Duration,
    ) :
        AnalyticsEvent(
            "lyrics_editor_save",
            listOf(
                text(OUTCOME, result),
                text(SOURCE, source),
                text(KIND, kind),
                text("lyrics_format", lyricsFormat),
            ) + time(duration),
        ) {
        override val feature
            get() = Feature.Lyrics
    }

    data class LyricsPublish(
        val result: LyricsPublishResult,
        val kind: LyricsKind,
        val duration: Duration,
    ) :
        AnalyticsEvent(
            "lyrics_publish",
            listOf(text(OUTCOME, result), text(KIND, kind)) + time(duration),
        ) {
        override val feature
            get() = Feature.Lyrics
    }

    data class BatchStart(
        val kind: SaveKind,
        val source: Source,
        val operations: Set<BatchOperation>,
        val songs: Int,
    ) :
        AnalyticsEvent(
            "batch_start",
            listOf(text(KIND, kind), text(SOURCE, source), operationList(operations)) +
                songCount(songs),
        ) {
        override val feature
            get() = Feature.Batch
    }

    data class BatchFinish(
        val result: BatchResult,
        val kind: SaveKind,
        val source: Source,
        val operations: Set<BatchOperation>,
        val songs: Int,
        val saved: Int,
        val failed: Int,
        val duration: Duration,
    ) :
        AnalyticsEvent(
            "batch_finish",
            listOf(
                text(OUTCOME, result),
                text(KIND, kind),
                text(SOURCE, source),
                operationList(operations),
                number(SUCCESS_COUNT, saved),
                number(FAILED_COUNT, failed),
            ) + songCount(songs) + time(duration),
        )

    data class BatchUndo(val kind: SaveKind, val songs: Int, val restored: Int) :
        AnalyticsEvent(
            "batch_undo",
            listOf(text(KIND, kind), number(SUCCESS_COUNT, restored)) + songCount(songs),
        )

    /** What the library looks like, in ranges only. At most once a week. */
    data class LibraryProfile(
        val size: LibrarySize,
        val incomplete: ShareRange,
        val lossless: ShareRange,
        val mainFormat: AudioFormat,
        val topMissingField: Field,
    ) :
        AnalyticsEvent(
            "library_profile",
            listOf(
                text("library_size", size),
                text("attention_share", incomplete),
                text("lossless_share", lossless),
                text("main_format", mainFormat),
                text("top_missing_field", topMissingField),
            ),
        )

    data class LibrarySearch(val result: LibrarySearchResult) :
        AnalyticsEvent("library_search", listOf(text(OUTCOME, result)))

    /** A filter was turned on. [format] is the one filtered by, when it is by format. */
    data class LibraryFilter(val kind: LibraryFilterKind, val format: AudioFormat? = null) :
        AnalyticsEvent(
            "library_filter",
            listOfNotNull(text(KIND, kind), format?.let { text(FORMAT, it) }),
        )

    data class LibrarySort(val kind: LibrarySortKind) :
        AnalyticsEvent("library_sort", listOf(text(KIND, kind)))

    data class PlaybackStart(val source: Source, val songs: Int, val shuffle: Boolean) :
        AnalyticsEvent(
            "playback_start",
            listOf(text(SOURCE, source), flag("shuffle", shuffle)) + songCount(songs),
        ) {
        override val feature
            get() = Feature.Player
    }

    /** A listening session recording actual playback duration and how many songs played. */
    data class PlaybackSummary(val songs: Int, val duration: Duration) :
        AnalyticsEvent("playback_summary", songCount(songs) + time(duration))

    data class SettingChange(val setting: Setting, val value: SettingValue) :
        AnalyticsEvent(
            "setting_change",
            listOf(text("setting", setting), text("setting_value", value)),
        )
}

/** What tells users apart in reports. Each is one of a short, closed list of values. */
sealed class UserProperty(val name: String, val value: String) {
    data class Size(val range: LibrarySize) : UserProperty("library_size", range.wire)

    data class Incomplete(val range: ShareRange) : UserProperty("attention_share", range.wire)

    data class MainFormat(val format: AudioFormat) : UserProperty("main_format", format.wire)

    data class Saves(val level: SaveLevel) : UserProperty("save_level", level.wire)

    data class Used(val feature: Feature) : UserProperty(feature.wire, YES)
}

private const val OUTCOME = "outcome"
// Avoid "source" because Google Analytics reserves it for traffic attribution.
private const val SOURCE = "entry_point"
private const val KIND = "kind"
private const val FORMAT = "format"
private const val FIELD_COUNT = "field_count"
private const val SUCCESS_COUNT = "success_count"
private const val FAILED_COUNT = "failed_count"
private const val YES = "yes"
private const val NO = "no"

private fun text(key: String, value: WireValue): Param = Param.Text(key, value.wire)

private fun flag(key: String, value: Boolean): Param = Param.Text(key, if (value) YES else NO)

private fun number(key: String, value: Int): Param = Param.Number(key, value.toLong())

private fun operationList(operations: Set<BatchOperation>): Param =
    Param.Text("operations", operations.sorted().joinToString("+") { it.wire })

private fun songCount(songs: Int): List<Param> =
    listOf(number("item_count", songs), text("size_range", SizeRange.of(songs)))

private fun time(duration: Duration): List<Param> =
    listOf(
        Param.Number("duration_ms", duration.inWholeMilliseconds),
        text("duration_range", DurationRange.of(duration)),
    )

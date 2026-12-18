/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.analytics

import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.AudioFormat
import com.bobbyesp.metadator.analytics.api.Field
import com.bobbyesp.metadator.analytics.api.LoadFailure
import com.bobbyesp.metadator.analytics.api.RestoreKind
import com.bobbyesp.metadator.analytics.api.RestoreResult
import com.bobbyesp.metadator.analytics.api.SaveKind
import com.bobbyesp.metadator.analytics.api.SaveResult
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.analytics.api.ValueOrigin
import com.bobbyesp.metadator.core.common.groupingKey
import com.bobbyesp.metadator.core.domain.editor.LoadedTrack
import com.bobbyesp.metadator.core.domain.editor.TagDraft
import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.tags.api.model.TagField
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Reports editor activity across the app. Keeps the last saved song's album in memory to detect
 * when songs from the same album are edited one by one instead of in a batch; only the boolean
 * match is ever reported.
 */
class EditReporter(
    private val analytics: Analytics,
    private val saves: SaveRecorder,
    private val time: TimeSource = TimeSource.Monotonic,
) {
    private data class SavedSong(val ref: ContentRef, val album: List<String>?)

    private var lastSaved: SavedSong? = null

    fun visit(ref: ContentRef, source: Source): Visit = Visit(ref, source)

    /** Tracks a single song from when it opens in the editor until it closes. */
    inner class Visit
    internal constructor(private val ref: ContentRef, private val source: Source) {
        private var format = AudioFormat.Unknown
        private var startedAt: TimeMark? = null
        private val suggestions = mutableMapOf<String, Pair<List<String>, ValueOrigin>>()
        private var coverOrigin = ValueOrigin.Manual

        private val duration: Duration
            get() = startedAt?.elapsedNow() ?: Duration.ZERO

        /** Reports the song the first time it loads; a reload is the same visit. */
        fun opened(track: LoadedTrack) {
            if (startedAt != null) return
            startedAt = time.markNow()
            format = AudioFormat.of(track.fileExtension)
            analytics.log(
                AnalyticsEvent.EditorOpen(
                    source = source,
                    format = format,
                    hasCover = track.snapshot.frontCover != null,
                    hasLyrics = track.snapshot.hasLyrics,
                )
            )
        }

        fun failedToLoad(failure: LoadFailure, displayName: String?) {
            val extension = displayName?.substringAfterLast('.', missingDelimiterValue = "")
            analytics.log(
                AnalyticsEvent.EditorLoadFailed(failure, source, AudioFormat.of(extension))
            )
        }

        /**
         * Records that [fields] were populated from [origin]; subsequent user edits override the
         * origin.
         */
        fun suggested(fields: Map<String, List<String>>, origin: ValueOrigin) {
            fields.forEach { (key, values) ->
                suggestions[TagMap.normalizeKey(key)] = values to origin
            }
        }

        fun coverChosen(origin: ValueOrigin) {
            coverOrigin = origin
        }

        fun saved(draft: TagDraft, outcome: SaveOutcome, previousSaves: Int) {
            val result = outcome.toResult() ?: return
            val song = SavedSong(ref, draft.tags.album())
            val previous = lastSaved
            reportSave(
                draft,
                result,
                sameAlbum =
                    previous != null &&
                        previous.ref != ref &&
                        previous.album != null &&
                        previous.album == song.album,
            )
            if (outcome !is SaveOutcome.Saved) return

            saves.record(SaveKind.Editor, songs = 1, previousSaves = previousSaves)
            val stored = draft.origins(except = outcome.notStored)
            stored.forEach { (field, origin) ->
                analytics.log(AnalyticsEvent.FieldSave(field, origin, SaveKind.Editor))
            }
            lastSaved = song
            suggestions.clear()
            coverOrigin = ValueOrigin.Manual
            startedAt = time.markNow()
        }

        fun notAllowed(draft: TagDraft, access: AccessResult) {
            val result =
                when (access) {
                    AccessResult.Granted -> return
                    AccessResult.Denied -> SaveResult.AccessDenied
                    AccessResult.ReadOnly -> SaveResult.ReadOnly
                    AccessResult.Unavailable -> SaveResult.AccessUnavailable
                }
            reportSave(draft, result, sameAlbum = false)
        }

        fun discarded(draft: TagDraft) =
            analytics.log(
                AnalyticsEvent.EditDiscard(source, format, draft.origins().size, duration)
            )

        fun restored(kind: RestoreKind, outcome: RestoreOutcome) =
            analytics.log(AnalyticsEvent.TagRestore(kind, outcome.toResult()))

        private fun reportSave(draft: TagDraft, result: SaveResult, sameAlbum: Boolean) =
            analytics.log(
                AnalyticsEvent.TagSave(
                    result = result,
                    source = source,
                    format = format,
                    fields = draft.origins().size,
                    sameAlbum = sameAlbum,
                    duration = duration,
                )
            )

        /** A field can be several keys, such as a track's number and total. */
        private fun TagDraft.origins(except: Set<String> = emptySet()): Map<Field, ValueOrigin> {
            val fields =
                (changedKeys - except.mapTo(mutableSetOf(), TagMap::normalizeKey))
                    .groupBy({ Field.ofKey(it) }) { key ->
                        suggestions[key]?.takeIf { (values) -> tags[key] == values }?.second
                            ?: ValueOrigin.Manual
                    }
                    .mapValues { (_, origins) ->
                        origins.distinct().singleOrNull() ?: ValueOrigin.Manual
                    }
            return if (isCoverChanged) fields + (Field.Cover to coverOrigin) else fields
        }
    }
}

private val TagSnapshot.hasLyrics: Boolean
    get() = !tags.first(TagField.Lyrics.key).isNullOrBlank()

private fun TagMap.album(): List<String>? {
    val title = first(TagField.Album.key)?.groupingKey()
    if (title.isNullOrEmpty()) return null
    val artist = first(TagField.AlbumArtist.key) ?: first(TagField.Artist.key)
    return listOf(title, artist.orEmpty().groupingKey())
}

/** Null when there was nothing to save, which is not an attempt. */
internal fun SaveOutcome.toResult(): SaveResult? =
    when (this) {
        is SaveOutcome.Saved ->
            if (notStored.isEmpty()) SaveResult.Saved else SaveResult.PartlyStored

        SaveOutcome.NothingToSave -> null
        SaveOutcome.NeedsAccess -> SaveResult.AccessDenied
        SaveOutcome.Refused -> SaveResult.Refused
        SaveOutcome.FileGone -> SaveResult.FileGone
        SaveOutcome.Unsupported -> SaveResult.Unsupported
        is SaveOutcome.Failed -> if (restored) SaveResult.FailedRestored else SaveResult.Failed
    }

internal fun RestoreOutcome.toResult(): RestoreResult =
    when (this) {
        is RestoreOutcome.Restored -> RestoreResult.Restored
        RestoreOutcome.BackupGone -> RestoreResult.BackupGone
        RestoreOutcome.NeedsAccess -> RestoreResult.AccessDenied
        RestoreOutcome.Refused -> RestoreResult.Refused
        RestoreOutcome.FileGone -> RestoreResult.FileGone
        is RestoreOutcome.Failed -> RestoreResult.Failed
    }

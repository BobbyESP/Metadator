/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.analytics

import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.Field
import com.bobbyesp.metadator.analytics.api.LyricsFormatWire
import com.bobbyesp.metadator.analytics.api.LyricsKind
import com.bobbyesp.metadator.analytics.api.LyricsPublishResult
import com.bobbyesp.metadator.analytics.api.SaveKind
import com.bobbyesp.metadator.analytics.api.SaveResult
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.analytics.api.ValueOrigin
import com.bobbyesp.metadator.core.domain.lyrics.editor.LyricsSaveResult
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.LyricsType
import com.bobbyesp.metadator.lyrics.api.PublishLyricsResult
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Reports what the lyrics editor saves and publishes. */
class LyricsEditorReporter(
    private val analytics: Analytics,
    private val saves: SaveRecorder,
    private val time: TimeSource = TimeSource.Monotonic,
) {
    fun session(source: Source): Session = Session(source)

    /** One lyrics editor, from when it opens until it closes. */
    inner class Session internal constructor(private val source: Source) {
        private val openedAt = time.markNow()

        /**
         * A save that had nothing to write still counts as saved, and one that was never allowed to
         * write is not reported.
         */
        fun saved(result: LyricsSaveResult, document: LyricsDocument, format: LyricsFormat) {
            if (result !is LyricsSaveResult.Done) return
            val outcome = result.outcome
            analytics.log(
                AnalyticsEvent.LyricsEditorSave(
                    result = outcome.toLyricsSaveResult(),
                    source = source,
                    kind = document.toAnalyticsKind(),
                    lyricsFormat = format.toWire(),
                    duration = openedAt.elapsedNow(),
                )
            )
            if (outcome !is SaveOutcome.Saved) return
            saves.record(SaveKind.LyricsEditor, songs = 1, previousSaves = result.previousSaves)
            analytics.log(
                AnalyticsEvent.FieldSave(
                    Field.Lyrics,
                    ValueOrigin.LyricsEditor,
                    SaveKind.LyricsEditor,
                )
            )
        }

        fun publishing(document: LyricsDocument): Publish =
            Publish(document.toAnalyticsKind(), time.markNow())
    }

    inner class Publish
    internal constructor(private val kind: LyricsKind, private val startedAt: TimeMark) {
        fun ended(result: PublishLyricsResult) =
            analytics.log(
                AnalyticsEvent.LyricsPublish(result.toWire(), kind, startedAt.elapsedNow())
            )
    }
}

private fun SaveOutcome.toLyricsSaveResult(): SaveResult =
    when (this) {
        is SaveOutcome.Saved ->
            if (notStored.isEmpty() && !coverNotStored) SaveResult.Saved
            else SaveResult.PartlyStored
        SaveOutcome.NothingToSave -> SaveResult.Saved
        SaveOutcome.NeedsAccess -> SaveResult.AccessDenied
        SaveOutcome.Refused -> SaveResult.Refused
        SaveOutcome.FileGone -> SaveResult.FileGone
        SaveOutcome.Unsupported -> SaveResult.Unsupported
        is SaveOutcome.Failed -> if (restored) SaveResult.FailedRestored else SaveResult.Failed
    }

private fun PublishLyricsResult.toWire(): LyricsPublishResult =
    when (this) {
        PublishLyricsResult.Published -> LyricsPublishResult.Published
        is PublishLyricsResult.ValidationError -> LyricsPublishResult.ValidationError
        is PublishLyricsResult.RateLimited -> LyricsPublishResult.RateLimited
        PublishLyricsResult.Offline -> LyricsPublishResult.Offline
        is PublishLyricsResult.Failed -> LyricsPublishResult.Failed
    }

private fun LyricsDocument.toAnalyticsKind(): LyricsKind =
    when {
        metadata.instrumental || !hasContent -> LyricsKind.None
        type == LyricsType.WordSynced -> LyricsKind.WordSynced
        type == LyricsType.LineSynced -> LyricsKind.LineSynced
        else -> LyricsKind.Plain
    }

private fun LyricsFormat.toWire(): LyricsFormatWire =
    when (this) {
        LyricsFormat.Plain -> LyricsFormatWire.Plain
        LyricsFormat.StandardLrc -> LyricsFormatWire.StandardLrc
        LyricsFormat.EnhancedLrc -> LyricsFormatWire.EnhancedLrc
        LyricsFormat.Ttml -> LyricsFormatWire.Ttml
        LyricsFormat.Lyricsfile -> LyricsFormatWire.Lyricsfile
    }

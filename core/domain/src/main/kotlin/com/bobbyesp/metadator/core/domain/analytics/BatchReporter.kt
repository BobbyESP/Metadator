/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.analytics

import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.BatchOperation
import com.bobbyesp.metadator.analytics.api.BatchResult
import com.bobbyesp.metadator.analytics.api.BatchSearchResult
import com.bobbyesp.metadator.analytics.api.CrashContext
import com.bobbyesp.metadator.analytics.api.CrashKey
import com.bobbyesp.metadator.analytics.api.Field
import com.bobbyesp.metadator.analytics.api.NoCrashContext
import com.bobbyesp.metadator.analytics.api.SaveKind
import com.bobbyesp.metadator.analytics.api.SizeRange
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.analytics.api.ValueOrigin
import com.bobbyesp.metadator.core.domain.batch.BatchEdit
import com.bobbyesp.metadator.core.domain.batch.BatchProgress
import com.bobbyesp.metadator.core.domain.batch.FieldTransform
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsOutcome
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsSearchProgress
import com.bobbyesp.metadator.tags.api.model.ArtworkChange
import kotlin.time.Duration
import kotlin.time.TimeSource

/** What a batch does, as it is reported. */
data class ReportedBatch(
    val kind: SaveKind,
    val source: Source,
    val songs: Int,
    /** What it writes, and where each value comes from. */
    val fields: Map<Field, ValueOrigin>,
    val operations: Set<BatchOperation>,
) {
    companion object {
        fun tags(edit: BatchEdit, source: Source, songs: Int): ReportedBatch {
            val transforms = edit.transforms.filter { it.isValid }
            // Follow the same application order as BatchEdit so later steps overwrite earlier
            // origins.
            val fields = buildMap {
                edit.fileNamePattern?.placeholders?.forEach {
                    put(Field.ofKey(it.key), ValueOrigin.FileName)
                }
                edit.fields.keys.forEach { put(Field.ofKey(it), ValueOrigin.Manual) }
                transforms.forEach { transform ->
                    transform.keys.forEach { put(Field.ofKey(it), ValueOrigin.Transform) }
                }
                if (edit.numbering != null) put(Field.Track, ValueOrigin.Numbering)
                if (edit.disc != null) put(Field.Disc, ValueOrigin.Manual)
                if (edit.artwork != ArtworkChange.Unchanged) put(Field.Cover, ValueOrigin.Manual)
            }
            val operations = buildSet {
                if (edit.fields.isNotEmpty()) add(BatchOperation.Fields)
                if (edit.artwork != ArtworkChange.Unchanged) add(BatchOperation.Cover)
                if (edit.numbering != null) add(BatchOperation.Numbering)
                if (edit.fileNamePattern != null) add(BatchOperation.FileNames)
                transforms.forEach {
                    add(
                        when (it) {
                            is FieldTransform.FindReplace -> BatchOperation.FindReplace
                            is FieldTransform.ChangeCase -> BatchOperation.ChangeCase
                            is FieldTransform.CopyField -> BatchOperation.CopyField
                            is FieldTransform.CleanUp -> BatchOperation.CleanUp
                        }
                    )
                }
                if (edit.disc != null) add(BatchOperation.Disc)
            }
            return ReportedBatch(SaveKind.BatchTags, source, songs, fields, operations)
        }

        fun lyrics(source: Source, songs: Int) =
            ReportedBatch(
                kind = SaveKind.BatchLyrics,
                source = source,
                songs = songs,
                fields = mapOf(Field.Lyrics to ValueOrigin.LyricsSearch),
                operations = setOf(BatchOperation.Lyrics),
            )
    }
}

class BatchReporter(
    private val analytics: Analytics,
    private val saves: SaveRecorder,
    private val crashContext: CrashContext = NoCrashContext,
    private val time: TimeSource = TimeSource.Monotonic,
) {
    /** Reports that [batch] starts. How it ends is reported on what this returns. */
    fun start(batch: ReportedBatch): Run {
        crashContext.set(CrashKey.Batch(SizeRange.of(batch.songs)))
        analytics.log(
            AnalyticsEvent.BatchStart(batch.kind, batch.source, batch.operations, batch.songs)
        )
        return Run(batch)
    }

    /** Tracks an in-progress batch independently of any screen lifecycle. */
    inner class Run internal constructor(private val batch: ReportedBatch) {
        fun notAllowed() =
            report(BatchResult.AccessDenied, saved = 0, failed = 0, duration = Duration.ZERO)

        /**
         * Starts timing when writes begin so waiting for user permission is excluded, and returns a
         * callback to report completion.
         */
        fun writing(): (BatchProgress) -> Unit {
            val startedAt = time.markNow()
            return { progress -> finished(progress, startedAt.elapsedNow()) }
        }

        private fun finished(progress: BatchProgress, duration: Duration) {
            val saved = progress.saved.size
            val failed = progress.failed.size
            report(
                result =
                    when {
                        progress.wasCancelled -> BatchResult.Cancelled
                        failed == 0 -> BatchResult.Completed
                        saved == 0 -> BatchResult.Failed
                        else -> BatchResult.Partial
                    },
                saved = saved,
                failed = failed,
                duration = duration,
            )
            if (saved == 0) return
            saves.record(batch.kind, songs = saved)
            batch.fields.forEach { (field, origin) ->
                analytics.log(AnalyticsEvent.FieldSave(field, origin, batch.kind))
            }
        }

        private fun report(result: BatchResult, saved: Int, failed: Int, duration: Duration) =
            analytics.log(
                AnalyticsEvent.BatchFinish(
                    result = result,
                    kind = batch.kind,
                    source = batch.source,
                    operations = batch.operations,
                    songs = batch.songs,
                    saved = saved,
                    failed = failed,
                    duration = duration,
                )
            )
    }

    fun undone(kind: SaveKind, songs: Int, restored: Int) =
        analytics.log(AnalyticsEvent.BatchUndo(kind, songs, restored))

    /** Reports the final state of [search] when it completes or is stopped early. */
    fun lyricsSearched(search: LyricsSearchProgress, source: Source, duration: Duration) {
        val outcomes = search.entries.mapNotNull { it.outcome }
        analytics.log(
            AnalyticsEvent.LyricsBatchSearch(
                result =
                    if (search.isComplete) BatchSearchResult.Completed
                    else BatchSearchResult.Stopped,
                source = source,
                songs = search.toSearch,
                found = search.foundCount,
                synced = outcomes.count { it is LyricsOutcome.FoundSynced },
                failed =
                    outcomes.count {
                        it == LyricsOutcome.Offline || it is LyricsOutcome.Failed
                    },
                duration = duration,
            )
        )
    }
}

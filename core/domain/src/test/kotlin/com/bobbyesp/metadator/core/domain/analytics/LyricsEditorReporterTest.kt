/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.analytics

import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.Field
import com.bobbyesp.metadator.analytics.api.LyricsFormatWire
import com.bobbyesp.metadator.analytics.api.LyricsKind
import com.bobbyesp.metadator.analytics.api.LyricsPublishResult
import com.bobbyesp.metadator.analytics.api.SaveKind
import com.bobbyesp.metadator.analytics.api.SaveResult
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.analytics.api.ValueOrigin
import com.bobbyesp.metadator.core.domain.FakeSettings
import com.bobbyesp.metadator.core.domain.lyrics.editor.LyricsSaveResult
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import com.bobbyesp.metadator.lyrics.api.PublishLyricsResult
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import com.bobbyesp.metadator.tags.api.backup.BackupId
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsEditorReporterTest {
    private val analytics = FakeAnalytics()
    private val time = TestTimeSource()
    private val wordSynced = SongLyrics.parseToDocument("[00:01.00]<00:01.00>Hi <00:01.50>there")

    private fun TestScope.session(source: Source = Source.Library) =
        LyricsEditorReporter(
                analytics,
                SaveRecorder(analytics, FakeUsageStore(saves = 9), FakeSettings(), this),
                time,
            )
            .session(source)

    @Test
    fun `a save reports the save, the saved field and the time since opening`() = runTest {
        val session = session(Source.Player)
        time += 7.seconds
        session.saved(
            LyricsSaveResult.Done(SaveOutcome.Saved(BackupId(1)), previousSaves = 9),
            wordSynced,
            LyricsFormat.EnhancedLrc,
        )
        runCurrent()

        assertEquals(
            listOf(
                AnalyticsEvent.LyricsEditorSave(
                    SaveResult.Saved,
                    Source.Player,
                    LyricsKind.WordSynced,
                    LyricsFormatWire.EnhancedLrc,
                    7.seconds,
                ),
                AnalyticsEvent.SaveComplete(SaveKind.LyricsEditor, 1),
                AnalyticsEvent.FieldSave(
                    Field.Lyrics,
                    ValueOrigin.LyricsEditor,
                    SaveKind.LyricsEditor,
                ),
            ),
            analytics.events,
        )
    }

    @Test
    fun `a save with nothing to write still counts as saved, but saves nothing`() = runTest {
        session()
            .saved(
                LyricsSaveResult.Done(SaveOutcome.NothingToSave),
                LyricsDocument(),
                LyricsFormat.Plain,
            )
        runCurrent()

        assertEquals(
            listOf(
                AnalyticsEvent.LyricsEditorSave(
                    SaveResult.Saved,
                    Source.Library,
                    LyricsKind.None,
                    LyricsFormatWire.Plain,
                    0.seconds,
                )
            ),
            analytics.events,
        )
    }

    @Test
    fun `a save without write access is not reported`() = runTest {
        session()
            .saved(
                LyricsSaveResult.NotAllowed(AccessResult.ReadOnly),
                wordSynced,
                LyricsFormat.Ttml,
            )
        runCurrent()

        assertTrue(analytics.events.isEmpty())
    }

    @Test
    fun `failed saves report how they failed`() = runTest {
        val session = session()
        listOf(
                SaveOutcome.Failed("disk", restored = true),
                SaveOutcome.Failed("disk", restored = false),
                SaveOutcome.NeedsAccess,
                SaveOutcome.Refused,
                SaveOutcome.FileGone,
                SaveOutcome.Unsupported,
                SaveOutcome.Saved(BackupId(1), notStored = setOf("LYRICS")),
            )
            .forEach {
                session.saved(LyricsSaveResult.Done(it), wordSynced, LyricsFormat.Lyricsfile)
            }
        runCurrent()

        assertEquals(
            listOf(
                SaveResult.FailedRestored,
                SaveResult.Failed,
                SaveResult.AccessDenied,
                SaveResult.Refused,
                SaveResult.FileGone,
                SaveResult.Unsupported,
                SaveResult.PartlyStored,
            ),
            analytics.all<AnalyticsEvent.LyricsEditorSave>().map { it.result },
        )
    }

    @Test
    fun `a publish reports its outcome, the lyrics kind and how long it took`() = runTest {
        val instrumental = LyricsDocument(metadata = LyricsMetadata(instrumental = true))
        val publish = session().publishing(instrumental)
        time += 3.seconds
        publish.ended(PublishLyricsResult.RateLimited(retryAfterSeconds = null))
        session().publishing(wordSynced).ended(PublishLyricsResult.Published)

        assertEquals(
            listOf(
                AnalyticsEvent.LyricsPublish(
                    LyricsPublishResult.RateLimited,
                    LyricsKind.None,
                    3.seconds,
                ),
                AnalyticsEvent.LyricsPublish(
                    LyricsPublishResult.Published,
                    LyricsKind.WordSynced,
                    0.seconds,
                ),
            ),
            analytics.events,
        )
    }
}

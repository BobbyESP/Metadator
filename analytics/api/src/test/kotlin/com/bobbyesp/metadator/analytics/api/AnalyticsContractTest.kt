/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.analytics.api

import com.bobbyesp.metadator.tags.api.model.EditableFormats
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.lang.reflect.WildcardType
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Google Analytics accepts, and what must never be sent. */
class AnalyticsContractTest {
    private val events: List<AnalyticsEvent> =
        listOf(
            AnalyticsEvent.ScreenView(Screen.Library),
            AnalyticsEvent.PermissionAnswered(PermissionResult.Granted),
            AnalyticsEvent.FirstSave(SaveKind.Editor),
            AnalyticsEvent.SaveComplete(SaveKind.Editor, 1),
            AnalyticsEvent.FieldSave(Field.Title, ValueOrigin.Manual, SaveKind.Editor),
            AnalyticsEvent.EditorOpen(Source.Library, AudioFormat.Mp3, true, false),
            AnalyticsEvent.EditorLoadFailed(
                LoadFailure.Unsupported,
                Source.ExternalApp,
                AudioFormat.Midi,
            ),
            AnalyticsEvent.TagSave(
                SaveResult.Saved,
                Source.Library,
                AudioFormat.Mp3,
                1,
                false,
                1.seconds,
            ),
            AnalyticsEvent.EditDiscard(Source.Library, AudioFormat.Mp3, 1, 1.seconds),
            AnalyticsEvent.TagRestore(RestoreKind.Undo, RestoreResult.Restored),
            AnalyticsEvent.LookupSearch(
                SearchKind.Manual,
                LookupSearchResult.Found,
                3,
                0,
                1.seconds,
            ),
            AnalyticsEvent.LookupApply(Provider.Deezer, 1, 2, 3, true),
            AnalyticsEvent.LyricsSearch(LyricsSearchResult.Synced, 1.seconds),
            AnalyticsEvent.LyricsBatchSearch(
                BatchSearchResult.Completed,
                Source.Album,
                12,
                10,
                8,
                0,
                1.seconds,
            ),
            AnalyticsEvent.LyricsView(LyricsKind.Plain, LyricsLayout.Stacked),
            AnalyticsEvent.LyricsEditorSave(
                SaveResult.Saved,
                Source.Editor,
                LyricsKind.WordSynced,
                LyricsFormatWire.EnhancedLrc,
                1.seconds,
            ),
            AnalyticsEvent.LyricsPublish(
                LyricsPublishResult.Published,
                LyricsKind.WordSynced,
                1.seconds,
            ),
            AnalyticsEvent.BatchStart(
                SaveKind.BatchTags,
                Source.Selection,
                BatchOperation.entries.toSet(),
                12,
            ),
            AnalyticsEvent.BatchFinish(
                BatchResult.Completed,
                SaveKind.BatchTags,
                Source.Selection,
                BatchOperation.entries.toSet(),
                12,
                12,
                0,
                1.seconds,
            ),
            AnalyticsEvent.BatchUndo(SaveKind.BatchTags, 12, 12),
            AnalyticsEvent.LibraryProfile(
                LibrarySize.UpTo500,
                ShareRange.UpTo25,
                ShareRange.None,
                AudioFormat.Mp3,
                Field.Genre,
            ),
            AnalyticsEvent.LibrarySearch(LibrarySearchResult.Empty),
            AnalyticsEvent.LibraryFilter(LibraryFilterKind.Format, AudioFormat.Flac),
            AnalyticsEvent.LibrarySort(LibrarySortKind.Title),
            AnalyticsEvent.PlaybackStart(Source.Library, 12, true),
            AnalyticsEvent.PlaybackSummary(12, 1.hours),
            AnalyticsEvent.SettingChange(Setting.Theme, SettingValue.Dark),
        )

    private val properties: List<UserProperty> =
        Feature.entries.map { UserProperty.Used(it) } +
            UserProperty.Size(LibrarySize.Empty) +
            UserProperty.Incomplete(ShareRange.None) +
            UserProperty.MainFormat(AudioFormat.Mp3) +
            UserProperty.Saves(SaveLevel.First)

    private val crashKeys: List<CrashKey> =
        listOf(
            CrashKey.Library(LibrarySize.UpTo1000),
            CrashKey.DeviceLibrary(200_199),
            CrashKey.HeapUsed(ShareRange.UpTo50),
            CrashKey.HeapLimit(256),
            CrashKey.LowRamDevice(false),
            CrashKey.Batch(SizeRange.UpTo10),
        )

    private val values: List<List<WireValue>> =
        WireValue::class.java.permittedSubclasses.map { type ->
            type.enumConstants.map { it as WireValue }
        }

    @Test
    fun `every event and user property is checked here`() {
        fun names(types: Array<Class<*>>) = types.map { it.simpleName }.toSet()

        assertEquals(
            names(AnalyticsEvent::class.java.permittedSubclasses),
            events.map { it.javaClass.simpleName }.toSet(),
        )
        assertEquals(
            names(UserProperty::class.java.permittedSubclasses),
            properties.map { it.javaClass.simpleName }.toSet(),
        )
        assertEquals(events.size, events.map { it.name }.distinct().size)
    }

    @Test
    fun `nothing that could hold the user's content can be reported`() {
        val types =
            events.map { it.javaClass }.distinct() + properties.map { it.javaClass }.distinct()
        // A Duration is a long to the JVM.
        val numbers = setOf<Type>(Int::class.java, Long::class.java, Boolean::class.java)

        fun isClosed(type: Type): Boolean =
            when (type) {
                is Class<*> -> type in numbers || WireValue::class.java.isAssignableFrom(type)
                is ParameterizedType ->
                    type.rawType == Set::class.java && type.actualTypeArguments.all(::isClosed)
                is WildcardType -> type.upperBounds.all(::isClosed)
                else -> false
            }

        types.forEach { type ->
            type.declaredFields.forEach { field ->
                assertTrue(
                    "${type.simpleName}.${field.name} is a ${field.genericType}",
                    isClosed(field.genericType),
                )
            }
        }
    }

    @Test
    fun `crash keys hold only closed values and numbers`() {
        assertEquals(
            CrashKey::class.java.permittedSubclasses.map { it.simpleName }.toSet(),
            crashKeys.map { it.javaClass.simpleName }.toSet(),
        )
        val numbers = setOf<Type>(Long::class.java, Boolean::class.java)
        crashKeys.forEach { key ->
            key.javaClass.declaredFields
                .filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }
                .forEach { field ->
                    assertTrue(
                        "${key.javaClass.simpleName}.${field.name} is a ${field.genericType}",
                        field.type in numbers || WireValue::class.java.isAssignableFrom(field.type),
                    )
                }
        }
        val valid = Regex("[a-z][a-z0-9_]*")
        crashKeys.forEach { assertTrue(it.param.key, valid.matches(it.param.key)) }
        assertEquals(crashKeys.size, crashKeys.map { it.param.key }.distinct().size)
    }

    @Test
    fun `names and values fit the limits of Google Analytics`() {
        val valid = Regex("[a-z][a-z0-9_]*")
        val reserved = listOf("firebase_", "google_", "ga_")

        (events.map { it.name } + events.flatMap { it.params }.map { it.key }).forEach { name ->
            assertTrue(name, name.length <= 40 && valid.matches(name))
            assertTrue(name, reserved.none(name::startsWith))
        }
        events.forEach { event ->
            assertTrue(event.name, event.params.size <= 25)
            assertEquals(event.name, event.params.size, event.params.distinctBy { it.key }.size)
            event.params.filterIsInstance<Param.Text>().forEach {
                assertTrue(it.value, it.value.length <= 100)
            }
        }
        assertTrue(properties.size <= 25)
        properties.forEach { assertTrue(it.name, it.name.length <= 24 && valid.matches(it.name)) }
    }

    @Test
    fun `no parameter is one Google Analytics gives a meaning of its own`() {
        val predefined =
            setOf(
                "source",
                "medium",
                "campaign",
                "campaign_id",
                "term",
                "content",
                "value",
                "currency",
                "items",
                "method",
                "search_term",
            )

        events.flatMap { it.params }.forEach { assertTrue(it.key, it.key !in predefined) }
    }

    @Test
    fun `custom dimensions and metrics fit in a standard property`() {
        val params = events.flatMap { it.params }.filterNot { it.key == "screen_name" }

        assertTrue(params.filterIsInstance<Param.Text>().distinctBy { it.key }.size <= 50)
        assertTrue(params.filterIsInstance<Param.Number>().distinctBy { it.key }.size <= 50)
    }

    @Test
    fun `values are distinct and short enough for a user property`() {
        values.forEach { list ->
            assertEquals(list.size, list.map { it.wire }.distinct().size)
            list.forEach { assertTrue(it.wire, it.wire.length in 1..36) }
        }
    }

    @Test
    fun `every format the app edits is told apart`() {
        EditableFormats.extensions.forEach { extension ->
            assertNotEquals(extension, AudioFormat.Other, AudioFormat.of(extension))
        }
    }

    @Test
    fun `an extension or a key nobody listed is not reported as it is`() {
        assertEquals(AudioFormat.Flac, AudioFormat.of("FLAC"))
        assertEquals(AudioFormat.Other, AudioFormat.of("my secret"))
        assertEquals(AudioFormat.Unknown, AudioFormat.of(""))
        assertEquals(AudioFormat.Unknown, AudioFormat.of(null))

        assertEquals(Field.Track, Field.ofKey("tracktotal"))
        assertEquals(Field.Identifier, Field.ofKey("MUSICBRAINZ_TRACKID"))
        assertEquals(Field.Custom, Field.ofKey("MY SECRET"))
    }

    @Test
    fun `ranges start and end where they say`() {
        assertEquals(
            listOf("0", "1", "2_10", "2_10", "11_25", "501_2000", "2001_plus"),
            listOf(0, 1, 2, 10, 11, 2_000, 2_001).map { SizeRange.of(it).wire },
        )
        assertEquals(
            listOf("0", "1_100", "1_100", "101_500", "20001_plus"),
            listOf(0, 1, 100, 101, 20_001).map { LibrarySize.of(it).wire },
        )
        assertEquals(
            listOf("0", "1_25", "1_25", "26_50", "51_75", "76_99", "100"),
            listOf(0, 1, 250, 251, 750, 999, 1_000).map { ShareRange.of(it, 1_000).wire },
        )
        assertEquals("0", ShareRange.of(0, 0).wire)
        assertEquals(
            listOf("under_1s", "under_1s", "1s_5s", "1h_plus"),
            listOf(Duration.ZERO, 999.milliseconds, 1.seconds, 1.hours).map {
                DurationRange.of(it).wire
            },
        )
        assertEquals(
            listOf("1", "3", "4_5", "11_plus"),
            listOf(1, 3, 4, 11).map { ResultRank.of(it).wire },
        )
    }
}

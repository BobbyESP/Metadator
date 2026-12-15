/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api

internal val wordSyncedDocument =
    LyricsDocument(
        lines =
            listOf(
                LyricLineEntry(
                    1,
                    "Hello world",
                    startMs = 1_000,
                    endMs = 2_000,
                    segments =
                        listOf(
                            LyricSegment(2, "Hello ", startMs = 1_000, endMs = 1_500),
                            LyricSegment(3, "world", startMs = 1_500, endMs = 2_000),
                        ),
                ),
                LyricLineEntry(
                    4,
                    "Second line",
                    startMs = 3_000,
                    endMs = 4_000,
                    segments =
                        listOf(
                            LyricSegment(5, "Second ", startMs = 3_000),
                            LyricSegment(6, "line", startMs = 3_500, endMs = 4_000),
                        ),
                ),
                LyricLineEntry(7, "Third line", startMs = 5_000),
            ),
        plainText = "Hello world\nSecond line\nThird line",
        type = LyricsType.WordSynced,
    )

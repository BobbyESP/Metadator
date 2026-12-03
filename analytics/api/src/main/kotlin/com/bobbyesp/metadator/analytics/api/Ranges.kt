/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.analytics.api

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** How many songs something was done to. */
enum class SizeRange(override val wire: String, private val upTo: Int) : WireValue {
    None("0", 0),
    One("1", 1),
    UpTo10("2_10", 10),
    UpTo25("11_25", 25),
    UpTo50("26_50", 50),
    UpTo100("51_100", 100),
    UpTo500("101_500", 500),
    UpTo2000("501_2000", 2_000),
    More("2001_plus", Int.MAX_VALUE);

    companion object {
        fun of(count: Int): SizeRange = entries.first { count <= it.upTo }
    }
}

/** How many songs a library has. Wide on purpose: an exact size can tell a person apart. */
enum class LibrarySize(override val wire: String, private val upTo: Int) : WireValue {
    Empty("0", 0),
    UpTo100("1_100", 100),
    UpTo500("101_500", 500),
    UpTo1000("501_1000", 1_000),
    UpTo5000("1001_5000", 5_000),
    UpTo20000("5001_20000", 20_000),
    More("20001_plus", Int.MAX_VALUE);

    companion object {
        fun of(songs: Int): LibrarySize = entries.first { songs <= it.upTo }
    }
}

/** A part of a whole, in percent. Only none of it is 0 and only all of it is 100. */
enum class ShareRange(override val wire: String) : WireValue {
    None("0"),
    UpTo25("1_25"),
    UpTo50("26_50"),
    UpTo75("51_75"),
    UpTo99("76_99"),
    All("100");

    companion object {
        fun of(part: Int, whole: Int): ShareRange =
            when {
                part <= 0 || whole <= 0 -> None
                part >= whole -> All
                part * 4L <= whole -> UpTo25
                part * 2L <= whole -> UpTo50
                part * 4L <= whole * 3L -> UpTo75
                else -> UpTo99
            }
    }
}

/** How many times the user has saved, ever. */
enum class SaveLevel(override val wire: String, private val upTo: Int) : WireValue {
    None("0", 0),
    First("1", 1),
    UpTo5("2_5", 5),
    UpTo20("6_20", 20),
    UpTo100("21_100", 100),
    More("101_plus", Int.MAX_VALUE);

    companion object {
        fun of(saves: Int): SaveLevel = entries.first { saves <= it.upTo }
    }
}

enum class ResultRank(override val wire: String, private val upTo: Int) : WireValue {
    First("1", 1),
    Second("2", 2),
    Third("3", 3),
    UpTo5("4_5", 5),
    UpTo10("6_10", 10),
    More("11_plus", Int.MAX_VALUE);

    companion object {
        /** [position] counts from 1. */
        fun of(position: Int): ResultRank = entries.first { position <= it.upTo }
    }
}

enum class DurationRange(override val wire: String, private val under: Duration) : WireValue {
    Under1s("under_1s", 1.seconds),
    Under5s("1s_5s", 5.seconds),
    Under15s("5s_15s", 15.seconds),
    Under1m("15s_1m", 1.minutes),
    Under5m("1m_5m", 5.minutes),
    Under15m("5m_15m", 15.minutes),
    Under1h("15m_1h", 1.hours),
    More("1h_plus", Duration.INFINITE);

    companion object {
        fun of(duration: Duration): DurationRange =
            entries.firstOrNull { duration < it.under } ?: More
    }
}

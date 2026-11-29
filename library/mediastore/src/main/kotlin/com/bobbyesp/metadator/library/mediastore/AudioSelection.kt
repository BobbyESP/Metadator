/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.library.mediastore

import android.provider.MediaStore
import com.bobbyesp.metadator.library.api.AudioQuery

private const val IS_MUSIC = "${MediaStore.Audio.Media.IS_MUSIC} != 0"

private const val IS_A_SYSTEM_SOUND =
    "${MediaStore.Audio.Media.IS_RINGTONE} != 0 OR " +
        "${MediaStore.Audio.Media.IS_ALARM} != 0 OR " +
        "${MediaStore.Audio.Media.IS_NOTIFICATION} != 0"

private const val IS_NOT_A_SYSTEM_SOUND =
    "${MediaStore.Audio.Media.IS_RINGTONE} = 0 AND " +
        "${MediaStore.Audio.Media.IS_ALARM} = 0 AND " +
        "${MediaStore.Audio.Media.IS_NOTIFICATION} = 0"

/**
 * The `WHERE` of the songs [query] asks for: music always, plus a clause for each kind of audio the
 * query adds. The flag columns exist since API 1, so no clause depends on the Android version.
 */
internal fun audioSelection(query: AudioQuery): String {
    val clauses = buildList {
        add(IS_MUSIC)
        if (query.includeNonMusic) add("($IS_NOT_A_SYSTEM_SOUND)")
        if (query.includeSystemSounds) add("($IS_A_SYSTEM_SOUND)")
    }
    return clauses.joinToString(separator = " OR ", prefix = "(", postfix = ")")
}

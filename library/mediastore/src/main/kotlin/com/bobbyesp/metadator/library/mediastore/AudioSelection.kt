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
 * Builds the MediaStore `WHERE` clause for [query], always matching music and adding clauses for
 * any extra audio kinds requested. All flag columns exist since API 1, so no version checks are
 * needed.
 */
internal fun audioSelection(query: AudioQuery): String {
    val clauses = buildList {
        add(IS_MUSIC)
        if (query.includeNonMusic) add("($IS_NOT_A_SYSTEM_SOUND)")
        if (query.includeSystemSounds) add("($IS_A_SYSTEM_SOUND)")
    }
    return clauses.joinToString(separator = " OR ", prefix = "(", postfix = ")")
}

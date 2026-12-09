/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator

import android.os.Bundle
import android.os.Parcel
import android.util.Log

/**
 * Logs how many bytes each part of the saved state takes, largest first, down through the bundles
 * it nests. All of it crosses one Binder transaction of at most 1 MB when the activity stops, and a
 * tablet reported 1.5 MB on 2.2.1 with nothing known to be that large.
 */
internal object SavedStateSizes {
    private const val TAG = "SavedState"
    private const val SHOWN_FROM_BYTES = 1024

    fun log(state: Bundle) {
        Log.d(TAG, "total ${sizeOf(state)} bytes")
        logChildren(state, depth = 1)
    }

    private fun logChildren(bundle: Bundle, depth: Int) {
        val keys = bundle.keySet().toList()
        keys
            .map { key -> key to sizeOf(only(bundle, key, keys)) }
            .filter { (_, size) -> size >= SHOWN_FROM_BYTES }
            .sortedByDescending { (_, size) -> size }
            .forEach { (key, size) ->
                Log.d(TAG, "${"  ".repeat(depth)}$key: $size bytes")
                bundle.getBundle(key)?.let { logChildren(it, depth + 1) }
            }
    }

    private fun only(bundle: Bundle, key: String, keys: List<String>): Bundle =
        Bundle(bundle).apply { keys.filter { it != key }.forEach(::remove) }

    private fun sizeOf(bundle: Bundle): Int {
        val parcel = Parcel.obtain()
        return try {
            parcel.writeBundle(bundle)
            parcel.dataSize()
        } finally {
            parcel.recycle()
        }
    }
}

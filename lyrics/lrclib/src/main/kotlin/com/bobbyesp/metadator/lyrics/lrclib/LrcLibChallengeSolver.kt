/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.lrclib

import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Solves LRCLIB's SHA-256 Proof-of-Work challenge matching `tranxuanthang/lrcget`'s
 * `challenge_solver.rs`.
 */
object LrcLibChallengeSolver {

    private const val CANCEL_CHECK_INTERVAL = 4_096

    /**
     * Finds the smallest non-negative decimal integer `nonce` such that `SHA-256(prefix + nonce)`
     * is lexicographically `<= target` when compared as unsigned bytes.
     */
    suspend fun solve(prefix: String, targetHex: String): String {
        val target = decodeHex(targetHex)
        val digest = MessageDigest.getInstance("SHA-256")
        val prefixBytes = prefix.toByteArray(Charsets.UTF_8)
        var nonce = 0L
        while (true) {
            if ((nonce and (CANCEL_CHECK_INTERVAL - 1).toLong()) == 0L) {
                currentCoroutineContext().ensureActive()
            }
            digest.reset()
            digest.update(prefixBytes)
            digest.update(nonce.toString().toByteArray(Charsets.US_ASCII))
            val hashed = digest.digest()
            if (isAtMostTarget(hashed, target)) {
                return nonce.toString()
            }
            nonce++
        }
    }

    internal fun isAtMostTarget(hash: ByteArray, target: ByteArray): Boolean {
        if (hash.size != target.size) return false
        for (i in hash.indices) {
            val h = hash[i].toInt() and 0xFF
            val t = target[i].toInt() and 0xFF
            if (h > t) return false
            if (h < t) return true
        }
        return true
    }

    internal fun decodeHex(hex: String): ByteArray {
        val clean = hex.trim()
        require(clean.length % 2 == 0) { "Target hex must have even length" }
        return ByteArray(clean.length / 2) { idx ->
            val hi = Character.digit(clean[idx * 2], 16)
            val lo = Character.digit(clean[idx * 2 + 1], 16)
            require(hi >= 0 && lo >= 0) { "Invalid hex character in target" }
            ((hi shl 4) or lo).toByte()
        }
    }
}

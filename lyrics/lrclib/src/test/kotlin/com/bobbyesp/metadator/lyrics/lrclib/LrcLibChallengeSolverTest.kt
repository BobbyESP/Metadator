/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.lrclib

import java.security.MessageDigest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcLibChallengeSolverTest {
    @Test
    fun `unsigned byte comparison treats 0x80 as larger than 0x7F`() {
        val target = ByteArray(32) { 0x00 }
        target[0] = 0x7F.toByte()
        val larger = ByteArray(32) { 0x00 }.apply { this[0] = 0x80.toByte() }
        val smaller = ByteArray(32) { 0xFF.toByte() }.apply { this[0] = 0x7E.toByte() }

        assertFalse(LrcLibChallengeSolver.isAtMostTarget(larger, target))
        assertTrue(LrcLibChallengeSolver.isAtMostTarget(smaller, target))
    }

    @Test
    fun `solves PoW challenge whose SHA-256 hash is at most target`() = runTest {
        val prefix = "metadator-test-"
        val targetHex = "0FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF"
        val nonce = LrcLibChallengeSolver.solve(prefix, targetHex)

        val hash = MessageDigest.getInstance("SHA-256").digest((prefix + nonce).toByteArray())
        val target = LrcLibChallengeSolver.decodeHex(targetHex)
        assertTrue(LrcLibChallengeSolver.isAtMostTarget(hash, target))
    }
}

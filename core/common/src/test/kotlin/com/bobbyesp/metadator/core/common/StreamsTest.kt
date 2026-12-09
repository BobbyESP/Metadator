/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.common

import java.io.ByteArrayInputStream
import java.io.InputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamsTest {
    @Test
    fun `a stream within the limit is read whole`() {
        val data = ByteArray(150_000) { it.toByte() }

        assertArrayEquals(data, ByteArrayInputStream(data).readAtMost(data.size))
    }

    @Test
    fun `a longer stream is refused without reading it to the end`() {
        var served = 0L
        val endless =
            object : InputStream() {
                override fun read(): Int = 0

                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    served += len
                    return len
                }
            }

        assertNull(endless.readAtMost(100_000))
        assertTrue(served < 200_000)
    }
}

/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class StringPoolTest {
    @Test
    fun `equal texts become the same instance`() {
        val pool = StringPool()
        val first = pool.of(String(charArrayOf('P', 'o', 'p')))
        assertSame(first, pool.of(String(charArrayOf('P', 'o', 'p'))))
        assertEquals("Rock", pool.of("Rock"))
        assertNull(pool.of(null))
    }
}

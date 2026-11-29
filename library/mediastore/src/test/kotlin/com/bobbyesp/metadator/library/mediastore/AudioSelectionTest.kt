/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.library.mediastore

import com.bobbyesp.metadator.library.api.AudioQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioSelectionTest {
    @Test
    fun `by default only music is selected`() {
        assertEquals("(is_music != 0)", audioSelection(AudioQuery()))
    }

    @Test
    fun `other audio adds what is not a ringtone, an alarm or a notification sound`() {
        assertEquals(
            "(is_music != 0 OR (is_ringtone = 0 AND is_alarm = 0 AND is_notification = 0))",
            audioSelection(AudioQuery(includeNonMusic = true)),
        )
    }

    @Test
    fun `system sounds add ringtones, alarms and notification sounds`() {
        assertEquals(
            "(is_music != 0 OR (is_ringtone != 0 OR is_alarm != 0 OR is_notification != 0))",
            audioSelection(AudioQuery(includeSystemSounds = true)),
        )
    }

    @Test
    fun `the two options are independent and music is in every selection`() {
        val both = audioSelection(AudioQuery(includeNonMusic = true, includeSystemSounds = true))

        assertTrue(both.startsWith("(is_music != 0 OR "))
        assertTrue("is_ringtone = 0 AND" in both)
        assertTrue("is_ringtone != 0 OR" in both)
        assertFalse("is_ringtone" in audioSelection(AudioQuery()))
    }
}

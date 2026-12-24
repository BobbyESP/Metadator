/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.ui.picker

import android.content.ActivityNotFoundException
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityOptionsCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemPickerTest {

    @Test
    fun `a device without a picker is reported instead of crashing`() {
        val launcher = FakeLauncher { throw ActivityNotFoundException() }

        assertFalse(launcher.launchIfAvailable("audio/*"))
    }

    @Test
    fun `an available picker gets the input`() {
        val launched = mutableListOf<String>()
        val launcher = FakeLauncher { launched += it }

        assertTrue(launcher.launchIfAvailable("audio/*"))
        assertEquals(listOf("audio/*"), launched)
    }

    private class FakeLauncher(private val onLaunch: (String) -> Unit) :
        ActivityResultLauncher<String>() {
        override val contract: ActivityResultContract<String, *> =
            ActivityResultContracts.GetContent()

        override fun launch(input: String, options: ActivityOptionsCompat?) = onLaunch(input)

        override fun unregister() = Unit
    }
}

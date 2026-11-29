/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.ui.snackbar

import org.junit.Assert.assertEquals
import org.junit.Test

class BottomControlsTest {
    private val window = 2000f

    @Test
    fun `no control leaves no clearance`() {
        assertEquals(0f, BottomControls().clearance(window), 0f)
    }

    @Test
    fun `the highest control sets the clearance`() {
        val controls = BottomControls()
        controls.report("toolbar", 1800f)
        controls.report("apply", 1700f)

        assertEquals(300f, controls.clearance(window), 0f)
    }

    @Test
    fun `a control that left stops counting`() {
        val controls = BottomControls()
        controls.report("toolbar", 1800f)
        controls.report("apply", 1700f)
        controls.remove("apply")

        assertEquals(200f, controls.clearance(window), 0f)
    }

    @Test
    fun `a control that moves is counted where it is`() {
        val controls = BottomControls()
        controls.report("toolbar", 2200f)
        assertEquals(0f, controls.clearance(window), 0f)

        controls.report("toolbar", 1900f)
        assertEquals(100f, controls.clearance(window), 0f)
    }
}

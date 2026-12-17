/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.session

/**
 * Lets one write to the file run at a time. It is the only record of whether one is running, so it
 * does not depend on what the screen happens to be showing.
 */
internal class WriteGate(private val onBusyChange: (Boolean) -> Unit) {
    private var busy = false

    fun tryEnter(): Boolean {
        if (busy) return false
        busy = true
        onBusyChange(true)
        return true
    }

    fun leave() {
        busy = false
        onBusyChange(false)
    }
}
